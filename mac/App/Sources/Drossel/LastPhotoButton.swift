import DrosselCore
import SwiftUI

/// The last photo as a round miniature, which opens it larger. Keeps its place while there's none,
/// so the shutter doesn't move.
struct LastPhotoButton: View {
    let lastPhoto: LastPhoto?
    let viewer: LastPhotoViewer
    /// The longer side of the opened photo.
    let openSide: CGFloat

    /// Compared to the shutter.
    private static let relativeSize: CGFloat = 1.1
    private static let size = ShutterButton.size * relativeSize
    /// In pixels. Usual previews are smaller, but a camera can be set to send the original.
    private nonisolated static let longestPreviewSide = 2048
    /// Of the space above the miniature. The rest is for the text.
    private static let openHeightShare: CGFloat = 0.8

    @State private var decoded: DecodedPreview<CGImage>?
    /// In the window.
    @State private var spaceAbove: CGFloat = 0

    var body: some View {
        ZStack {
            if lastPhoto == .burst {
                BurstButton(viewer: viewer)
            } else if let miniature {
                button(miniature)
            }
        }
        .frame(width: Self.size, height: Self.size)
        .background {
            if viewer.isOpen { PopoverCloser(close: viewer.close) }
        }
        .popover(isPresented: isOpen, arrowEdge: .top) {
            if let picture = miniature?.loadedPicture {
                LargePhoto(
                    picture: picture, longerSide: openSide,
                    maxHeight: spaceAbove * Self.openHeightShare
                )
                // `PopoverCloser` does it instead.
                .interactiveDismissDisabled()
            }
        }
        .onGeometryChange(for: CGFloat.self) { geometry in
            geometry.frame(in: .global).minY
        } action: { distance in
            spaceAbove = distance
        }
        // Otherwise it would open again after a recording.
        .onChange(of: viewer.isOpen) { _, isOpen in
            if !isOpen { viewer.close() }
        }
        .task(id: lastPhoto?.preview) { await decode() }
    }

    private var miniature: Miniature<CGImage>? { Miniature(lastPhoto, decoded: decoded) }

    private var isOpen: Binding<Bool> {
        Binding {
            viewer.isOpen
        } set: { isOpen in
            if !isOpen { viewer.close() }
        }
    }

    private func button(_ miniature: Miniature<CGImage>) -> some View {
        let isReady = viewer.canOpen && miniature.loadedPicture != nil
        let label: RemoteText = miniature.isLoading ? .loadingLastPhoto : .lastPhoto
        return Button(action: viewer.toggle) {
            MiniaturePicture(miniature: miniature)
        }
        .buttonStyle(MiniatureStyle(isBright: isReady || miniature.isLoading))
        .disabled(!isReady && !viewer.isOpen)
        .accessibilityLabel(label.text)
    }

    private func decode() async {
        guard let preview = lastPhoto?.preview else {
            decoded = nil
            return
        }
        let jpeg = try? await offMainThread {
            DecodedJpeg(preview, longestSide: Self.longestPreviewSide)
        }
        if Task.isCancelled { return }  // There's a newer photo.
        decoded = DecodedPreview(preview: preview, picture: jpeg?.image)
    }
}

/// Stands for the photos of a burst, which have no preview. A click says so.
private struct BurstButton: View {
    let viewer: LastPhotoViewer

    var body: some View {
        Button(action: viewer.explainBurst) {
            Color.clear
                .overlay {
                    Image(systemName: "photo.on.rectangle")
                        .font(.title)
                        .foregroundStyle(.secondary)
                }
                .background(.background.secondary)
        }
        .buttonStyle(MiniatureStyle(isBright: viewer.canExplainBurst))
        .disabled(!viewer.canExplainBurst)
        .accessibilityLabel(RemoteText.lastBurst.text)
    }
}

/// While a new photo loads, the photo before stays dimmed.
private struct MiniaturePicture: View {
    let miniature: Miniature<CGImage>

    private static let oldPhotoOpacity = 0.35
    private static let fadeTime = 0.2

    var body: some View {
        // The picture is wider than the circle, but must not take more space.
        Color.clear
            .overlay { picture }
            .overlay {
                if miniature.isLoading { ProgressView() }
            }
            .background(.background.secondary)
            .animation(.easeOut(duration: Self.fadeTime), value: miniature.isLoading)
    }

    @ViewBuilder private var picture: some View {
        if let picture = miniature.picture {
            Image(decorative: picture, scale: 1)
                .resizable()
                .scaledToFill()
                .opacity(miniature.isLoading ? Self.oldPhotoOpacity : 1)
        }
    }
}

/// A circle with a thin rim. Unlike macOS's own styles, it doesn't dim a miniature that loads.
private struct MiniatureStyle: ButtonStyle {
    let isBright: Bool

    private static let disabledOpacity = 0.38
    private static let pressedOpacity = 0.7
    private static let shadow = Color.black.opacity(0.12)
    private static let shadowRadius: CGFloat = 4
    private static let shadowDrop: CGFloat = 2

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .clipShape(.circle)
            .overlay { Circle().strokeBorder(.separator) }
            .contentShape(.circle)
            .shadow(color: Self.shadow, radius: Self.shadowRadius, y: Self.shadowDrop)
            .opacity(opacity(isPressed: configuration.isPressed))
    }

    private func opacity(isPressed: Bool) -> Double {
        if !isBright { return Self.disabledOpacity }
        return isPressed ? Self.pressedOpacity : 1
    }
}

/// In the popover.
private struct LargePhoto: View {
    let picture: CGImage
    let longerSide: CGFloat
    let maxHeight: CGFloat

    private static let corner: CGFloat = 8
    private static let noteGap: CGFloat = 10
    private static let margin: CGFloat = 12

    var body: some View {
        VStack(spacing: Self.noteGap) {
            Image(picture, scale: 1, label: Text(verbatim: RemoteText.lastPhoto.text))
                .resizable()
                // Both sides, so that the popover doesn't change its size while it opens.
                .frame(width: size.width, height: size.height)
                .clipShape(.rect(cornerRadius: Self.corner))
            Text(verbatim: RemoteText.previewNote.text)
                .font(.callout)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(width: size.width)
        .padding(Self.margin)
    }

    private var size: CGSize {
        let widthToHeight = CGFloat(picture.width) / CGFloat(picture.height)
        let usualWidth = longerSide * min(widthToHeight, 1)
        let width = min(usualWidth, maxHeight * widthToHeight)
        return CGSize(width: width, height: width / widthToHeight)
    }
}
