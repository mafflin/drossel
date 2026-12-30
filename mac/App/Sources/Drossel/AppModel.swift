import DrosselCore
import Foundation
import Observation

@MainActor
@Observable
final class AppModel {
    let store: CameraStore
    let connection: Connection
    let folders: SaveFolders
    /// The open sheet for adding a camera or changing its Wi-Fi details.
    var wifiForm: WifiForm?
    var isHelpOpen = false

    private let wifi = MacWifi()
    private let location = LocationAccess()

    init() {
        let savedPhotos = SavedPhotos(defaults: .standard)
        store = CameraStore(defaults: .standard, passwords: Keychain())
        store.onWifiNameChange = { oldName, newName in
            savedPhotos.moveAll(from: oldName, to: newName)
        }
        connection = Connection(
            store: store, savedPhotos: savedPhotos, wifi: wifi, location: location)
        folders = SaveFolders(
            defaultUrl: FolderBookmarks.picturesFolder, defaults: .standard,
            access: FolderBookmarks())
    }

    var canAddCamera: Bool { connection.camera == nil && wifiForm == nil }

    /// Whether the window's buttons are covered, so that the menu bar's must wait too.
    var hasSheet: Bool { wifiForm != nil || isHelpOpen }

    func addCamera() {
        wifiForm = WifiForm(store: store, wifi: wifi, location: location)
    }

    func editWifi(of camera: SavedCamera) {
        wifiForm = WifiForm(camera: camera, store: store, wifi: wifi, location: location)
    }

    func save(_ session: PhotoSession) {
        folders.restoreAccess()
        session.save(to: folders.current)
    }

    /// The user may have chosen another folder.
    func retrySaving(_ session: PhotoSession) {
        folders.restoreAccess()
        session.saving.retry(to: folders.current)
    }

    func cancelSaving(_ session: PhotoSession) {
        if confirmStoppingSaving() { session.saving.stop() }
    }

    func disconnect() {
        guard confirmLeavingPhotos(), confirmStoppingVideo() else { return }
        guard let session = remoteSession, session.display.remote.mustStopVideo else {
            return connection.disconnect()
        }
        Task {
            // The user may have left by the time the video is saved.
            if await stopVideo(), remoteSession == session { connection.disconnect() }
        }
    }

    /// Asks the user if photos would stay unsaved.
    func confirmStoppingSaving() -> Bool {
        let isSaving = connection.photoSession?.saving.isUnfinished ?? false
        return !isSaving || StopQuestion.askAboutPhotos()
    }

    /// Asks the user if the camera is recording.
    func confirmStoppingVideo() -> Bool {
        let isRecording = remoteSession?.display.remote.mustStopVideo ?? false
        return !isRecording || StopQuestion.askAboutVideo()
    }

    /// Returns once the video is saved, or false if the camera goes on recording.
    func stopVideo() async -> Bool {
        guard let session = remoteSession, session.display.remote.mustStopVideo else { return true }
        let isStopped = await session.stopVideo()
        return isStopped || session.display.remote.isLost
    }

    /// Asks the user if photos would stay unsaved, or if it closes Send to Smartphone.
    private func confirmLeavingPhotos() -> Bool {
        guard let session = connection.photoSession, session.mustAskToDisconnect else {
            return confirmStoppingSaving()
        }
        return StopQuestion.askAboutDisconnecting(isSaving: session.saving.isUnfinished)
    }

    private var remoteSession: RemoteSession? {
        if case .remoteControl(let session) = connection.state { session } else { nil }
    }
}
