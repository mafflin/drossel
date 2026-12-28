import Camera

/// What was changed from here, but isn't in the camera's status yet.
struct LocalChanges {
    /// Also counts what isn't a setting, to recognize an outdated status.
    private(set) var count = 0
    private var pending: [RemoteSetting: StatusMonitor.PendingChange] = [:]

    mutating func note() {
        count += 1
    }

    mutating func add(_ change: StatusMonitor.PendingChange) {
        pending[change.change.setting] = change
        note()
    }

    mutating func remove(_ change: StatusMonitor.PendingChange) {
        pending[change.change.setting] = nil
        note()
    }

    /// Whether no other change of the same setting has replaced it.
    func isNewest(_ change: StatusMonitor.PendingChange) -> Bool {
        pending[change.change.setting] === change
    }

    /// What the camera will report after them.
    func applied(to status: RemoteStatus) -> RemoteStatus {
        pending.values.reduce(status) { changed, pending in pending.change.applied(to: changed) }
    }
}
