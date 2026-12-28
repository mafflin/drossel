import Camera

/// What the parts of a `RemoteSession` have in common.
@MainActor
struct RemoteConnection {
    let camera: SonyRemote
    let display: RemoteDisplay
    let tasks: SessionTasks
}
