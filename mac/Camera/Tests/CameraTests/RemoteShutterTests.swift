import Camera
import FakeCamera
import Foundation
import Testing

struct RemoteShutterTests {
    /// In seconds. The app waits 1 s for a setting, and 2 s for a photo.
    private static let longerThanForSettings = 1.5

    private let fake = FakeRemote(.a6400)

    @Test func `waits for a long exposure, without taking another photo`() async throws {
        fake.answer(CameraFunction.takePhoto) { _ in FakeRemote.error(FakeRemote.stillShooting) }
        fake.answer(CameraFunction.awaitPhoto) { attempt in
            attempt < 4 ? FakeRemote.error(FakeRemote.stillShooting) : FakeRemote.ok
        }
        try await connect(fake).takePhoto()
        #expect(fake.count(CameraFunction.takePhoto) == 1)
        #expect(fake.count(CameraFunction.awaitPhoto) == 4)
    }

    @Test func `never repeats what could take another photo`() async throws {
        fake.lose { function, _ in function == CameraFunction.takePhoto }
        let remote = try await connect(fake)
        await #expect(performing: { try await remote.takePhoto() }, throws: isUnreachable)
        #expect(fake.count(CameraFunction.takePhoto) == 1)
    }

    @Test func `a lost reply during a long exposure doesn't end the wait`() async throws {
        fake.answer(CameraFunction.takePhoto) { _ in FakeRemote.error(FakeRemote.stillShooting) }
        fake.lose { function, attempt in function == CameraFunction.awaitPhoto && attempt == 1 }
        try await connect(fake, repeatTime: .seconds(1)).takePhoto()
        #expect(fake.count(CameraFunction.awaitPhoto) == 2)
    }

    @Test func `doesn't say that a long exposure failed if only its reply got lost`() async throws {
        fake.answer(CameraFunction.takePhoto) { _ in FakeRemote.error(FakeRemote.stillShooting) }
        fake.answer(CameraFunction.awaitPhoto) { _ in FakeRemote.error(FakeRemote.notAvailable) }
        fake.lose { function, attempt in function == CameraFunction.awaitPhoto && attempt == 1 }
        let remote = try await connect(fake, repeatTime: .seconds(1))
        await #expect(performing: { try await remote.takePhoto() }, throws: isUnreachable)
    }

    @Test func `says if the camera couldn't focus`() async throws {
        let remote = try await connect(fake)
        fake.answer(CameraFunction.takePhoto) { _ in FakeRemote.error(FakeRemote.shootingFailed) }
        await #expect {
            try await remote.takePhoto()
        } throws: { error in
            if case CameraError.noPhotoTaken = error { true } else { false }
        }
    }

    @Test func `says if the camera declines to take a photo`() async throws {
        let remote = try await connect(fake)
        fake.answer(CameraFunction.takePhoto) { _ in FakeRemote.error(FakeRemote.notAvailable) }

        await #expect(performing: { try await remote.takePhoto() }, throws: isDeclined)
    }

    @Test func `waits longer for a photo than for a setting`() async throws {
        let slow: FakeRemote.Answer = { _ in
            Thread.sleep(forTimeInterval: Self.longerThanForSettings)
            return FakeRemote.ok
        }
        fake.answer(CameraFunction.takePhoto, slow)
        fake.answer(CameraFunction.setSelfTimer, slow)
        let remote = try await connect(fake)
        try await remote.takePhoto()
        await #expect(performing: { try await remote.setSelfTimer(2) }, throws: isUnreachable)
    }
}
