import Foundation
import ImageIO

/// Safe to pass between threads, because images never change.
final class DecodedJpeg: @unchecked Sendable {
    let image: CGImage

    var bytes: Int { image.bytesPerRow * image.height }

    /// Turns the photo the right way up. Nil if it's not a picture. `longestSide` is in pixels, and
    /// nil keeps the photo's own size.
    init?(_ jpeg: Data, longestSide: Int? = nil) {
        var options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
        ]
        options[kCGImageSourceThumbnailMaxPixelSize] = longestSide
        guard let source = CGImageSourceCreateWithData(jpeg as CFData, nil),
            let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary)
        else { return nil }
        self.image = image
    }
}
