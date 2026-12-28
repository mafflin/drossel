/// All photos on the card, page by page and without duplicates.
///
/// The newest day usually comes first, but the order within a day depends on the camera, so sort by
/// `Photo.takenAt`. A page is only fetched when it's asked for.
public struct PhotoPages: AsyncSequence, Sendable {
    public typealias Element = [Photo]
    public typealias Failure = any Error

    let camera: SonyCamera

    public func makeAsyncIterator() -> Iterator {
        Iterator(camera: camera)
    }

    public struct Iterator: AsyncIteratorProtocol {
        private let camera: SonyCamera
        private var seenIds: Set<Photo.ID> = []
        /// Nil until the picked photos are known.
        private var wholeCard: FolderWalk?

        fileprivate init(camera: SonyCamera) {
            self.camera = camera
        }

        public mutating func next() async throws -> [Photo]? {
            guard var walk = wholeCard else { return try await start() }
            while let page = try await walk.next() {
                wholeCard = walk
                let newPhotos = page.filter { photo in seenIds.insert(photo.id).inserted }
                if !newPhotos.isEmpty { return newPhotos }
            }
            wholeCard = walk
            return nil
        }

        /// The picked photos come first, if there are any.
        private mutating func start() async throws -> [Photo]? {
            let picked = try await camera.pickedPhotos()
            seenIds = Set(picked.map(\.id))
            wholeCard = FolderWalk(
                camera: camera, root: .wholeCard, isOptional: !picked.isEmpty
            )
            return picked.isEmpty ? try await next() : picked
        }
    }
}

/// Goes through a folder and all its subfolders, newest day first.
struct FolderWalk {
    enum Root: String {
        case picked = "PushRoot"
        case wholeCard = "PhotoRoot"
    }

    private let camera: SonyCamera
    private let root: Root
    private let isOptional: Bool
    /// The first one is being read.
    private var folders: [String]
    private var seenFolders: Set<String>
    /// Found so far in the folder being read.
    private var subfolders: [Folder] = []
    /// The next entry to ask for in the folder being read.
    private var start = 0

    /// If `isOptional`, the camera may refuse `root`, but not its subfolders, because then photos
    /// would be missing.
    init(camera: SonyCamera, root: Root, isOptional: Bool) {
        self.camera = camera
        self.root = root
        self.isOptional = isOptional
        folders = [root.rawValue]
        seenFolders = [root.rawValue]
    }

    /// The next page with photos. Nil at the end.
    mutating func next() async throws -> [Photo]? {
        while let folder = folders.first {
            guard let page = try await fetchPage(of: folder) else {
                finishFolder()
                continue
            }
            take(page)
            if !page.photos.isEmpty { return page.photos }
        }
        return nil
    }

    /// Nil if the camera refuses a folder that's optional.
    private func fetchPage(of folder: String) async throws -> BrowsePage? {
        let mayBeRefused = isOptional && folder == root.rawValue && start == 0
        do {
            return try await camera.browse(folder, from: start, isPicked: root == .picked)
        } catch CameraError.refused where mayBeRefused {
            return nil
        }
    }

    private mutating func take(_ page: BrowsePage) {
        subfolders += page.folders.filter { folder in seenFolders.insert(folder.id).inserted }
        // The camera may send fewer than requested.
        start += page.returned
        let isComplete = page.returned <= 0 || start >= page.total
        if isComplete { finishFolder() }
    }

    private mutating func finishFolder() {
        folders.removeFirst()
        folders += subfolders.sorted(by: isNewer).map(\.id)
        subfolders = []
        start = 0
    }

    /// Folders without a day come last.
    private func isNewer(_ first: Folder, _ second: Folder) -> Bool {
        guard let firstDay = first.day else { return false }
        guard let secondDay = second.day else { return true }
        return firstDay > secondDay
    }
}
