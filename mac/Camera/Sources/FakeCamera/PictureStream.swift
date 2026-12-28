import Foundation

/// Sends live view pictures like a camera, or whatever else a test wants.
public struct PictureStream: Sendable {
    private static let packetStart: UInt8 = 0xFF
    private static let pictureKind: UInt8 = 1
    /// The picture's number and time, which the app doesn't need.
    private static let numberAndTimeBytes = 6
    private static let sizesStart = Data([0x24, 0x35, 0x68, 0x79])
    private static let sizesRestBytes = 120

    let client: Connection

    /// Returns false if the client has closed the connection.
    @discardableResult
    public func picture(_ jpeg: Data) -> Bool {
        packet(kind: Self.pictureKind, jpeg)
    }

    @discardableResult
    public func packet(kind: UInt8, _ content: Data, padding: UInt8 = 0) -> Bool {
        let size = UInt32(content.count) << UInt8.bitWidth | UInt32(padding)
        var packet = Data([Self.packetStart, kind])
        packet += Data(count: Self.numberAndTimeBytes) + Self.sizesStart
        packet += withUnsafeBytes(of: size.bigEndian) { bytes in Data(bytes) }
        packet += Data(count: Self.sizesRestBytes) + content + Data(count: Int(padding))
        return bytes(packet)
    }

    @discardableResult
    public func bytes(_ bytes: Data) -> Bool {
        client.write(bytes)
    }
}
