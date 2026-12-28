import Camera
import FakeCamera
import Testing

@testable import DrosselCore

@MainActor
struct RemoteConnectionTests {
    private let fake = FakeRemote(.a5100)
    private let wifi = FakeWifi()
    private let connection: Connection
    private let camera: SavedCamera

    init() async throws {
        let store = emptyStore()
        try await store.add(wifiName: testWifiName, password: "password")
        camera = try #require(store.cameras.first)
        var access = CameraAccess(
            find: { .remoteControl },
            connectRemote: connector(to: fake), patience: .milliseconds(50),
            retryDelay: .milliseconds(5))
        access.remoteTimes = shortTimes
        connection = Connection(
            store: store, savedPhotos: SavedPhotos(defaults: emptyDefaults()), wifi: wifi,
            location: FakeLocation(answer: true), access: access)
    }

    private var session: RemoteSession? {
        if case .remoteControl(let session) = connection.state { session } else { nil }
    }

    @Test func `starts the live view, and lets go before leaving the Wi-Fi`() async throws {
        connection.connect(to: camera)
        try await waitUntil { session?.display.remote.canShoot == true }
        await connection.finish(timeout: .seconds(5))
        #expect(fake.count(CameraFunction.stopLiveView) == 1)
        #expect(wifi.calls.last == FakeWifi.leaveCall)
    }

    @Test func `says if the remote control is closed before the live view starts`() async throws {
        fake.behavior.use { behavior in behavior.description = nil }
        connection.connect(to: camera)
        try await waitUntil { connection.state == .failed(.wrongMode) }
        await connection.finish(timeout: .seconds(5))
    }

    @Test func `keeps the screen when the camera is gone, and connects again`() async throws {
        connection.connect(to: camera)
        try await waitUntil { session?.display.remote.canShoot == true }
        let lostSession = try #require(session)
        wifi.disconnect()
        try await waitUntil { lostSession.display.remote.isLost && !connection.isActive }
        #expect(session == lostSession)
        connection.connect(to: camera)
        try await waitUntil { session?.display.remote.canShoot == true }
        #expect(session != lostSession)
        await connection.finish(timeout: .seconds(5))
    }
}
