import Camera
import FakeCamera
import Foundation
import Testing

struct PreviewTests {
    @Test(arguments: [FakeRemote.Model.a5100, .a6400])
    func `fetches the preview of a new photo`(model: FakeRemote.Model) async throws {
        let fake = FakeRemote(model)
        defer { fake.close() }  // Without this, it could be gone too early.
        let remote = try await connect(fake)

        let url = try #require(try await remote.takePhoto())

        #expect(try await remote.fetchPreview(url) == FakeRemote.picture)
    }

    @Test func `finds the preview after a long exposure too`() async throws {
        let fake = FakeRemote(.a6400)
        fake.answer(CameraFunction.takePhoto) { _ in FakeRemote.error(FakeRemote.stillShooting) }
        let remote = try await connect(fake)

        let url = try #require(try await remote.takePhoto())

        #expect(try await remote.fetchPreview(url) == FakeRemote.picture)
    }

    @Test func `takes a photo without a preview`() async throws {
        let fake = FakeRemote(.a6400)
        fake.answer(CameraFunction.takePhoto) { _ in FakeRemote.noPreview }
        let remote = try await connect(fake)

        let url = try await remote.takePhoto()

        #expect(url == nil)
    }

    @Test func `fails if the camera doesn't have the preview any more`() async throws {
        let fake = FakeRemote(.a6400)
        fake.behavior.use { behavior in behavior.preview = { nil } }
        let remote = try await connect(fake)

        let url = try #require(try await remote.takePhoto())

        await expectRefused { try await remote.fetchPreview(url) }
    }

    @Test func `fails if the camera is gone`() async throws {
        let fake = FakeRemote(.a6400)
        let remote = try await connect(fake)
        let url = try #require(try await remote.takePhoto())

        fake.fallAsleep()

        await expectUnreachable { try await remote.fetchPreview(url) }
    }
}
