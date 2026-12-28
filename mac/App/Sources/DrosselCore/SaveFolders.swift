import Foundation
import Observation

/// A folder for saved photos.
public struct SaveFolder: Hashable, Identifiable, Sendable {
    public let url: URL
    /// For the user, for example `Pictures/Drossel`.
    public let name: String
    /// Only this one is created if it's missing.
    let isDefault: Bool

    public var id: URL { url }
}

/// Access to folders outside the sandbox.
@MainActor
public protocol FolderAccess {
    /// What `restore` needs after a restart. Nil if macOS refuses.
    func remember(_ folder: URL) -> Data?
    /// Nil if the folder is gone.
    func restore(_ bookmark: Data) -> RestoredFolder?
}

public struct RestoredFolder {
    /// Where it is now.
    let url: URL
    /// Whether macOS wants a new bookmark. This one may stop working.
    let isOutdated: Bool

    public init(url: URL, isOutdated: Bool) {
        self.url = url
        self.isOutdated = isOutdated
    }
}

/// The folders the user can save to, and the current one.
@MainActor
@Observable
public final class SaveFolders {
    private struct ChosenFolder: Codable {
        var path: String
        /// Nil if the app only has access until it quits.
        var bookmark: Data?
    }

    /// Nil for the default folder.
    private var currentPath: String?
    private var chosen: [ChosenFolder]

    private static let currentKey = "saveFolder"
    private static let chosenKey = "chosenSaveFolders"
    private static let pathSeparator = "/"
    private let defaultUrl: URL
    private let defaults: UserDefaults
    private let access: any FolderAccess

    /// `defaultUrl` is `Drossel` in the user's Pictures folder.
    public init(defaultUrl: URL, defaults: UserDefaults, access: any FolderAccess) {
        self.defaultUrl = defaultUrl
        self.defaults = defaults
        self.access = access
        currentPath = defaults.string(forKey: Self.currentKey)
        let saved = defaults.data(forKey: Self.chosenKey) ?? Data()
        chosen = (try? JSONDecoder().decode([ChosenFolder].self, from: saved)) ?? []
        restoreAccess()
    }

    /// The default folder comes first.
    public var all: [SaveFolder] {
        let chosenFolders = chosen.map { folder in
            makeFolder(URL(filePath: folder.path), isDefault: false)
        }
        return [makeFolder(defaultUrl, isDefault: true)] + chosenFolders
    }

    public var current: SaveFolder {
        all.first { folder in folder.url.path == currentPath } ?? all[0]
    }

    public func use(_ folder: SaveFolder) {
        currentPath = folder.isDefault ? nil : folder.url.path
        write()
    }

    /// For a folder from the Mac's folder dialog, which gives the app access.
    public func add(_ url: URL) {
        let isDefault = url.path == defaultUrl.path
        if !isDefault { remember(url) }
        currentPath = isDefault ? nil : url.path
        write()
    }

    /// Finds folders that were moved, or whose drive was missing.
    public func restoreAccess() {
        for index in chosen.indices {
            guard let bookmark = chosen[index].bookmark,
                let folder = access.restore(bookmark)
            else { continue }
            if chosen[index].path == currentPath { currentPath = folder.url.path }
            chosen[index].path = folder.url.path
            if folder.isOutdated { renewBookmark(at: index) }
        }
        write()
    }

    /// A folder that was deleted and created again needs a new bookmark, although it's known.
    private func remember(_ url: URL) {
        if let index = chosen.firstIndex(where: { folder in folder.path == url.path }) {
            renewBookmark(at: index)
        } else {
            chosen.append(ChosenFolder(path: url.path, bookmark: access.remember(url)))
        }
    }

    private func renewBookmark(at index: Int) {
        let newBookmark = access.remember(URL(filePath: chosen[index].path))
        if let newBookmark { chosen[index].bookmark = newBookmark }
    }

    private func makeFolder(_ url: URL, isDefault: Bool) -> SaveFolder {
        let homeFolder = defaultUrl.deletingLastPathComponent().deletingLastPathComponent()
        let home = homeFolder.path + Self.pathSeparator
        let isInHome = url.path.hasPrefix(home)
        let name = isInHome ? String(url.path.dropFirst(home.count)) : url.path
        return SaveFolder(url: url, name: name, isDefault: isDefault)
    }

    private func write() {
        defaults.set(currentPath, forKey: Self.currentKey)
        defaults.set(try? JSONEncoder().encode(chosen), forKey: Self.chosenKey)
    }
}
