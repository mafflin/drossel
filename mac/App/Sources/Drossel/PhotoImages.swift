import AppKit
import Camera

/// Loads photos for the grid, and keeps the recent ones in memory.
@MainActor
final class PhotoImages {
    private static let maxBytes = 200_000_000

    private let recentImages = NSCache<NSString, DecodedJpeg>()
    private let loadJpeg: @MainActor (Photo) async -> Data?

    init(loadJpeg: @escaping @MainActor (Photo) async -> Data?) {
        self.loadJpeg = loadJpeg
        recentImages.totalCostLimit = Self.maxBytes
    }

    func recent(_ photo: Photo) -> CGImage? {
        recentImages.object(forKey: photo.id as NSString)?.image
    }

    /// Nil if the camera didn't send it.
    func load(_ photo: Photo) async -> CGImage? {
        guard let jpeg = await loadJpeg(photo) else { return nil }
        guard let kept = try? await offMainThread({ DecodedJpeg(jpeg) }) else { return nil }
        recentImages.setObject(kept, forKey: photo.id as NSString, cost: kept.bytes)
        return kept.image
    }
}
