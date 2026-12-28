/// Counts failures in a row.
struct Failures {
    private(set) var count = 0
    private var start: ContinuousClock.Instant?

    mutating func add() {
        count += 1
        start = start ?? .now
    }

    mutating func reset() {
        self = Failures()
    }

    /// Whether the first one was at least this long ago.
    func haveLasted(_ time: Duration) -> Bool {
        start.map { start in start.duration(to: .now) >= time } ?? false
    }
}
