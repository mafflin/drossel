import DrosselCore
import SwiftUI

/// What the camera sees, with messages on top.
struct LivePicture: View {
    let display: RemoteDisplay

    private static let aspectRatio: CGFloat = 640 / 424
    private static let lostOpacity = 0.35
    /// Of the picture's height, to be read from afar.
    private static let countdownShare: CGFloat = 0.4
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
            GeometryReader { picture in
                Text(verbatim: "\(seconds)")
                    .font(.system(size: picture.size.height * Self.countdownShare, weight: .light))
                    .foregroundStyle(.white)
                    .shadow(radius: Self.countdownShadow)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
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

    @State private var image: CGImage?
    @State private var isDecoding = false

    var body: some View {
        ZStack {
            Color.black
            if let image {
                Image(image, scale: 1, label: Text(verbatim: RemoteText.liveView.text))
                    .resizable()
            }
        }
        .onChange(of: display.picture, initial: true) {
            Task { await showNewest() }
        }
    }

    /// Off the main thread, so that animations stay smooth. If pictures come faster than they can
    /// be decoded, some are left out.
    private func showNewest() async {
        if isDecoding { return }
        isDecoding = true
        var lastDecoded: Data?
        while let newest = display.picture, newest != lastDecoded {
            let jpeg = try? await offMainThread { DecodedJpeg(newest) }
            // A broken picture is skipped.
            if let jpeg { image = jpeg.image }
            lastDecoded = newest
        }
        isDecoding = false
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
