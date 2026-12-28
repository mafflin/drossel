import Camera
import FakeCamera
import Foundation
import Testing

@testable import DrosselCore

private struct CausedByTest: Error {}

/// Only for tests in which the camera never answers.
private let shortPatience: Duration = .milliseconds(50)

@MainActor
struct ConnectionTests {
    private let test: TestConnection
    /// How often `failWhile` was asked.
    private let questions = Locked(0)

    init() async throws {
        test = try await TestConnection()
    }

    @Test func `joins the Wi-Fi and lists the photos`() async throws {
        try await test.connectAndListCard()
        #expect(test.photos?.photos.count == FakeCamera.a5100CardPhotos)
        #expect(test.wifi.calls == ["join \(testWifiName) password"])
        #expect(test.isLastUsedKnown)
    }

    @Test func `recognizes the remote control`() async throws {
        test.photoServer.close()
        test.remoteServer.playA5100Remote()
        test.connect()
        try await waitUntil { test.isControlled }
        #expect(test.isLastUsedKnown)
    }

    @Test func `gives up on a camera that never answers and leaves its Wi-Fi`() async throws {
        failWhile(Locked(.unreachable(cause: CausedByTest())), patience: shortPatience)
        test.connect()
        try await waitUntil { test.connection.state == .failed(.noAnswer) }
        try await test.waitUntilLeft()
        #expect(!test.isLastUsedKnown)
    }

    @Test func `waits for a camera that isn't ready yet`() async throws {
        let problem = Locked<CameraError?>(.unreachable(cause: CausedByTest()))
        failWhile(problem)
        test.connect()
        try await waitUntil { questions.use { count in count } > 1 }
        #expect(test.connection.state == .finding)
        problem.use { problem in problem = nil }
        try await waitUntil { test.isControlled }
    }

    @Test func `goes on once the user allows the local network`() async throws {
        let problem = Locked<CameraError?>(.noNetwork(cause: CausedByTest()))
        failWhile(problem)
        test.connect()
        try await waitUntil { test.connection.state == .waitingForLocalNetwork }
        problem.use { problem in problem = nil }
        try await waitUntil { test.isControlled }
    }

    @Test func `says if the local network stays blocked`() async throws {
        failWhile(Locked(.noNetwork(cause: CausedByTest())), patience: shortPatience)
        test.connect()
        try await waitUntil { test.connection.state == .failed(.localNetworkIsBlocked) }
    }

    @Test(arguments: [
        (WifiProblem.isOff, ConnectionProblem.wifiIsOff),
        (.isMissing, .cameraIsMissing),
        (.cannotJoin(reason: "Timeout"), .cannotJoin(reason: "Timeout")),
        (.noAddress, .noAddress),
    ])
    func `explains why it can't join`(wifiProblem: WifiProblem, shown: ConnectionProblem)
        async throws
    {
        test.wifi.state.use { state in state.joinProblem = wifiProblem }
        test.connect()
        try await waitUntil { test.connection.state == .failed(shown) }
    }

    @Test func `recognizes the camera by its answer if macOS hides the Wi-Fi's name`() async throws
    {
        test.location.answer = false
        test.photoServer.playA5100Card()
        test.connect()
        try await waitUntil { test.connection.state == askingUserToJoin(canUseLocation: false) }
        test.wifi.connect(to: nil)
        try await waitUntil { test.photos?.isComplete == true }
        #expect(test.wifi.calls.isEmpty)
        test.wifi.connect(to: nil, address: "192.168.1.5")
        try await waitUntil { test.footer == .lost(.disconnected) }
    }

    @Test func `waits until the user has joined the right camera's Wi-Fi`() async throws {
        test.photoServer.playA5100Card()
        test.wifi.connect(to: otherWifiName)
        test.connect(.byHand)
        try await waitUntil { test.connection.state == askingUserToJoin(canUseLocation: true) }
        try await test.waitForWifiChecks()
        #expect(test.photoServer.soapActions.isEmpty)
        test.wifi.connect(to: testWifiName)
        try await waitUntil { test.photos?.isComplete == true }
    }

    @Test func `stays connected if macOS hides the Wi-Fi's name for a moment`() async throws {
        try await test.connectAndListCard()
        test.wifi.connect(to: nil)
        try await test.waitForWifiChecks()
        #expect(test.footer == .choosing)
    }

    @Test func `works with a Wi-Fi name that doesn't look like a camera's`() async throws {
        try await test.store.change(test.camera, wifiName: "My camera", password: "password")
        test.photoServer.playA5100Card()
        let renamed = try #require(test.store.cameras.first)
        test.connection.connect(to: renamed)
        try await waitUntil { test.photos?.isComplete == true }
        try await test.waitForWifiChecks()
        #expect(test.footer == .choosing)
    }

    @Test func `waits for the answer about Location access`() async throws {
        test.photoServer.playA5100Card()
        test.location.answer = nil
        test.connect()
        try await waitUntil { test.connection.state == .askingForLocation }
        test.location.answer = true
        try await waitUntil { test.photos != nil }
    }

    @Test func `joining by hand doesn't ask for Location access`() async throws {
        test.location.answer = nil
        test.connect(.byHand)
        try await waitUntil { test.connection.state == askingUserToJoin(canUseLocation: false) }
    }

    @Test func `leaves before joining again if cancelled while joining`() async throws {
        test.photoServer.playA5100Card()
        test.wifi.state.use { state in state.isJoiningBlocked = true }
        test.connect()
        try await waitUntil { !test.wifi.calls.isEmpty }
        test.connection.disconnect()
        test.connect()
        test.wifi.state.use { state in state.isJoiningBlocked = false }
        try await waitUntil { test.photos?.isComplete == true }
        let join = "join \(testWifiName) password"
        #expect(test.wifi.calls == [join, FakeWifi.leaveCall, join])
    }

    @Test func `finishing waits until a running join is undone`() async throws {
        test.wifi.state.use { state in state.isJoiningBlocked = true }
        test.connect()
        try await waitUntil { !test.wifi.calls.isEmpty }
        test.connection.disconnect()
        #expect(test.connection.isActive)
        test.wifi.state.use { state in state.isJoiningBlocked = false }
        await test.connection.finish(timeout: .seconds(5))
        #expect(!test.connection.isActive)
        #expect(test.wifi.currentName == nil)
    }

    @Test func `finishing doesn't wait forever`() async throws {
        test.wifi.state.use { state in state.isJoiningBlocked = true }
        test.connect()
        try await waitUntil { !test.wifi.calls.isEmpty }
        await test.connection.finish(timeout: shortPatience)
        #expect(test.connection.isActive)
        test.wifi.state.use { state in state.isJoiningBlocked = false }
    }

    @Test func `reports a missing password`() async throws {
        let unknown = try #require(try await cameraWithoutPassword())
        test.connection.connect(to: unknown)
        try await waitUntil { test.connection.state == .failed(.noPassword) }
    }

    /// Saved in another store, whose passwords this connection doesn't have.
    private func cameraWithoutPassword() async throws -> SavedCamera? {
        let otherStore = emptyStore()
        try await otherStore.add(wifiName: otherWifiName, password: "password")
        return otherStore.cameras.first
    }

    private func askingUserToJoin(canUseLocation: Bool) -> ConnectionState {
        .waitingForUserToJoin(password: "password", canUseLocation: canUseLocation)
    }

    /// Finding the camera fails as long as there's a `problem`. Then its remote control is open.
    private func failWhile(
        _ problem: Locked<CameraError?>, patience: Duration = .seconds(40)
    ) {
        test.find(patience: patience) { [questions] in
            questions.use { count in count += 1 }
            if let error = problem.use({ problem in problem }) { throw error }
            return .remoteControl
        }
    }
}
