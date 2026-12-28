/// The Mac's Wi-Fi, and whether it's the chosen camera's.
@MainActor
final class CameraLink {
    private let wifi: any CameraWifi
    /// Of the chosen camera's Wi-Fi.
    private var cameraName: String?
    /// The Mac's address there. Recognizes the Wi-Fi while macOS hides its name.
    private var knownAddress: String?

    init(_ wifi: any CameraWifi) {
        self.wifi = wifi
    }

    var isAtCamera: Bool {
        if let currentName = wifi.currentName { return currentName == cameraName }
        return knownAddress != nil && wifi.address == knownAddress
    }

    /// Whether only the camera's answer can show that the Mac is there.
    var isNameHidden: Bool { wifi.currentName == nil && wifi.address != nil }

    /// Call it before anything else.
    func choose(_ camera: SavedCamera) {
        cameraName = camera.wifiName
        knownAddress = nil
    }

    /// Call it when the camera has answered.
    func rememberAddress() {
        knownAddress = wifi.address
    }

    func join(password: String) async throws(WifiProblem) {
        guard let cameraName else { throw .isMissing }
        try await wifi.join(cameraName, password: password)
        rememberAddress()
    }

    /// Lets the Mac return to its usual Wi-Fi. Does nothing if it isn't at the camera.
    func leave() async {
        if isAtCamera { await wifi.leave() }
        knownAddress = nil
    }
}
