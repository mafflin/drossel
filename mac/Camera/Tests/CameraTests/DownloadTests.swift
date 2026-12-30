import Camera
import FakeCamera
import Foundation
import Testing

private let photoBytes = Data((0..<300_000).map { index in UInt8(truncatingIfNeeded: index) })
private let photoSize = Int64(photoBytes.count)
/// Before the connection drops.
private let sentBytes = 100_000
/// In seconds, so that another download would start meanwhile if it could.
private let overlapTime = 0.05

struct DownloadTests {
    private let fake = FakeCamera()
    private let camera: SonyCamera
    private let attempts = Attempts()

    init() {
        camera = SonyCamera(
            address: fake.address, timeout: .seconds(1), retryDelay: .milliseconds(1)
        )
    }

    @Test func `downloads every byte and reports progress`() async throws {
        fake.setPhoto(photoName) { _ in Reply(body: photoBytes) }
        let progress = Locked<[Int64]>([])
        let size = try await camera.download(
            file(),
            onProgress: { received, total in
                #expect(total == photoSize)
                progress.use { values in values.append(received) }
            },
            to: attempts.open
        )
        #expect(size == photoSize)
        #expect(attempts.all.map(\.bytes) == [photoBytes])
        let reported = progress.use { values in values }
        #expect(reported.last == photoSize)
        #expect(reported == reported.sorted())
        attempts.expectAllClosed()
    }

    @Test func `dropped connection restarts from the beginning`() async throws {
        fake.setPhoto(photoName) { attempt in
            Reply(body: photoBytes, sendOnly: attempt == 1 ? sentBytes : nil)
        }
        _ = try await camera.download(file(), to: attempts.open)
        #expect(attempts.all.count == 2)
        #expect(attempts.all.last?.bytes == photoBytes)
        attempts.expectAllClosed()
    }

    @Test func `gives up after three dropped connections`() async {
        fake.setPhoto(photoName) { _ in Reply(body: photoBytes, sendOnly: sentBytes) }
        await expectIncomplete { try await camera.download(file(), to: attempts.open) }
        #expect(fake.photoRequests.count == 3)
        attempts.expectAllClosed()
    }

    @Test func `complete reply with the wrong size is not accepted`() async {
        fake.setPhoto(photoName) { _ in Reply(body: photoBytes) }
        await expectIncomplete {
            try await camera.download(file(size: photoSize + 1), to: attempts.open)
        }
        attempts.expectAllClosed()
    }

    @Test func `size is optional`() async throws {
        fake.setPhoto(photoName) { _ in Reply(body: photoBytes) }
        #expect(try await camera.download(file(size: nil), to: attempts.open) == photoSize)
    }

    @Test func `refusal is reported without retrying`() async {
        fake.setPhoto(photoName) { _ in Reply(status: 406) }
        await #expect {
            try await camera.download(file(), to: attempts.open)
        } throws: { error in
            if case CameraError.refused(_, httpStatus: 406) = error { true } else { false }
        }
        #expect(fake.photoRequests.count == 1)
        #expect(attempts.all.isEmpty)
    }

    @Test func `full storage is reported without retrying`() async {
        fake.setPhoto(photoName) { _ in Reply(body: photoBytes) }
        await expectCannotSave {
            try await camera.download(file()) { FullDestination(isFullOnWriting: true) }
        }
        #expect(fake.photoRequests.count == 1)
    }

    @Test func `storage that turns out to be full on closing is reported`() async {
        fake.setPhoto(photoName) { _ in Reply(body: photoBytes) }
        await expectCannotSave {
            try await camera.download(file()) { FullDestination(isFullOnWriting: false) }
        }
        #expect(fake.photoRequests.count == 1)
    }

    @Test func `photo is saved to a file`() async throws {
        fake.setPhoto(photoName) { _ in Reply(body: photoBytes) }
        let target = FileManager.default.temporaryDirectory.appending(path: UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: target) }
        try Data("old".utf8).write(to: target)
        _ = try await camera.download(file()) { try FileDestination(target) }
        #expect(try Data(contentsOf: target) == photoBytes)
    }

    @Test func `photos are downloaded one at a time`() async throws {
        let active = Locked(0)
        let most = Locked(0)
        fake.setPhoto(photoName) { _ in
            let count = active.use { count in
                count += 1
                return count
            }
            most.use { most in most = max(most, count) }
            Thread.sleep(forTimeInterval: overlapTime)
            active.use { count in count -= 1 }
            return Reply(body: photoBytes)
        }
        try await withThrowingTaskGroup { group in
            for _ in 1...4 {
                group.addTask { _ = try await camera.download(file(), to: attempts.open) }
            }
            try await group.waitForAll()
        }
        #expect(attempts.all.count == 4)
        #expect(most.use { most in most } == 1)
    }

    private func file(size: Int64? = photoSize) -> PhotoFile {
        fake.photoFile(size: size)
    }
}
