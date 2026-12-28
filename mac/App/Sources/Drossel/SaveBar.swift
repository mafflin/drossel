import DrosselCore
import SwiftUI

/// Where to save, and which photos.
struct SaveBar: View {
    let session: PhotoSession
    let model: AppModel

    var body: some View {
        Text(verbatim: SavingText.saveTo.text)
        FolderMenu(folders: model.folders)
        Spacer()
        Text(verbatim: selectionText).foregroundStyle(.secondary)
        Button(buttonText) { model.save(session) }
            .mainButton()
            .disabled(!photos.isComplete || photos.photosToSave.isEmpty)
    }

    private var photos: PhotoList { session.list }

    private var selectionText: String {
        let count = photos.selection.count
        if count == 0 { return "" }
        let savedCount = photos.selection.intersection(photos.savedIds).count
        if savedCount == 0 { return SavingText.selected.text(count: count) }
        return SavingText.selectedWithSaved.text(count: count, [.saved: "\(savedCount)"])
    }

    private var buttonText: String {
        let count = photos.photosToSave.count
        if photos.selection.isEmpty && !photos.isComplete { return SavingText.loadingPhotos.text }
        if count == 0 { return SavingText.nothingToSave.text }
        let key: SavingText = photos.selection.isEmpty ? .saveAll : .saveSelected
        return key.text(count: count)
    }
}
