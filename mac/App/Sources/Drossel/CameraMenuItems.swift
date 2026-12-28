import DrosselCore
import SwiftUI

/// What's in a camera's menu. The card shows it for its "…" button and for a right click.
struct CameraMenuItems: View {
    let camera: SavedCamera
    let model: AppModel
    @Binding var isRenaming: Bool
    @Binding var isForgetting: Bool

    var body: some View {
        Button(CamerasText.renameWithDots.text) { isRenaming = true }
        Button(CamerasText.wifiDetailsWithDots.text) { model.editWifi(of: camera) }
        if model.store.cameras.count > 1 {
            moveButton(.moveLeft, by: -1)
            moveButton(.moveRight, by: 1)
        }
        colorPicker
        Divider()
        Button(CamerasText.forgetWithDots.text, role: .destructive) { isForgetting = true }
    }

    private func moveButton(_ title: CamerasText, by places: Int) -> some View {
        let neighbor = model.store.neighbor(of: camera, by: places)
        return Button(title.text) {
            if let neighbor { model.store.move(camera.id, toPlaceOf: neighbor.id) }
        }
        .disabled(neighbor == nil)
    }

    private var colorPicker: some View {
        Picker(CamerasText.color.text, selection: color) {
            ForEach(CameraColor.allCases, id: \.self) { color in
                Label(color.text, systemImage: "circle.fill")
                    .tint(Palette.swatch(color))
                    .tag(color)
            }
        }
        .pickerStyle(.palette)
    }

    private var color: Binding<CameraColor> {
        Binding(
            get: { camera.color },
            set: { color in model.store.setColor(color, of: camera) }
        )
    }
}
