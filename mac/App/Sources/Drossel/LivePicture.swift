import DrosselCore
import SwiftUI

/// What the camera sees, with messages on top.
struct LivePicture: View {
    let display: RemoteDisplay

    private static let aspectRatio: CGFloat = 640 / 424
    private static let lostOpacity = 0.35
    private static let countdownSize: CGFloat = 110
    private static let countdownShadow: CGFloat = 10
    /// Between the picture's edge and what's on top of it.
    private static let edgeDistance: CGFloat = 10

    var body: some View {
        ZStack {
            Color.black
            LatestImage(display: display)
                .opacity(remote.isLost ? Self.lostOpacity : 1)
                .overlay { Blink(isExposing: isExposing) }
                .overlay { countdown }
                .aspectRatio(Self.aspectRatio, contentMode: .fit)
        }
        .overlay(alignment: .top) { LiveMessage(display: display).padding(Self.edgeDistance) }
        .overlay(alignment: .bottom) {
            if hasWarning { continuousShootingWarning }
        }
    }

    private var remote: Remote { display.remote }

    private var hasWarning: Bool { remote.isBlocked && !remote.isBusy && !remote.isLost }

    /// The camera sends no pictures then.
    private var isExposing: Bool {
        switch remote.activity {
        case .takingPhoto(let countdown): countdown == nil
        case .takingBurst: true
        case .none, .holdingFocus, .video: false
        }
    }

    @ViewBuilder private var countdown: some View {
        if let seconds = remote.countdown {
            Text(verbatim: "\(seconds)")
                .font(.system(size: Self.countdownSize, weight: .light))
                .foregroundStyle(.white)
                .shadow(radius: Self.countdownShadow)
        }
    }

    private var continuousShootingWarning: some View {
        Text(verbatim: RemoteText.continuousShooting.text)
            .remoteProblemCard()
            .padding(Self.edgeDistance)
    }
}

/// Redraws with each picture, so it's separate from the rest.
private struct LatestImage: View {
    let display: RemoteDisplay

    @State private var image: NSImage?

    var body: some View {
        ZStack {
            Color.black
            if let image {
                Image(nsImage: image)
                    .resizable()
                    .accessibilityLabel(RemoteText.liveView.text)
            }
        }
        .onChange(of: display.picture, initial: true) {
            // A broken picture is skipped.
            if let newImage = display.picture.flatMap(NSImage.init(data:)) { image = newImage }
        }
    }
}

/// Black during an exposure.
private struct Blink: View {
    let isExposing: Bool

    private static let darkenTime = 0.07
    private static let lightenTime = 0.15

    var body: some View {
        Color.black
            .opacity(isExposing ? 1 : 0)
            .animation(
                .linear(duration: isExposing ? Self.darkenTime : Self.lightenTime),
                value: isExposing)
    }
}
