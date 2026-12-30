import DrosselCore
import SwiftUI

/// The shutter, with a hint below.
struct ShutterPanel: View {
    let remote: Remote
    let inspector: RemoteInspector
    let shutter: ShutterPress

    private static let hintGap: CGFloat = 8
    private static let margin: CGFloat = 14
    private static let emptyHint = " "

    var body: some View {
        VStack(spacing: Self.hintGap) {
            ShutterButton(remote: remote, position: shutter.position)
                .overlay { ShutterInput(shutter: shutter, inspector: inspector, label: label.text) }
                .help(RemoteText.shutterKey.text)
            // Keeps its place, so the shutter doesn't move.
            Text(verbatim: shutter.hint?.text ?? Self.emptyHint)
                .font(.callout)
                .foregroundStyle(.secondary)
        }
        .padding(Self.margin)
    }

    private var label: RemoteText {
        if remote.isRecording { return .stopRecording }
        return remote.showsVideo ? .recordVideo : .takePhoto
    }
}
