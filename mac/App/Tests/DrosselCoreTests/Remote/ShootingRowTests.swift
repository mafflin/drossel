import FakeCamera
import Testing

@testable import DrosselCore

@MainActor
struct ShootingRowTests {
    @Test func `the a6400 switches between single photos and bursts`() async throws {
        let live = try await LiveRemote()
        let inspector = RemoteInspector(live.session)
        try await waitUntil { inspector.canChange(.burst) }
        #expect(inspector.shootingRow?.current == .single)
        #expect(inspector.shootingRow?.choices == [.single, .burst])

        inspector.switchShooting(to: .burst)

        #expect(inspector.shootingRow?.current == .burst)
        await live.leave()
    }

    @Test func `only the dial of the a6400 changes videos`() async throws {
        let live = try await LiveRemote { fake in fake.state.show(isVideo: true) }
        let inspector = RemoteInspector(live.session)

        try await waitUntil { inspector.shootingRow != nil }

        #expect(inspector.shootingRow?.current == .video)
        #expect(inspector.shootingRow?.choices == [])
        await live.leave()
    }

    @Test func `the a5100 offers photos and videos`() async throws {
        let live = try await LiveRemote(.a5100)
        let inspector = RemoteInspector(live.session)

        try await waitUntil { inspector.canChange(.video) }

        #expect(inspector.shootingRow?.current == .photo)
        #expect(inspector.shootingRow?.choices == [.photo, .video])
        await live.leave()
    }

    @Test func `choosing the current kind again changes nothing`() async throws {
        let live = try await LiveRemote(.a5100)
        let inspector = RemoteInspector(live.session)
        try await waitUntil { inspector.canChange(.video) }

        inspector.switchShooting(to: .photo)

        #expect(!live.now.isBusy)
        await live.leave()
    }

    @Test func `a recording locks the switch but keeps it`() async throws {
        let live = try await LiveRemote(.a5100) { fake in
            fake.state.show(isVideo: true)
            fake.state.startRecording()
        }
        let inspector = RemoteInspector(live.session)

        try await waitUntil { inspector.shootingRow != nil }

        #expect(inspector.shootingRow?.choices == [.photo, .video])
        #expect(!inspector.canChange(.video))
        await live.leave()
    }
}
