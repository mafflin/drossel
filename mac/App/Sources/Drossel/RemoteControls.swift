import DrosselCore

/// What the user does. Belongs to one session.
@MainActor
struct RemoteControls {
    let inspector: RemoteInspector
    let shutter: ShutterPress
    let lastPhoto: LastPhotoViewer

    init(_ session: RemoteSession) {
        inspector = RemoteInspector(session)
        shutter = ShutterPress(session)
        lastPhoto = LastPhotoViewer(session)
    }
}
