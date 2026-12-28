/// Shows results for a moment.
@MainActor
final class OutcomeMessage {
    private let connection: RemoteConnection
    private let times: MessageTimes
    private var hiding: Task<Void, Never>?

    init(_ connection: RemoteConnection, _ times: MessageTimes) {
        self.connection = connection
        self.times = times
    }

    func show(_ outcome: Outcome) {
        let display = connection.display
        // A failed setting matters more than a taken photo or video.
        if outcome.isGood && display.remote.outcome == .notChanged { return }
        hiding?.cancel()
        display.remote.outcome = outcome
        let time = outcome.isGood ? times.successTime : times.problemTime
        hiding = connection.tasks.start {
            try await pause(time)
            display.remote.outcome = nil
        }
    }
}

extension Outcome {
    var isGood: Bool {
        switch self {
        case .taken, .burstTaken, .videoSaved: true
        default: false
        }
    }
}
