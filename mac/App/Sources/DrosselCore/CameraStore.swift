import Foundation
import Observation

/// The user's cameras, in the order they chose. New ones go last.
@MainActor
@Observable
public final class CameraStore {
    public private(set) var cameras: [SavedCamera]
    @ObservationIgnored public var onWifiNameChange:
        (_ oldName: String, _ newName: String) -> Void = {
            _, _ in
        }

    /// Changing it would lose the user's cameras.
    private static let key = "cameras"
    private let defaults: UserDefaults
    private let passwords: any PasswordStore

    public init(defaults: UserDefaults, passwords: any PasswordStore) {
        self.defaults = defaults
        self.passwords = passwords
        let saved = defaults.data(forKey: Self.key) ?? Data()
        cameras = (try? JSONDecoder().decode([SavedCamera].self, from: saved)) ?? []
    }

    public func password(for camera: SavedCamera) async throws -> String {
        try await passwords.password(for: camera.wifiName)
    }

    /// If there's already a camera with this Wi-Fi name, only its password changes.
    public func add(wifiName: String, password: String) async throws {
        try await passwords.save(password, for: wifiName)
        if cameras.contains(where: { camera in camera.wifiName == wifiName }) { return }
        cameras.append(SavedCamera(wifiName: wifiName, color: .next(after: cameras)))
        write()
    }

    /// Keeps the camera's name, color and place.
    public func change(_ camera: SavedCamera, wifiName: String, password: String) async throws {
        try await passwords.save(password, for: wifiName)
        if wifiName == camera.wifiName { return }
        cameras.removeAll { other in other.wifiName == wifiName }
        update(camera) { changed in changed.wifiName = wifiName }
        onWifiNameChange(camera.wifiName, wifiName)
        try? await passwords.delete(for: camera.wifiName)  // The new one works without it.
    }

    /// Puts a camera at another's place. The ones in between make room.
    public func move(_ id: SavedCamera.ID, toPlaceOf otherId: SavedCamera.ID) {
        guard let start = cameras.firstIndex(where: { camera in camera.id == id }),
            let end = cameras.firstIndex(where: { camera in camera.id == otherId }), start != end
        else { return }
        cameras.insert(cameras.remove(at: start), at: end)
        write()
    }

    /// The camera that many places after this one, or nil.
    public func neighbor(of camera: SavedCamera, by places: Int) -> SavedCamera? {
        guard let index = cameras.firstIndex(of: camera) else { return nil }
        return cameras.indices.contains(index + places) ? cameras[index + places] : nil
    }

    public func rename(_ camera: SavedCamera, to name: String) {
        update(camera) { changed in changed.rename(name) }
    }

    public func setColor(_ color: CameraColor, of camera: SavedCamera) {
        update(camera) { changed in changed.color = color }
    }

    func markUsed(_ camera: SavedCamera) {
        update(camera) { changed in changed.lastUsed = .now }
    }

    public func forget(_ camera: SavedCamera) async {
        cameras.removeAll { other in other.id == camera.id }
        write()
        try? await passwords.delete(for: camera.wifiName)  // The camera disappears either way.
    }

    private func update(_ camera: SavedCamera, _ edit: (inout SavedCamera) -> Void) {
        guard let index = cameras.firstIndex(where: { other in other.id == camera.id }) else {
            return
        }
        edit(&cameras[index])
        write()
    }

    private func write() {
        defaults.set(try? JSONEncoder().encode(cameras), forKey: Self.key)
    }
}
