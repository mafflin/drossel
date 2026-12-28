import Foundation

/// For errors.
let listingSubject = "folder listing"
private let contentsSubject = "folder contents"

private enum Tag {
    /// A second XML document, escaped.
    static let contents = "Result"
    static let returned = "NumberReturned"
    static let total = "TotalMatches"
    static let folder = "container"
    static let file = "item"
    static let title = "title"
    static let kind = "class"
    static let date = "date"
    static let link = "res"
}

private enum Attribute {
    static let id = "id"
    static let protocolInfo = "protocolInfo"
    static let size = "size"
}

/// Part of the kind of a video.
private let videoKind = "videoItem"

/// More than fit on a card. Adding up higher numbers could crash the app.
private let mostEntries = 10_000_000
private let largestFile: Int64 = 1_000_000_000_000

/// Year, month and day.
private let dateParts = 3

private let dateSeparator: Character = "-"

/// They could lead to another folder.
private let unsafeScalars: Set<Unicode.Scalar> = ["/", "\\"]
/// Replaces what can't be in a file name.
private let safeCharacter: Character = "_"

private let imagePrefix = "image/"
private let jpeg = "image/jpeg"
/// Its place in `protocolInfo`, such as `http-get:*:image/jpeg:*`.
private let mimeTypePart = 2
private let partSeparator: Character = ":"
/// By their mark in `protocolInfo`.
private let previewKinds: [String: PhotoFile.Kind] = [
    "JPEG_TN": .thumbnail, "JPEG_SM": .small, "JPEG_LRG": .large,
]

/// The a5100 and a6400 have one for each day, named like `2025-1-4`.
struct Folder {
    let id: String
    let day: CameraDay?
}

struct BrowsePage {
    let folders: [Folder]
    let photos: [Photo]
    /// How many entries the camera sent, including those that aren't photos.
    let returned: Int
    let total: Int
}

/// What to know about a listing to read its photos.
struct ListingContext {
    let cameraHost: String?
    let isPicked: Bool
}

func parseBrowsePage(_ xml: String, _ context: ListingContext) throws -> BrowsePage {
    let reply = try parseXml(xml, subject: listingSubject)
    let entries = try reply.text(of: Tag.contents).map { text in
        try parseXml(text, subject: contentsSubject).children
    }
    let folders = entries?.filter { entry in entry.name == Tag.folder } ?? []
    let files = entries?.filter { entry in entry.name == Tag.file } ?? []
    let returned = reply.number(of: Tag.returned) ?? entries?.count ?? 0
    return BrowsePage(
        folders: folders.compactMap(parseFolder),
        photos: files.compactMap { file in parsePhoto(file, context) },
        returned: returned,
        total: reply.number(of: Tag.total) ?? returned
    )
}

extension XmlElement {
    /// Nil for an impossible number of entries.
    fileprivate func number(of name: String) -> Int? {
        let number = text(of: name).flatMap { digits in Int(digits) }
        return number.flatMap { number in (0...mostEntries).contains(number) ? number : nil }
    }
}

private func parseFolder(_ container: XmlElement) -> Folder? {
    guard let id = container.attribute(Attribute.id) else { return nil }
    return Folder(id: id, day: container.text(of: Tag.title).flatMap(parseDay))
}

private func parseDay(_ title: String) -> CameraDay? {
    let numbers = title.split(separator: dateSeparator).compactMap { part in Int(part) }
    guard numbers.count == dateParts else { return nil }
    return CameraDay(year: numbers[0], month: numbers[1], day: numbers[2])
}

/// Nil for anything else, such as a video.
private func parsePhoto(_ item: XmlElement, _ context: ListingContext) -> Photo? {
    guard let id = item.attribute(Attribute.id), let title = item.text(of: Tag.title)
    else { return nil }
    let isVideo = item.text(of: Tag.kind)?.contains(videoKind) == true
    if isVideo { return nil }

    let name = safeFileName(title)
    let files = item.all(Tag.link).compactMap { link in parseFile(link, name, context) }
    if files.isEmpty { return nil }
    let originals = files.filter { file in file.kind == .original }
    let previews = files.filter { file in file.kind != .original }
    return Photo(
        id: id,
        name: name,
        takenAt: item.text(of: Tag.date).flatMap { text in CameraTime(text) },
        isPicked: context.isPicked,
        original: originals.max { first, second in (first.size ?? 0) < (second.size ?? 0) },
        previews: previews.sorted { first, second in first.kind < second.kind }
    )
}

/// The name becomes part of a file path on the Mac.
private func safeFileName(_ title: String) -> String {
    let scalars = title.unicodeScalars.map { scalar -> Character in
        let isUnsafe =
            unsafeScalars.contains(scalar) || scalar.properties.generalCategory == .control
        return isUnsafe ? safeCharacter : Character(scalar)
    }
    return String(scalars)
}

private func parseFile(_ link: XmlElement, _ name: String, _ context: ListingContext) -> PhotoFile?
{
    // Never follow a link to anywhere but the camera.
    guard let url = cameraUrl(link.text, hosts: [context.cameraHost]) else { return nil }
    let protocolInfo = link.attribute(Attribute.protocolInfo) ?? ""
    let parts = protocolInfo.split(separator: partSeparator, omittingEmptySubsequences: false)
    guard parts.count > mimeTypePart, parts[mimeTypePart].hasPrefix(imagePrefix) else { return nil }

    let size = link.attribute(Attribute.size).flatMap { digits in Int64(digits) }
    return PhotoFile(
        url: url,
        saveName: name,
        kind: kind(protocolInfo, isJpegOfRaw: isRawName(name) && parts[mimeTypePart] == jpeg),
        size: size.flatMap { bytes in (1...largestFile).contains(bytes) ? bytes : nil }
    )
}

private func kind(_ protocolInfo: String, isJpegOfRaw: Bool) -> PhotoFile.Kind {
    let preview = previewKinds.first { mark, _ in protocolInfo.contains(mark) }
    // A RAW photo's JPEG is never the original.
    return preview?.value ?? (isJpegOfRaw ? .large : .original)
}
