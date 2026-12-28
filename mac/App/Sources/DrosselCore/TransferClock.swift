import Foundation

/// Estimates the time left. Starts with the transfer.
struct TransferClock {
    private static let enoughBytes: Int64 = 1_000_000
    private static let enoughTime: Duration = .milliseconds(500)

    private let start = ContinuousClock.now
    private var finishedBytes: Int64 = 0

    mutating func finish(_ bytes: Int64) {
        finishedBytes += bytes
    }

    /// `received` is the part of the current photo. `unfinished` includes all of that photo.
    func timeLeft(received: Int64, unfinished: Int64) -> Duration? {
        Self.estimate(
            elapsed: ContinuousClock.now - start, done: finishedBytes + received,
            left: unfinished - received)
    }

    /// Nil while it's too early to say.
    static func estimate(elapsed: Duration, done: Int64, left: Int64) -> Duration? {
        if done < enoughBytes || elapsed < enoughTime { return nil }
        return elapsed * (Double(max(left, 0)) / Double(done))
    }
}
