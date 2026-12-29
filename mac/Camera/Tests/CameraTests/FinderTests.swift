import Camera
import FakeCamera
import Testing

struct FinderTests {
    private let photoServer = FakeCamera()
    private let remoteServer = FakeCamera()
    private let finder: CameraFinder

    init() {
        finder = CameraFinder(
            camera: SonyCamera(
                address: photoServer.address, timeout: .seconds(1), retryDelay: .milliseconds(1)),
            remoteDescriptions: [
                photoServer.address.appending(path: FakeCamera.devicePath),
                remoteServer.address.appending(path: FakeCamera.a5100RemotePath),
            ],
            timing: RemoteTiming(quickTimeout: .seconds(1))
        )
    }

    @Test func `finds the whole card of the a5100`() async throws {
        photoServer.playA5100Card()
        remoteServer.close()
        #expect(try await finder.find() == .allPhotos)
    }

    @Test func `finds the whole card of the a6400`() async throws {
        photoServer.playA6400Card()
        remoteServer.close()
        #expect(try await finder.find() == .allPhotos)
    }

    @Test func `finds photos picked on the a5100`() async throws {
        photoServer.playA5100()
        remoteServer.close()
        #expect(try await finder.find() == .pickedPhotos)
    }

    @Test func `finds the remote control of the a5100 at its other address`() async throws {
        photoServer.close()
        remoteServer.playA5100Remote()
        #expect(try await finder.find() == .remoteControl)
    }

    @Test func `finds the remote control of the a6400`() async throws {
        photoServer.playA6400Remote()
        remoteServer.close()
        #expect(try await finder.find() == .remoteControl)
    }

    @Test func `a camera without a description may still send photos`() async throws {
        remoteServer.close()
        #expect(try await finder.find() == .allPhotos)
    }

    @Test func `an unreadable description doesn't matter`() async throws {
        photoServer.setFile(FakeCamera.devicePath, "garbage")
        remoteServer.close()
        #expect(try await finder.find() == .allPhotos)
    }

    @Test func `reports a camera that doesn't answer`() async {
        photoServer.close()
        remoteServer.close()
        await expectUnreachable { try await finder.find() }
    }

    @Test func `a remote control without its description isn't ready yet`() async {
        photoServer.close()
        await expectUnreachable { try await finder.find() }
    }
}
