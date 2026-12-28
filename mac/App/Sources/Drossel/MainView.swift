import SwiftUI

struct MainView: View {
    @Bindable var model: AppModel

    private static let smallestSize = CGSize(width: 620, height: 460)

    var body: some View {
        content
            .frame(minWidth: Self.smallestSize.width, minHeight: Self.smallestSize.height)
            .sheet(item: $model.wifiForm) { form in
                WifiFormSheet(form: form) { model.wifiForm = nil }
            }
            .sheet(isPresented: $model.isHelpOpen) {
                HelpSheet(cameras: model.store.cameras)
            }
    }

    @ViewBuilder private var content: some View {
        if let camera = model.connection.camera {
            ConnectionView(camera: camera, model: model)
        } else {
            CamerasView(model: model)
        }
    }
}
