import Camera

/// How to reach the camera, and how long to wait for it.
public struct CameraAccess: Sendable {
    let find: @Sendable () async throws -> FoundCamera
    let camera: SonyCamera
    let connectRemote: @Sendable () async throws -> SonyRemote
    /// Leaves time to answer macOS's question about the local network.
    let patience: Duration
    let retryDelay: Duration
    var remoteTimes = RemoteTimes()

    public init(
        find: @escaping @Sendable () async throws -> FoundCamera = CameraFinder().find,
        camera: SonyCamera = SonyCamera(),
        connectRemote: @escaping @Sendable () async throws -> SonyRemote = {
            try await SonyRemote.connect()
        },
        patience: Duration = .seconds(40),
        retryDelay: Duration = .seconds(1)
    ) {
        self.find = find
        self.camera = camera
        self.connectRemote = connectRemote
        self.patience = patience
        self.retryDelay = retryDelay
    }
}
