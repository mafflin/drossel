import Foundation

#if canImport(FoundationNetworking)
    import FoundationNetworking  // Only for running the tests on Linux.
#endif

/// Sends the requests of `SonyRemote`.
struct RemoteCalls: Sendable {
    /// Of requests and replies.
    private enum Field {
        static let function = "method"
        static let arguments = "params"
        static let id = "id"
        static let version = "version"
        static let result = "result"
        static let error = "error"
    }

    static let firstVersion = "1.0"

    private static let closeAfterReply = "close"
    private static let unknownError = 0
    /// The camera repeats it in the reply. Not needed with one request per connection.
    private static let requestId = 1
    private static let contentType = "application/json; charset=utf-8"

    /// Where the camera takes requests.
    let address: URL
    let clients: RemoteClients
    let timing: RemoteTiming
    /// It's not known whether cameras can handle parallel requests.
    private let turns = Turns()

    init(address: URL, clients: RemoteClients, timing: RemoteTiming) {
        self.address = address
        self.clients = clients
        self.timing = timing
    }

    /// Only for requests that may arrive twice. Others get their turn between tries.
    func callRepeatedly(
        _ function: RemoteFunction, _ arguments: [JsonValue] = [], version: String = firstVersion
    ) async throws -> [JsonValue] {
        var failures = Failures()
        while true {
            do {
                return try await callQuickly(function, arguments, version: version)
            } catch let error as CameraError {
                // There's always a second try, even if the first took long to fail.
                if error.isDeclined || failures.haveLasted(timing.repeatTime) { throw error }
                failures.add()
            }
            try await Task.sleep(for: timing.retryDelay)
        }
    }

    @discardableResult
    func callQuickly(
        _ function: RemoteFunction, _ arguments: [JsonValue] = [], version: String = firstVersion
    ) async throws -> [JsonValue] {
        try await turns.wait { try await send(function, arguments, version, clients.quick) }
    }

    @discardableResult
    func call(_ function: RemoteFunction) async throws -> [JsonValue] {
        try await turns.wait { try await send(function, [], Self.firstVersion, clients.usual) }
    }

    /// For requests that must never arrive twice.
    func callOnce(_ function: RemoteFunction) async throws {
        _ = try await turns.wait {
            try await send(function, [], Self.firstVersion, clients.makeQuick())
        }
    }

    /// For starting videos and switching to them, which takes longer than other settings.
    func callForVideo(_ function: RemoteFunction, _ arguments: [JsonValue] = []) async throws {
        _ = try await turns.wait {
            try await send(function, arguments, Self.firstVersion, clients.makeForVideo())
        }
    }

    /// Holds up all other requests while shooting, which may only use `callPatiently`.
    func withoutOthers(
        _ shoot: @Sendable () async throws -> [JsonValue]
    ) async throws -> [JsonValue] {
        try await turns.wait(shoot)
    }

    /// Waits as long as an exposure may take. Only within `withoutOthers`.
    func callPatiently(_ function: RemoteFunction) async throws -> [JsonValue] {
        try await send(function, [], Self.firstVersion, clients.makePatient())
    }

    /// Doesn't wait for its turn, so it doesn't hold up other requests.
    func fetchFile(_ url: URL, subject: String) async throws -> Data {
        try await clients.usual.fetchBytes(Self.request(url), subject: subject)
    }

    private func send(
        _ function: RemoteFunction, _ arguments: [JsonValue], _ version: String,
        _ client: HttpClient
    ) async throws -> [JsonValue] {
        let body = JsonValue.object([
            Field.function: .text(function.rawValue),
            Field.arguments: .list(arguments),
            Field.id: .number(Self.requestId),
            Field.version: .text(version),
        ])
        let encoder = JSONEncoder()
        // Otherwise the order would change with every launch.
        encoder.outputFormatting = [.withoutEscapingSlashes, .sortedKeys]
        var request = Self.request(address)
        request.httpMethod = postMethod
        request.httpBody = try encoder.encode(body)
        request.setValue(Self.contentType, forHTTPHeaderField: HttpHeader.contentType)
        let reply = try await client.fetchText(request, subject: function.rawValue)
        return try readResult(reply, of: function)
    }

    private func readResult(_ reply: String, of function: RemoteFunction) throws -> [JsonValue] {
        let json = try? JSONDecoder().decode(JsonValue.self, from: Data(reply.utf8))
        if let error = json?[Field.error], case .list(let details) = error {
            let code = details.first?.asNumber ?? Self.unknownError
            throw CameraError.declined(subject: function.rawValue, code: code)
        }
        guard let json, case .list(let result) = json[Field.result] else {
            throw CameraError.badReply(subject: function.rawValue)
        }
        return result
    }

    /// Asks the camera to close the connection afterwards.
    static func request(_ address: URL) -> URLRequest {
        var request = URLRequest(url: address)
        request.setValue(closeAfterReply, forHTTPHeaderField: HttpHeader.connection)
        return request
    }
}

extension CameraError {
    public var isDeclined: Bool {
        if case .declined = self { true } else { false }
    }
}
