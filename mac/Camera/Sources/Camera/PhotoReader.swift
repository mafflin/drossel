import Foundation

#if canImport(FoundationNetworking)
    import FoundationNetworking  // Only for running the tests on Linux.
#endif

/// What a download needs from its caller.
struct DownloadSteps: Sendable {
    let open: @Sendable () throws -> any PhotoDestination
    let onProgress: @Sendable (_ received: Int64, _ total: Int64?) -> Void
}

/// The connection ended well, but the photo has the wrong size.
struct WrongSize: Error {
    let received: Int64
    let expected: Int64
}

/// Saves a photo while it arrives.
final class PhotoReader: ReplyReader, @unchecked Sendable {
    private let file: PhotoFile
    private let steps: DownloadSteps
    private var destination: (any PhotoDestination)?
    private var total: Int64?
    private(set) var received: Int64 = 0

    init(_ file: PhotoFile, _ steps: DownloadSteps) {
        self.file = file
        self.steps = steps
    }

    func start(_ response: HTTPURLResponse) throws {
        try response.requireOk(file.saveName)
        total = response.length ?? file.size
        destination = try saving { try steps.open() }
    }

    func receive(_ bytes: Data) throws {
        try saving { try destination?.write(bytes) }
        received += Int64(bytes.count)
        steps.onProgress(received, total)
    }

    func finish() throws {
        // Some storage only reports that it's full when closing.
        try saving { try close() }
        let expected = file.size ?? total ?? received
        if received == 0 || received != expected {
            throw WrongSize(received: received, expected: expected)
        }
    }

    func abandon() {
        // The first problem is the one worth reporting.
        try? close()
    }

    private func close() throws {
        let closing = destination
        destination = nil
        try closing?.close()
    }

    /// Tells storage problems from connection problems.
    private func saving<Value>(_ step: () throws -> Value) throws -> Value {
        do {
            return try step()
        } catch {
            throw CameraError.cannotSave(cause: error)
        }
    }
}
