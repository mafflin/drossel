import Camera
import Foundation

/// The newest photo taken with the remote control, as a small JPEG.
public enum LastPhoto: Equatable, Sendable {
    /// Until then, there's only the photo before, or nil if there was none.
    case loading(before: Data?)
    case loaded(Data)
    /// Cameras don't tell where the previews of a burst are.
    case burst

    public var preview: Data? {
        switch self {
        case .loading(let before): before
        case .loaded(let preview): preview
        case .burst: nil
        }
    }

    var isLoading: Bool {
        if case .loading = self { true } else { false }
    }
}

/// Fills `Remote.lastPhoto`.
@MainActor
final class LastPhotoLoader {
    private let connection: RemoteConnection
    private let display: RemoteDisplay
    private var loading: Task<Void, Never>?

    init(_ connection: RemoteConnection) {
        self.connection = connection
        display = connection.display
    }

    /// Replaces a photo that's still loading. Without a `url`, there's nothing to show.
    func load(_ url: URL?) {
        guard let url else { return clear() }
        loading?.cancel()
        display.remote.lastPhoto = .loading(before: display.remote.lastPhoto?.preview)
        loading = connection.tasks.start { [self] in
            let loaded = try await fetch(url)
            try Task.checkCancellation()  // A newer photo may have replaced it.
            display.remote.lastPhoto = loaded
        }
    }

    func showBurst() { replace(with: .burst) }
    func clear() { replace(with: nil) }

    private func replace(with lastPhoto: LastPhoto?) {
        loading?.cancel()
        display.remote.lastPhoto = lastPhoto
    }

    private func fetch(_ url: URL) async throws -> LastPhoto? {
        do {
            return .loaded(try await connection.camera.fetchPreview(url))
        } catch is CameraError {
            // The photo is safe on the camera's card. An older one would look like it.
            return nil
        }
    }
}
