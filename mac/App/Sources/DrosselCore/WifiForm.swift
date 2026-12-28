import Foundation
import Observation

/// Adds a camera, or changes the Wi-Fi details of a saved one.
@MainActor
@Observable
public final class WifiForm: Identifiable {
    public enum Step: Hashable, Sendable {
        case looking
        case nothingFound
        case found(wifiNames: [String])
        /// The Wi-Fi name is known.
        case password
        case manual
    }

    public var wifiName = ""
    public var password = ""
    public private(set) var step: Step
    /// Whether the password couldn't be saved.
    public private(set) var hasFailed = false
    public private(set) var isSaving = false
    /// Nil for a new one.
    public let camera: SavedCamera?

    private static let cameraNameStart = "DIRECT-"
    /// A single scan can miss a network.
    private static let scanAttempts = 3
    /// The limits of WPA2.
    private static let passwordLengths = 8...63
    private static let printableAscii: ClosedRange<Character> = " "..."~"
    private static let wifiNameBytes = 1...32
    private let store: CameraStore
    private let wifi: any CameraWifi
    private let location: any LocationPermission

    public init(
        camera: SavedCamera? = nil, store: CameraStore, wifi: any CameraWifi,
        location: any LocationPermission
    ) {
        self.camera = camera
        self.store = store
        self.wifi = wifi
        self.location = location
        wifiName = camera?.wifiName ?? ""
        step = camera == nil ? .looking : .manual
    }

    public var canSave: Bool {
        !isSaving && Self.wifiNameBytes.contains(trimmedName.utf8.count)
            && Self.passwordLengths.contains(trimmedPassword.count)
            && trimmedPassword.allSatisfy(Self.printableAscii.contains)
    }

    /// Fills in the saved password, or looks for cameras if the form is for a new one.
    public func start() async {
        if step == .looking { await look() }
        guard let camera else { return }
        let savedPassword = try? await store.password(for: camera)
        if password.isEmpty { password = savedPassword ?? "" }
    }

    public func look() async {
        step = .looking
        guard (try? await location.request()) == true else {
            return finishLooking(.manual)
        }
        let names = await findCameras()
        finishLooking(names.isEmpty ? .nothingFound : .found(wifiNames: names))
    }

    public func choose(_ wifiName: String) {
        self.wifiName = wifiName
        step = .password
    }

    public func enterManually() {
        step = .manual
    }

    /// Returns false if the password couldn't be saved.
    public func save() async -> Bool {
        isSaving = true
        hasFailed = false
        defer { isSaving = false }
        do {
            try await addOrChange()
            return true
        } catch {
            hasFailed = true
            return false
        }
    }

    private func addOrChange() async throws {
        if let camera {
            try await store.change(camera, wifiName: trimmedName, password: trimmedPassword)
        } else {
            try await store.add(wifiName: trimmedName, password: trimmedPassword)
        }
    }

    private var trimmedName: String {
        wifiName.firstLineWithText.trimmingCharacters(in: .whitespaces)
    }
    private var trimmedPassword: String {
        password.firstLineWithText.trimmingCharacters(in: .whitespaces)
    }

    private func findCameras() async -> [String] {
        for _ in 1...Self.scanAttempts {
            let names = await wifi.findNames()
            let cameras = names.filter { name in name.hasPrefix(Self.cameraNameStart) }
            if !cameras.isEmpty { return Set(cameras).sorted() }
        }
        return []
    }

    /// The user may have chosen to type meanwhile.
    private func finishLooking(_ next: Step) {
        if step == .looking { step = next }
    }
}
