import Camera
import FakeCamera
import Foundation
import Testing

@testable import DrosselCore

private let setExposure = CameraFunction.setExposureCompensation

@MainActor
struct SettingSenderTests {
    @Test func `shows a changed setting at once and sends it only once`() async throws {
        let live = try await LiveRemote()
        live.session.change(.exposure(step: 3))
        #expect(live.exposureStep == 3)
        try await waitUntil { live.reportsExposure(step: 3) }
        live.session.takePhoto()  // Waits for the setting.
        try await waitUntil { live.now.outcome == .taken }
        #expect(live.sent(setExposure) == ["3"])
        #expect(live.exposureStep == 3)
        await live.leave()
    }

    @Test func `sends a setting again if the camera declines it at first`() async throws {
        let live = try await LiveRemote { fake in
            fake.answer(setExposure) { attempt in
                attempt == 1 ? FakeRemote.error(FakeRemote.notAvailable) : FakeRemote.ok
            }
        }
        live.session.change(.exposure(step: 3))
        try await waitUntil { live.reportsExposure(step: 3) }
        #expect(live.sent(setExposure) == ["3", "3"])
        #expect(live.now.outcome == nil)
        await live.leave()
    }

    @Test func `a change isn't sent again if only its reply got lost`() async throws {
        let live = try await LiveRemote { fake in
            fake.lose { function, _ in function == setExposure }
        }
        live.session.change(.exposure(step: 3))
        live.session.takePhoto()
        try await waitUntil { live.now.outcome == .taken }
        #expect(live.sent(setExposure) == ["3"])
        #expect(live.exposureStep == 3)
        await live.leave()
    }

    @Test func `sends a change back to the old value`() async throws {
        let live = try await LiveRemote()
        let before = try #require(live.exposureStep)
        live.session.change(.exposure(step: 3))
        try await waitUntil { live.reportsExposure(step: 3) }
        live.session.change(.exposure(step: before))
        live.session.takePhoto()
        try await waitUntil { live.now.outcome == .taken }
        #expect(live.sent(setExposure) == ["3", "\(before)"])
        #expect(live.exposureStep == before)
        await live.leave()
    }

    @Test func `shows the camera's value if it never takes over a setting`() async throws {
        let live = try await LiveRemote { fake in
            fake.behavior.use { behavior in behavior.ignored = [setExposure] }
        }
        let before = live.exposureStep
        live.session.change(.exposure(step: 3))
        try await waitUntil { live.now.outcome == .notChanged }
        #expect(live.exposureStep == before)
        #expect(live.sent(setExposure).count > 1)
        await live.leave()
    }

    @Test func `quick changes skip the values in between`() async throws {
        let live = try await LiveRemote()
        for step in 1...9 { live.session.change(.exposure(step: step)) }
        live.session.takePhoto()
        try await waitUntil { live.now.outcome == .taken }
        #expect(live.sent(setExposure) == ["9"])
        await live.leave()
    }

    @Test func `a photo waits only once for a setting that the camera refuses`() async throws {
        var times = shortTimes
        times.messages.problemTime = .seconds(9)
        let live = try await LiveRemote(times: times) { fake in
            fake.behavior.use { behavior in behavior.ignored = [setExposure] }
        }
        live.session.change(.exposure(step: 3))
        live.session.takePhoto()
        try await live.waitUntilCalled(CameraFunction.takePhoto)
        #expect(live.now.outcome == .notChanged)
        // A failed setting matters more than a taken photo.
        try await waitUntil { !live.now.isBusy }
        #expect(live.now.outcome == .notChanged)
        await live.leave()
    }

    @Test func `holding the focus waits for the settings`() async throws {
        let live = try await LiveRemote()
        live.session.change(.iso("400"))
        live.session.holdFocus()
        try await live.waitUntilCalled(CameraFunction.holdFocus)
        #expect(live.reports(#""currentIsoSpeedRate":"400""#))
        live.session.releaseFocus()
        await live.leave()
    }
}
