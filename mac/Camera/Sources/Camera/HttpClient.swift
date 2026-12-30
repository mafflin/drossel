import Foundation

#if canImport(FoundationNetworking)
    import FoundationNetworking  // Only for running the tests on Linux.
#endif

/// Sends requests to the camera.
final class HttpClient: Sendable {
    private static let uncompressed = "identity"

    private let session: URLSession
    private let router = ReplyRouter()

    /// `timeout` is for connecting, and between two parts of a reply.
    init(timeout: Duration) {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.timeoutIntervalForRequest = timeout / .seconds(1)
        configuration.urlCache = nil
        // The camera can't be reached through a proxy.
        configuration.connectionProxyDictionary = [:]
        // Compressed replies would have another size than announced.
        configuration.httpAdditionalHeaders = [HttpHeader.acceptEncoding: Self.uncompressed]
        session = URLSession(configuration: configuration, delegate: router, delegateQueue: nil)
    }

    /// Without this, the session would never be freed.
    deinit {
        session.finishTasksAndInvalidate()
    }

    /// Cancelling closes the connection right away. This only returns once `reader` has stopped, so
    /// nothing is still writing to a file.
    func send(_ request: URLRequest, to reader: any ReplyReader) async throws {
        try Task.checkCancellation()
        let task = session.dataTask(with: request)
        do {
            try await run(task, reader)
        } catch {
            // A cancelled request fails with a network error, so report the cancellation instead.
            try Task.checkCancellation()
            throw error
        }
        try Task.checkCancellation()
    }

    /// `subject` names the request in errors.
    func fetchText(_ request: URLRequest, subject: String) async throws -> String {
        String(decoding: try await fetchBytes(request, subject: subject), as: UTF8.self)
    }

    /// `subject` names the request in errors.
    func fetchBytes(_ request: URLRequest, subject: String) async throws -> Data {
        let reader = WholeReplyReader(subject: subject)
        do {
            try await send(request, to: reader)
        } catch let error as URLError where error.code == .notConnectedToInternet {
            throw CameraError.noNetwork(cause: error)
        } catch let error as URLError {
            throw CameraError.unreachable(cause: error)
        }
        return reader.bytes
    }

    private func run(_ task: URLSessionDataTask, _ reader: any ReplyReader) async throws {
        try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                router.add(ReplyProgress(reader, continuation), for: task)
                startUnlessCancelled(task)
            }
        } onCancel: {
            task.cancel()
        }
    }

    private func startUnlessCancelled(_ task: URLSessionDataTask) {
        if Task.isCancelled {
            // The session may have reported the end before the router knew the task.
            router.end(task, CancellationError())
        } else {
            task.resume()
        }
    }
}

/// Passes what the session receives to the right request. The session calls it on one queue.
private final class ReplyRouter: NSObject, URLSessionDataDelegate, @unchecked Sendable {
    private let lock = NSLock()
    /// By the task's identifier.
    private var running: [Int: ReplyProgress] = [:]

    func add(_ progress: ReplyProgress, for task: URLSessionTask) {
        lock.withLock { running[task.taskIdentifier] = progress }
    }

    /// Does nothing if the task has already ended.
    func end(_ task: URLSessionTask, _ error: (any Error)?) {
        let progress = lock.withLock { running.removeValue(forKey: task.taskIdentifier) }
        progress?.end(error)
    }

    /// Redirects could lead away from the camera.
    func urlSession(
        _ session: URLSession, task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest,
        completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }

    func urlSession(
        _ session: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse,
        completionHandler: @escaping @Sendable (URLSession.ResponseDisposition) -> Void
    ) {
        let canGoOn = progress(of: dataTask)?.start(response) ?? false
        completionHandler(canGoOn ? .allow : .cancel)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive bytes: Data) {
        let canGoOn = progress(of: dataTask)?.receive(bytes) ?? false
        if !canGoOn { dataTask.cancel() }
    }

    func urlSession(
        _ session: URLSession, task: URLSessionTask, didCompleteWithError error: (any Error)?
    ) {
        end(task, error)
    }

    private func progress(of task: URLSessionTask) -> ReplyProgress? {
        lock.withLock { running[task.taskIdentifier] }
    }
}

/// One request's reply. Only used on the session's queue.
private final class ReplyProgress {
    private let reader: any ReplyReader
    private let continuation: CheckedContinuation<Void, any Error>
    private var expected: Int64?
    private var received: Int64 = 0
    /// Why the reader stopped the request.
    private var problem: (any Error)?

    init(_ reader: any ReplyReader, _ continuation: CheckedContinuation<Void, any Error>) {
        self.reader = reader
        self.continuation = continuation
    }

    /// Returns false to stop the request.
    func start(_ response: URLResponse) -> Bool {
        read {
            guard let response = response as? HTTPURLResponse else {
                throw URLError(.badServerResponse)
            }
            expected = response.length
            try reader.start(response)
        }
    }

    /// Returns false to stop the request. More can arrive before it has stopped.
    func receive(_ bytes: Data) -> Bool {
        if problem != nil { return false }
        received += Int64(bytes.count)
        return read { try reader.receive(bytes) }
    }

    func end(_ error: (any Error)?) {
        if let failure = problem ?? error ?? missingBytes() {
            reader.abandon()
            return continuation.resume(throwing: failure)
        }
        continuation.resume(with: Result { try reader.finish() })
    }

    private func read(_ step: () throws -> Void) -> Bool {
        do {
            try step()
            return true
        } catch {
            problem = error
            return false
        }
    }

    /// A dropped connection isn't always reported as an error.
    private func missingBytes() -> (any Error)? {
        guard let expected, received != expected else { return nil }
        return URLError(.networkConnectionLost)
    }
}
