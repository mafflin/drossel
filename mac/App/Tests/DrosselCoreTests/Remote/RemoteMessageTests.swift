import Testing

@testable import Camera
@testable import DrosselCore

struct RemoteMessageTests {
    private let now = ContinuousClock.now

    @Test func `says nothing most of the time`() {
        #expect(RemoteMessage(Remote(), isPictureLate: false) == nil)
    }

    @Test func `a result matters more than what's going on`() {
        var remote = Remote()
        remote.outcome = .notChanged
        remote.activity = .holdingFocus
        #expect(RemoteMessage(remote, isPictureLate: true)?.mood == .bad)
    }

    @Test func `a missing preview of a burst is no problem`() {
        var remote = Remote()
        remote.outcome = .noBurstPreview
        #expect(RemoteMessage(remote, isPictureLate: false)?.mood == .neutral)
    }

    @Test func `a late picture is normal while a photo is taken`() {
        var remote = Remote()
        #expect(
            RemoteMessage(remote, isPictureLate: true)?.text == MessageText.waitingForPicture.text)
        remote.activity = .takingPhoto(countdown: nil)
        #expect(RemoteMessage(remote, isPictureLate: true) == nil)
    }

    @Test func `says nothing about the focus if the camera doesn't report it`() {
        var remote = Remote()
        remote.activity = .holdingFocus
        remote.status = RemoteStatus()
        #expect(RemoteMessage(remote, isPictureLate: false) == nil)
    }

    @Test func `shows how long the camera has been recording`() {
        var remote = Remote()
        remote.status = RemoteStatus()
        #expect(remote.recordingTime(at: now) == nil)
        remote.status?.recordingTime = 7
        #expect(remote.recordingTime(at: now) == "0:07")
        remote.recordingStart = now
        #expect(remote.recordingTime(at: now + .seconds(65)) == "1:05")
    }
}
