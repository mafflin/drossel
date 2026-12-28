import DrosselCore
import SwiftUI

/// The start screen.
struct CamerasView: View {
    let model: AppModel

    var body: some View {
        content
            .navigationTitle(CommonText.appName.text)
            .toolbar { tools }
    }

    @ToolbarContentBuilder private var tools: some ToolbarContent {
        ToolbarItem {
            Button(CommonText.help.text, systemImage: "questionmark") { model.isHelpOpen = true }
                .help(CommonText.help.text)
        }
        // Otherwise, both would share one piece of glass.
        if #available(macOS 26, *) { ToolbarSpacer(.fixed) }
        ToolbarItem {
            Button(CommonText.addCamera.text, systemImage: "plus") { model.addCamera() }
                .help(CommonText.addCamera.text)
        }
    }

    @ViewBuilder private var content: some View {
        if model.store.cameras.isEmpty {
            FirstCameraView { model.addCamera() }
        } else {
            ScrollView {
                CameraGrid(model: model)
                    .padding(screenMargin)
            }
        }
    }
}

private struct FirstCameraView: View {
    let add: () -> Void

    /// Only for its picture.
    private static let exampleModel = CameraModel(wifiName: "DIRECT-:ILCE-6400")

    var body: some View {
        CenteredMessage(
            model: Self.exampleModel,
            title: CamerasText.firstCameraTitle.text,
            text: CamerasText.firstCameraText.text
        ) {
            Button(CommonText.addCameraWithDots.text, action: add).mainButton()
        }
    }
}
