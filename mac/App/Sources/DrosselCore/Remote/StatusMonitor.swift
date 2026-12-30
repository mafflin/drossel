import Camera

/// Shows the camera's status, together with the changes that it hasn't confirmed yet.
@MainActor
final class StatusMonitor {
    /// Two equal ones are still different.
    final class PendingChange {
        let change: SettingChange

        init(_ change: SettingChange) {
            self.change = change
        }
    }

    /// Counts the replies until all settings have arrived.
    private struct Loading {
        /// Some cameras may never send all settings.
        private static let mostReplies = 10

        private var replies = 0

        /// Returns whether to stop waiting.
        mutating func add(_ status: RemoteStatus?) -> Bool {
            replies += 1
            return status?.lacksValues == false || replies >= Self.mostReplies
        }
    }

    /// Whether the camera may hold the focus, even if the user has let go. The a6400 leaves out
    /// settings then.
    private(set) var mayHoldFocus = false

    private let connection: RemoteConnection
    private var localChanges = LocalChanges()
    /// The camera's last status, without `localChanges`.
    private var reported: RemoteStatus?
    private var loading = Loading()
    private var recordingStart = RecordingStart()

    init(_ connection: RemoteConnection) {
        self.connection = connection
    }

    /// Asks the camera and shows the answer. Nil if it's busy.
    @discardableResult
    func refresh() async throws -> RemoteStatus? {
        let countBefore = localChanges.count
        let status = try await fetchStatus()
        finishLoadingIfComplete(status)
        guard let status, countBefore == localChanges.count else { return status }
        if mayHoldFocus && !status.isContinuous {
            showFocus(of: status)
        } else {
            take(status)
        }
        return status
    }

    /// Asks the camera without showing the answer. Nil if it's busy.
    func fetchStatus() async throws -> RemoteStatus? {
        do {
            return try await connection.camera.status()
        } catch let error as CameraError where error.isDeclined {
            return nil  // Probably busy. Otherwise the live view fails too.
        }
    }

    /// A status that was requested before this is outdated.
    func noteLocalChange() {
        localChanges.note()
    }

    /// Before asking the camera to hold the focus, because the reply can get lost.
    func expectHeldFocus() {
        mayHoldFocus = true
        forgetFocus()
    }

    func noteFocusReleased() {
        mayHoldFocus = false
    }

    /// Until the camera has focused again.
    func forgetFocus() {
        noteLocalChange()
        if reported?.focus != nil { reported?.focus = Focus.none }
        show()
    }

    func add(_ pending: PendingChange) {
        localChanges.add(pending)
        show()
    }

    /// Whether no other change of the same setting has replaced it.
    func isNewest(_ pending: PendingChange) -> Bool { localChanges.isNewest(pending) }

    /// The camera's new `status` contains the change.
    func confirm(_ pending: PendingChange, _ status: RemoteStatus) {
        localChanges.remove(pending)
        reported = reported.map { reported in pending.change.applied(to: reported) }
        if mayHoldFocus { show() } else { take(status) }
    }

    /// Shows the camera's own value again.
    func discard(_ pending: PendingChange) {
        localChanges.remove(pending)
        show()
    }

    private func finishLoadingIfComplete(_ status: RemoteStatus?) {
        // With a held focus, some values are always missing.
        guard connection.display.remote.isLoadingSettings, !mayHoldFocus else { return }
        if loading.add(status) { connection.display.remote.isLoadingSettings = false }
    }

    private func showFocus(of status: RemoteStatus) {
        if reported == nil { reported = status }
        reported?.focus = status.focus
        show()
    }

    private func take(_ status: RemoteStatus) {
        reported = status.fillingGaps(from: reported)
        recordingStart.update(isRecording: status.isRecording)
        show()
    }

    private func show() {
        guard let reported else { return }
        let expected = localChanges.applied(to: reported)
        let display = connection.display
        display.remote.status = expected
        display.remote.recordingStart = recordingStart.time
        if !expected.isRecording { display.remote.isStopRefused = false }
    }
}
