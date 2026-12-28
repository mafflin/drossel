import DrosselCore
import SwiftUI

/// The camera's settings, one per row.
struct RemoteInspectorView: View {
    let inspector: RemoteInspector
    /// The camera's own dial. Can't be changed from here.
    let mode: String?

    private static let spinnerGap: CGFloat = 10

    var body: some View {
        Form {
            if inspector.isLoading {
                loadingMessage
            } else {
                settings
            }
        }
        .formStyle(.grouped)
        .scrollContentBackground(.hidden)  // Like behind the shutter.
    }

    @ViewBuilder private var settings: some View {
        if let mode { LabeledContent(SettingText.mode.text, value: mode) }
        if let row = inspector.shootingRow { ShootingRowView(row: row, inspector: inspector) }
        ForEach(inspector.rows, id: \.setting) { row in
            SettingRow(row: row, inspector: inspector)
        }
    }

    private var loadingMessage: some View {
        HStack(spacing: Self.spinnerGap) {
            ProgressView().controlSize(.small)
            Text(verbatim: RemoteText.loadingSettings.text).foregroundStyle(.secondary)
        }
    }
}

private struct ShootingRowView: View {
    let row: ShootingRow
    let inspector: RemoteInspector

    var body: some View {
        LabeledContent {
            if row.choices.isEmpty {
                Text(verbatim: row.current.text).foregroundStyle(.secondary)
            } else {
                picker
            }
        } label: {
            Text(verbatim: row.setting.label)
        }
    }

    private var picker: some View {
        Picker(selection: chosen) {
            ForEach(row.choices, id: \.self) { kind in
                Text(verbatim: kind.text).tag(kind)
            }
        } label: {
            Text(verbatim: row.setting.label)
        }
        .pickerStyle(.segmented)
        .labelsHidden()
        .fixedSize()
        .disabled(!inspector.canChange(row.setting))
    }

    private var chosen: Binding<ShootingRow.Kind> {
        Binding {
            row.current
        } set: { kind in
            inspector.switchShooting(to: kind)
        }
    }
}

private struct SettingRow: View {
    let row: RemoteInspector.Row
    let inspector: RemoteInspector

    /// Longer names are cut off.
    private static let menuWidth: CGFloat = 140
    private static let doubleClick = 2

    var body: some View {
        LabeledContent {
            value.disabled(!inspector.canChange(row.setting) && row.isChangeable)
        } label: {
            name
                .fontWeight(isSelected ? .semibold : .regular)
                .foregroundStyle(isSelected ? Palette.accent : .primary)
                .fixedSize()  // The menu would take the space of a long name.
        }
    }

    @ViewBuilder private var name: some View {
        if inspector.canReset(row.setting) {
            Text(verbatim: row.setting.label)
                .onTapGesture(count: Self.doubleClick) { inspector.reset(row.setting) }
                .help(SettingText.resetHint.text([.value: row.setting.usualText]))
                .accessibilityAction(
                    named: SettingText.reset.text([.value: row.setting.usualText])
                ) {
                    inspector.reset(row.setting)
                }
        } else {
            Text(verbatim: row.setting.label)
        }
    }

    private var isSelected: Bool { inspector.selected == row.setting }

    @ViewBuilder private var value: some View {
        if !row.isChangeable {
            Text(verbatim: row.values.text).foregroundStyle(.secondary)
        } else {
            fittedMenu
        }
    }

    /// As wide as its text, so the arrow is next to it. Only a long text is cut off.
    private var fittedMenu: some View {
        ViewThatFits(in: .horizontal) {
            choiceMenu.fixedSize()
            choiceMenu
        }
        .frame(maxWidth: Self.menuWidth, alignment: .trailing)
    }

    /// Not only a picker, because the camera's own value may not be among the choices.
    private var choiceMenu: some View {
        Menu {
            Picker(selection: chosen) {
                ForEach(row.values.choices, id: \.change) { choice in
                    Text(verbatim: choice.text).tag(Optional(choice.change))
                }
            } label: {
                EmptyView()
            }
            .pickerStyle(.inline)
        } label: {
            Text(verbatim: row.values.text)
        }
        .accessibilityLabel(row.setting.label)
        .accessibilityValue(row.values.text)
    }

    private var chosen: Binding<SettingChange?> {
        Binding {
            row.values.current
        } set: { change in
            if let change { inspector.change(change) }
        }
    }
}

extension RemoteSetting {
    fileprivate var label: String { labelKey.text }

    private var labelKey: SettingText {
        switch self {
        case .whiteBalance: .whiteBalance
        case .shutterSpeed: .shutterSpeed
        case .aperture: .aperture
        case .exposure: .exposure
        case .iso: .iso
        case .selfTimer: .selfTimer
        case .burst, .video: .shooting
        }
    }
}
