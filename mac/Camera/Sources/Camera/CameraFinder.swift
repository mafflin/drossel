import Foundation

/// What's open on the camera.
public enum FoundCamera: Sendable {
    /// Send to Smartphone, with Select on This Device.
    case pickedPhotos
    /// Send to Smartphone, with Select on Smartphone.
    case allPhotos
    case remoteControl
}

/// Finds out what's open on the camera.
///
/// The Mac must already be on the camera's Wi-Fi.
public struct CameraFinder: Sendable {
    private let camera: SonyCamera
    private let remoteFinder: RemoteFinder

    public init(
        camera: SonyCamera = SonyCamera(),
        remoteDescriptions: [URL] = SonyRemote.defaultDescriptions,
        timing: RemoteTiming = RemoteTiming()
    ) {
        self.camera = camera
        remoteFinder = RemoteFinder(
            descriptions: remoteDescriptions, client: HttpClient(timeout: timing.quickTimeout))
    }

    /// Throws `CameraError.unreachable` if the camera isn't answering.
    public func find() async throws -> FoundCamera {
        if try await isInRemoteControl() { return .remoteControl }
        return try await camera.hasPickedFiles() ? .pickedPhotos : .allPhotos
    }

    private func isInRemoteControl() async throws -> Bool {
        if let hasRemoteControl = try await askForRemoteControl() { return hasRemoteControl }
        return try await isRemoteControlOpen()
    }

    /// Nil if the camera doesn't say.
    private func askForRemoteControl() async throws -> Bool? {
        do {
            return try await camera.hasRemoteControl()
        } catch CameraError.unreachable {
            return nil  // The a5100 closes the address for photos in remote control mode.
        }
    }

    private func isRemoteControlOpen() async throws -> Bool {
        do {
            _ = try await remoteFinder.find()
            return true
        } catch CameraError.notInRemoteMode {
            return false
        }
    }
}
