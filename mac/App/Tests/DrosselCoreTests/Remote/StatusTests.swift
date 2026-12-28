import Testing

@testable import Camera
@testable import DrosselCore

@MainActor
struct StatusTests {
    private let now = ContinuousClock.now

    @Test func `keeps values that a busy camera leaves out`() {
        var full = RemoteStatus()
        full.whiteBalance = "Daylight"
        full.selfTimer = 5
        full.isoChoices = ["AUTO", "100"]
        let filled = RemoteStatus().fillingGaps(from: full)
        #expect(filled.whiteBalance == "Daylight")
        #expect(filled.selfTimer == 5)
        #expect(filled.isoChoices == full.isoChoices)
    }

    @Test func `doesn't keep the choices of another mode`() {
        var photo = RemoteStatus()
        photo.isoChoices = ["AUTO", "100"]
        var video = RemoteStatus()
        video.isVideo = true
        #expect(video.fillingGaps(from: photo).isoChoices.isEmpty)
    }

    @Test func `an old self-timer doesn't show in a burst`() {
        var single = RemoteStatus()
        single.selfTimer = 5
        var burst = RemoteStatus()
        burst.isBurst = true
        #expect(burst.fillingGaps(from: single).selfTimer == RemoteStatus.timerOff)
    }

    @Test func `knows since when the camera records`() {
        var start = RecordingStart()
        start.update(isRecording: false, now: now)
        start.update(isRecording: true, now: now + .seconds(1))
        start.update(isRecording: true, now: now + .seconds(9))
        #expect(start.time == now + .seconds(1))
        start.update(isRecording: false, now: now + .seconds(10))
        #expect(start.time == nil)
    }

    @Test func `doesn't guess when a recording started that nobody saw`() {
        var start = RecordingStart()
        start.update(isRecording: true, now: now)
        #expect(start.time == nil)
        start.update(isRecording: false, now: now)
        start.update(isRecording: true, now: now + .seconds(6))
        #expect(start.time == nil)
    }

    @Test func `a setting stays changeable for a moment if the camera leaves it out`() async throws
    {
        let live = try await LiveRemote()
        await live.leave()
        var remote = live.now
        var changeable = ChangeableSettings()
        changeable.update(remote, now: now)
        #expect(changeable.settings.contains(.iso))
        remote.status?.isoChoices = []
        changeable.update(remote, now: now + .seconds(9))
        #expect(changeable.settings.contains(.iso))
        changeable.update(remote, now: now + .seconds(11))
        #expect(!changeable.settings.contains(.iso))
    }
}
