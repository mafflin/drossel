/// Finds out from each status since when the camera has been recording.
struct RecordingStart {
    /// Longer than between two statuses, even while the camera is slow to start.
    private static let longestStart: Duration = .seconds(5)

    /// Nil if it isn't recording, or if nobody was watching when it started.
    private(set) var time: ContinuousClock.Instant?
    private var lastIdle: ContinuousClock.Instant?

    mutating func update(isRecording: Bool, now: ContinuousClock.Instant = .now) {
        guard isRecording else {
            lastIdle = now
            time = nil
            return
        }
        if let lastIdle, lastIdle.duration(to: now) <= Self.longestStart { time = now }
        lastIdle = nil
    }
}
