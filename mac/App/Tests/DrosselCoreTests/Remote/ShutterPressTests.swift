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
        #expect(!live.now.isFocusHeld)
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
        shutter.cancel()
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

    @Test func `a burst takes photos even if it's cancelled early`() async throws {
        let live = try await LiveRemote()
        let shutter = ShutterPress(live.session, holdTime: holdTime)
        live.session.change(.burst(isOn: true))
        shutter.press()
        shutter.cancel()
        try await waitUntil { !live.now.isBusy }
        #expect(live.fake.count(CameraFunction.startBurst) == 1)
        #expect(live.fake.count(CameraFunction.stopBurst) > 0)
        await live.leave()
    }
}
