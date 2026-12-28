import Camera

/// Changes the camera's settings, and makes sure that it takes them over.
@MainActor
final class SettingSender {
    private enum Reply {
        case accepted
        case declined
        case lost
    }

    /// The requests for one change so far.
    private struct Attempts {
        /// Lost replies that give a change more time.
        private static let mostLostReplies = 3

        private var start = ContinuousClock.now
        private var lostReplies = 0

        mutating func add(_ reply: Reply) {
            guard reply == .lost else { return }
            lostReplies += 1
            // Failing may have used up the time.
            if lostReplies <= Self.mostLostReplies { start = .now }
        }

        func haveLasted(_ time: Duration) -> Bool {
            start.duration(to: .now) >= time
        }
    }

    private let connection: RemoteConnection
    private let monitor: StatusMonitor
    private let message: OutcomeMessage
    private let times: SettingTimes
    /// Settings are sent one at a time, in order. Each task waits for the one before it.
    private var lastTask: Task<Void, Never>?
    private var unsentCount = 0
    /// Since when the shutter waits for the settings.
    private var urgentStart: ContinuousClock.Instant?
    /// Calls currently in `waitUntilSent`.
    private var waitingCalls = 0

    init(
        _ connection: RemoteConnection, _ monitor: StatusMonitor, _ message: OutcomeMessage,
        _ times: SettingTimes
    ) {
        self.connection = connection
        self.monitor = monitor
        self.message = message
        self.times = times
    }

    var isSending: Bool { unsentCount > 0 }

    /// Shows the new value right away, and the camera's own again if the change fails. Of several
    /// quick changes, only the last one is sure to be sent.
    func change(_ wanted: SettingChange) {
        let pending = StatusMonitor.PendingChange(wanted)
        monitor.add(pending)
        let previous = lastTask
        unsentCount += 1
        lastTask = connection.tasks.start { [self] in
            defer { unsentCount -= 1 }
            await previous?.value
            try Task.checkCancellation()
            try await send(pending)
        }
    }

    /// Takes about `resendTime` at most, or a few seconds if a request is never answered.
    func waitUntilSent() async throws {
        if waitingCalls == 0 { urgentStart = .now }
        waitingCalls += 1
        await lastTask?.value
        waitingCalls -= 1
        if waitingCalls == 0 { urgentStart = nil }
        try Task.checkCancellation()
    }

    /// Whether the shutter has waited long enough.
    private var isUrgent: Bool {
        guard let urgentStart else { return false }
        return urgentStart.duration(to: .now) >= times.resendTime
    }

    /// Repeats the change until the status confirms it, because a reply can be wrong or lost.
    private func send(_ pending: StatusMonitor.PendingChange) async throws {
        var attempts = Attempts()
        repeat {
            if !monitor.isNewest(pending) { return }
            let reply = try await request(pending.change)
            attempts.add(reply)
            if reply != .declined, try await waitUntilSettled(pending) { return }
        } while !attempts.haveLasted(times.confirmTime) && !isUrgent
        try await giveUp(pending)
    }

    /// If the camera declines it, this waits until it may accept another request.
    private func request(_ change: SettingChange) async throws -> Reply {
        do {
            try await change.send(to: connection.camera)
            return .accepted
        } catch let error as CameraError where error.isDeclined {
            try await pause(times.busyDelay)
            return .declined
        } catch is CameraError {
            return .lost
        }
    }

    /// Returns whether the camera has confirmed the change in time, or a newer one replaces it.
    private func waitUntilSettled(_ pending: StatusMonitor.PendingChange) async throws -> Bool {
        let answered = ContinuousClock.now
        repeat {
            if !monitor.isNewest(pending) { return true }
            if try await confirmIfReported(pending) { return true }
            try await pause(times.checkDelay)
        } while answered.duration(to: .now) < times.resendTime && !isUrgent
        return false
    }

    private func confirmIfReported(_ pending: StatusMonitor.PendingChange) async throws -> Bool {
        guard let status = try await monitor.fetchStatus(), pending.change.isIn(status),
            monitor.isNewest(pending)
        else { return false }
        monitor.confirm(pending, status)
        return true
    }

    private func giveUp(_ pending: StatusMonitor.PendingChange) async throws {
        if !monitor.isNewest(pending) { return }
        monitor.discard(pending)
        message.show(.notChanged)
        try await monitor.refresh()
    }
}
