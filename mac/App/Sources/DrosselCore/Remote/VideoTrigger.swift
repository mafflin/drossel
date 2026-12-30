import Camera

/// Switches between photos and videos, and records videos.
@MainActor
final class VideoTrigger {
    private let connection: RemoteConnection
    private let display: RemoteDisplay
    private let monitor: StatusMonitor
    private let settings: SettingSender
    private let message: OutcomeMessage
    private let times: VideoTimes
    private var lastStep: Task<Void, Never>?
    private var isStopping = false

    init(
        _ connection: RemoteConnection, _ monitor: StatusMonitor, _ settings: SettingSender,
        _ message: OutcomeMessage, _ times: VideoTimes
    ) {
        self.connection = connection
        display = connection.display
        self.monitor = monitor
        self.settings = settings
        self.message = message
        self.times = times
    }

    /// Whether it's asking for the status itself.
    var isRunning: Bool {
        if case .video = display.remote.activity { true } else { false }
    }

    /// Whether the user wants to stop, but the camera hasn't confirmed it.
    var mustBeStopped: Bool {
        display.remote.isRecording && (isStopping || display.remote.isStopRefused)
    }

    /// Does nothing if only the camera itself can change it.
    func switchMode() {
        let remote = display.remote
        let canSwitch = remote.status?.canSetVideo == true && !remote.isRecording
        guard canSwitch, isFree else { return }
        let wantsVideo = !remote.showsVideo
        startStep(wantsVideo ? .switchingToVideo : .switchingToPhoto) { [self] in
            try await switchMode(toVideo: wantsVideo)
        }
    }

    func startOrStop() {
        guard isFree, display.remote.showsVideo else { return }
        if display.remote.isRecording {
            startStopping()
        } else {
            startStep(.starting) { [self] in try await record() }
        }
    }

    /// Returns whether nothing is being recorded any more, once the video is saved.
    func stop() async -> Bool {
        await lastStep?.value  // The recording may still be starting.
        if display.remote.isRecording { await startStopping().value }
        return !display.remote.isRecording
    }

    /// Repeats it until the camera has saved the video.
    func tellToStop() async throws {
        repeat {
            // A camera that has stopped by itself declines it.
            _ = try await sendAndCheckAccepted { [self] in try await connection.camera.stopVideo() }
        } while try await !waitForStatus(times.resendTime) { status in status.isIdle }
    }

    /// A held focus must be released first.
    private var isFree: Bool { display.remote.canShoot && !display.remote.isFocusHeld }

    @discardableResult
    private func startStopping() -> Task<Void, Never> {
        isStopping = true  // Stays true if leaving interrupts it.
        return startStep(.saving) { [self] in try await stopAndWaitUntilSaved() }
    }

    /// Shows the step until its work is done, and then the result.
    @discardableResult
    private func startStep(
        _ step: VideoStep, _ work: @escaping @MainActor () async throws -> Outcome?
    ) -> Task<Void, Never> {
        display.remote.activity = .video(step)
        display.remote.outcome = nil
        let task = connection.tasks.start { [self] in
            try await settings.waitUntilSent()
            if let outcome = try await work() { message.show(outcome) }
            // Not if the connection ends, because then it matters what was going on.
            display.remote.activity = .none
        }
        lastStep = task
        return task
    }

    private func switchMode(toVideo wantsVideo: Bool) async throws -> Outcome? {
        let hasAccepted = try await sendAndCheckAccepted { [self] in
            try await connection.camera.setVideoMode(isOn: wantsVideo)
        }
        guard hasAccepted else { return .notChanged }
        let hasSwitched = try await waitForStatus(times.switchTime) { status in
            status.isVideo == wantsVideo
        }
        return hasSwitched ? nil : .notChanged
    }

    private func record() async throws -> Outcome? {
        let hasAccepted = try await sendAndCheckAccepted { [self] in
            try await connection.camera.startVideo()
        }
        // The camera also declines it if someone has just started a recording there.
        let time = hasAccepted ? times.startTime : .zero
        let isRecording = try await waitForStatus(time) { status in status.isRecording }
        return isRecording ? nil : .notRecorded
    }

    private func stopAndWaitUntilSaved() async throws -> Outcome {
        let saved: Void? = try await withTimeout(times.savingTime) { try await self.tellToStop() }
        isStopping = false
        if saved != nil { return .videoSaved }
        display.remote.isStopRefused = display.remote.isRecording
        return .stillRecording
    }

    /// Returns false if the camera declines. A lost reply is no answer, but the status is.
    private func sendAndCheckAccepted(_ send: @MainActor () async throws -> Void) async throws
        -> Bool
    {
        do {
            try await send()
            return true
        } catch let error as CameraError {
            return !error.isDeclined
        }
    }

    /// Asks at least once. Returns whether the camera has reported it in time.
    private func waitForStatus(
        _ time: Duration, isReached: (RemoteStatus) -> Bool
    ) async throws -> Bool {
        let start = ContinuousClock.now
        repeat {
            if let status = try await monitor.refresh(), isReached(status) { return true }
            try await pause(times.checkDelay)
        } while start.duration(to: .now) < time
        return false
    }
}
