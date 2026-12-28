import Camera
import FakeCamera
import Foundation
import Testing

struct CancellationTests {
    private let fake = FakeCamera()
    /// Waits longer than the tests, so only cancelling can end its requests.
    private let camera: SonyCamera
    private let attempts = Attempts()
    /// Holds up the fake camera's answers.
    private let stuck = DispatchSemaphore(value: 0)

    init() {
        camera = SonyCamera(address: fake.address, timeout: .seconds(60))
    }

    @Test(.timeLimit(.minutes(1)))
    func `cancelling stops a stuck download at once`() async throws {
        fake.setPhoto(photoName) { [stuck] _ in
            stuck.wait()
            return Reply()
        }
        let download = Task { try await camera.download(file, to: attempts.open) }
        try await waitUntil { !fake.photoRequests.isEmpty }
        await expectCancelledQuickly(download)
        stuck.signal()
    }

    @Test(.timeLimit(.minutes(1)))
    func `cancelling midway closes the file and isn't retried`() async throws {
        let bytes = Data(repeating: 1, count: 3_000_000)
        fake.setPhoto(photoName) { _ in Reply(body: bytes) }
        let download = Locked<Task<Int64, any Error>?>(nil)
        let task = Task {
            try await waitUntil { download.use { task in task != nil } }
            return try await camera.download(
                file,
                onProgress: { _, _ in download.use { task in task?.cancel() } },
                to: attempts.open
            )
        }
        download.use { download in download = task }
        await #expect(throws: CancellationError.self) { _ = try await task.value }
        #expect(fake.photoRequests.count == 1)
        #expect(attempts.all.count == 1)
        attempts.expectAllClosed()
    }

    @Test(.timeLimit(.minutes(1)))
    func `cancelling a listing isn't mistaken for an unreachable camera`() async throws {
        fake.setFolder(FakeCamera.pickedFolder) { [stuck] _, _ in
            stuck.wait()
            return ""
        }
        let listing = Task { try await camera.pickedPhotos() }
        try await waitUntil { !fake.soapBodies.isEmpty }
        await expectCancelledQuickly(listing)
        stuck.signal()
    }

    @Test(.timeLimit(.minutes(1)))
    func `cancelled download leaves the line, and the next one gets its turn`() async throws {
        fake.setPhoto(photoName) { [stuck] attempt in
            if attempt == 1 { stuck.wait() }
            return Reply(body: Data("photo".utf8))
        }
        let first = Task { try await camera.download(file, to: attempts.open) }
        try await waitUntil { !fake.photoRequests.isEmpty }
        let second = Task { try await camera.download(file, to: attempts.open) }
        let third = Task { try await camera.download(file, to: attempts.open) }
        await expectCancelledQuickly(second)
        stuck.signal()
        #expect(try await first.value == 5)
        #expect(try await third.value == 5)
        #expect(fake.photoRequests.count == 2)
    }

    private var file: PhotoFile { fake.photoFile(size: nil) }

    private func expectCancelledQuickly<Value: Sendable>(
        _ task: Task<Value, any Error>, sourceLocation: SourceLocation = #_sourceLocation
    ) async {
        let start = ContinuousClock.now
        task.cancel()
        await #expect(throws: CancellationError.self, sourceLocation: sourceLocation) {
            _ = try await task.value
        }
        #expect(ContinuousClock.now - start < .seconds(3), sourceLocation: sourceLocation)
    }
}
