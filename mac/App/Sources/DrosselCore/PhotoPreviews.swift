import Camera
import Foundation

/// Loads reduced copies of photos to show them.
struct PhotoPreviews: Sendable {
    /// Avoids requests for photos that are only scrolled past.
    private static let scrollPause: Duration = .milliseconds(100)

    let camera: SonyCamera
    /// So that listing and saving never wait for more than one preview.
    private let turns = Turns()

    init(camera: SonyCamera) {
        self.camera = camera
    }

    /// A JPEG, or nil if the camera has none. Real problems show up when saving.
    func load(_ photo: Photo) async -> Data? {
        guard let file = bestPreview(of: photo) else { return nil }
        do {
            try await Task.sleep(for: Self.scrollPause)
            return try await turns.wait {
                let bytes = MemoryDestination()
                // More attempts would hold up the other photos.
                _ = try await camera.download(file, attempts: 1, to: { bytes })
                return bytes.all
            }
        } catch {
            return nil
        }
    }

    /// The smallest one would be blurry on a Mac.
    private func bestPreview(of photo: Photo) -> PhotoFile? {
        photo.previews.first { file in file.kind == .small } ?? photo.previews.first
    }
}

/// Only one thread at a time uses it.
private final class MemoryDestination: PhotoDestination, @unchecked Sendable {
    private(set) var all = Data()

    func write(_ bytes: Data) {
        all.append(bytes)
    }

    func close() {}
}
