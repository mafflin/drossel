public enum ConnectionState: Equatable, Sendable {
    case askingForLocation
    case joining
    case waitingForUserToJoin(password: String, canUseLocation: Bool)
    case finding
    /// macOS asks the user, or the user has declined.
    case waitingForLocalNetwork
    case photos(PhotoSession)
    case startingLiveView
    /// Also after the camera is gone. Then the session is lost.
    case remoteControl(RemoteSession)
    case failed(ConnectionProblem)
}

public enum ConnectionProblem: Error, Hashable, Sendable {
    case noPassword
    case wifiIsOff
    case cameraIsMissing
    /// With what macOS says about it.
    case cannotJoin(reason: String)
    /// The Mac was on the Wi-Fi, but the camera gave it no address.
    case noAddress
    case noAnswer
    case localNetworkIsBlocked
    case badReply
    /// The remote control has sent something unexpected.
    case noLiveView
    /// The remote control was closed while connecting to it.
    case wrongMode
    /// The camera is set to send 2M copies instead of the originals.
    case smallCopies
    case disconnected
    /// While photos were to be saved.
    case remoteControlIsOpen
}
