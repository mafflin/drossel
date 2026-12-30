import Camera

/// Focuses and takes single photos.
@MainActor
final class PhotoTrigger {
    private let connection: RemoteConnection
    private let display: RemoteDisplay
    private let monitor: StatusMonitor
    private let settings: SettingSender
    private let message: OutcomeMessage
    private let lastPhoto: LastPhotoLoader
    private let times: ShootingTimes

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

    /// Lasts until `takePhoto` or `releaseFocus`. The result is in the status.
    func holdFocus() {
        if !display.remote.canShoot || monitor.mayHoldFocus { return }
        display.remote.activity = .holdingFocus
        display.remote.outcome = nil
        monitor.expectHeldFocus()
        connection.tasks.start { [self] in try await focusWhileHeld() }
    }

    func releaseFocus() {
        if !display.remote.isFocusHeld { return }
        display.remote.activity = .none
        connection.tasks.start { [self] in
            try await settings.waitUntilSent()  // So that holding goes first.
            try await tellToRelease()
        }
    }

    func takePhoto() {
        // It may have changed since the focus was held.
        guard display.remote.canShoot else { return releaseFocus() }
        display.remote.activity = .takingPhoto(countdown: nil)
        display.remote.outcome = nil
        connection.tasks.start { [self] in
            try await shootAndShowOutcome()
            if monitor.mayHoldFocus { try await tellToRelease() }
        }
    }

    /// Only needed while the monitor's `mayHoldFocus`.
    func tellToRelease() async throws {
        do {
            try await connection.camera.releaseFocus()
        } catch is CameraError {
            // Nothing to release, or the camera is gone, which the status finds out.
        }
        monitor.noteLocalChange()
        monitor.noteFocusReleased()
    }

    private func focusWhileHeld() async throws {
        // The camera declines settings while the focus is held.
        try await settings.waitUntilSent()
        if !display.remote.isFocusHeld { return }
        do {
            try await connection.camera.holdFocus()
        } catch let error as CameraError where error.isDeclined {
            return forgetHolding()
        } catch is CameraError {
            // The camera may hold it anyway, so it's still released later.
        }
        while display.remote.isFocusHeld {
            try await monitor.refresh()
            try await pause(times.focusStatusDelay)
        }
    }

    /// Not a problem: the shutter focuses too.
    private func forgetHolding() {
        monitor.noteFocusReleased()
        if display.remote.isFocusHeld { display.remote.activity = .none }
    }

    private func shootAndShowOutcome() async throws {
        defer { display.remote.activity = .none }
        try await settings.waitUntilSent()
        message.show(try await shoot())
    }

    private func shoot() async throws -> Outcome {
        let countdown = connection.tasks.start { [self] in try await countDown() }
        defer { countdown.cancel() }
        do {
            let previewUrl = try await connection.camera.takePhoto()
            lastPhoto.load(previewUrl)
            return .taken
        } catch CameraError.noPhotoTaken {
            return .noFocus
        } catch let error as CameraError where error.isDeclined {
            return .declined
        } catch is CameraError {
            // Never send it again after a lost reply, because that could take another photo. If this
            // one was taken, the photo before would look like it.
            lastPhoto.clear()
            return .unsure
        }
    }

    private func countDown() async throws {
        let selfTimer = display.remote.status?.selfTimer ?? RemoteStatus.timerOff
        for secondsLeft in stride(from: selfTimer, to: 0, by: -1) {
            display.remote.activity = .takingPhoto(countdown: secondsLeft)
            try await pause(.seconds(1))
        }
        display.remote.activity = .takingPhoto(countdown: nil)
    }
}
