import Camera

/// Loads the camera's white balances, which aren't in its status.
@MainActor
final class WhiteBalances {
    /// Each exposure mode can have others.
    private struct Mode: Equatable {
        let exposureMode: String?
        let isVideo: Bool
    }

    private let connection: RemoteConnection
    /// Until a camera that declined is asked again.
    private let retryDelay: Duration
    private var loadedMode: Mode?
    private var nextTry = ContinuousClock.now

    init(_ connection: RemoteConnection, retryDelay: Duration) {
        self.connection = connection
        self.retryDelay = retryDelay
    }

    /// Asks once for each mode. A busy camera declines, so call this with every status.
    func loadIfNeeded() async throws {
        guard let status = connection.display.remote.status, status.canSetWhiteBalance else {
            return
        }
        let mode = Mode(exposureMode: status.exposureMode, isVideo: status.isVideo)
        if mode == loadedMode || ContinuousClock.now < nextTry { return }
        nextTry = .now + retryDelay
        let choices = try await fetchChoices()
        if choices.isEmpty { return }
        connection.display.remote.whiteBalances = choices
        loadedMode = mode
        nextTry = .now
    }

    private func fetchChoices() async throws -> [WhiteBalance] {
        do {
            return try await connection.camera.whiteBalances()
        } catch CameraError.declined, CameraError.badReply, CameraError.refused {
            return []  // Probably busy. Everything else works without them.
        }
    }
}
