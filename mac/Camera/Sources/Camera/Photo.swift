import Foundation

private let rawEnding = ".arw"

public struct Photo: Identifiable, Hashable, Sendable {
    /// The camera assigns new IDs every session.
    public let id: String
    /// For example `DSC00001.JPG`.
    public let name: String
    public let takenAt: CameraTime?
    /// Whether it was picked on the camera.
    public let isPicked: Bool
    /// Nil if the camera only offers reduced copies.
    public let original: PhotoFile?
    /// Reduced JPEG copies, smallest first.
    public let previews: [PhotoFile]

    public init(
        id: String, name: String, takenAt: CameraTime?, isPicked: Bool, original: PhotoFile?,
        previews: [PhotoFile]
    ) {
        self.id = id
        self.name = name
        self.takenAt = takenAt
        self.isPicked = isPicked
        self.original = original
        self.previews = previews
    }

    public var isRaw: Bool { isRawName(name) }

    /// Happens if the camera's send size is 2M. RAW files are never offered over Wi-Fi.
    public var isOriginalWithheld: Bool { original == nil && !isRaw }
}

public struct PhotoFile: Hashable, Sendable {
    public enum Kind: Comparable, Sendable {
        case thumbnail
        case small
        case large
        case original
    }

    public let url: URL
    /// The name on the card. Only save an original with it.
    public let saveName: String
    public let kind: Kind
    /// In bytes. Usually only known for originals.
    public let size: Int64?

    public init(url: URL, saveName: String, kind: Kind, size: Int64?) {
        self.url = url
        self.saveName = saveName
        self.kind = kind
        self.size = size
    }
}

func isRawName(_ name: String) -> Bool {
    name.lowercased().hasSuffix(rawEnding)
}
