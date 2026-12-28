import Foundation

struct HttpRequest: Sendable {
    let method: String
    let path: String
    /// With lowercase names.
    let headers: [String: String]
    let body: String
}

public struct Reply: Sendable {
    public static let ok = 200
    public static let notFound = Reply(status: 404)

    let status: Int
    let body: Data
    /// Drops the connection after this many bytes.
    let sendOnly: Int
    /// Goes on after the body until it returns.
    var stream: (@Sendable (PictureStream) -> Void)?

    /// For replies without an announced length.
    init(stream: @escaping @Sendable (PictureStream) -> Void) {
        self.init()
        self.stream = stream
    }

    public init(status: Int = Reply.ok, body: Data = Data(), sendOnly: Int? = nil) {
        self.status = status
        self.body = body
        self.sendOnly = sendOnly ?? body.count
    }

    public init(text: String) {
        self.init(body: Data(text.utf8))
    }
}

/// Answers one request per connection. Each has its own thread, so an answer may block.
final class HttpServer: Sendable {
    typealias Handler = @Sendable (HttpRequest) -> Reply?

    private static let pollMilliseconds: Int32 = 10
    private static let lineEnd = "\r\n"
    private static let endOfHead = Data((lineEnd + lineEnd).utf8)
    private static let lengthHeader = "Content-Length"

    let port: UInt16
    private let isStopping = Locked(false)
    private let isUnreachable = Locked(false)
    private let hasStopped = DispatchSemaphore(value: 0)

    /// If the handler returns nil, the connection is dropped without a reply.
    init(_ handler: @escaping Handler) {
        let listener = Listener()
        port = listener.port
        Thread.detachNewThread { [isStopping, isUnreachable, hasStopped] in
            while !isStopping.use({ isStopping in isStopping }) {
                guard let client = listener.accept(waitMilliseconds: Self.pollMilliseconds) else {
                    continue
                }
                let isDropped = isUnreachable.use { isUnreachable in isUnreachable }
                if isDropped { client.close() } else { Self.answerInBackground(client, handler) }
            }
            listener.close()
            hasStopped.signal()
        }
    }

    /// Only for this computer.
    var address: URL {
        guard let address = URL(string: "http://127.0.0.1:\(port)/") else {
            preconditionFailure("A port is always a valid part of an address")
        }
        return address
    }

    /// Drops all new connections. Keeps the port, which another test's server could get otherwise.
    func becomeUnreachable() {
        isUnreachable.use { isUnreachable in isUnreachable = true }
    }

    /// Frees the port.
    func stop() {
        let wasRunning = isStopping.use { isStopping in
            defer { isStopping = true }
            return !isStopping
        }
        if wasRunning { hasStopped.wait() }
    }

    private static func answerInBackground(_ client: Connection, _ handler: @escaping Handler) {
        Thread.detachNewThread { answer(client, handler) }
    }

    private static func answer(_ client: Connection, _ handler: Handler) {
        defer { client.close() }
        guard let request = readRequest(client), let reply = handler(request) else { return }
        var head = ["HTTP/1.1 \(reply.status) Fake", "Connection: close"]
        if reply.stream == nil { head.append("\(lengthHeader): \(reply.body.count)") }
        let headBytes = Data(head.joined(separator: lineEnd).utf8) + endOfHead
        client.write(headBytes + reply.body.prefix(reply.sendOnly))
        reply.stream?(PictureStream(client: client))
    }

    private static func readRequest(_ client: Connection) -> HttpRequest? {
        var received = Data()
        while received.range(of: endOfHead) == nil {
            guard let bytes = client.read() else { return nil }
            received += bytes
        }
        guard let end = received.range(of: endOfHead) else { return nil }
        let lines = String(decoding: received[..<end.lowerBound], as: UTF8.self)
            .components(separatedBy: lineEnd)
        let firstLine = lines[0].split(separator: " ")
        guard firstLine.count > 1 else { return nil }

        let headers = readHeaders(lines.dropFirst())
        var body = Data(received[end.upperBound...])
        let length = headers[lengthHeader.lowercased()].flatMap { digits in Int(digits) } ?? 0
        while body.count < length {
            guard let bytes = client.read() else { return nil }
            body += bytes
        }
        return HttpRequest(
            method: String(firstLine[0]), path: String(firstLine[1]), headers: headers,
            body: String(decoding: body, as: UTF8.self)
        )
    }

    private static func readHeaders(_ lines: ArraySlice<String>) -> [String: String] {
        var headers: [String: String] = [:]
        for line in lines {
            guard let colon = line.firstIndex(of: ":") else { continue }
            let value = line[line.index(after: colon)...]
            headers[line[..<colon].lowercased()] = value.trimmingCharacters(in: .whitespaces)
        }
        return headers
    }
}
