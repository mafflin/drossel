import DrosselCore
import SwiftUI

/// The toolbar's and the window's buttons in the menu bar.
struct ConnectionCommands: Commands {
    let model: AppModel

    var body: some Commands {
        CommandGroup(before: .toolbar) {
            PhotoFilterItems(model: model)
            PhotoSizeItems(model: model)
            Divider()
        }
        CommandMenu(CommandText.camera.text) { CameraItems(model: model) }
    }
}

private struct PhotoFilterItems: View {
    let model: AppModel

    var body: some View {
        Picker(PhotosText.filter.text, selection: filter) {
            Text(verbatim: PhotosText.filterAll.text).tag(PhotoList.Filter.all)
            Text(verbatim: PhotosText.filterNotSaved.text).tag(PhotoList.Filter.notSaved)
        }
        .disabled(photos == nil || model.hasSheet)
    }

    private var photos: PhotoList? { model.connection.shownPhotos }

    private var filter: Binding<PhotoList.Filter> {
        Binding {
            photos?.filter ?? .all
        } set: { filter in
            // Setting the same one again would clear the selection.
            if photos?.filter != filter { photos?.filter = filter }
        }
    }
}

private struct PhotoSizeItems: View {
    let model: AppModel

    /// Both with the Command key.
    private static let biggerKey: KeyEquivalent = "+"
    private static let smallerKey: KeyEquivalent = "-"

    @AppStorage(PhotoSize.key) private var photoSize = PhotoSize.usual

    var body: some View {
        Button(CommandText.biggerPhotos.text) { photoSize = PhotoSize.bigger(than: photoSize) }
            .keyboardShortcut(Self.biggerKey)
            .disabled(!canChange || photoSize >= PhotoSize.range.upperBound)
        Button(CommandText.smallerPhotos.text) { photoSize = PhotoSize.smaller(than: photoSize) }
            .keyboardShortcut(Self.smallerKey)
            .disabled(!canChange || photoSize <= PhotoSize.range.lowerBound)
    }

    private var canChange: Bool { model.connection.shownPhotos != nil && !model.hasSheet }
}

private struct CameraItems: View {
    let model: AppModel

    /// Both with the Command key.
    private static let saveKey: KeyEquivalent = "s"
    private static let reconnectKey: KeyEquivalent = "r"

    var body: some View {
        Button(CommandText.savePhotos.text, action: save)
            .keyboardShortcut(Self.saveKey)
            .disabled(connection.savableSession == nil || model.hasSheet)
        Divider()
        Button(SavingText.reconnect.text) { connection.connectAgain() }
            .keyboardShortcut(Self.reconnectKey)
            .disabled(!connection.canConnectAgain || model.hasSheet)
        Button(leaveText.text) { model.disconnect() }
            .disabled(connection.camera == nil || model.hasSheet)
    }

    private var connection: Connection { model.connection }

    /// The same as in the toolbar.
    private var leaveText: CommonText {
        let isConnecting = connection.camera != nil && !connection.isConnected
        return isConnecting ? .cancel : .disconnect
    }

    private func save() {
        if let session = connection.savableSession { model.save(session) }
    }
}
