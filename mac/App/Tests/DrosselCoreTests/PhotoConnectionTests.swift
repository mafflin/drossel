import FakeCamera
import Foundation
import Testing

@testable import DrosselCore

/// Listing photos, losing the camera and disconnecting.
@MainActor
struct PhotoConnectionTests {
    private let test: TestConnection
    /// Saving to it stops at once, and leaves the photos waiting.
    private let missingFolder = SaveFolder(
        url: URL(filePath: "/missing/folder"), name: "Drive", isDefault: false)

    init() async throws {
        test = try await TestConnection()
    }

    @Test func `notices that the camera is gone`() async throws {
        try await test.connectAndListCard()
        test.wifi.disconnect()
        try await waitUntil { test.footer == .lost(.disconnected) }
        #expect(test.photos?.photos.count == FakeCamera.a5100CardPhotos)
    }

    @Test func `reconnects and keeps what the user chose`() async throws {
        test.photoServer.fillFolder(
            FakeCamera.cardFolder, [test.photoServer.photo("1", "DSC1.JPG")])
        test.connect()
        try await waitUntil { test.photos?.isComplete == true }
        test.photos?.selection = ["1"]
        test.wifi.disconnect()
        try await waitUntil { test.footer == .lost(.disconnected) }
        // The camera assigns new IDs.
        test.photoServer.fillFolder(
            FakeCamera.cardFolder,
            [test.photoServer.photo("1", "DSC2.JPG"), test.photoServer.photo("2", "DSC1.JPG")])
        test.connection.reconnect()
        #expect(test.footer == .reconnecting)
        try await waitUntil { test.footer == .choosing }
        #expect(test.photos?.photos.count == 2)
        #expect(test.photos?.selection == ["2"])
    }

    @Test func `keeps the photos if reconnecting fails`() async throws {
        try await test.connectAndListCard()
        test.wifi.disconnect()
        test.wifi.state.use { state in state.joinProblem = .isMissing }
        try await waitUntil { test.footer == .lost(.disconnected) }
        test.connection.reconnect()
        try await waitUntil { test.footer == .lost(.cameraIsMissing) }
        #expect(test.photos?.photos.count == FakeCamera.a5100CardPhotos)
    }

    @Test func `keeps the photos so far if the camera is gone while listing them`() async throws {
        let entries = (1...500).map { number in
            test.photoServer.photo("\(number)", "DSC\(number).JPG")
        }
        test.photoServer.fillFolder(FakeCamera.cardFolder, entries, cap: 1)
        test.connect()
        try await waitUntil { test.photos?.photos.isEmpty == false }
        test.photoServer.close()
        try await waitUntil { test.footer == .lost(.disconnected) }
        #expect(test.photos?.photos.isEmpty == false)
        #expect(test.photos?.isComplete == false)
    }

    @Test func `says if the camera doesn't answer when asked for its photos`() async throws {
        // Falls asleep right after saying that nothing is picked.
        test.photoServer.setFolder(FakeCamera.pickedFolder) {
            [photoServer = test.photoServer] _, _ in
            photoServer.close()
            return "<nothing/>"
        }
        test.connect()
        try await waitUntil { test.connection.state == .failed(.noAnswer) }
    }

    @Test func `asks for photos if the remote control is open instead`() async throws {
        try await test.connectAndListCard()
        test.connection.photoSession?.save(to: missingFolder)
        try await waitUntil { test.footer == .stopped(.folderIsMissing) }
        openRemoteControl()
        test.connection.reconnect()
        try await waitUntil { test.footer == .lost(.remoteControlIsOpen) }
    }

    @Test func `opens the remote control after reconnecting if no photos wait`() async throws {
        try await test.connectAndListCard()
        openRemoteControl()
        test.connection.reconnect()
        try await waitUntil { test.isControlled }
        #expect(test.connection.photoSession == nil)
    }

    @Test func `disconnecting closes Send to Smartphone and leaves the Wi-Fi`() async throws {
        try await test.connectAndListCard()
        #expect(test.connection.photoSession?.mustAskToDisconnect == true)
        test.connection.disconnect()
        #expect(test.connection.camera == nil)
        try await test.waitUntilLeft()
        #expect(test.hasClosedCamera)
    }

    @Test func `Send to Smartphone also closes if the user connects again at once`() async throws {
        try await test.connectAndListCard()
        test.connection.disconnect()
        test.connect()
        try await waitUntil { test.wifi.calls.contains(FakeWifi.leaveCall) }
        #expect(test.hasClosedCamera)
    }

    @Test func `Send to Smartphone stays open if picked photos aren't saved`() async throws {
        try await test.connectAndListPicked()
        #expect(test.connection.photoSession?.mustAskToDisconnect == false)
        test.connection.disconnect()
        try await test.waitUntilLeft()
        #expect(!test.hasClosedCamera)
    }

    @Test func `Send to Smartphone closes once all picked photos are saved`() async throws {
        try await test.connectAndListPicked()
        let photo = try #require(test.photos?.photos.first)
        test.photos?.markSaved(photo)
        test.connection.disconnect()
        try await test.waitUntilLeft()
        #expect(test.hasClosedCamera)
    }

    @Test func `quitting keeps Send to Smartphone open`() async throws {
        try await test.connectAndListCard()
        await test.connection.finish(timeout: .seconds(5))
        #expect(test.wifi.calls.last == FakeWifi.leaveCall)
        #expect(!test.hasClosedCamera)
    }

    @Test func `offers the whole card if only videos are picked`() async throws {
        let video = test.photoServer.photo("9", "C0001.MP4", type: "videoItem")
        test.photoServer.playA5100Card()
        test.photoServer.fillFolder(FakeCamera.pickedFolder, [video])
        test.connect()
        try await waitUntil { test.photos?.emptyReason == .nothingPicked }
        #expect(test.photos?.canBrowseAll == true)
        #expect(!test.isLastUsedKnown)
        test.connection.photoSession?.browseAll()
        try await waitUntil { test.photos?.isComplete == true }
        #expect(test.photos?.photos.count == FakeCamera.a5100CardPhotos)
        #expect(test.photos?.selection.isEmpty == true)
    }

    @Test func `reports an unreadable reply without waiting`() async throws {
        test.photoServer.setFolder(FakeCamera.cardFolder) { _, _ in "garbage" }
        test.connect()
        try await waitUntil { test.connection.state == .failed(.badReply) }
    }

    private func openRemoteControl() {
        test.photoServer.close()
        test.remoteServer.playA5100Remote()
    }
}
