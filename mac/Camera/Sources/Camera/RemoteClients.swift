/// The remote control's connections, by how long they wait for an answer.
struct RemoteClients: Sendable {
    let usual: HttpClient
    let quick: HttpClient
    private let timing: RemoteTiming

    init(_ timing: RemoteTiming) {
        self.timing = timing
        usual = HttpClient(timeout: timing.timeout)
        quick = HttpClient(timeout: timing.quickTimeout)
    }

    // On a used connection that the camera has closed, macOS could send a request again by itself,
    // which could take a second photo. So requests that take one get a new client each time.

    func makeQuick() -> HttpClient { HttpClient(timeout: timing.quickTimeout) }

    func makeForVideo() -> HttpClient { HttpClient(timeout: timing.videoTimeout) }

    /// Waits as long as an exposure may take.
    func makePatient() -> HttpClient { HttpClient(timeout: timing.shootingTimeout) }
}
