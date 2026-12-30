import Camera

/// Takes photos for as long as the shutter is held.
@MainActor
final class BurstTrigger {
    /// Declined stops before an idle camera counts as stopped.
    private static let enoughDeclined = 5

    private let connection: RemoteConnection
    private let display: RemoteDisplay
    private let monitor: StatusMonitor
    private let settings: SettingSender
    private let message: OutcomeMessage
    private let lastPhoto: LastPhotoLoader
    private let times: ShootingTimes

    /// Whether the camera would otherwise go on taking photos.
    private(set) var mustBeStopped = false
    /// When the camera was asked to start, or has confirmed it.
    private var start = ContinuousClock.now

    init(
        _ connection: RemoteConnection, _ monitor: StatusMonitor, _ settings: SettingSender,
        _ message: OutcomeMessage, _ lastPhoto: LastPhotoLoader, _ times: ShootingTimes
    ) {
        self.connection = connection
        display = connection.display
        self.monitor = monitor
        self.settings = settings
        self.message = message
        self.lastPhoto = lastPhoto
        self.times = times
    }

    /// Until its photos are saved.
    var isRunning: Bool {
        if case .takingBurst = display.remote.activity { true } else { false }
    }

    func waitUntilStopped() async throws {
        while mustBeStopped { try await pause(times.checkDelay) }
    }

    /// Takes photos until `release`.
    func hold() {
        let isPossible = display.remote.canShoot && display.remote.shootsBursts
        if !isPossible || monitor.mayHoldFocus { return }
        display.remote.activity = .takingBurst(isHeld: true)
        display.remote.outcome = nil
        connection.tasks.start { [self] in
            defer { display.remote.activity = .none }
            try await settings.waitUntilSent()
            // Without bursts, switching to them has failed, which was already shown.
            if display.remote.shootsBursts { message.show(try await shoot()) }
        }
    }

    /// Even if it's called early, the camera takes at least one photo.
    func release() {
        if isRunning { display.remote.activity = .takingBurst(isHeld: false) }
    }

    /// Tries until the camera accepts it or is idle. It's also idle right after the start, so that
    /// only counts after a few tries.
    func tellToStop() async throws {
        var declinedCount = 0
        while try await !requestStop() {
            declinedCount += 1
            let isEnough = declinedCount >= Self.enoughDeclined
            if isEnough, try await monitor.fetchStatus()?.isIdle == true { break }
            try await pause(times.checkDelay)
        }
        mustBeStopped = false
    }

    private func shoot() async throws -> Outcome {
        let olderPreviews = display.remote.status?.burstPreviews ?? []
        let hasPhotos: Bool
        do {
            hasPhotos = try await takePhotosUntilReleased()
        } catch let error as CameraError where error.isDeclined {
            return .declined
        }
        if !hasPhotos { return .declined }

        lastPhoto.loadBurst(after: olderPreviews)
        return .burstTaken
    }

    /// Returns whether the camera has taken photos.
    private func takePhotosUntilReleased() async throws -> Bool {
        mustBeStopped = true  // Even if the reply gets lost.
        let hasShot = try await waitForFirstPhoto()
        try await waitUntilReleased()
        try await tellToStop()
        let isSaving = try await waitUntilSaved()
        return hasShot || isSaving
    }

    private func waitUntilReleased() async throws {
        while display.remote.activity == .takingBurst(isHeld: true) {
            try await pause(times.releaseCheckDelay)
        }
    }

    /// The camera focuses first. Stopping it then would give no photo. Returns false if there was
    /// none, although the camera had enough time.
    private func waitForFirstPhoto() async throws -> Bool {
        start = .now
        return try await withThrowingTaskGroup(of: Bool.self) { group in
            defer { group.cancelAll() }
            group.addTask { try await self.startAndWaitForShot() }
            // The stop must not wait for a reply that never comes.
            group.addTask { try await self.waitUntilReleasedForLong() }
            return try await group.next() ?? false
        }
    }

    private func startAndWaitForShot() async throws -> Bool {
        if try await requestStart() { start = .now }
        try await waitForShot()
        return true
    }

    private func waitUntilReleasedForLong() async throws -> Bool {
        try await waitUntilReleased()
        while start.duration(to: .now) < times.shortestBurst {
            try await pause(times.releaseCheckDelay)
        }
        return false
    }

    /// Returns false if the reply got lost. The burst may have started anyway.
    private func requestStart() async throws -> Bool {
        do {
            try await connection.camera.startBurst()
            return true
        } catch let error as CameraError where error.isDeclined {
            mustBeStopped = false
            throw error
        } catch is CameraError {
            return false
        }
    }

    private func waitForShot() async throws {
        let start = ContinuousClock.now
        var hasFocused = false
        while true {
            let status = try await monitor.fetchStatus()
            if status?.focus == .focusing { hasFocused = true }
            let isEarly = start.duration(to: .now) < times.focusStartTime
            if let status, status.showsShot(mayStillFocus: !hasFocused && isEarly) { return }
            try await pause(times.checkDelay)
        }
    }

    /// Returns whether there was something to save.
    private func waitUntilSaved() async throws -> Bool {
        let end = ContinuousClock.now + times.savingTime
        var hasPhotos = false
        while ContinuousClock.now < end {
            let status = try await monitor.refresh()
            if status?.isIdle == true { break }
            if let status, status.focus != .focusing { hasPhotos = true }
            try await pause(times.focusStatusDelay)
        }
        return hasPhotos
    }

    private func requestStop() async throws -> Bool {
        do {
            try await connection.camera.stopBurst()
            return true
        } catch let error as CameraError where error.isDeclined {
            return false
        }
    }
}

extension RemoteStatus {
    /// Whether the camera has started to take the burst's photos.
    fileprivate func showsShot(mayStillFocus: Bool) -> Bool {
        if isIdle { return false }
        return switch focus {
        case .focusing: false
        case .focused, .failed: true
        case .some(.none), nil: !mayStillFocus
        }
    }
}
