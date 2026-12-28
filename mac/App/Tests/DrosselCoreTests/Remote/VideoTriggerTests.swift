import FakeCamera
import Testing

@testable import DrosselCore

@MainActor
struct VideoTriggerTests {
    @Test func `switches the a5100 between photos and videos`() async throws {
        let live = try await LiveRemote(.a5100)
        live.session.switchVideoMode()
        #expect(live.now.activity == .video(.switchingToVideo))
        try await waitUntil { live.now.showsVideo && !live.now.isBusy }
        live.session.switchVideoMode()
        #expect(live.now.activity == .video(.switchingToPhoto))
        try await waitUntil { !live.now.showsVideo && !live.now.isBusy }
        await live.leave()
    }

    @Test func `says if the camera doesn't switch`() async throws {
        let live = try await LiveRemote(.a5100) { fake in
            fake.behavior.use { behavior in behavior.ignored = [CameraFunction.setShootingKind] }
        }
        live.session.switchVideoMode()
        try await waitUntil { live.now.outcome == .notChanged }
        #expect(!live.now.showsVideo)
        await live.leave()
    }

    @Test func `follows the dial of the a6400 instead of switching it`() async throws {
        let live = try await LiveRemote()
        live.session.switchVideoMode()
        #expect(!live.now.isBusy)
        live.fake.state.show(isVideo: true)
        try await waitUntil { live.now.showsVideo }
        await live.leave()
    }

    @Test func `records until told to stop`() async throws {
        let live = try await recordingRemote()
        #expect(live.now.recordingStart != nil)
        live.session.startOrStopVideo()
        try await waitUntil { live.now.outcome == .videoSaved }
        #expect(!live.now.isRecording)
        #expect(live.now.recordingStart == nil)
        await live.leave()
    }

    @Test func `says if the camera doesn't start recording`() async throws {
        let live = try await videoRemote()
        live.fake.answer(CameraFunction.startVideo, declined)
        live.session.startOrStopVideo()
        try await waitUntil { live.now.outcome == .notRecorded }
        await live.leave()
    }

    @Test func `believes the status if the reply to the start gets lost`() async throws {
        let live = try await videoRemote()
        live.fake.lose { function, _ in function == CameraFunction.startVideo }
        live.session.startOrStopVideo()
        try await waitUntil { live.now.isRecording && !live.now.isBusy }
        #expect(live.now.outcome == nil)
        await live.leave()
    }

    @Test func `tells a camera again that goes on recording`() async throws {
        let live = try await recordingRemote()
        live.fake.state.values.use { values in values.ignoredStops = 1 }
        live.session.startOrStopVideo()
        try await waitUntil { live.now.outcome == .videoSaved }
        #expect(live.fake.count(CameraFunction.stopVideo) == 2)
        await live.leave()
    }

    @Test func `leaving is possible with a camera that never stops`() async throws {
        let live = try await recordingRemote()
        #expect(live.now.mustStopVideo)
        live.fake.state.values.use { values in values.ignoredStops = .max }
        #expect(await !live.session.stopVideo())
        #expect(live.now.outcome == .stillRecording)
        #expect(!live.now.mustStopVideo)
        live.fake.state.values.use { values in values.ignoredStops = 0 }
        await live.leave()
        #expect(live.reports("IDLE"))
    }

    @Test func `notices when a recording stops on the camera`() async throws {
        let live = try await recordingRemote()
        live.fake.state.stopRecording()
        try await waitUntil { !live.now.isRecording }
        #expect(live.fake.count(CameraFunction.stopVideo) == 0)
        await live.leave()
    }

    @Test func `can stop a recording that was started on the camera`() async throws {
        let live = try await LiveRemote { fake in
            fake.state.show(isVideo: true)
            fake.state.startRecording()
        }
        try await waitUntil { live.now.isRecording }
        live.session.startOrStopVideo()
        try await waitUntil { live.now.outcome == .videoSaved }
        await live.leave()
    }

    @Test func `leaving lets a recording go on`() async throws {
        let live = try await recordingRemote()
        await live.leave()
        #expect(live.reports("MovieRecording"))
    }

    @Test func `stops a recording that's still starting`() async throws {
        let live = try await videoRemote()
        live.session.startOrStopVideo()
        #expect(live.now.mustStopVideo)
        #expect(await live.session.stopVideo())
        #expect(live.fake.count(CameraFunction.startVideo) == 1)
        #expect(live.reports("IDLE"))
        await live.leave()
    }

    @Test func `leaving right after the stop still stops the recording`() async throws {
        let live = try await recordingRemote()
        live.fake.state.values.use { values in values.ignoredStops = 1 }
        live.session.startOrStopVideo()
        await live.leave()
        #expect(live.reports("IDLE"))
    }

    @Test func `remembers a recording when the connection is lost`() async throws {
        let live = try await recordingRemote()
        live.fake.fallAsleep()
        try await waitUntil { live.now.stage == .lost(mayBeRecording: true) }
        #expect(!live.now.mustStopVideo)
        await live.waitForEnd()
    }

    private func videoRemote() async throws -> LiveRemote {
        let live = try await LiveRemote { fake in fake.state.show(isVideo: true) }
        #expect(live.now.showsVideo)
        return live
    }

    private func recordingRemote() async throws -> LiveRemote {
        let live = try await videoRemote()
        live.session.startOrStopVideo()
        try await waitUntil { live.now.isRecording && !live.now.isBusy }
        return live
    }
}
