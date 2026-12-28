import AppKit
import DrosselCore
import SwiftUI

/// Shows the current folder. The menu has the others.
struct FolderMenu: View {
    let folders: SaveFolders

    var body: some View {
        Menu {
            ForEach(folders.all) { folder in
                Button(folder.name) { folders.use(folder) }
            }
            Divider()
            Button(SavingText.otherFolder.text, action: chooseOther)
        } label: {
            Text(verbatim: folders.current.name)
        }
        .fixedSize()
        .accessibilityLabel(SavingText.folder.text)
    }

    private func chooseOther() {
        let panel = NSOpenPanel()
        panel.canChooseFiles = false
        panel.canChooseDirectories = true
        panel.canCreateDirectories = true
        panel.prompt = SavingText.chooseFolder.text
        guard panel.runModal() == .OK, let folder = panel.url else { return }
        folders.add(folder)
    }
}
