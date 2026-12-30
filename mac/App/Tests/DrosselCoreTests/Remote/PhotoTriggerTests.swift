import Camera
import FakeCamera
import Foundation
import Testing

@testable import DrosselCore

/// In seconds, so that the self-timer counts down once.
private let longerThanOneCount = 1.3

@MainActor
struct PhotoTriggerTests {
    @Test func `takes a photo and says so for a moment`() async throws {
        let live = try await LiveRemote()
        live.session.takePhoto()
        #expect(live.now.isBusy)
        try await waitUntil { live.now.outcome == .taken }
        #expect(!live.now.isBusy)
        try await waitUntil { live.now.outcome == nil }
        await live.leave()
    }

    @Test func `a second press doesn't take a second photo`() async throws {
        let live = try await LiveRemote()
        live.session.takePhoto()
        live.session.takePhoto()
        try await waitUntil { live.now.outcome == .taken }
        // A second photo would only start after the first one.
        try await waitUntil { live.now.outcome == nil }
        #expect(live.fake.count(CameraFunction.takePhoto) == 1)
        await live.leave()
    }

    @Test func `holds the focus, shoots and lets go`() async throws {
        let live = try await LiveRemote()
        live.session.holdFocus()
        try await waitUntil { live.now.status?.focus == .focused }
        live.session.takePhoto()
        try await live.waitUntilCalled(CameraFunction.releaseFocus)
        let expectedCalls = [
            CameraFunction.holdFocus, CameraFunction.takePhoto, CameraFunction.releaseFocus,
        ]
        let shutterCalls = live.fake.calls.filter { call in expectedCalls.contains(call) }
        #expect(shutterCalls == expectedCalls)
        await live.leave()
    }

    @Test func `lets go of the focus without a photo`() async throws {
        let live = try await LiveRemote()
        live.session.holdFocus()
        try await live.waitUntilCalled(CameraFunction.holdFocus)
        live.session.releaseFocus()
        try await live.waitUntilCalled(CameraFunction.releaseFocus)
        #expect(live.fake.count(CameraFunction.takePhoto) == 0)
        await live.leave()
    }

    @Test func `lets go of the focus when leaving`() async throws {
        let live = try await LiveRemote()
        live.session.holdFocus()
        try await live.waitUntilCalled(CameraFunction.holdFocus)
        await live.leave()
        #expect(live.fake.count(CameraFunction.releaseFocus) == 1)
    }

    @Test func `holding the focus changes nothing else`() async throws {
        let live = try await LiveRemote()
        let before = try #require(live.now.status)
        live.session.holdFocus()
        try await waitUntil { live.now.status?.focus == .focused }
        #expect(live.now.status?.whiteBalance == before.whiteBalance)
        #expect(live.now.status?.selfTimer == before.selfTimer)
        #expect(live.now.status?.isoChoices == before.isoChoices)
        #expect(live.now.canShoot)
        await live.leave()
    }

    @Test func `can still shoot if the camera won't focus separately`() async throws {
        let live = try await LiveRemote { fake in fake.answer(CameraFunction.holdFocus, declined) }
        live.session.holdFocus()
        try await waitUntil { !live.now.isFocusHeld }
        live.session.takePhoto()
        try await waitUntil { live.now.outcome == .taken }
        await live.leave()
        #expect(live.fake.count(CameraFunction.releaseFocus) == 0)
    }

    @Test func `still lets go of the focus if the reply to holding it got lost`() async throws {
        let live = try await LiveRemote { fake in
            fake.lose { function, _ in function == CameraFunction.holdFocus }
        }
        live.session.holdFocus()
        try await live.waitUntilCalled(CameraFunction.holdFocus)
        live.session.releaseFocus()
        try await live.waitUntilCalled(CameraFunction.releaseFocus)
        await live.leave()
    }

    @Test(arguments: [
        (FakeRemote.error(FakeRemote.shootingFailed), Outcome.noFocus),
        (FakeRemote.error(FakeRemote.notAvailable), Outcome.declined),
    ])
    func `says why there's no photo`(answer: String, outcome: Outcome) async throws {
        let live = try await LiveRemote { fake in
            fake.answer(CameraFunction.takePhoto) { _ in answer }
        }
        live.session.takePhoto()
        try await waitUntil { live.now.outcome == outcome }
        try await waitUntil { live.now.outcome == nil }
        await live.leave()
    }

    @Test func `stays connected if only the reply to the shutter got lost`() async throws {
        let live = try await LiveRemote { fake in
            fake.lose { function, _ in function == CameraFunction.takePhoto }
        }
        live.session.takePhoto()
        try await waitUntil { live.now.outcome == .unsure }
        #expect(live.now.canShoot)
        #expect(live.fake.count(CameraFunction.takePhoto) == 1)
        await live.leave()
    }

    @Test func `counts down with the self-timer`() async throws {
        let live = try await LiveRemote { fake in
            fake.answer(CameraFunction.takePhoto) { _ in
                Thread.sleep(forTimeInterval: longerThanOneCount)
                return FakeRemote.ok
            }
        }
        live.session.change(.selfTimer(seconds: 2))
        live.session.takePhoto()
        try await waitUntil { live.now.countdown == 2 }
        try await waitUntil { live.now.countdown == 1 }
        try await waitUntil { live.now.outcome == .taken }
        #expect(live.now.countdown == nil)
        await live.leave()
    }
}
