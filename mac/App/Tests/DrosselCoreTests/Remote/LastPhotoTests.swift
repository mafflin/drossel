import FakeCamera
import Foundation
import Testing

@testable import DrosselCore

@MainActor
struct LastPhotoTests {
    @Test func `the shutter is free while the last photo loads`() async throws {
        let live = try await LiveRemote()
        let canLoad = Gate()
        live.setPreview { canLoad.wait(thenSend: newPreview) }

        live.session.takePhoto()

        try await waitUntil { live.now.lastPhoto == .loading(before: nil) && live.now.canShoot }
        canLoad.open()
        try await waitUntil { live.now.lastPhoto == .loaded(newPreview) }
        await live.leave()
    }

    @Test func `keeps the photo before while a new one loads`() async throws {
        let live = try await LiveRemote()
        try await live.takeAndLoad(oldPreview)
        let canLoad = Gate()
        live.setPreview { canLoad.wait(thenSend: newPreview) }

        live.session.takePhoto()

        try await waitUntil { live.now.lastPhoto == .loading(before: oldPreview) }
        canLoad.open()
        try await waitUntil { live.now.lastPhoto == .loaded(newPreview) }
        await live.leave()
    }

    @Test func `a new photo replaces one that's still loading`() async throws {
        let live = try await LiveRemote()
        let canLoadFirst = Gate()
        live.setPreview { canLoadFirst.wait(thenSend: oldPreview) }
        live.session.takePhoto()
        try await waitUntil { live.now.lastPhoto == .loading(before: nil) && live.now.canShoot }
        try await waitUntil { canLoadFirst.isAwaited }
        live.setPreview { newPreview }

        live.session.takePhoto()

        try await waitUntil { live.now.lastPhoto == .loaded(newPreview) }
        canLoadFirst.open()
        try await live.waitForMoreStatuses()
        #expect(live.now.lastPhoto == .loaded(newPreview))
        await live.leave()
    }

    @Test func `shows nothing if the last photo doesn't load`() async throws {
        let live = try await LiveRemote()
        try await live.takeAndLoad(oldPreview)
        live.setPreview { nil }

        live.session.takePhoto()

        try await waitUntil { live.now.lastPhoto == nil }
        #expect(!live.now.isLost)
        await live.leave()
    }

    @Test func `shows nothing if the camera has no preview`() async throws {
        let live = try await LiveRemote()
        try await live.takeAndLoad(oldPreview)
        live.fake.answer(CameraFunction.takePhoto) { _ in FakeRemote.noPreview }

        live.session.takePhoto()

        try await waitUntil { live.now.lastPhoto == nil }
        await live.leave()
    }

    @Test(arguments: [FakeRemote.notAvailable, FakeRemote.shootingFailed])
    func `keeps the last photo if there's no new one`(problem: Int) async throws {
        let live = try await LiveRemote()
        try await live.takeAndLoad(oldPreview)
        live.fake.answer(CameraFunction.takePhoto) { _ in FakeRemote.error(problem) }

        live.session.takePhoto()

        try await waitUntil { live.now.outcome == .declined || live.now.outcome == .noFocus }
        #expect(live.now.lastPhoto == .loaded(oldPreview))
        await live.leave()
    }

    @Test func `shows nothing if the camera may have taken a newer photo`() async throws {
        let live = try await LiveRemote()
        try await live.takeAndLoad(oldPreview)
        live.fake.lose { function, _ in function == CameraFunction.takePhoto }

        live.session.takePhoto()

        try await waitUntil { live.now.outcome == .unsure }
        #expect(live.now.lastPhoto == nil)
        await live.leave()
    }

    @Test func `shows the last photo of a burst`() async throws {
        let live = try await LiveRemote(times: burstTimes)
        try await live.takeAndLoad(oldPreview)
        live.setPreview { newPreview }

        try await live.takeBurst()
        // The first one can't be loaded.
        let firstPreview = live.fake.address.appending(path: "first.JPG")
        live.fake.state.showBurst(previews: [firstPreview, live.fake.previewUrl])

        try await waitUntil { live.now.lastPhoto == .loaded(newPreview) }
        await live.leave()
    }

    @Test func `shows nothing if the camera has no previews of a burst`() async throws {
        let live = try await LiveRemote(times: burstTimes)
        try await live.takeAndLoad(oldPreview)

        try await live.takeBurst()

        try await waitUntil { live.now.lastPhoto == nil }
        await live.leave()
    }

    @Test func `doesn't show a photo of an older burst`() async throws {
        let live = try await LiveRemote(times: burstTimes)
        try await live.takeAndLoad(oldPreview)
        live.fake.state.showBurst(previews: [live.fake.previewUrl])
        try await waitUntil { live.now.status?.burstPreviews.isEmpty == false }

        try await live.takeBurst()

        try await waitUntil { live.now.lastPhoto?.isLoading != true }
        #expect(live.now.lastPhoto == nil)
        await live.leave()
    }

    @Test func `a declined burst keeps the last photo`() async throws {
        let live = try await LiveRemote { fake in fake.answer(CameraFunction.startBurst, declined) }
        try await live.takeAndLoad(oldPreview)
        live.session.change(.burst(isOn: true))
        try await waitUntil { live.reports(CameraFunction.startBurst) }

        live.session.holdBurst()

        try await waitUntil { live.now.outcome == .declined }
        #expect(live.now.lastPhoto == .loaded(oldPreview))
        await live.leave()
    }

    @Test func `a lost connection clears the last photo`() async throws {
        let live = try await LiveRemote()
        try await live.takeAndLoad(oldPreview)

        live.isAtCamera = false
        await live.waitForEnd()

        #expect(live.now.isLost)
        #expect(live.now.lastPhoto == nil)
    }
}

/// Holds up the fake camera.
private final class Gate: Sendable {
    /// So that a failed test ends.
    private static let longestWait: DispatchTimeInterval = .seconds(5)

    private let semaphore = DispatchSemaphore(value: 0)
    private let hasArrived = Locked(false)

    var isAwaited: Bool { hasArrived.use { hasArrived in hasArrived } }

    func wait(thenSend preview: Data) -> Data {
        hasArrived.use { hasArrived in hasArrived = true }
        _ = semaphore.wait(timeout: .now() + Self.longestWait)
        return preview
    }

    func open() {
        semaphore.signal()
    }
}
