import DrosselCore
import SwiftUI

/// Behind the text.
private let pillOpacity = 0.7
private let pillIconGap: CGFloat = 8
private let pillSideMargin: CGFloat = 14
private let pillTopMargin: CGFloat = 6

/// Says what's going on, above the picture. Empty most of the time.
struct LiveMessage: View {
    let display: RemoteDisplay

    /// Short enough that no second is skipped.
    private static let tick = 0.2

    var body: some View {
        // Unlike a `Group`, it's there even when empty, so it notices every change.
        ZStack {
            if let message {
                MessagePill(text: message.text) { Dot(color: message.mood.color) }
            } else if display.remote.isRecording && !display.remote.isLost {
                recordingTime
            }
        }
        .onChange(of: message) { announce() }
    }

    private var message: RemoteMessage? {
        RemoteMessage(display.remote, isPictureLate: display.isPictureLate)
    }

    private var recordingTime: some View {
        TimelineView(.periodic(from: .now, by: Self.tick)) { _ in
            let time = display.remote.recordingTime()
            MessagePill(text: time ?? MessageText.recording.text) { RecordingDot() }
        }
        .accessibilityLabel(MessageText.recording.text)
    }

    /// For screen readers.
    private func announce() {
        if let message { AccessibilityNotification.Announcement(message.text).post() }
    }
}

private struct MessagePill<Icon: View>: View {
    let text: String
    @ViewBuilder let icon: Icon

    var body: some View {
        HStack(spacing: pillIconGap) {
            icon
            Text(verbatim: text).monospacedDigit().foregroundStyle(.white)
        }
        .padding(.horizontal, pillSideMargin)
        .padding(.vertical, pillTopMargin)
        .background(Color.black.opacity(pillOpacity), in: .capsule)
    }
}

private struct Dot: View {
    let color: Color

    private static let size: CGFloat = 10

    var body: some View {
        Color.clear.frame(width: Self.size, height: Self.size).background(color, in: .circle)
    }
}

/// Blinks, unless the Mac is set to reduce motion.
private struct RecordingDot: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private static let opacities = [1, 0.2]
    private static let blinkTime = 0.7

    var body: some View {
        if reduceMotion { dot } else { blinkingDot }
    }

    private var dot: Dot { Dot(color: Palette.recording) }

    private var blinkingDot: some View {
        dot.phaseAnimator(Self.opacities) { dot, opacity in
            dot.opacity(opacity)
        } animation: { _ in
            .linear(duration: Self.blinkTime)
        }
    }
}

extension RemoteMessage.Mood {
    fileprivate var color: Color {
        switch self {
        case .good: Palette.good
        case .neutral: .white
        case .bad: Palette.bad
        }
    }
}
