import Camera
import FakeCamera
import Foundation
import Testing

struct RemoteConnectTests {
    @Test func `a5100 needs its shooting mode started`() async throws {
        let fake = FakeRemote(.a5100)
        let remote = try await connect(fake)
        #expect(remote.camera.model == "ILCE-5100")
        #expect(fake.count(CameraFunction.startShootingMode) == 1)
        #expect(try await remote.status().canShoot)
    }

    @Test func `waits for a camera that isn't ready yet`() async throws {
        let fake = FakeRemote(.a6400)
        fake.answer(CameraFunction.getAvailable) { attempt in
            let function = attempt < 4 ? CameraFunction.getStatus : CameraFunction.startLiveView
            return #"{"id":1,"result":[["\#(function)"]]}"#
        }
        _ = try await connect(fake)
        #expect(fake.count(CameraFunction.getAvailable) == 4)
    }

    @Test func `tells a camera in another mode from one that's gone`() async throws {
        let fake = FakeRemote(.a5100)
        fake.behavior.use { behavior in behavior.description = nil }
        await #expect(performing: { try await connect(fake) }, throws: isInOtherMode)
        fake.behavior.use { behavior in behavior.description = "<root/>" }
        await #expect(performing: { try await connect(fake) }, throws: isInOtherMode)
        fake.fallAsleep()
        await #expect(performing: { try await connect(fake) }, throws: isUnreachable)
    }

    @Test func `finds the camera at the second address, and never leaves it`() async throws {
        let other = FakeRemote(.a6400)
        other.behavior.use { behavior in behavior.description = nil }
        let fake = FakeRemote(.a5100)
        #expect(try await connect(other, fake).camera.model == "ILCE-5100")
        fake.behavior.use { behavior in
            behavior.description?.replace("127.0.0.1", with: "example.com")
        }
        await #expect(performing: { try await connect(other, fake) }, throws: isInOtherMode)
    }

    @Test func `connects soon even if a request is never answered`() async throws {
        let fake = FakeRemote(.a6400)
        fake.lose { function, attempt in
            let isLost = function == CameraFunction.getVersions && attempt == 1
            if isLost { Thread.sleep(forTimeInterval: hangTime) }
            return isLost
        }
        let start = ContinuousClock.now
        _ = try await connect(fake)
        #expect(start.duration(to: .now) < .seconds(hangTime))
    }

    @Test func `a camera that's slow to describe itself isn't in the wrong mode`() async throws {
        let other = FakeRemote(.a6400)
        other.behavior.use { behavior in behavior.description = nil }
        let slow = FakeRemote(.a5100)
        slow.behavior.use { behavior in
            behavior.beforeDescription = { Thread.sleep(forTimeInterval: hangTime) }
        }
        await #expect(
            performing: { try await connect(other, slow) }, throws: isUnreachable)
    }

    @Test func `goes on connecting if the camera declines to start twice`() async throws {
        let fake = FakeRemote(.a5100)
        fake.lose { function, attempt in
            function == CameraFunction.startShootingMode && attempt == 1
        }
        fake.answer(CameraFunction.startShootingMode) { attempt in
            attempt == 1 ? FakeRemote.ok : FakeRemote.error(FakeRemote.notAvailable)
        }
        fake.answer(CameraFunction.getAvailable) { attempt in
            let function =
                attempt < 4 ? CameraFunction.startShootingMode : CameraFunction.startLiveView
            return #"{"id":1,"result":[["\#(function)"]]}"#
        }
        _ = try await connect(fake)
        #expect(fake.count(CameraFunction.startShootingMode) > 1)
        // Without a lost reply, it's a real refusal.
        let other = FakeRemote(.a5100)
        other.answer(CameraFunction.startShootingMode) { _ in
            FakeRemote.error(FakeRemote.notAvailable)
        }
        await #expect(performing: { try await connect(other) }, throws: isDeclined)
    }
}
