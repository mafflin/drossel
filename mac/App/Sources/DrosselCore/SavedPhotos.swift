import Camera
import Foundation

/// Remembers which photos this app saved, in any folder.
@MainActor
public final class SavedPhotos {
    /// Changing it would make the app forget them.
    private static let key = "savedPhotos"
    private let defaults: UserDefaults
    /// Paths of the files.
    private var paths: [String: String]

    public init(defaults: UserDefaults) {
        self.defaults = defaults
        paths = defaults.dictionary(forKey: Self.key) as? [String: String] ?? [:]
    }

    /// The photos that were saved and are still on the Mac.
    func find(among photos: [Photo], of camera: SavedCamera) async -> Set<Photo.ID> {
        var pathsById: [Photo.ID: String] = [:]
        for photo in photos { pathsById[photo.id] = paths[key(camera, photo)] }
        return await Self.existing(pathsById)
    }

    func add(_ photo: Photo, of camera: SavedCamera, at file: URL) {
        // An older photo there is gone, or this one couldn't have the name.
        paths = paths.filter { _, path in path != file.path }
        paths[key(camera, photo)] = file.path
        defaults.set(paths, forKey: Self.key)
    }

    /// Goes on with the same photos after a camera got another Wi-Fi name.
    public func moveAll(from oldWifiName: String, to newWifiName: String) {
        let oldPrefix = prefix(oldWifiName)
        for (key, path) in paths where key.hasPrefix(oldPrefix) {
            paths[key] = nil
            paths[prefix(newWifiName) + key.dropFirst(oldPrefix.count)] = path
        }
        defaults.set(paths, forKey: Self.key)
    }

    /// Not on the main thread, because an external drive may have to wake up first.
    private nonisolated static func existing(_ paths: [Photo.ID: String]) async -> Set<Photo.ID> {
        Set(paths.filter { _, path in FileManager.default.fileExists(atPath: path) }.keys)
    }

    private func key(_ camera: SavedCamera, _ photo: Photo) -> String {
        prefix(camera.wifiName) + photo.key
    }

    private func prefix(_ wifiName: String) -> String {
        wifiName + keySeparator
    }
}
