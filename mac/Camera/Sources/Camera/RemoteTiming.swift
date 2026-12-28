/// How long `SonyRemote` waits for the camera.
public struct RemoteTiming: Sendable {
    private static let longestVideoTimeout: Duration = .seconds(5)

    let timeout: Duration
    /// For all but shooting, videos and the live view. Short, because a lost reply blocks the rest.
    let quickTimeout: Duration
    /// Includes a long exposure.
    let shootingTimeout: Duration
    /// How long the camera may take to get ready after connecting.
    let patience: Duration
    let retryDelay: Duration
    /// How long to repeat a failed request, if that can't take another photo.
    let repeatTime: Duration

    public init(
        timeout: Duration = .seconds(15),
        quickTimeout: Duration = .seconds(3),
        shootingTimeout: Duration = .seconds(90),
        patience: Duration = .seconds(10),
        retryDelay: Duration = .milliseconds(500),
        repeatTime: Duration = .seconds(10)
    ) {
        self.timeout = timeout
        self.quickTimeout = quickTimeout
        self.shootingTimeout = shootingTimeout
        self.patience = patience
        self.retryDelay = retryDelay
        self.repeatTime = repeatTime
    }

    /// For starting a video or switching to videos. Cameras took up to 2.1 seconds.
    var videoTimeout: Duration { min(timeout, Self.longestVideoTimeout) }
}
