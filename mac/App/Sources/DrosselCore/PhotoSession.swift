import Camera
import Observation

/// The photos of a connected camera, and saving them. Stays when the camera is gone for a while.
@MainActor
@Observable
public final class PhotoSession {
    enum Link: Equatable, Sendable {
        case up
        case reconnecting
        case lost(ConnectionProblem)
    }

    /// What the bar below the photos is about.
    public enum Footer: Equatable, Sendable {
        case choosing
        case saving
        case reconnecting
        case lost(ConnectionProblem)
        case stopped(SaveProblem)
        /// Not all photos arrived.
        case incomplete
        case saved
    }

    /// How a photo looks in the grid. Others look normal.
    public enum Mark: Sendable {
        case saved
        case waiting
        case saving
        case failed
    }

    /// A new one each time the camera connects.
    public private(set) var list: PhotoList
    public let saving: PhotoSaving

    private(set) var link = Link.up
    private let makeList: @MainActor (PhotoList.Source) -> PhotoList

    init(sonyCamera: SonyCamera, camera: SavedCamera, savedPhotos: SavedPhotos) {
        makeList = { source in
            PhotoList(camera: sonyCamera, source: source) { photos in
                await savedPhotos.find(among: photos, of: camera)
            }
        }
        list = makeList(.wholeCard)
        saving = PhotoSaving(camera: sonyCamera)
        saving.onSaved = { [weak self] photo, file in
            savedPhotos.add(photo, of: camera, at: file)
            self?.list.markSaved(photo)
        }
    }

    public var footer: Footer {
        if let transfer = saving.transfer, transfer.state == .ended, transfer.isAllSaved {
            return .saved
        }
        switch link {
        case .up: return transferFooter
        case .reconnecting: return .reconnecting
        case .lost(let problem): return .lost(problem)
        }
    }

    public var marks: [Photo.ID: Mark] {
        var marks: [Photo.ID: Mark] = [:]
        for id in list.savedIds { marks[id] = .saved }
        for entry in saving.transfer?.entries ?? [] {
            switch entry.status {
            case .waiting: marks[entry.photo.id] = .waiting
            case .saving: marks[entry.photo.id] = .saving
            case .failed: marks[entry.photo.id] = .failed
            case .saved, .missing: break
            }
        }
        return marks
    }

    /// The selected photos that aren't being saved yet. Empty unless others are.
    public var photosToAdd: [Photo] {
        guard let transfer = saving.transfer, transfer.state == .running else { return [] }
        if list.selection.isEmpty { return [] }
        return list.photosToSave.filter { photo in !transfer.isUnfinished(photo) }
    }

    /// Whether `save` has something to do.
    public var canSave: Bool {
        switch footer {
        case .choosing: list.isComplete && !list.photosToSave.isEmpty
        case .saving: !photosToAdd.isEmpty
        default: false
        }
    }

    var isLost: Bool {
        if case .lost = footer { true } else { false }
    }

    /// Whether disconnecting closes Send to Smartphone, although the user may not expect it.
    public var mustAskToDisconnect: Bool { closesCamera && !list.isPickedOnly }

    /// Whether to close Send to Smartphone when disconnecting. The camera forgets what was picked
    /// then, so those photos must be saved first.
    var closesCamera: Bool {
        guard link == .up, list.isComplete else { return false }
        return !list.isPickedOnly || (list.isAllSaved && !saving.isUnfinished)
    }

    /// Saves the selected photos, or all of them. While others are being saved, adds the selected
    /// ones.
    public func save(to folder: SaveFolder) {
        guard link == .up, list.isComplete else { return }
        if saving.transfer == nil {
            saving.start(list.photosToSave, to: folder)
        } else {
            saving.add(photosToAdd)
        }
        list.selection = []
    }

    /// For when nothing useful is picked on the camera.
    public func browseAll() {
        list = makeList(.wholeCard)
    }

    /// Whether to call `load`.
    var needsLoading: Bool { !list.isComplete }

    /// Whether there's something to go on with when the camera is gone.
    var hasPhotos: Bool { !list.photos.isEmpty }

    /// Lists what the camera offers. If it was gone, goes on with saving.
    func load(_ offered: PhotoList.Source) async throws {
        // The rest of the photos can be anywhere on the card.
        let isGoingOn = list.source == .wholeCard && saving.transfer != nil
        let newList = makeList(isGoingOn ? .wholeCard : offered)
        // Without older photos, shows the new ones while they arrive.
        if !hasPhotos { list = newList }
        try await newList.load()
        try Task.checkCancellation()
        if list != newList {
            newList.takeOver(from: list)
            list = newList
        }
        link = .up
        saving.resume(with: list.photos)
    }

    func startReconnecting() {
        loseCamera()
        link = .reconnecting
    }

    func lose(_ problem: ConnectionProblem) {
        loseCamera()
        link = .lost(problem)
    }

    private func loseCamera() {
        saving.pause()
        list.stopPreviews()
    }

    private var transferFooter: Footer {
        guard let transfer = saving.transfer else { return .choosing }
        switch transfer.state {
        case .running: return .saving
        case .waitingForCamera: return .lost(.disconnected)
        case .stopped(let problem): return .stopped(problem)
        case .ended: return .incomplete
        }
    }
}

extension PhotoSession: Equatable {
    /// Each connection has its own session.
    nonisolated public static func == (first: PhotoSession, second: PhotoSession) -> Bool {
        first === second
    }
}
