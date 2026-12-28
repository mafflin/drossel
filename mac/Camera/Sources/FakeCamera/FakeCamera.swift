import Foundation

/// Serves photos from a second port, like a real camera. Refuses what a test hasn't set up.
public final class FakeCamera: Sendable {
    /// Answers a Browse call, given the start index and count.
    public typealias Listing = @Sendable (_ start: Int, _ count: Int) -> String
    /// Answers the nth request for a photo, starting at 1.
    public typealias PhotoReply = @Sendable (_ attempt: Int) -> Reply

    private struct Content {
        /// Description files by path.
        var files: [String: String] = [:]
        var folders: [String: Listing] = [:]
        var photos: [String: PhotoReply] = [:]
        var acceptsPush = true
        /// How many of the next listings get no reply.
        var lostListings = 0
    }

    private static let getMethod = "GET"
    private static let actionHeader = "soapaction"
    /// Its header has quotes around it.
    private static let browseEnd = "#Browse\""
    private static let unknownFolderStatus = 500

    private struct Requests {
        var soapActions: [String] = []
        var soapBodies: [String] = []
        var photos: [String] = []
    }

    private let content = Locked(Content())
    private let requests = Locked(Requests())
    private let control: HttpServer
    private let media: HttpServer

    public init() {
        control = HttpServer { [content, requests] request in
            Self.answerControl(request, content, requests)
        }
        media = HttpServer { [content, requests] request in
            Self.answerMedia(request, content, requests)
        }
    }

    deinit {
        control.stop()
        media.stop()
    }

    public var address: URL { control.address }
    /// Without a slash at the end.
    public var mediaAddress: String { String(media.address.absoluteString.dropLast()) }

    public var soapActions: [String] { requests.use { requests in requests.soapActions } }
    public var soapBodies: [String] { requests.use { requests in requests.soapBodies } }
    public var photoRequests: [String] { requests.use { requests in requests.photos } }

    public func setFile(_ path: String, _ text: String) {
        content.use { content in content.files[path] = text }
    }

    public func setFolder(_ id: String, _ listing: @escaping Listing) {
        content.use { content in content.folders[id] = listing }
    }

    public func setPhoto(_ name: String, _ reply: @escaping PhotoReply) {
        content.use { content in content.photos[name] = reply }
    }

    public func loseNextListing() {
        content.use { content in content.lostListings = 1 }
    }

    public func refusePush() {
        content.use { content in content.acceptsPush = false }
    }

    public func url(_ text: String) -> URL {
        guard let url = URL(string: text) else { preconditionFailure("Not a URL: \(text)") }
        return url
    }

    /// Afterwards, the camera can't be reached.
    public func close() {
        control.becomeUnreachable()
        media.becomeUnreachable()
    }

    private static func answerControl(
        _ request: HttpRequest, _ content: Locked<Content>, _ requests: Locked<Requests>
    ) -> Reply? {
        if request.method == getMethod {
            let file = content.use { content in content.files[request.path] }
            return file.map { text in Reply(text: text) } ?? .notFound
        }
        let action = request.headers[actionHeader] ?? ""
        requests.use { requests in
            requests.soapActions.append(action)
            requests.soapBodies.append(request.body)
        }
        if action.hasSuffix(browseEnd) { return answerBrowse(request.body, content) }
        let acceptsPush = content.use { content in content.acceptsPush }
        return acceptsPush ? Reply(text: recording("a5100/TransferStart")) : .notFound
    }

    private static func answerBrowse(_ body: String, _ content: Locked<Content>) -> Reply? {
        let isLost = content.use { content in
            content.lostListings -= 1
            return content.lostListings >= 0
        }
        if isLost { return nil }
        let folder = argument("ObjectID", in: body)
        guard let listing = content.use({ content in content.folders[folder] }) else {
            let fault = Data(recording("fault-701").utf8)
            return Reply(status: unknownFolderStatus, body: fault)
        }
        let start = Int(argument("StartingIndex", in: body)) ?? 0
        let count = Int(argument("RequestedCount", in: body)) ?? 0
        return Reply(text: listing(start, count))
    }

    private static func argument(_ name: String, in body: String) -> String {
        let afterStart = body.components(separatedBy: "<\(name)>").dropFirst().first ?? ""
        return afterStart.components(separatedBy: "</\(name)>")[0]
    }

    private static func answerMedia(
        _ request: HttpRequest, _ content: Locked<Content>, _ requests: Locked<Requests>
    ) -> Reply {
        let name = String(request.path.dropFirst())
        let attempt = requests.use { requests in
            requests.photos.append(name)
            return requests.photos.filter { request in request == name }.count
        }
        let photo = content.use { content in content.photos[name] }
        return photo?(attempt) ?? .notFound
    }
}
