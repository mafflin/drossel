import Camera

/// The photos being saved, and how far each one is.
public struct Transfer: Equatable, Sendable {
    public enum Status: Sendable {
        case waiting
        case saving
        case saved
        case failed
        /// The camera didn't list the photo after connecting again.
        case missing

        var isUnfinished: Bool { self == .waiting || self == .saving }
    }

    public enum State: Equatable, Sendable {
        case running
        case waitingForCamera
        case stopped(SaveProblem)
        case ended
    }

    struct Entry: Equatable, Sendable {
        var photo: Photo
        var status = Status.waiting
    }

    public private(set) var folder: SaveFolder
    public internal(set) var state = State.running
    private(set) var entries: [Entry]

    init(_ photos: [Photo], to folder: SaveFolder) {
        self.folder = folder
        entries = photos.map { photo in Entry(photo: photo) }
    }

    public var total: Int { entries.count }

    public func count(_ status: Status) -> Int {
        entries.count { entry in entry.status == status }
    }

    public var unfinishedCount: Int { entries.count { entry in entry.status.isUnfinished } }

    var isAllSaved: Bool { count(.saved) == total }

    func isUnfinished(_ photo: Photo) -> Bool {
        entries.contains { entry in entry.photo == photo && entry.status.isUnfinished }
    }

    /// Nil if nothing should be saved now.
    var nextPhoto: Photo? {
        guard state == .running else { return nil }
        return entries.first { entry in entry.status == .waiting }?.photo
    }

    /// Whether some photos could still arrive.
    var canGoOn: Bool { unfinishedCount > 0 || count(.failed) > 0 }

    /// Photos of unknown size count as empty.
    var unfinishedBytes: Int64 {
        entries.filter { entry in entry.status.isUnfinished }
            .reduce(0) { sum, entry in sum + (entry.photo.original?.size ?? 0) }
    }

    /// Compares whole photos, because missing ones can have the ID of another one now.
    mutating func mark(_ photo: Photo, _ status: Status) {
        for index in entries.indices where entries[index].photo == photo {
            entries[index].status = status
        }
    }

    /// The current photo has to start over later.
    mutating func interrupt(_ newState: State) {
        change(.saving, to: .waiting)
        state = newState
    }

    /// Photos already saved stay where they are.
    mutating func retry(to newFolder: SaveFolder) {
        folder = newFolder
        change(.failed, to: .waiting)
        state = .running
    }

    /// Goes on with what the camera lists after connecting again. Also tries failed photos again.
    mutating func match(_ photos: [Photo]) {
        let photosByKey = Dictionary(
            photos.map { photo in (photo.key, photo) }, uniquingKeysWith: { first, _ in first })
        entries = entries.map { entry in match(entry, with: photosByKey[entry.photo.key]) }
        change(.failed, to: .waiting)
        let isOver = state == .ended && count(.waiting) == 0
        if !isOver { state = .running }
    }

    /// Failed photos are tried again. Those already waiting or saved stay as they are.
    mutating func add(_ photos: [Photo]) {
        for photo in photos {
            let status = entries.first { entry in entry.photo == photo }?.status
            if status == .failed { mark(photo, .waiting) }
            if status == nil { entries.append(Entry(photo: photo)) }
        }
    }

    private func match(_ entry: Entry, with photo: Photo?) -> Entry {
        guard let photo else {
            return entry.status == .saved ? entry : Entry(photo: entry.photo, status: .missing)
        }
        let status = entry.status == .missing ? .failed : entry.status
        return Entry(photo: photo, status: status)
    }

    private mutating func change(_ status: Status, to newStatus: Status) {
        for index in entries.indices where entries[index].status == status {
            entries[index].status = newStatus
        }
    }
}
