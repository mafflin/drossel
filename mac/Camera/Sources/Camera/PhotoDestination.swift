import Foundation

/// Where a downloaded photo goes. Always closed exactly once.
public protocol PhotoDestination: AnyObject {
    func write(_ bytes: Data) throws
    func close() throws
}

/// A new file. Replaces an existing one.
public final class FileDestination: PhotoDestination {
    private let handle: FileHandle

    public init(_ file: URL) throws {
        try Data().write(to: file)
        handle = try FileHandle(forWritingTo: file)
    }

    public func write(_ bytes: Data) throws {
        try handle.write(contentsOf: bytes)
    }

    public func close() throws {
        try handle.close()
    }
}
