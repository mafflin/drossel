import DrosselCore
import SwiftUI

/// Opens a page of the Mac's System Settings.
struct PrivacySettingsButton: View {
    enum Page: String {
        case location = "Privacy_LocationServices"
        case localNetwork = "Privacy_LocalNetwork"
    }

    let page: Page

    private static let privacySettings =
        "x-apple.systempreferences:com.apple.settings.PrivacySecurity.extension"

    @Environment(\.openURL) private var openURL

    var body: some View {
        Button(CommonText.openSystemSettings.text) {
            guard let address = URL(string: "\(Self.privacySettings)?\(page.rawValue)") else {
                return
            }
            openURL(address)
        }
    }
}
