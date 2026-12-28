import AppKit
import DrosselCore
import SwiftUI

struct JoinByHandView: View {
    let camera: SavedCamera
    let password: String
    let canUseLocation: Bool

    var body: some View {
        CenteredMessage(
            model: camera.model,
            title: ConnectionText.joinTitle.text,
            text: ConnectionText.joinText.text
        ) {
            Text(verbatim: camera.wifiName).bold().textSelection(.enabled)
            HStack {
                Text(verbatim: ConnectionText.joinPassword.text)
                Text(verbatim: password).bold().textSelection(.enabled)
                Button(ConnectionText.copyPassword.text, action: copyPassword)
            }
            if !canUseLocation { locationHint }
        }
    }

    @ViewBuilder private var locationHint: some View {
        Text(verbatim: ConnectionText.joinLocationHint.text)
            .font(.callout)
            .foregroundStyle(.secondary)
        PrivacySettingsButton(page: .location)
    }

    private func copyPassword() {
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(password, forType: .string)
    }
}
