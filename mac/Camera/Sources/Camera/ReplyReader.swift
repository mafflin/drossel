import Foundation

#if canImport(FoundationNetworking)
    import FoundationNetworking  // Only for running the tests on Linux.
#endif

/// Takes a reply piece by piece. Never called from two threads at once.
///
/// Ends with either `finish` or `abandon`. If a function throws, the request is stopped.
protocol ReplyReader: AnyObject, Sendable {
    func start(_ response: HTTPURLResponse) throws
    func receive(_ bytes: Data) throws
    func finish() throws
    /// After any problem, including cancellation.
    func abandon()
}

extension HTTPURLResponse {
    private static let ok = 200

    func requireOk(_ subject: String) throws {
        if statusCode != Self.ok {
            throw CameraError.refused(subject: subject, httpStatus: statusCode)
        }
    }

    /// Nil if the camera doesn't say.
    var length: Int64? { expectedContentLength >= 0 ? expectedContentLength : nil }
}

/// Keeps a whole reply in memory.
final class WholeReplyReader: ReplyReader, @unchecked Sendable {
    /// Far more than any real reply has, even an original photo.
    private static let mostBytes = 100_000_000

    private let subject: String
    private(set) var bytes = Data()

    /// `subject` names the request in errors.
    init(subject: String) {
        self.subject = subject
    }

    func start(_ response: HTTPURLResponse) throws {
        try response.requireOk(subject)
    }

    func receive(_ bytes: Data) throws {
        self.bytes.append(bytes)
        if self.bytes.count > Self.mostBytes { throw CameraError.badReply(subject: subject) }
    }

    func finish() {}

    func abandon() {}
}
