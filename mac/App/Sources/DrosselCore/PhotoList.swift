import Camera
import Foundation
import Observation

/// The photos on the camera that can be saved, and which ones are selected.
@MainActor
@Observable
public final class PhotoList {
    enum Source: Sendable {
        case pickedPhotos
        case wholeCard
    }

    public enum Filter: Sendable {
        case all
        case notSaved
    }

    public enum EmptyReason: Sendable {
        case nothingPicked
        case onlyRaw
        case onlyRawPicked
        case emptyCard
        case everythingIsSaved
    }

    /// What the camera has sent so far.
    private struct Contents {
        var photos: [Photo] = []
        /// Photos that the camera can't send, such as RAW.
        var leftOut: [Photo] = []
        var isComplete = false
        var isPickedOnly = false
    }

    /// Tells a camera that only sends small copies from a single odd photo.
    private static let enoughToJudge = 10

    public var selection: Set<Photo.ID> = []
    public var filter = Filter.all {
        didSet { selection = [] }
    }
    public private(set) var savedIds: Set<Photo.ID> = []

    private var contents = Contents()
    /// Afterwards, the camera could send another photo for the same address.
    @ObservationIgnored private var isOutdated = false
    let source: Source
    private let camera: SonyCamera
    private let previews: PhotoPreviews
    private let findSaved: @MainActor ([Photo]) async -> Set<Photo.ID>

    init(
        camera: SonyCamera, source: Source = .wholeCard,
        findSaved: @escaping @MainActor ([Photo]) async -> Set<Photo.ID> = { _ in [] }
    ) {
        self.camera = camera
        self.source = source
        self.findSaved = findSaved
        previews = PhotoPreviews(camera: camera)
    }

    /// Newest first. Without photos that the camera can't send, such as RAW.
    public var photos: [Photo] { contents.photos }
    /// False while the camera is still listing them.
    public var isComplete: Bool { contents.isComplete }
    /// Whether the camera only offers what was picked on it.
    public var isPickedOnly: Bool { contents.isPickedOnly }

    /// Photos that the camera can't send because they're RAW.
    public var rawCount: Int { contents.leftOut.count(where: \.isRaw) }
    /// Photos that the camera only offers as small copies.
    public var smallCopyCount: Int { contents.leftOut.count - rawCount }

    /// The photos that match the filter.
    public var shownPhotos: [Photo] {
        filter == .all ? photos : photos.filter { photo in !savedIds.contains(photo.id) }
    }

    public var days: [PhotoDay] {
        let shown = shownPhotos
        let photosByDay = Dictionary(grouping: shown) { photo in photo.takenAt?.day }
        var seenDays: Set<CameraDay?> = []
        let orderedDays = shown.map { photo in photo.takenAt?.day }
            .filter { day in seenDays.insert(day).inserted }
        return orderedDays.map { day in PhotoDay(day: day, photos: photosByDay[day] ?? []) }
    }

    /// The selected photos, or all shown ones if none are selected. Without saved ones.
    public var photosToSave: [Photo] {
        shownPhotos.filter { photo in
            let isWanted = selection.isEmpty || selection.contains(photo.id)
            return isWanted && !savedIds.contains(photo.id)
        }
    }

    /// Whether the camera offers photos, and all of them are on the Mac.
    var isAllSaved: Bool {
        isComplete && !photos.isEmpty
            && photos.allSatisfy { photo in savedIds.contains(photo.id) }
    }

    /// Whether only the picks have nothing to save, and the rest of the card may have.
    public var canBrowseAll: Bool { source == .pickedPhotos && isComplete && photos.isEmpty }

    /// Nil if photos are shown, or there could still be some.
    public var emptyReason: EmptyReason? {
        guard isComplete, shownPhotos.isEmpty else { return nil }
        if !photos.isEmpty { return .everythingIsSaved }
        if !contents.leftOut.isEmpty { return isPickedOnly ? .onlyRawPicked : .onlyRaw }
        return isPickedOnly ? .nothingPicked : .emptyCard
    }

    /// A JPEG, or nil if the camera has none. Slow, because the camera sends one at a time.
    public func preview(of photo: Photo) async -> Data? {
        isOutdated ? nil : await previews.load(photo)
    }

    public func isSelected(_ day: PhotoDay) -> Bool {
        day.photos.allSatisfy { photo in selection.contains(photo.id) }
    }

    /// Selects all photos of the day, or clears them if they're all selected.
    public func toggle(_ day: PhotoDay) {
        let ids = day.photos.map(\.id)
        if isSelected(day) { selection.subtract(ids) } else { selection.formUnion(ids) }
    }

    /// Selects only the photos between these two, in either order.
    public func selectRange(from first: Photo.ID, to last: Photo.ID) {
        let shown = shownPhotos
        let ends = shown.indices.filter { index in [first, last].contains(shown[index].id) }
        guard let start = ends.first, let end = ends.last else { return }
        selection = Set(shown[start...end].map(\.id))
    }

    func load() async throws {
        switch source {
        case .pickedPhotos: try await loadPicked()
        case .wholeCard: try await loadCard()
        }
        try refuseSmallCopies()
        contents.isComplete = true
    }

    /// Keeps what the user chose before the camera connected again. Photos picked on the camera
    /// since then stay selected too.
    func takeOver(from previous: PhotoList) {
        let previousKeys = Set(previous.photos.map(\.key))
        let newPicks = photos.filter { photo in
            photo.isPicked && !previousKeys.contains(photo.key)
        }
        let chosenKeys = Set(
            previous.photos.filter { photo in previous.selection.contains(photo.id) }.map(\.key))
        let chosen = photos.filter { photo in chosenKeys.contains(photo.key) }
        filter = previous.filter  // Clears the selection.
        selection = Set((chosen + newPicks).map(\.id))
    }

    func markSaved(_ photo: Photo) {
        savedIds.insert(photo.id)
        if filter == .notSaved { selection.remove(photo.id) }
    }

    /// Finds out which files the user has deleted.
    public func refreshSaved() async {
        let before = savedIds
        let found = await findSaved(photos)
        let savedMeanwhile = savedIds.subtracting(before)
        savedIds = found.union(savedMeanwhile)
        if filter == .notSaved { selection.subtract(savedIds) }
    }

    /// The camera is gone.
    func stopPreviews() {
        isOutdated = true
    }

    private func loadPicked() async throws {
        contents.isPickedOnly = true
        try await add(try await camera.pickedPhotos())
        selection = Set(photos.map(\.id))
    }

    private func loadCard() async throws {
        do {
            for try await page in camera.allPhotos() { try await add(page) }
        } catch CameraError.refused where photos.isEmpty && contents.leftOut.isEmpty {
            // The camera only offers picked photos, but nothing is picked.
            contents.isPickedOnly = true
        }
    }

    private func add(_ page: [Photo]) async throws {
        let savable = page.filter { photo in photo.original != nil }
        savedIds.formUnion(await findSaved(savable))
        contents.leftOut += page.filter { photo in photo.original == nil }
        contents.photos = (photos + savable).sorted(by: isNewer)
        if photos.count + contents.leftOut.count >= Self.enoughToJudge { try refuseSmallCopies() }
    }

    private func refuseSmallCopies() throws {
        let areSmallCopies =
            photos.isEmpty && contents.leftOut.contains(where: \.isOriginalWithheld)
        if areSmallCopies { throw ConnectionProblem.smallCopies }
    }

    /// Photos without a time come last.
    private func isNewer(_ first: Photo, _ second: Photo) -> Bool {
        if first.takenAt == second.takenAt { return first.name > second.name }
        guard let firstTime = first.takenAt else { return false }
        guard let secondTime = second.takenAt else { return true }
        return firstTime > secondTime
    }
}

public struct PhotoDay: Identifiable, Sendable {
    /// Nil for photos without a time.
    public let day: CameraDay?
    public let photos: [Photo]

    public var id: CameraDay? { day }
}

extension PhotoList: Equatable {
    /// Each connection has its own list.
    nonisolated public static func == (first: PhotoList, second: PhotoList) -> Bool {
        first === second
    }
}
