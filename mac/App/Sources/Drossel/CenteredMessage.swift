import DrosselCore
import SwiftUI

/// Around the content of a screen without photos.
let screenMargin: CGFloat = 24

private let iconSize = CGSize(width: 150, height: 130)
private let partGap: CGFloat = 12
/// Longer lines are hard to read.
private let textWidth: CGFloat = 420

/// A camera with a short text below it, and what the user can do.
struct CenteredMessage<Actions: View>: View {
    let model: CameraModel
    let title: String
    let text: String
    @ViewBuilder let actions: Actions

    var body: some View {
        VStack(spacing: partGap) {
            CameraIcon(model: model).frame(width: iconSize.width, height: iconSize.height)
            Text(verbatim: title).font(.title2.weight(.semibold))
            Text(verbatim: text)
                .foregroundStyle(.secondary)
                .frame(maxWidth: textWidth)
            actions
        }
        .multilineTextAlignment(.center)
        .padding(screenMargin)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}
