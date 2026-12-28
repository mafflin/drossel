import DrosselCore
import SwiftUI

struct RenameSheet: View {
    let camera: SavedCamera
    let rename: (String) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var name = ""

    var body: some View {
        FormSheet(title: CamerasText.renameTitle.text) {
            OneLineField(
                label: CamerasText.nameLabel.text, text: $name, example: camera.defaultName,
                mostCharacters: SavedCamera.mostNameCharacters)
        } buttons: {
            Spacer()
            Button(CommonText.cancel.text, role: .cancel) { dismiss() }.keyboardShortcut(
                .cancelAction)
            Button(CamerasText.rename.text) {
                rename(name)
                dismiss()
            }
            .keyboardShortcut(.defaultAction)
        }
        .onAppear { name = camera.name }
    }
}
