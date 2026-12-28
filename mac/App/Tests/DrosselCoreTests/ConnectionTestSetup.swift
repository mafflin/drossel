import Camera
import FakeCamera
import Foundation

@testable import DrosselCore

let testWifiName = "DIRECT-xxE0:ILCE-5100"
let otherWifiName = "DIRECT-yyE1:ILCE-6400"

/// A connection with a fake camera and a fake Wi-Fi.
@MainActor
final class TestConnection {
    private static let enoughWifiChecks = 10

    let photoServer = FakeCamera()
    let remoteServer = FakeCamera()
    let wifi = FakeWifi()
    let location = FakeLocation(answer: true)
    let store = emptyStore()
    let camera: SavedCamera
    private(set) var connection: Connection
    private let remote = FakeRemote(.a5100)
    private let savedPhotos = SavedPhotos(defaults: emptyDefaults())

    private struct NoCamera: Error {}

    init() async throws {
        try await store.add(wifiName: testWifiName, password: "password")
        guard let camera = store.cameras.first else { throw NoCamera() }
        self.camera = camera
        let sonyCamera = SonyCamera(
            address: photoServer.address, timeout: .seconds(1), retryDelay: .milliseconds(1))
        let finder = CameraFinder(
            camera: sonyCamera,
            remoteDescriptions: [
                photoServer.address.appending(path: FakeCamera.devicePath),
                remoteServer.address.appending(path: FakeCamera.a5100RemotePath),
            ],
            timing: RemoteTiming(quickTimeout: .seconds(1))
        )
        var access = CameraAccess(
            find: finder.find, camera: sonyCamera, connectRemote: connector(to: remote),
            retryDelay: .milliseconds(5))
        access.remoteTimes = shortTimes
        connection = Connection(
            store: store, savedPhotos: savedPhotos, wifi: wifi, location: location, access: access)
    }

    /// Replaces how the camera is found. Its remote control answers then.
    func find(
        patience: Duration = .seconds(40),
        _ find: @escaping @Sendable () async throws -> FoundCamera
    ) {
        let access = CameraAccess(
            find: find, connectRemote: connector(to: remote), patience: patience,
            retryDelay: .milliseconds(5))
        connection = Connection(
            store: store, savedPhotos: savedPhotos, wifi: wifi, location: location, access: access)
    }

    func connect(_ method: Connection.JoinMethod = .automatic) {
        connection.connect(to: camera, method)
    }

    func connectAndListCard() async throws {
        photoServer.playA5100Card()
        connect()
        try await waitUntil { photos?.isComplete == true }
    }

    /// The camera doesn't have the photo itself, so saving it fails.
    func connectAndListPicked() async throws {
        photoServer.fillFolder(FakeCamera.pickedFolder, [photoServer.photo("1", "DSC1.JPG")])
        connect()
        try await waitUntil { photos?.isComplete == true }
    }

    func waitUntilLeft() async throws {
        try await waitUntil { wifi.calls.last == FakeWifi.leaveCall && !connection.isActive }
    }

    /// Returns once the app has had enough time to notice a change of the Wi-Fi.
    func waitForWifiChecks() async throws {
        let enough = wifi.nameCheckCount + Self.enoughWifiChecks
        try await waitUntil { wifi.nameCheckCount >= enough }
    }

    var photos: PhotoList? {
        if case .photos(let session) = connection.state { session.list } else { nil }
    }

    var footer: PhotoSession.Footer? { connection.photoSession?.footer }

    var isControlled: Bool {
        if case .remoteControl = connection.state { true } else { false }
    }

    /// Whether the camera was told to close Send to Smartphone.
    var hasClosedCamera: Bool {
        photoServer.soapActions.contains { action in action.contains("X_TransferEnd") }
    }

    var isLastUsedKnown: Bool { store.cameras.first?.lastUsed != nil }
}
