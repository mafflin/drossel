import DrosselCore
import Foundation

/// Bookmarks are how macOS lets a sandboxed app open a chosen folder again after a restart.
@MainActor
final class FolderBookmarks: FolderAccess {
    /// Stays the same even if the app gets another name.
    private static let defaultFolderName = "Drossel"
    private static let trashNames: Set<String> = [".Trash", ".Trashes"]
    /// Access lasts until the app quits.
    private var opened: Set<URL> = []

    /// `Drossel` in the user's Pictures folder. The sandbox only has a link to that folder.
    static var picturesFolder: URL {
        URL.picturesDirectory.resolvingSymlinksInPath().appending(path: defaultFolderName)
    }

    func remember(_ folder: URL) -> Data? {
        try? folder.bookmarkData(options: .withSecurityScope)
    }

    func restore(_ bookmark: Data) -> RestoredFolder? {
        var isStale = false
        let folder = try? URL(
            resolvingBookmarkData: bookmark,
            options: [.withSecurityScope, .withoutUI, .withoutMounting],
            bookmarkDataIsStale: &isStale)
        guard let folder, !isInTrash(folder) else { return nil }
        let isNew = !opened.contains(folder)
        if isNew && folder.startAccessingSecurityScopedResource() { opened.insert(folder) }
        return RestoredFolder(url: folder, isOutdated: isStale)
    }

    /// Bookmarks follow a folder even there.
    private func isInTrash(_ folder: URL) -> Bool {
        !Self.trashNames.isDisjoint(with: folder.pathComponents)
    }
}
