import FakeCamera
import Foundation
import Testing

@testable import DrosselCore

private let pictures = URL(filePath: "/Users/someone/Pictures/Drossel")
private let documents = URL(filePath: "/Users/someone/Documents/Camera")

@MainActor
private final class FakeAccess: FolderAccess {
    /// Folders that aren't where they were.
    var moved: [URL: URL] = [:]
    var isDriveMissing = false
    var isOutdated = false
    private(set) var remembered: [URL] = []

    func remember(_ folder: URL) -> Data? {
        remembered.append(folder)
        return Data(folder.path.utf8)
    }

    func restore(_ bookmark: Data) -> RestoredFolder? {
        if isDriveMissing { return nil }
        let folder = URL(filePath: String(decoding: bookmark, as: UTF8.self))
        return RestoredFolder(url: moved[folder] ?? folder, isOutdated: isOutdated)
    }
}

@MainActor
struct SaveFoldersTests {
    private let defaults = emptyDefaults()
    private let access = FakeAccess()

    @Test func `starts with the Pictures folder`() {
        let folders = makeFolders()
        #expect(folders.current.name == "Pictures/Drossel")
        #expect(folders.all == [folders.current])
    }

    @Test func `remembers a chosen folder`() {
        makeFolders().add(documents)
        let restarted = makeFolders()
        #expect(restarted.current.name == "Documents/Camera")
        #expect(restarted.all.count == 2)
    }

    @Test func `lists a folder only once`() {
        let folders = makeFolders()
        folders.add(documents)
        folders.add(pictures)
        #expect(folders.current.isDefault)
        folders.add(documents)
        #expect(folders.all.count == 2)
        #expect(folders.current.url.path == documents.path)
    }

    @Test func `follows a moved folder`() {
        makeFolders().add(documents)
        access.moved[documents] = URL(filePath: "/Users/someone/Camera")
        #expect(makeFolders().current.name == "Camera")
    }

    @Test func `keeps a folder whose drive is missing`() {
        let drive = URL(filePath: "/Volumes/Drive/Photos")
        makeFolders().add(drive)
        access.isDriveMissing = true
        #expect(makeFolders().current.name == "/Volumes/Drive/Photos")
    }

    @Test func `renews access to a folder that's chosen again`() {
        let folders = makeFolders()
        folders.add(documents)
        folders.add(documents)
        #expect(access.remembered.count == 2)
        #expect(folders.all.count == 2)
    }

    @Test func `renews outdated access`() {
        makeFolders().add(documents)
        access.isOutdated = true
        #expect(makeFolders().current.name == "Documents/Camera")
        #expect(access.remembered.count == 2)
    }

    private func makeFolders() -> SaveFolders {
        SaveFolders(defaultUrl: pictures, defaults: defaults, access: access)
    }
}
