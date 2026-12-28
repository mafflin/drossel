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

/// Only the drawing. `ShutterInput` handles the mouse and the keys.
private struct ShutterButton: View {
    let remote: Remote
    let position: ShutterPress.Position

    private static let size: CGFloat = 72
    private static let ringWidth: CGFloat = 5
    private static let discSize: CGFloat = 54
    private static let pressedDiscSize: CGFloat = 46
    private static let stopSignSize: CGFloat = 28
    private static let stopSignCorner: CGFloat = 7
    private static let disabledOpacity = 0.38

    var body: some View {
        ZStack {
            if isWaiting {
                ProgressView().controlSize(.large)
            } else {
                ring
                disc
            }
        }
        .frame(width: Self.size, height: Self.size)
        .opacity(remote.canShoot || remote.isBusy ? 1 : Self.disabledOpacity)
    }

    private var isWaiting: Bool {
        remote.isBusy && remote.activity != .takingBurst(isHeld: true)
    }

    private var ring: some View {
        Circle().strokeBorder(.primary, lineWidth: Self.ringWidth)
    }

    private var disc: some View {
        RoundedRectangle(cornerRadius: remote.isRecording ? Self.stopSignCorner : discSize / 2)
            .fill(color)
            .frame(width: discSize, height: discSize)
    }

    private var discSize: CGFloat {
        if remote.isRecording { return Self.stopSignSize }
        return position == .up ? Self.discSize : Self.pressedDiscSize
    }

    private var color: Color {
        if position == .away { return Palette.inactiveShutter }
        if remote.showsVideo { return Palette.recording }
        return position == .down ? Palette.accent : .primary
    }
}
