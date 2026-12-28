import Camera
import FakeCamera
import Foundation
import Testing

@testable import DrosselCore

@MainActor
struct RemoteSessionTests {
    @Test func `shows what the camera sees and its settings`() async throws {
        let live = try await LiveRemote()
        try await waitUntil { live.session.display.picture == FakeRemote.picture }
        #expect(live.now.canShoot)
        #expect(live.now.status?.aperture == "4.5")
        await live.leave()
        #expect(live.fake.count(CameraFunction.stopLiveView) == 1)
    }

    @Test func `waits until the camera has sent all settings`() async throws {
        let live = try await LiveRemote { fake in
            let complete = fake.state.values.use { values in values.status }
            fake.state.leaveOut("isoSpeedRate")
            let incomplete = fake.state.values.use { values in values.status }
            fake.answer(CameraFunction.getStatus) { attempt in attempt < 4 ? incomplete : complete }
        }
        #expect(live.now.isLoadingSettings)
        try await waitUntil { !live.now.isLoadingSettings }
        #expect(live.now.status?.iso == RemoteStatus.autoIso)
        await live.leave()
    }

    @Test func `doesn't wait for settings that never come`() async throws {
        let live = try await LiveRemote { fake in fake.state.leaveOut("isoSpeedRate") }
        try await waitUntil { !live.now.isLoadingSettings }
        await live.leave()
    }

    @Test func `loads the white balances, also if the camera is busy at first`() async throws {
        let live = try await LiveRemote { fake in
            fake.answer(CameraFunction.getWhiteBalances) { attempt in
                let choices = #"{"whiteBalanceMode":"Auto WB"},{"whiteBalanceMode":"Flash"}"#
                return attempt == 1
                    ? FakeRemote.error(FakeRemote.notAvailable)
                    : #"{"id":1,"result":[{},[\#(choices)]]}"#
            }
        }
        try await waitUntil { live.now.whiteBalances == [.auto, .flash] }
        await live.leave()
    }

    @Test func `goes on if the camera can't list its white balances`() async throws {
        let live = try await LiveRemote { fake in
            fake.answer(CameraFunction.getWhiteBalances) { _ in "broken" }
        }
        try await live.waitUntilCalled(CameraFunction.getWhiteBalances)
        let statusCount = live.fake.count(CameraFunction.getStatus)
        try await live.waitUntilCalled(CameraFunction.getStatus, times: statusCount + 2)
        #expect(live.now.canShoot)
        await live.leave()
    }

    @Test func `says when the camera stops answering`() async throws {
        let live = try await LiveRemote()
        live.fake.fallAsleep()
        try await waitUntil { live.now.stage == .lost(mayBeRecording: false) }
        #expect(!live.now.canShoot)
        await live.waitForEnd()
    }

    @Test func `says when the Wi-Fi is lost`() async throws {
        let live = try await LiveRemote()
        live.isAtCamera = false
        try await waitUntil { live.now.isLost }
        await live.waitForEnd()
    }

    @Test func `does nothing after the end`() async throws {
        let live = try await LiveRemote()
        live.isAtCamera = false
        await live.waitForEnd()
        let callCount = live.fake.calls.count
        live.session.takePhoto()
        live.session.change(.iso("400"))
        #expect(live.now.activity == .none)
        #expect(live.now.status?.iso == RemoteStatus.autoIso)
        #expect(live.fake.calls.count == callCount)
    }

    @Test func `leaving doesn't wait long for a camera that hangs`() async throws {
        let live = try await LiveRemote()
        live.session.holdFocus()
        try await live.waitUntilCalled(CameraFunction.holdFocus)
        live.fake.behavior.use { behavior in
            behavior.answers[CameraFunction.releaseFocus] = { _ in
                Thread.sleep(forTimeInterval: hangTime)
                return FakeRemote.ok
            }
        }
        let start = ContinuousClock.now
        await live.leave()
        #expect(start.duration(to: .now) < .seconds(2))
    }
}
