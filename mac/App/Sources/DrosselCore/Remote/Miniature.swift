import Foundation

/// A preview and its picture, or nil if it's unreadable.
public struct DecodedPreview<Picture> {
    let preview: Data
    let picture: Picture?

    public init(preview: Data, picture: Picture?) {
        self.preview = preview
        self.picture = picture
    }
}

/// The last photo, ready to draw. While `isLoading`, the `picture` is of the photo before.
public struct Miniature<Picture> {
    public let picture: Picture?
    public let isLoading: Bool

    /// Nil without a photo, after a burst, or if the photo is unreadable. `decoded` may still be of
    /// the photo before.
    public init?(_ lastPhoto: LastPhoto?, decoded: DecodedPreview<Picture>?) {
        guard let lastPhoto, lastPhoto != .burst else { return nil }
        let isDecoded = decoded?.preview == lastPhoto.preview
        isLoading = lastPhoto.isLoading || !isDecoded
        picture = decoded?.picture
        let isUnreadable = !isLoading && picture == nil
        if isUnreadable { return nil }
    }

    public var loadedPicture: Picture? { isLoading ? nil : picture }
}
