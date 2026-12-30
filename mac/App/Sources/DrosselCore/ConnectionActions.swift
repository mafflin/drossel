/// What the user can do with the connection at the moment, for the toolbar and the menu bar.
extension Connection {
    /// False while still connecting, or after a problem.
    public var isConnected: Bool {
        switch shownState {
        case .photos, .remoteControl: true
        default: false
        }
    }

    /// Nil without photos.
    public var shownPhotos: PhotoList? {
        guard let list = shownSession?.list, !list.photos.isEmpty else { return nil }
        return list
    }

    /// Nil if there's nothing to save now.
    public var savableSession: PhotoSession? {
        guard let session = shownSession, session.canSave else { return nil }
        return session
    }

    /// Whether the camera is gone, but its photos or its remote control are still shown.
    public var canConnectAgain: Bool {
        switch shownState {
        case .photos(let session): session.isLost
        case .remoteControl(let session): session.display.remote.isLost
        default: false
        }
    }

    /// Goes on with the same photos, if there are any.
    public func connectAgain() {
        guard let camera, canConnectAgain else { return }
        if shownSession == nil { connect(to: camera) } else { reconnect() }
    }

    private var shownSession: PhotoSession? {
        if case .photos(let session) = shownState { session } else { nil }
    }

    /// Nil after disconnecting, when `state` is outdated.
    private var shownState: ConnectionState? { camera == nil ? nil : state }
}
