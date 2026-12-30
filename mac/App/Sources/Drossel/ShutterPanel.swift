import DrosselCore
import SwiftUI

/// The shutter, with the last photo above and a hint below.
struct ShutterPanel: View {
    let remote: Remote
    let controls: RemoteControls
    /// The longer side of the last photo, once it's opened.
    let openPhotoSide: CGFloat

    /// Compared to the shutter.
    private static let relativePhotoGap: CGFloat = 0.36
    private static let photoGap = ShutterButton.size * relativePhotoGap
    private static let hintGap: CGFloat = 8
    private static let margin: CGFloat = 14
    private static let emptyHint = " "

    var body: some View {
        VStack(spacing: Self.hintGap) {
            LastPhotoButton(
                lastPhoto: remote.lastPhoto, viewer: controls.lastPhoto, openSide: openPhotoSide
            )
            .padding(.bottom, Self.photoGap - Self.hintGap)
            ShutterButton(remote: remote, position: shutter.position)
                .overlay { ShutterInput(controls: controls, label: label.text) }
                .help(RemoteText.shutterKey.text)
            // Keeps its place, so the shutter doesn't move.
            Text(verbatim: shutter.hint?.text ?? Self.emptyHint)
                .font(.callout)
                .foregroundStyle(.secondary)
        }
        .padding(Self.margin)
    }

    private var shutter: ShutterPress { controls.shutter }

    private var label: RemoteText {
        if remote.isRecording { return .stopRecording }
        return remote.showsVideo ? .recordVideo : .takePhoto
    }
}
