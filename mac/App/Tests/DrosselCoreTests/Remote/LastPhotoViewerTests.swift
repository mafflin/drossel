import FakeCamera
import Testing

@testable import DrosselCore

@MainActor
struct LastPhotoViewerTests {
    @Test func `opens the last photo`() async throws {
        let live = try await LiveRemote()
        let viewer = LastPhotoViewer(live.session)
        try await live.takeAndLoad(oldPreview)

        viewer.open()

        #expect(viewer.isOpen)
        await live.leave()
    }

    @Test func `closes the last photo`() async throws {
        let live = try await LiveRemote()
        let viewer = LastPhotoViewer(live.session)
        try await live.takeAndLoad(oldPreview)
        viewer.open()

        viewer.close()

        #expect(!viewer.isOpen)
        await live.leave()
    }

    @Test(arguments: 1...4)
    func `each click opens or closes the photo`(clickCount: Int) async throws {
        let live = try await LiveRemote()
        let viewer = LastPhotoViewer(live.session)
        try await live.takeAndLoad(oldPreview)

        for _ in 1...clickCount { viewer.toggle() }

        let isOdd = !clickCount.isMultiple(of: 2)
        #expect(viewer.isOpen == isOdd)
        await live.leave()
    }

    @Test func `doesn't open without a photo`() async throws {
        let live = try await LiveRemote()
        let viewer = LastPhotoViewer(live.session)

        viewer.open()

        #expect(!viewer.canOpen)
        #expect(!viewer.isOpen)
        await live.leave()
    }

    @Test func `explains for a moment why a burst has no preview`() async throws {
        let live = try await LiveRemote(times: burstTimes)
        let viewer = LastPhotoViewer(live.session)
        try await live.takeBurst()
        try await waitUntil { viewer.canExplainBurst }

        viewer.explainBurst()

        #expect(live.now.outcome == .noBurstPreview)
        #expect(!viewer.isOpen)
        try await waitUntil { live.now.outcome == nil }
        await live.leave()
    }

    @Test func `doesn't open while the camera is busy`() async throws {
        let live = try await LiveRemote()
        let viewer = LastPhotoViewer(live.session)
        try await live.takeAndLoad(oldPreview)
        live.session.takePhoto()

        viewer.open()

        #expect(!viewer.isOpen)
        await live.leave()
    }

    @Test func `doesn't open while recording`() async throws {
        let live = try await LiveRemote()
        let viewer = LastPhotoViewer(live.session)
        try await live.takeAndLoad(oldPreview)
        live.fake.state.show(isVideo: true)
        live.fake.state.startRecording()
        try await waitUntil { live.now.isRecording }

        viewer.open()

        #expect(live.now.lastPhoto == .loaded(oldPreview))
        #expect(!viewer.isOpen)
        await live.leave()
    }

    @Test func `a recording started on the camera closes the photo`() async throws {
        let live = try await LiveRemote()
        let viewer = LastPhotoViewer(live.session)
        try await live.takeAndLoad(oldPreview)
        viewer.open()

        live.fake.state.show(isVideo: true)
        live.fake.state.startRecording()

        try await waitUntil { live.now.isRecording }
        #expect(live.now.lastPhoto == .loaded(oldPreview))
        #expect(!viewer.isOpen)
        await live.leave()
    }

    @Test func `the next photo doesn't open by itself`() async throws {
        let live = try await LiveRemote()
        let viewer = LastPhotoViewer(live.session)
        try await live.takeAndLoad(oldPreview)
        viewer.open()

        try await live.takeAndLoad(newPreview)

        #expect(viewer.canOpen)
        #expect(!viewer.isOpen)
        await live.leave()
    }

    @Test func `a lost connection closes the photo`() async throws {
        let live = try await LiveRemote()
        let viewer = LastPhotoViewer(live.session)
        try await live.takeAndLoad(oldPreview)
        viewer.open()

        live.isAtCamera = false
        await live.waitForEnd()

        #expect(!viewer.isOpen)
    }
}
