import DrosselCore
import SwiftUI

/// What to open on the camera. Menus differ by model, so the user can choose one.
struct HelpSheet: View {
    let cameras: [SavedCamera]

    @Environment(\.dismiss) private var dismiss
    /// Nil for the camera used last.
    @State private var chosenModel: CameraModel?

    var body: some View {
        FormSheet(title: CommonText.help.text) {
            if models.count > 1 { Section { modelPicker } }
            Section(HelpText.openMenuTitle.text) {
                HelpGoal(text: .pickGoal, path: menus.pickPath)
                HelpGoal(text: .browseGoal, path: menus.browsePath)
                HelpGoal(text: .remoteGoal, path: menus.remotePath)
            }
            Section(HelpText.connectTitle.text) {
                Text(verbatim: HelpText.connectText.text)
            }
        } buttons: {
            Spacer()
            Button(CommonText.close.text) { dismiss() }.keyboardShortcut(.defaultAction)
        }
    }

    private var modelPicker: some View {
        let shownModel = Binding(get: { model }, set: { model in chosenModel = model })
        return Picker(HelpText.camera.text, selection: shownModel) {
            ForEach(models, id: \.self) { model in
                Text(verbatim: name(of: model)).tag(Optional(model))
            }
        }
    }

    /// Without a model in the Wi-Fi name, the code is empty.
    private func name(of model: CameraModel) -> String {
        model.displayName ?? (model.code.isEmpty ? HelpText.otherCamera.text : model.code)
    }

    private var menus: CameraMenus { CameraMenus(of: model) }

    private var model: CameraModel? { chosenModel ?? lastUsedModel }

    private var lastUsedModel: CameraModel? {
        cameras.max { first, second in
            (first.lastUsed ?? .distantPast) < (second.lastUsed ?? .distantPast)
        }?.model
    }

    /// Without duplicates, in the order of the cameras.
    private var models: [CameraModel] {
        var models: [CameraModel] = []
        for camera in cameras where !models.contains(camera.model) { models.append(camera.model) }
        return models
    }
}

/// What the user wants to do, and what to open on the camera for it.
private struct HelpGoal: View {
    let text: HelpText
    let path: [String]

    private static let lineGap: CGFloat = 2
    private static let menuSeparator = " › "
    /// For screen readers.
    private static let spokenSeparator = ", "

    var body: some View {
        VStack(alignment: .leading, spacing: Self.lineGap) {
            Text(verbatim: text.text).foregroundStyle(.secondary)
            Text(verbatim: path.joined(separator: Self.menuSeparator))
                .accessibilityLabel(path.joined(separator: Self.spokenSeparator))
        }
    }
}
