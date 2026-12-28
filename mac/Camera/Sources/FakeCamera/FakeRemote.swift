import Foundation
import RegexBuilder

/// A camera in remote control mode. Uses replies recorded from real cameras, with made-up pictures.
public final class FakeRemote: Sendable {
    public enum Model: String, Sendable {
        case a5100 = "a5100-remote"
        case a6400 = "a6400-remote"
    }

    /// Answers a function's nth call, starting at 1.
    public typealias Answer = @Sendable (_ attempt: Int) -> String

    /// What a test wants to be different.
    public struct Behavior: Sendable {
        /// Nil for a camera in Send to Smartphone mode.
        public var description: String?
        /// Can make the camera slow.
        public var beforeDescription: @Sendable () -> Void = {}
        public var answers: [String: Answer] = [:]
        /// Settings that it accepts without applying them.
        public var ignored: Set<String> = []
        /// Whether the reply to a function's nth call gets lost.
        public var loses: @Sendable (_ function: String, _ attempt: Int) -> Bool = { _, _ in false }
        public var liveView: @Sendable (PictureStream) -> Void = FakeRemote.sendPictures
        /// Drops every connection without a reply.
        public var isAsleep = false
    }

    private struct Requests {
        var functions: [String] = []
        var bodies: [String] = []
    }

    public static let ok = #"{"id":1,"result":[0]}"#
    public static let notAvailable = 1
    public static let noSuchVersion = 14
    public static let shootingFailed = 40400
    public static let stillShooting = 40403
    public static let picture = Data("picture".utf8)
    private static let pictureInterval = 0.02
    private static let descriptionPath = "/description.xml"
    private static let servicePath = "/sony/camera"
    private static let liveViewPath = "/live"
    private static let hostHeader = "host"

    public let behavior = Locked(Behavior())
    public let state: FakeRemoteState
    private let requests = Locked(Requests())
    private let server: HttpServer

    public init(_ model: Model) {
        let state = FakeRemoteState(model)
        self.state = state
        server = HttpServer { [behavior, requests] request in
            Self.answer(request, behavior, requests, state)
        }
        let recordedAddress = Regex {
            "http://\(recordedHost):"
            OneOrMore(.digit)
            "/"
        }
        let description = recording("\(model.rawValue)/description")
            .replacing(recordedAddress, with: address.absoluteString)
        behavior.use { behavior in behavior.description = description }
    }

    deinit { close() }

    public var address: URL { server.address }
    public var description: URL { address.appending(path: Self.descriptionPath) }

    /// Names of the called functions.
    public var calls: [String] { requests.use { requests in requests.functions } }
    /// Bodies of `calls`.
    public var bodies: [String] { requests.use { requests in requests.bodies } }

    public func count(_ function: String) -> Int {
        calls.count { call in call == function }
    }

    public func answer(_ function: String, _ answer: @escaping Answer) {
        behavior.use { behavior in behavior.answers[function] = answer }
    }

    public func lose(_ loses: @escaping @Sendable (_ function: String, _ attempt: Int) -> Bool) {
        behavior.use { behavior in behavior.loses = loses }
    }

    public func fallAsleep() {
        behavior.use { behavior in behavior.isAsleep = true }
    }

    public func close() {
        fallAsleep()
        server.stop()
    }

    public static func error(_ code: Int) -> String {
        #"{"id":1,"error":[\#(code),"Not Available Now"]}"#
    }

    /// Until the app hangs up.
    private static func sendPictures(_ stream: PictureStream) {
        while stream.picture(picture) { Thread.sleep(forTimeInterval: pictureInterval) }
    }

    private static func answer(
        _ request: HttpRequest, _ behavior: Locked<Behavior>, _ requests: Locked<Requests>,
        _ state: FakeRemoteState
    ) -> Reply? {
        let current = behavior.use { behavior in behavior }
        if current.isAsleep { return nil }
        switch request.path {
        case descriptionPath:
            current.beforeDescription()
            return current.description.map { text in Reply(text: text) } ?? .notFound
        case servicePath:
            let reply = answerCall(request, current, requests, state)
            return behavior.use { behavior in behavior.isAsleep } ? nil : reply
        case liveViewPath: return Reply(stream: current.liveView)
        default: return .notFound
        }
    }

    private static func answerCall(
        _ request: HttpRequest, _ behavior: Behavior, _ requests: Locked<Requests>,
        _ state: FakeRemoteState
    ) -> Reply? {
        guard let match = request.body.firstMatch(of: /"method":"(\w+)"/) else { return nil }
        let function = String(match.output.1)
        let attempt = requests.use { requests in
            requests.functions.append(function)
            requests.bodies.append(request.body)
            return requests.functions.count { call in call == function }
        }
        let liveViewLink = "http://\(request.headers[hostHeader] ?? "")\(liveViewPath)"
        let reply =
            function == CameraFunction.startLiveView && behavior.answers[function] == nil
            ? #"{"id":1,"result":["\#(liveViewLink)"]}"#
            : behavior.answers[function]?(attempt) ?? state.answer(function, request.body)
        let isApplied = reply == ok && !behavior.ignored.contains(function)
        if isApplied { state.apply(function, request.body) }
        return behavior.loses(function, attempt) ? nil : Reply(text: reply)
    }
}
