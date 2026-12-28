import DrosselCore
import SwiftUI

struct CameraCard: View {
    let camera: SavedCamera
    let model: AppModel

    private static let iconSize = CGSize(width: 116, height: 104)
    private static let textGap: CGFloat = 4
    private static let sideMargin: CGFloat = 16
    private static let verticalMargin: CGFloat = 20

    private static let buttonGap: CGFloat = 12
    private static let buttonHeight: CGFloat = 28
    private static let buttonSideMargin: CGFloat = 20
    private static let menuMargin: CGFloat = 12

    @Environment(\.colorScheme) private var colorScheme
    @State private var isHovered = false
    @State private var isRenaming = false
    @State private var isForgetting = false

    var body: some View {
        // The text color ends here. The menu and the dialogs have their own.
        tile
            .onHover { isInside in isHovered = isInside }
            .contextMenu { menuItems }
            .sheet(isPresented: $isRenaming) {
                RenameSheet(camera: camera) { name in model.store.rename(camera, to: name) }
            }
            .confirmationDialog(
                CamerasText.forgetQuestion.text([.name: camera.name]), isPresented: $isForgetting
            ) {
                Button(CamerasText.forget.text, role: .destructive) {
                    Task { await model.store.forget(camera) }
                }
            } message: {
                Text(verbatim: CamerasText.forgetText.text)
            }
    }

    private var tile: some View {
        VStack(spacing: Self.textGap) {
            CameraIcon(model: camera.model)
                .frame(width: Self.iconSize.width, height: Self.iconSize.height)
            Text(verbatim: camera.name).font(.headline).lineLimit(1)
            Text(verbatim: lastUsed).font(.callout)
            connectButton
        }
        .padding(.horizontal, Self.sideMargin)
        .padding(.vertical, Self.verticalMargin)
        .frame(maxWidth: .infinity)
        .foregroundStyle(colors.text)
        .background { CardBackground(colors: colors, isHovered: isHovered) }
        .overlay(alignment: .topTrailing) { menu.padding(Self.menuMargin) }
    }

    private var connectButton: some View {
        Button {
            model.connection.connect(to: camera)
        } label: {
            Text(verbatim: CamerasText.connect.text)
                .fontWeight(.medium)
                .foregroundStyle(CardColors.darkText)
                .padding(.horizontal, Self.buttonSideMargin)
                .frame(height: Self.buttonHeight)
        }
        .buttonStyle(CardButtonStyle(colors: .main))
        .padding(.top, Self.buttonGap)
        .accessibilityLabel(CamerasText.connectTo.text([.name: camera.name]))
    }

    private var menu: some View {
        Menu {
            menuItems
        } label: {
            Image(systemName: "ellipsis")
                .foregroundStyle(colors.text)
                .frame(width: Self.buttonHeight, height: Self.buttonHeight)
        }
        .menuStyle(.button)
        .buttonStyle(CardButtonStyle(colors: colors.isBright ? .cornerOnBright : .cornerOnDark))
        .menuIndicator(.hidden)
        .fixedSize()
        .accessibilityLabel(CamerasText.moreOptions.text([.name: camera.name]))
    }

    private var menuItems: some View {
        CameraMenuItems(
            camera: camera, model: model, isRenaming: $isRenaming, isForgetting: $isForgetting)
    }

    private var colors: CardColors { CardColors(camera.color, in: colorScheme) }

    private var lastUsed: String {
        guard let date = camera.lastUsed else { return CamerasText.notUsedYet.text }
        let time = date.formatted(.relative(presentation: .named))
        return CamerasText.lastUsed.text([.time: time])
    }
}
