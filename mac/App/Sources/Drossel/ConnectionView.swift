import DrosselCore
import SwiftUI

/// Shows the connection from joining the Wi-Fi to the end.
struct ConnectionView: View {
    let camera: SavedCamera
    let model: AppModel

    var body: some View {
        content
            .navigationTitle(camera.name)
            .toolbar { tools }
    }

    /// In one place, because otherwise macOS decides about the order.
    @ToolbarContentBuilder private var tools: some ToolbarContent {
        if let photos = shownPhotos {
            ToolbarItem { PhotoFilterPicker(photos: photos) }
            ToolbarItem { PhotoSizeSlider() }
            // Otherwise, the button to leave would share their piece of glass.
            if #available(macOS 26, *) { ToolbarSpacer(.fixed) }
        }
        ToolbarItem {
            if isConnected { disconnectButton } else { cancelButton }
        }
    }

    private var disconnectButton: some View {
        Button(CommonText.disconnect.text, systemImage: "rectangle.portrait.and.arrow.right") {
            model.disconnect()
        }
        .help(CommonText.disconnect.text)
    }

    private var cancelButton: some View {
        Button(CommonText.cancel.text, systemImage: "xmark") { model.disconnect() }
            .help(CommonText.cancel.text)
    }

    /// Nil without photos.
    private var shownPhotos: PhotoList? {
        guard case .photos(let session) = model.connection.state else { return nil }
        return session.list.photos.isEmpty ? nil : session.list
    }

    private var isConnected: Bool {
        switch model.connection.state {
        case .photos, .remoteControl: true
        default: false
        }
    }

    @ViewBuilder private var content: some View {
        switch model.connection.state {
        case .askingForLocation: locationQuestion
        case .joining: ProgressMessage(camera: camera, title: .joining)
        case .waitingForUserToJoin(let password, let canUseLocation):
            JoinByHandView(
                camera: camera, password: password, canUseLocation: canUseLocation)
        case .finding: ProgressMessage(camera: camera, title: .finding)
        case .waitingForLocalNetwork: localNetworkQuestion
        case .photos(let session): PhotosView(session: session, model: model)
        case .startingLiveView: ProgressMessage(camera: camera, title: .startingLiveView)
        case .remoteControl(let session):
            RemoteView(session: session) { model.connection.connect(to: camera) }
        case .failed(let problem): ProblemView(camera: camera, problem: problem, model: model)
        }
    }

    private var locationQuestion: some View {
        CenteredMessage(
            model: camera.model,
            title: ConnectionText.locationTitle.text,
            text: ConnectionText.locationText.text
        ) {
            Button(CommonText.joinByHand.text) { model.connection.connect(to: camera, .byHand) }
        }
    }

    private var localNetworkQuestion: some View {
        CenteredMessage(
            model: camera.model,
            title: ConnectionText.localNetworkTitle.text,
            text: ConnectionText.localNetworkText.text
        ) {
            PrivacySettingsButton(page: .localNetwork)
        }
    }
}

private struct ProgressMessage: View {
    let camera: SavedCamera
    let title: ConnectionText

    private static let barWidth: CGFloat = 240

    var body: some View {
        CenteredMessage(
            model: camera.model,
            title: title.text,
            text: ConnectionText.offlineHint.text
        ) {
            ProgressView().progressViewStyle(.linear).frame(width: Self.barWidth)
        }
    }
}
