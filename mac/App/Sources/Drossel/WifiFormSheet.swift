import DrosselCore
import SwiftUI

/// Adds a camera, or changes its Wi-Fi details.
struct WifiFormSheet: View {
    @Bindable var form: WifiForm
    let close: () -> Void

    private static let exampleName = "DIRECT-xxE0:ILCE-5100"
    private static let hintGap: CGFloat = 4

    @FocusState private var isPasswordFocused: Bool

    var body: some View {
        FormSheet(title: isNew ? CommonText.addCamera.text : WifiFormText.title.text) {
            rows
        } buttons: {
            buttons
        }
        .task { await form.start() }
    }

    @ViewBuilder private var rows: some View {
        switch form.step {
        case .looking: LookingRow()
        case .nothingFound: NothingFoundRow()
        case .found(let wifiNames): FoundCameras(wifiNames: wifiNames, choose: form.choose)
        case .password, .manual: fields
        }
    }

    private var fields: some View {
        Section {
            if form.step == .manual {
                OneLineField(
                    label: WifiFormText.wifiName.text, text: $form.wifiName,
                    example: Self.exampleName)
            } else {
                CameraRow(wifiName: form.wifiName)
            }
            OneLineField(label: WifiFormText.password.text, text: $form.password)
                .focused($isPasswordFocused)
                .onAppear { isPasswordFocused = form.step == .password }
        } footer: {
            VStack(alignment: .leading, spacing: Self.hintGap) {
                FormHint(text: WifiFormText.passwordHint.text)
                if form.hasFailed {
                    Text(verbatim: WifiFormText.passwordNotSaved.text).foregroundStyle(.red)
                }
            }
        }
    }

    @ViewBuilder private var buttons: some View {
        if isSearching {
            Button(WifiFormText.enterManually.text, action: form.enterManually)
        }
        Spacer()
        Button(CommonText.cancel.text, role: .cancel, action: close).keyboardShortcut(.cancelAction)
        if form.step == .nothingFound {
            Button(WifiFormText.lookAgain.text) { Task { await form.look() } }
                .keyboardShortcut(.defaultAction)
        }
        if !isSearching {
            Button(isNew ? WifiFormText.add.text : WifiFormText.save.text, action: save)
                .keyboardShortcut(.defaultAction)
                .disabled(!form.canSave)
        }
    }

    private var isNew: Bool { form.camera == nil }

    private var isSearching: Bool {
        switch form.step {
        case .looking, .nothingFound, .found: true
        case .password, .manual: false
        }
    }

    private func save() {
        Task {
            if await form.save() { close() }
        }
    }
}

private struct LookingRow: View {
    var body: some View {
        Section {
            HStack {
                Text(verbatim: WifiFormText.looking.text)
                Spacer()
                ProgressView().controlSize(.small)
            }
        } footer: {
            FormHint(text: WifiFormText.lookingHint.text)
        }
    }
}

private struct NothingFoundRow: View {
    var body: some View {
        Section {
            Text(verbatim: WifiFormText.nothingFound.text)
        } footer: {
            FormHint(text: WifiFormText.nothingFoundHint.text)
        }
    }
}

private struct FoundCameras: View {
    let wifiNames: [String]
    let choose: (String) -> Void

    var body: some View {
        Section {
            ForEach(wifiNames, id: \.self) { wifiName in
                Button {
                    choose(wifiName)
                } label: {
                    HStack {
                        CameraRow(wifiName: wifiName)
                        Image(systemName: "chevron.right").foregroundStyle(.secondary)
                    }
                    .contentShape(.rect)
                }
                .buttonStyle(.plain)
            }
        } footer: {
            FormHint(text: WifiFormText.chooseCamera.text)
        }
    }
}

private struct CameraRow: View {
    let wifiName: String

    private static let iconSize = CGSize(width: 40, height: 36)
    private static let iconGap: CGFloat = 10

    var body: some View {
        let model = CameraModel(wifiName: wifiName)
        HStack(spacing: Self.iconGap) {
            CameraIcon(model: model)
                .frame(width: Self.iconSize.width, height: Self.iconSize.height)
            VStack(alignment: .leading) {
                Text(verbatim: model.displayName ?? wifiName)
                Text(verbatim: wifiName).font(.callout).foregroundStyle(.secondary)
            }
            Spacer()
        }
    }
}
