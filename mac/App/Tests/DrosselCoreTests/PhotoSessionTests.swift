import Camera
import FakeCamera
import Foundation
import Testing

@testable import DrosselCore

private let photoBytes = Data(repeating: 1, count: 1000)
private let blockCheckMicroseconds: UInt32 = 1000

@MainActor
final class PhotoSessionTests {
    private let fake = FakeCamera()
    private let session: PhotoSession
    private let folder: SaveFolder
    /// Holds up all photos from the camera.
    private let isBlocked = Locked(false)

    init() async throws {
        let url = FileManager.default.temporaryDirectory
            .appending(path: "drossel-\(UUID().uuidString)/Drossel")
        folder = SaveFolder(url: url, name: "Drossel", isDefault: true)
        let sonyCamera = SonyCamera(
            address: fake.address, timeout: .seconds(1), retryDelay: .milliseconds(1))
        session = PhotoSession(
            sonyCamera: sonyCamera,
            camera: SavedCamera(wifiName: testWifiName, color: .grey),
            savedPhotos: SavedPhotos(defaults: emptyDefaults()))
        list(["DSC1.JPG", "DSC2.JPG", "DSC3.JPG"])
        try await session.load(.wholeCard)
    }

    deinit {
        try? FileManager.default.removeItem(at: folder.url.deletingLastPathComponent())
    }

    @Test func `saves all photos and remembers them`() async throws {
        session.save(to: folder)
        try await waitUntil { session.footer == .saved }
        #expect(files == ["DSC1.JPG", "DSC2.JPG", "DSC3.JPG"])
        #expect(try Data(contentsOf: folder.url.appending(path: "DSC1.JPG")) == photoBytes)
        #expect(session.list.photosToSave.isEmpty)
        #expect(session.marks.values.allSatisfy { mark in mark == .saved })
        try FileManager.default.removeItem(at: folder.url.appending(path: "DSC2.JPG"))
        await session.list.refreshSaved()
        #expect(session.list.photosToSave.map(\.name) == ["DSC2.JPG"])
    }

    @Test func `never replaces a file`() async throws {
        let existing = folder.url.appending(path: "DSC1.JPG")
        try FileManager.default.createDirectory(
            at: folder.url, withIntermediateDirectories: true)
        try Data("mine".utf8).write(to: existing)
        session.list.selection = [id("DSC1.JPG")]
        session.save(to: folder)
        try await waitUntil { session.footer == .saved }
        #expect(files == ["DSC1 (1).JPG", "DSC1.JPG"])
        #expect(try Data(contentsOf: existing) == Data("mine".utf8))
    }

    @Test func `deletes unfinished files from last time, but nothing else`() async throws {
        try FileManager.default.createDirectory(
            at: folder.url, withIntermediateDirectories: true)
        for name in [".drossel-old.part", ".other.part"] {
            try Data().write(to: folder.url.appending(path: name))
        }
        session.list.selection = [id("DSC1.JPG")]
        session.save(to: folder)
        try await waitUntil { session.footer == .saved }
        #expect(files == [".other.part", "DSC1.JPG"])
    }

    @Test func `a failed photo doesn't stop the others and can be tried again`() async throws {
        fake.setPhoto("ORG_DSC2.JPG") { _ in Reply.notFound }
        session.save(to: folder)
        try await waitUntil { session.footer == .incomplete }
        #expect(files == ["DSC1.JPG", "DSC3.JPG"])
        #expect(session.marks[id("DSC2.JPG")] == .failed)
        offer("DSC2.JPG")
        session.saving.retry(to: folder)
        try await waitUntil { session.footer == .saved }
        #expect(files == ["DSC1.JPG", "DSC2.JPG", "DSC3.JPG"])
    }

    @Test func `an incomplete photo isn't kept`() async throws {
        fake.setPhoto("ORG_DSC1.JPG") { _ in Reply(body: photoBytes, sendOnly: 500) }
        session.list.selection = [id("DSC1.JPG")]
        session.save(to: folder)
        try await waitUntil { session.footer == .incomplete }
        #expect(files.isEmpty)
    }

    @Test func `cancelling leaves nothing unfinished`() async throws {
        block()
        session.save(to: folder)
        try await waitUntil { !fake.photoRequests.isEmpty }
        #expect(session.saving.isUnfinished)
        session.saving.stop()
        #expect(session.footer == .choosing)
        unblock()
        await session.saving.finish()
        #expect(files.isEmpty)
    }

    @Test func `goes on with the rest after reconnecting`() async throws {
        block()
        session.save(to: folder)
        try await waitUntil { !fake.photoRequests.isEmpty }
        session.lose(.disconnected)
        #expect(session.footer == .lost(.disconnected))
        #expect(session.saving.isUnfinished)
        unblock()
        await session.saving.finish()
        // The same photos with other IDs.
        list(["DSC3.JPG", "DSC1.JPG", "DSC2.JPG"])
        session.startReconnecting()
        try await session.load(.wholeCard)
        try await waitUntil { session.footer == .saved }
        #expect(files == ["DSC1.JPG", "DSC2.JPG", "DSC3.JPG"])
    }

    @Test func `waits for a camera that stops answering`() async throws {
        for name in ["DSC1.JPG", "DSC2.JPG", "DSC3.JPG"] {
            fake.setPhoto("ORG_\(name)") { [fake] _ in
                fake.close()
                return Reply(body: photoBytes, sendOnly: 0)
            }
        }
        session.save(to: folder)
        try await waitUntil { session.footer == .lost(.disconnected) }
        #expect(session.saving.transfer?.count(.waiting) == 3)
    }

    @Test func `stops if the folder is missing and goes on once it's back`() async throws {
        let drive = SaveFolder(url: folder.url, name: "Drive", isDefault: false)
        session.save(to: drive)
        try await waitUntil { session.footer == .stopped(.folderIsMissing) }
        try FileManager.default.createDirectory(at: drive.url, withIntermediateDirectories: true)
        session.saving.retry(to: drive)
        try await waitUntil { session.footer == .saved }
        #expect(files.count == 3)
    }

    @Test func `goes on in another folder after a problem`() async throws {
        let drive = SaveFolder(
            url: folder.url.appending(path: "Missing"), name: "Drive", isDefault: false)
        session.save(to: drive)
        try await waitUntil { session.footer == .stopped(.folderIsMissing) }
        session.saving.retry(to: folder)
        try await waitUntil { session.footer == .saved }
        #expect(files.count == 3)
    }

    @Test func `saves more photos after a finished transfer`() async throws {
        session.list.selection = [id("DSC1.JPG")]
        session.save(to: folder)
        try await waitUntil { session.footer == .saved }
        session.saving.dismiss()
        session.save(to: folder)
        try await waitUntil { session.footer == .saved }
        #expect(files == ["DSC1.JPG", "DSC2.JPG", "DSC3.JPG"])
    }

    @Test func `adds selected photos while others are being saved`() async throws {
        block()
        session.list.selection = [id("DSC1.JPG")]
        session.save(to: folder)
        try await waitUntil { !fake.photoRequests.isEmpty }
        session.list.selection = [id("DSC1.JPG"), id("DSC2.JPG")]
        #expect(session.photosToAdd.map(\.name) == ["DSC2.JPG"])
        session.save(to: folder)
        unblock()
        try await waitUntil { session.footer == .saved }
        #expect(files == ["DSC1.JPG", "DSC2.JPG"])
    }

    @Test func `says if the camera lists nothing any more after reconnecting`() async throws {
        block()
        session.save(to: folder)
        try await waitUntil { !fake.photoRequests.isEmpty }
        session.lose(.disconnected)
        unblock()
        await session.saving.finish()
        list([])
        session.startReconnecting()
        try await session.load(.wholeCard)
        try await waitUntil { session.footer == .incomplete }
        #expect(session.saving.transfer?.count(.missing) == 3)
    }

    @Test func `stops if it can't write`() async throws {
        // A file is where the folder should be.
        let parent = folder.url.deletingLastPathComponent()
        try FileManager.default.createDirectory(at: parent, withIntermediateDirectories: true)
        try Data().write(to: folder.url)
        session.save(to: folder)
        try await waitUntil { session.footer == .stopped(.cannotSave) }
    }

    @Test(arguments: ["../DSC1.JPG", ".DSC1.JPG"])
    func `a name from the camera can't leave or hide in the folder`(name: String) async throws {
        list([name])
        session.startReconnecting()
        try await session.load(.wholeCard)
        session.save(to: folder)
        try await waitUntil { session.footer == .saved }
        #expect(files == ["Photo.JPG"])
    }

    private func block() {
        isBlocked.use { isBlocked in isBlocked = true }
    }

    private func unblock() {
        isBlocked.use { isBlocked in isBlocked = false }
    }

    /// Names in the folder, including hidden files.
    private var files: [String] {
        let names = try? FileManager.default.contentsOfDirectory(atPath: folder.url.path)
        return (names ?? []).sorted()
    }

    private func id(_ name: String) -> Photo.ID {
        session.list.photos.first { photo in photo.name == name }?.id ?? ""
    }

    /// The IDs follow the order.
    private func list(_ names: [String]) {
        fake.fillFolder(
            FakeCamera.cardFolder, zip(1..., names).map { id, name in fake.photo("\(id)", name) })
        for name in names { offer(name) }
    }

    private func offer(_ name: String) {
        fake.setPhoto("ORG_\(name)") { [isBlocked] _ in
            while isBlocked.use({ isBlocked in isBlocked }) { usleep(blockCheckMicroseconds) }
            return Reply(body: photoBytes)
        }
    }
}
