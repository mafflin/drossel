import Foundation

/// Streams what the camera sees.
struct LiveView: Sendable {
    private static let attempts = 3
    private static let stopTimeout: Duration = .milliseconds(500)
    /// For errors.
    private static let addressSubject = "live view address"

    let calls: RemoteCalls

    /// Never returns. See `SonyRemote.showLiveView`.
    func show(
        awaitTurn: @Sendable () async throws -> Void,
        onPicture: @escaping @Sendable (Data) -> Void
    ) async throws -> Never {
        do {
            try await keepStreaming(awaitTurn: awaitTurn, onPicture: onPicture)
        } catch {
            // In its own task, because this one may be cancelled.
            await Task { await stop() }.value
            throw error
        }
    }

    private func keepStreaming(
        awaitTurn: @Sendable () async throws -> Void,
        onPicture: @escaping @Sendable (Data) -> Void
    ) async throws -> Never {
        var failures = Failures()
        while true {
            try await awaitTurn()
            let reader = LiveViewReader(onPicture: onPicture)
            let problem = try await stream(to: reader)
            if reader.hasPictures { failures.reset() }
            failures.add()
            let isHopeless =
                failures.count >= Self.attempts && failures.haveLasted(calls.timing.repeatTime)
            if isHopeless { throw problem }
            try await Task.sleep(for: calls.timing.retryDelay)
        }
    }

    /// Returns why the pictures stopped.
    private func stream(to reader: LiveViewReader) async throws -> CameraError {
        do {
            // During an exposure, this waits for its end.
            let address = JsonValue.list(try await calls.call(.startLiveView)).texts.first ?? ""
            guard let url = cameraUrl(address, hosts: [calls.address.host()]) else {
                return .badReply(subject: Self.addressSubject)
            }
            try await calls.clients.usual.send(RemoteCalls.request(url), to: reader)
            return .unreachable(cause: URLError(.networkConnectionLost))
        } catch let error as CameraError {
            return error
        } catch let error as URLError {
            return .unreachable(cause: error)
        }
    }

    /// Best effort: the camera may be gone, or busy with a long exposure.
    private func stop() async {
        _ = try? await withTimeout(Self.stopTimeout) { try await calls.call(.stopLiveView) }
    }
}
