import Camera
import Foundation

/// One connection to a camera's remote control. After its end, all functions do nothing.
@MainActor
public final class RemoteSession {
    /// How often to check the Wi-Fi, and whether there's a first picture.
    private static let checkDelay: Duration = .milliseconds(100)
    /// Enough for a second try after a lost reply, because otherwise the camera goes on shooting.
    private static let stopTimeout: Duration = .seconds(8)
    private static let releaseTimeout: Duration = .milliseconds(500)

    public let display = RemoteDisplay()

    private let camera: SonyRemote
    private let times: ConnectionTimes
    private let tasks = SessionTasks()
    private let message: OutcomeMessage
    private let monitor: StatusMonitor
    private let settings: SettingSender
    private let lastPhoto: LastPhotoLoader
    private let photo: PhotoTrigger
    private let burst: BurstTrigger
    private let video: VideoTrigger
    private let whiteBalances: WhiteBalances

    init(_ camera: SonyRemote, _ times: RemoteTimes) {
        let connection = RemoteConnection(camera: camera, display: display, tasks: tasks)
        self.camera = camera
        self.times = times.connection
        message = OutcomeMessage(connection, times.messages)
        monitor = StatusMonitor(connection)
        settings = SettingSender(connection, monitor, message, times.settings)
        lastPhoto = LastPhotoLoader(connection)
        photo = PhotoTrigger(connection, monitor, settings, message, lastPhoto, times.shooting)
        burst = BurstTrigger(connection, monitor, settings, message, lastPhoto, times.shooting)
        video = VideoTrigger(connection, monitor, settings, message, times.video)
        whiteBalances = WhiteBalances(
            connection, retryDelay: times.connection.whiteBalanceDelay)
    }

    /// Lasts until `takePhoto` or `releaseFocus`. The result is in the status.
    func holdFocus() { photo.holdFocus() }
    func releaseFocus() { photo.releaseFocus() }
    func takePhoto() { photo.takePhoto() }

    /// Takes photos until `releaseBurst`, but at least one.
    func holdBurst() { burst.hold() }
    func releaseBurst() { burst.release() }
    /// Says why there's only an icon after a burst.
    func explainMissingPreview() { message.show(.noBurstPreview) }

    /// Switches between photos and videos.
    func switchVideoMode() { video.switchMode() }
    func startOrStopVideo() { video.startOrStop() }
    /// Returns whether nothing is being recorded any more, once the video is saved.
    public func stopVideo() async -> Bool { await video.stop() }

    /// Shows the new value right away, and the camera's own again if the change fails.
    public func change(_ wanted: SettingChange) {
        if !display.remote.isLost { settings.change(wanted) }
    }

    /// Never returns. Throws when the camera is gone, or when it's cancelled. Then the camera has
    /// stopped what it would otherwise go on doing.
    func run(
        isAtCamera: @escaping @MainActor () -> Bool, onLive: @escaping @MainActor () -> Void
    ) async throws {
        tasks.start { [self] in try await watch(isAtCamera) }
        tasks.start { [self] in try await stayUpToDate(onLive) }
        do {
            try await tasks.waitForFailure()
        } catch {
            loseUnlessCancelled()
            // Goes on after a cancellation.
            await Task { await end(isAtCamera) }.value
            throw error
        }
    }

    private func watch(_ isAtCamera: @MainActor () -> Bool) async throws {
        while isAtCamera() {
            display.checkForLatePicture()
            try await pause(Self.checkDelay)
        }
        throw ConnectionProblem.disconnected
    }

    private func stayUpToDate(_ onLive: @MainActor () -> Void) async throws {
        try await monitor.refresh()
        tasks.start { [self] in try await showPictures() }
        try await waitForFirstPicture()
        display.remote.stage = .live
        onLive()
        while true {
            display.changeable.update(display.remote)
            let isLoading = display.remote.isLoadingSettings
            try await pause(isLoading ? times.loadingDelay : times.statusDelay)
            // The others ask for the status themselves, so don't hold them up.
            let isAsked = burst.isRunning || video.isRunning || settings.isSending
            if isAsked { continue }
            try await monitor.refresh()
            try await whiteBalances.loadIfNeeded()
        }
    }

    private func showPictures() async throws {
        let (pictures, continuation) = AsyncStream.makeStream(
            of: Data.self, bufferingPolicy: .bufferingNewest(1))
        tasks.start { [display] in
            for await picture in pictures { display.show(picture) }
        }
        // Starting it again during a burst could hold up the stop.
        try await camera.showLiveView(
            awaitTurn: { [burst] in try await burst.waitUntilStopped() },
            onPicture: { picture in continuation.yield(picture) })
    }

    /// Not a problem without a picture: pauses are normal.
    private func waitForFirstPicture() async throws {
        let end = ContinuousClock.now + times.patience
        while display.picture == nil && ContinuousClock.now < end {
            try await pause(Self.checkDelay)
        }
    }

    private func loseUnlessCancelled() {
        if Task.isCancelled { return }
        display.remote.stage = .lost(mayBeRecording: display.remote.mayBeRecording)
        display.remote.activity = .none
        display.remote.outcome = nil
        lastPhoto.clear()
    }

    /// Ends what the camera would otherwise go on doing. A video goes on, unless it was told to
    /// stop.
    private func end(_ isAtCamera: @MainActor () -> Bool) async {
        await tasks.end()
        if burst.mustBeStopped && isAtCamera() {
            await tryFor(Self.stopTimeout) { [burst] in try await burst.tellToStop() }
        }
        if video.mustBeStopped && isAtCamera() {
            await tryFor(Self.stopTimeout) { [video] in try await video.tellToStop() }
        }
        if monitor.mayHoldFocus && isAtCamera() {
            await tryFor(Self.releaseTimeout) { [photo] in try await photo.tellToRelease() }
        }
    }

    private func tryFor(
        _ time: Duration, _ work: @escaping @Sendable () async throws -> Void
    ) async {
        do {
            _ = try await withTimeout(time, work)
        } catch {
            // The camera is gone.
        }
    }
}

extension RemoteSession: Equatable {
    /// Each connection has its own session.
    nonisolated public static func == (first: RemoteSession, second: RemoteSession) -> Bool {
        first === second
    }
}
