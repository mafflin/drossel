import Foundation

#if canImport(FoundationNetworking)
    import FoundationNetworking  // Only for running the tests on Linux.
#endif

/// Finds the JPEGs in the live view's stream.
///
/// Each packet has 8 bytes with its kind, 128 with the sizes, the content, and padding.
final class LiveViewReader: ReplyReader, @unchecked Sendable {
    private struct Packet {
        let kind: UInt8
        let content: Data
    }

    private static let headBytes = 136
    private static let packetStart: UInt8 = 0xFF
    private static let kindPlace = 1
    private static let sizesStart: [UInt8] = [0x24, 0x35, 0x68, 0x79]
    private static let sizesStartPlace = 8
    /// Three bytes, followed by one with the size of the padding.
    private static let contentSizePlace = 12
    private static let paddingSizePlace = 15
    private static let pictureKind: UInt8 = 1
    /// For errors.
    private static let streamSubject = "live view"
    private static let packetSubject = "live view packet"

    private(set) var hasPictures = false
    private var unread = Data()
    private let onPicture: @Sendable (Data) -> Void

    init(onPicture: @escaping @Sendable (Data) -> Void) {
        self.onPicture = onPicture
    }

    func start(_ response: HTTPURLResponse) throws {
        try response.requireOk(Self.streamSubject)
    }

    func receive(_ bytes: Data) throws {
        unread.append(bytes)
        while let packet = try nextPacket() {
            // Others describe the picture, like focus frames.
            let isPicture = packet.kind == Self.pictureKind && !packet.content.isEmpty
            if isPicture { report(packet.content) }
        }
    }

    func finish() {}

    func abandon() {}

    private func report(_ picture: Data) {
        hasPictures = true
        onPicture(picture)
    }

    /// Nil until all of it has arrived.
    private func nextPacket() throws -> Packet? {
        guard unread.count >= Self.headBytes else { return nil }
        let head = [UInt8](unread.prefix(Self.headBytes))
        let sizesStart = head[Self.sizesStartPlace..<Self.contentSizePlace]
        guard head[0] == Self.packetStart, sizesStart.elementsEqual(Self.sizesStart) else {
            throw CameraError.badReply(subject: Self.packetSubject)
        }
        let contentBytes = head[Self.contentSizePlace..<Self.paddingSizePlace]
            .reduce(0) { size, byte in size << UInt8.bitWidth | Int(byte) }
        let packetBytes = Self.headBytes + contentBytes + Int(head[Self.paddingSizePlace])
        guard unread.count >= packetBytes else { return nil }
        let content = Data(unread.dropFirst(Self.headBytes).prefix(contentBytes))
        // A copy, so that the read part doesn't stay in memory.
        unread = Data(unread.dropFirst(packetBytes))
        return Packet(kind: head[Self.kindPlace], content: content)
    }
}
