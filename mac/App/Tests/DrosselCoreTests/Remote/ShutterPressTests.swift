import FakeCamera
import Testing

@testable import DrosselCore

private let holdTime: Duration = .milliseconds(30)

@MainActor
struct ShutterPressTests {
    @Test func `a click takes a photo without focusing first`() async throws {
        let live = try await LiveRemote()
        let shutter = ShutterPress(live.session, holdTime: .seconds(1))
        shutter.press()
        shutter.release()
        try await waitUntil { live.now.outcome == .taken }
        #expect(live.fake.count(CameraFunction.holdFocus) == 0)
        await live.leave()
    }

    @Test func `holding focuses, and letting go shoots`() async throws {
        let live = try await LiveRemote()
        let shutter = ShutterPress(live.session, holdTime: holdTime)
        shutter.press()
        try await waitUntil { live.now.status?.focus == .focused }
        #expect(shutter.hint == .releaseToShoot)
        shutter.release()
        try await waitUntil { live.now.outcome == .taken }
        await live.leave()
    }

    @Test func `sliding off takes no photo`() async throws {
        let live = try await LiveRemote()
        let shutter = ShutterPress(live.session, holdTime: holdTime)
        shutter.press()
        try await live.waitUntilCalled(CameraFunction.holdFocus)
        shutter.move(isAway: true)
        #expect(shutter.hint == .releaseToCancel)
        shutter.release()
        try await live.waitUntilCalled(CameraFunction.releaseFocus)
        #expect(shutter.position == .up)
        #expect(live.fake.count(CameraFunction.takePhoto) == 0)
        await live.leave()
    }

    @Test func `a camera that can't focus separately still shoots after a long press`() async throws
    {
        let live = try await LiveRemote(.a5100)
        let shutter = ShutterPress(live.session, holdTime: .zero)
        shutter.press()
        try await live.waitForMoreStatuses()
        #expect(live.fake.count(CameraFunction.holdFocus) == 0)
        shutter.release()
        try await waitUntil { live.now.outcome == .taken }
        await live.leave()
    }

    @Test func `a burst lasts as long as the press`() async throws {
        let live = try await LiveRemote()
        let shutter = ShutterPress(live.session, holdTime: holdTime)
        live.session.change(.burst(isOn: true))
        shutter.press()
        try await live.waitUntilCalled(CameraFunction.startBurst)
        #expect(shutter.hint == .releaseToStop)
        shutter.release()
        try await waitUntil { live.now.outcome == .burstTaken }
        #expect(live.fake.count(CameraFunction.takePhoto) == 0)
        await live.leave()
    }

    @Test func `records with videos`() async throws {
        let live = try await LiveRemote { fake in fake.state.show(isVideo: true) }
        let shutter = ShutterPress(live.session, holdTime: .zero)
        shutter.press()
        shutter.release()
        try await waitUntil { live.now.isRecording }
        #expect(live.fake.count(CameraFunction.holdFocus) == 0)
        await live.leave()
    }

    @Test func `a burst started by a click ends when the app loses the keyboard`() async throws {
        let live = try await LiveRemote()
        let shutter = ShutterPress(live.session, holdTime: holdTime)
        live.session.change(.burst(isOn: true))
        shutter.click()
        try await live.waitUntilCalled(CameraFunction.startBurst)
        shutter.cancel()
        try await waitUntil { live.now.outcome == .burstTaken }
        #expect(live.fake.count(CameraFunction.stopBurst) == 1)
        await live.leave()
    }

    @Test func `can't be clicked while the camera takes a photo`() async throws {
        let live = try await LiveRemote()
        let shutter = ShutterPress(live.session)
        #expect(shutter.canClick)

        shutter.click()

        #expect(!shutter.canClick)
        try await waitUntil { shutter.canClick }
        await live.leave()
    }

    @Test func `can be clicked to end a burst`() async throws {
        let live = try await LiveRemote()
        let shutter = ShutterPress(live.session)
        live.session.change(.burst(isOn: true))
        shutter.click()
        try await live.waitUntilCalled(CameraFunction.startBurst)
        #expect(shutter.canClick)

        shutter.click()

        #expect(!shutter.canClick)
        try await waitUntil { live.now.outcome == .burstTaken }
        await live.leave()
    }

    @Test func `can be clicked to end a recording`() async throws {
        let live = try await LiveRemote { fake in fake.state.show(isVideo: true) }
        let shutter = ShutterPress(live.session)
        shutter.click()
        try await waitUntil { live.now.isRecording && !live.now.isBusy }
        #expect(shutter.canClick)

        shutter.click()

        try await waitUntil { live.now.outcome == .videoSaved }
        await live.leave()
    }

    @Test func `can't be clicked without the camera`() async throws {
        let live = try await LiveRemote()
        let shutter = ShutterPress(live.session)

        live.isAtCamera = false
        await live.waitForEnd()

        #expect(!shutter.canClick)
    }

    @Test func `letting go after a declined burst takes no photo`() async throws {
        let live = try await LiveRemote { fake in fake.answer(CameraFunction.startBurst, declined) }
        let shutter = ShutterPress(live.session, holdTime: holdTime)
        live.session.change(.burst(isOn: true))
        shutter.press()
        try await waitUntil { live.now.outcome == .declined && !live.now.isBusy }
        shutter.release()
        #expect(!live.now.isBusy)
        #expect(live.fake.count(CameraFunction.takePhoto) == 0)
        await live.leave()
    }
}
