import Camera
import Foundation

/// Why nothing can be saved at the moment.
public enum SaveProblem: Error, Hashable, Sendable {
    /// For example because the Mac is full.
    case cannotSave
    case folderIsMissing
}

/// Saves photos to a folder. They only appear there once they're complete.
struct PhotoSaver: Sendable {
    /// Hidden in the Finder.
    private static let unfinishedPrefix = ".drossel-"
    private static let unfinishedSuffix = ".part"
    private static let fallbackName = "Photo.JPG"
    /// They separate folders, the second one in the Finder.
    private static let unsafeCharacters: Set<Character> = ["/", ":"]
    private static let safeCharacter: Character = "_"
    private static let hiddenPrefix = "."

    let camera: SonyCamera
    let folder: SaveFolder

    /// Also deletes what's left if the app didn't quit normally.
    func prepare() async throws(SaveProblem) {
        do {
            try createDefaultFolder()
            try deleteUnfinished()
        } catch {
            throw await findProblem()
        }
    }

    /// Returns the new file. Never replaces an existing one.
    func save(
        _ photo: PhotoFile, onProgress: @escaping @Sendable (_ received: Int64) -> Void
    ) async throws -> URL {
        let unfinishedName = Self.unfinishedPrefix + UUID().uuidString + Self.unfinishedSuffix
        let unfinished = folder.url.appending(path: unfinishedName)
        do {
            _ = try await camera.download(
                photo, onProgress: { received, _ in onProgress(received) },
                to: { try FileDestination(unfinished) })
            return try rename(unfinished, to: safeName(photo.saveName))
        } catch {
            delete(unfinished)
            throw error
        }
    }

    /// Why saving failed. Not on the main thread, because an external drive may answer slowly.
    func findProblem() async -> SaveProblem {
        FileManager.default.fileExists(atPath: folder.url.path) ? .cannotSave : .folderIsMissing
    }

    private func createDefaultFolder() throws {
        guard folder.isDefault else { return }
        try FileManager.default.createDirectory(at: folder.url, withIntermediateDirectories: true)
    }

    private func deleteUnfinished() throws {
        for name in try FileManager.default.contentsOfDirectory(atPath: folder.url.path)
        where name.hasPrefix(Self.unfinishedPrefix) && name.hasSuffix(Self.unfinishedSuffix) {
            delete(folder.url.appending(path: name))
        }
    }

    private func rename(_ unfinished: URL, to name: String) throws -> URL {
        let file = freeFile(name)
        do {
            try FileManager.default.moveItem(at: unfinished, to: file)
        } catch {
            throw CameraError.cannotSave(cause: error)
        }
        return file
    }

    /// Adds a number like the Finder if there's already such a file: `DSC00001 (1).JPG`.
    private func freeFile(_ name: String) -> URL {
        let original = folder.url.appending(path: name)
        let baseName = original.deletingPathExtension().lastPathComponent
        let ending = original.pathExtension.isEmpty ? "" : ".\(original.pathExtension)"
        var file = original
        var number = 0
        while FileManager.default.fileExists(atPath: file.path) {
            number += 1
            file = folder.url.appending(path: "\(baseName) (\(number))\(ending)")
        }
        return file
    }

    /// A name from the camera must not lead to another folder or hide the file.
    private func safeName(_ name: String) -> String {
        let characters = name.map { character in
            Self.unsafeCharacters.contains(character) ? Self.safeCharacter : character
        }
        let safe = String(characters)
        return safe.isEmpty || safe.hasPrefix(Self.hiddenPrefix) ? Self.fallbackName : safe
    }

    private func delete(_ unfinished: URL) {
        // May not exist. Otherwise, the next transfer tries again.
        try? FileManager.default.removeItem(at: unfinished)
    }
}
