import Camera
import Foundation

/// The newest photo taken with the remote control, as a small JPEG.
public enum LastPhoto: Equatable, Sendable {
    /// Until then, there's only the photo before, or nil if this is the first.
    case loading(before: Data?)
    case loaded(Data)

    public var preview: Data? {
        switch self {
        case .loading(let before): before
        case .loaded(let preview): preview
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
    private let times: ShootingTimes
    private var loading: Task<Void, Never>?

    init(_ connection: RemoteConnection, _ times: ShootingTimes) {
        self.connection = connection
        display = connection.display
        self.times = times
    }

    /// Replaces a photo that's still loading. Without a `url`, there's nothing to show.
    func load(_ url: URL?) {
        guard let url else { return clear() }
        startLoading { [self] in try await fetch(url) }
    }

    /// Shows the last photo of a burst. Without a preview that isn't in `olderPreviews`, there's
    /// nothing to show.
    func loadBurst(after olderPreviews: [URL]) {
        startLoading { [self] in
            guard let url = try await waitForBurstPreview(after: olderPreviews) else { return nil }
            return try await fetch(url)
        }
    }

    func clear() {
        loading?.cancel()
        display.remote.lastPhoto = nil
    }

    private func startLoading(_ loadPhoto: @escaping @MainActor () async throws -> LastPhoto?) {
        loading?.cancel()
        display.remote.lastPhoto = .loading(before: display.remote.lastPhoto?.preview)
        loading = connection.tasks.start { [self] in
            let loaded = try await loadPhoto()
            try Task.checkCancellation()  // A newer photo may have replaced it.
            display.remote.lastPhoto = loaded
        }
    }

    /// The camera may report them a bit later, or never.
    private func waitForBurstPreview(after olderPreviews: [URL]) async throws -> URL? {
        let end = ContinuousClock.now + times.burstPreviewTime
        while ContinuousClock.now < end {
            let previews = display.remote.status?.burstPreviews ?? []
            if let newest = previews.last(where: { url in !olderPreviews.contains(url) }) {
                return newest
            }
            try await pause(times.checkDelay)
        }
        return nil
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
