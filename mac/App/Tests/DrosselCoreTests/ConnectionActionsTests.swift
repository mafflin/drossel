import FakeCamera
import Testing

@testable import DrosselCore

/// What the menu bar offers.
@MainActor
struct ConnectionActionsTests {
    private let test: TestConnection
    private var connection: Connection { test.connection }

    init() async throws {
        test = try await TestConnection()
    }

    @Test func `offers nothing without a connection`() {
        #expect(!connection.isConnected)
        #expect(connection.shownPhotos == nil)
        #expect(connection.savableSession == nil)
        #expect(!connection.canConnectAgain)
    }

    @Test func `isn't connected while joining`() async throws {
        test.wifi.state.use { state in state.isJoiningBlocked = true }

        test.connect()
        try await waitUntil { !test.wifi.calls.isEmpty }

        #expect(!connection.isConnected)
        test.wifi.state.use { state in state.isJoiningBlocked = false }
    }

    @Test func `offers to save the photos of a connected camera`() async throws {
        try await test.connectAndListCard()

        #expect(connection.isConnected)
        #expect(connection.shownPhotos == test.photos)
        #expect(connection.savableSession == connection.photoSession)
        #expect(!connection.canConnectAgain)
    }

    @Test func `offers no photos if there are none`() async throws {
        test.photoServer.fillFolder(FakeCamera.cardFolder, [])

        test.connect()
        try await waitUntil { test.photos?.isComplete == true }

        #expect(connection.isConnected)
        #expect(connection.shownPhotos == nil)
        #expect(connection.savableSession == nil)
    }

    @Test func `offers nothing after disconnecting`() async throws {
        try await test.connectAndListCard()

        connection.disconnect()

        #expect(!connection.isConnected)
        #expect(connection.shownPhotos == nil)
        #expect(connection.savableSession == nil)
    }

    @Test func `connects again with the same photos`() async throws {
        try await test.connectAndListCard()
        let session = connection.photoSession
        test.wifi.disconnect()
        try await waitUntil { connection.canConnectAgain }

        connection.connectAgain()

        try await waitUntil { test.footer == .choosing }
        #expect(connection.photoSession == session)
        #expect(!connection.canConnectAgain)
    }

    @Test func `connects again to a lost remote control`() async throws {
        test.photoServer.close()
        test.remoteServer.playA5100Remote()
        test.connect()
        try await waitUntil { test.isControlled }
        #expect(!connection.canConnectAgain)
        test.wifi.disconnect()
        try await waitUntil { connection.canConnectAgain }

        connection.connectAgain()

        try await waitUntil { test.isControlled && !connection.canConnectAgain }
    }

    @Test func `connecting again does nothing while the camera is there`() async throws {
        try await test.connectAndListCard()

        connection.connectAgain()

        #expect(test.footer == .choosing)
    }
}
