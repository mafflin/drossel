import DrosselCore
import SwiftUI

/// Only the drawing. `ShutterInput` handles the mouse and the keys.
struct ShutterButton: View {
    let remote: Remote
    let position: ShutterPress.Position

    /// The miniature above it and the gap between them follow it.
    static let size: CGFloat = 72
    private static let pressedScale: CGFloat = 1.07
    private static let disabledOpacity = 0.38

    var body: some View {
        ZStack {
            ShutterGlass()
            ShutterDisc(remote: remote, position: position)
        }
        .frame(width: Self.size, height: Self.size)
        .scaleEffect(position == .up ? 1 : Self.pressedScale)
        .animation(.bouncy, value: position)
        .opacity(remote.canShoot || remote.isBusy ? 1 : Self.disabledOpacity)
    }
}

/// Liquid Glass, or a plain circle before macOS 26. It can't react to presses by itself, because
/// `ShutterInput` is above it.
private struct ShutterGlass: View {
    @Environment(\.colorScheme) private var colorScheme

    private static let lightOpacity = 0.2
    private static let darkOpacity = 0.4

    var body: some View {
        if #available(macOS 26, *) {
            Color.clear.glassEffect(.regular.tint(color), in: .circle)
        } else {
            Circle()
                .fill(color)
                .overlay { Circle().strokeBorder(.separator) }
        }
    }

    private var color: Color {
        let opacity = colorScheme == .dark ? Self.darkOpacity : Self.lightOpacity
        return Palette.shutterGlass.opacity(opacity)
    }
}

/// Small while the camera is busy, and a red square to stop a recording.
private struct ShutterDisc: View {
    let remote: Remote
    let position: ShutterPress.Position

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private static let readySize: CGFloat = 56
    private static let pressedSize: CGFloat = 48
    private static let waitingSize: CGFloat = 34
    private static let stopSignSize: CGFloat = 30
    private static let stopSignCorner: CGFloat = 8

    private static let waitingScale: CGFloat = 1.25
    private static let growTime = 0.6
    private static let easeBackTime = 0.3
    private static let colorTime = 0.15

    var body: some View {
        RoundedRectangle(cornerRadius: isStopSign ? Self.stopSignCorner : size / 2)
            .fill(color)
            .frame(width: size, height: size)
            .animation(.bouncy, value: size)
            .animation(.easeOut(duration: Self.colorTime), value: color)
            // Keeps its place while the disc shrinks. Otherwise the pulse would repeat that move.
            .frame(width: ShutterButton.size, height: ShutterButton.size)
            .scaleEffect(isPulsing ? Self.waitingScale : 1)
            .animation(pulse, value: isPulsing)
    }

    /// A held burst looks pressed instead.
    private var isWaiting: Bool {
        remote.isBusy && remote.activity != .takingBurst(isHeld: true)
    }

    private var isStopSign: Bool { remote.isRecording && !isWaiting }

    private var isPulsing: Bool { isWaiting && !reduceMotion }

    /// Grows and shrinks while waiting, then eases back.
    private var pulse: Animation {
        if isPulsing { return .easeInOut(duration: Self.growTime).repeatForever() }
        return .easeOut(duration: Self.easeBackTime)
    }

    private var size: CGFloat {
        if isWaiting { return Self.waitingSize }
        if isStopSign { return Self.stopSignSize }
        return position == .up ? Self.readySize : Self.pressedSize
    }

    private var color: Color {
        if position == .away { return Palette.inactiveShutter }
        if remote.showsVideo { return Palette.recording }
        return colorScheme == .dark ? .white : Palette.blackShutter
    }
}
