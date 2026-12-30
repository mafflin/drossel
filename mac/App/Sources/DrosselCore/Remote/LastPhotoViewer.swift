import Foundation
import Observation

/// Opens and closes the last photo.
@MainActor
@Observable
public final class LastPhotoViewer {
    private let session: RemoteSession
    private let display: RemoteDisplay
    private var openedPreview: Data?

    public init(_ session: RemoteSession) {
        self.session = session
        display = session.display
    }

    public var canOpen: Bool { loadedPreview != nil && isCameraFree }

    public var canExplainBurst: Bool { display.remote.lastPhoto == .burst && isCameraFree }

    public func explainBurst() {
        if canExplainBurst { session.explainMissingPreview() }
    }

    /// Only for the photo that was opened. The next one must not open by itself. A recording can
    /// also be started on the camera while the photo is open.
    public var isOpen: Bool {
        if display.remote.isRecording { return false }
        return openedPreview != nil && openedPreview == loadedPreview
    }

    public func toggle() {
        if isOpen { close() } else { open() }
    }

    public func open() {
        if canOpen { openedPreview = loadedPreview }
    }

    public func close() {
        openedPreview = nil
    }

    /// Not while recording, so that nothing gets in the way of stopping.
    private var isCameraFree: Bool { !display.remote.isLocked && !display.remote.isRecording }

    private var loadedPreview: Data? {
        if case .loaded(let preview) = display.remote.lastPhoto { preview } else { nil }
    }
}
