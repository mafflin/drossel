import AppKit
import Camera
import ImageIO

/// Loads photos for the grid, and keeps the recent ones in memory.
@MainActor
final class PhotoImages {
    private static let maxBytes = 200_000_000

    private let recentImages = NSCache<NSString, KeptImage>()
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
        guard let kept = try? await offMainThread({ KeptImage(jpeg: jpeg) }) else { return nil }
        recentImages.setObject(kept, forKey: photo.id as NSString, cost: kept.bytes)
        return kept.image
    }
}

/// Safe to pass between threads, because images never change.
private final class KeptImage: @unchecked Sendable {
    let image: CGImage

    var bytes: Int { image.bytesPerRow * image.height }

    /// Turns the photo the right way up. Nil if it's not a picture.
    init?(jpeg: Data) {
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
        ]
        guard let source = CGImageSourceCreateWithData(jpeg as CFData, nil),
            let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary)
        else { return nil }
        self.image = image
    }
}
