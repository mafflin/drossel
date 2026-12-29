import FakeCamera
import Foundation
import Testing

@testable import DrosselCore

@MainActor
struct BurstTriggerTests {
    @Test func `shoots a burst until the shutter is let go`() async throws {
        let live = try await burstRemote()
        live.session.holdBurst()
        try await live.waitUntilCalled(CameraFunction.startBurst)
        try await live.waitForWifiChecks()
        #expect(live.fake.count(CameraFunction.stopBurst) == 0)
        live.session.releaseBurst()
        #expect(live.now.activity == .takingBurst(isHeld: false))
        try await waitUntil { live.now.outcome == .burstTaken }
        #expect(live.fake.count(CameraFunction.stopBurst) == 1)
        #expect(!live.now.isBusy)
        await live.leave()
    }

    @Test func `a short press waits for the camera to focus`() async throws {
        let live = try await burstRemote { fake in
            fake.state.values.use { values in values.focusTime = .milliseconds(100) }
        }
        live.session.holdBurst()
        live.session.releaseBurst()
        try await waitUntil { live.now.outcome == .burstTaken }
        #expect(live.fake.state.values.use { values in values.hasShot })
        await live.leave()
    }

    @Test func `says if the camera declines a burst`() async throws {
        let live = try await burstRemote { fake in fake.answer(CameraFunction.startBurst, declined)
        }
        live.session.holdBurst()
        try await waitUntil { live.now.outcome == .declined }
        await live.leave()
        #expect(live.fake.count(CameraFunction.stopBurst) == 0)
    }

    @Test func `asks the camera to stop a burst until it accepts that`() async throws {
        let live = try await burstRemote { fake in
            fake.answer(CameraFunction.stopBurst) { attempt in
                attempt < 3 ? FakeRemote.error(FakeRemote.notAvailable) : FakeRemote.ok
            }
        }
        live.session.holdBurst()
        try await live.waitUntilCalled(CameraFunction.startBurst)
        live.session.releaseBurst()
        try await waitUntil { live.now.outcome == .burstTaken }
        #expect(live.fake.count(CameraFunction.stopBurst) == 3)
        await live.leave()
    }

    @Test func `a burst stops soon even if the reply to its start never comes`() async throws {
        let live = try await burstRemote(times: shortTimes) { fake in
            fake.lose { function, _ in
                if function == CameraFunction.startBurst { Thread.sleep(forTimeInterval: hangTime) }
                return function == CameraFunction.startBurst
            }
        }
        live.session.holdBurst()
        try await live.waitUntilCalled(CameraFunction.startBurst)
        live.session.releaseBurst()
        let start = ContinuousClock.now
        try await live.waitUntilCalled(CameraFunction.stopBurst)
        #expect(start.duration(to: .now) < .seconds(1))
        await live.leave()
    }

    @Test func `a burst goes on if only the reply to its start got lost`() async throws {
        let live = try await burstRemote { fake in
            fake.lose { function, _ in function == CameraFunction.startBurst }
        }
        live.session.holdBurst()
        try await live.waitUntilCalled(CameraFunction.startBurst)
        #expect(live.now.activity == .takingBurst(isHeld: true))
        live.session.releaseBurst()
        try await waitUntil { live.now.outcome == .burstTaken }
        #expect(live.fake.count(CameraFunction.startBurst) == 1)
        await live.leave()
    }

    @Test func `leaving stops a burst even if the first try gets lost`() async throws {
        let live = try await burstRemote { fake in
            fake.lose { function, attempt in
                let isLost = function == CameraFunction.stopBurst && attempt == 1
                if isLost { Thread.sleep(forTimeInterval: hangTime) }
                return isLost
            }
        }
        live.session.holdBurst()
        try await live.waitUntilCalled(CameraFunction.startBurst)
        await live.leave()
        #expect(live.fake.count(CameraFunction.stopBurst) == 2)
    }

    @Test func `leaving stops a burst`() async throws {
        let live = try await burstRemote()
        live.session.holdBurst()
        try await live.waitUntilCalled(CameraFunction.startBurst)
        await live.leave()
        #expect(live.fake.count(CameraFunction.stopBurst) == 1)
    }

    private func burstRemote(
        times: RemoteTimes = burstTimes, prepare: (FakeRemote) -> Void = { _ in }
    ) async throws -> LiveRemote {
        let live = try await LiveRemote(times: times, prepare: prepare)
        live.session.change(.burst(isOn: true))
        try await waitUntil { live.reports(CameraFunction.startBurst) }
        return live
    }
}
