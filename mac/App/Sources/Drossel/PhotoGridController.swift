import AppKit
import Camera
import DrosselCore

/// Fills the grid, and keeps its selection and the photo list's the same.
@MainActor
final class PhotoGridController: NSObject, NSCollectionViewDelegate {
    private typealias DataSource = NSCollectionViewDiffableDataSource<CameraDay?, Photo.ID>
    private typealias Snapshot = NSDiffableDataSourceSnapshot<CameraDay?, Photo.ID>

    let scrollView = NSScrollView()

    private let photos: PhotoList
    private let images: PhotoImages
    private let grid = PhotoCollectionView()
    private let layout = PhotoGridLayout()
    private lazy var dataSource = makeDataSource()
    private var days: [PhotoDay] = []
    private var photosById: [Photo.ID: Photo] = [:]
    private var marks: [Photo.ID: PhotoSession.Mark] = [:]
    /// Where a selection with Shift starts.
    private var anchor: Photo.ID?

    init(_ photos: PhotoList) {
        self.photos = photos
        images = PhotoImages { photo in await photos.preview(of: photo) }
        super.init()
        grid.collectionViewLayout = layout.collectionLayout
        grid.isSelectable = true
        grid.allowsMultipleSelection = true
        grid.register(PhotoCell.self, forItemWithIdentifier: PhotoCell.identifier)
        grid.register(
            DayHeader.self, forSupplementaryViewOfKind: NSCollectionView.elementKindSectionHeader,
            withIdentifier: DayHeader.identifier)
        grid.dataSource = dataSource
        grid.delegate = self
        grid.onSelectionChange = { [weak self] in self?.takeSelection() }
        grid.onClick = { [weak self] place in
            self?.anchor = self?.dataSource.itemIdentifier(for: place)
        }
        grid.onShiftClick = { [weak self] place in self?.selectRange(to: place) ?? false }
        grid.backgroundColors = [.clear]
        scrollView.drawsBackground = false
        scrollView.documentView = grid
        scrollView.hasVerticalScroller = true
    }

    func show(_ days: [PhotoDay], photoSize: Double) {
        layout.photoSize = photoSize
        let isUnchanged = days.map(\.photos) == self.days.map(\.photos)
        if isUnchanged { return }
        self.days = days
        photosById = Dictionary(
            uniqueKeysWithValues: days.flatMap(\.photos).map { photo in (photo.id, photo) })
        var snapshot = Snapshot()
        for day in days {
            snapshot.appendSections([day.id])
            snapshot.appendItems(day.photos.map(\.id), toSection: day.id)
        }
        dataSource.apply(snapshot, animatingDifferences: false)
        updateHeaders()
    }

    func select(_ selection: Set<Photo.ID>) {
        let places = Set(selection.compactMap { id in dataSource.indexPath(for: id) })
        if places != grid.selectionIndexPaths { grid.selectionIndexPaths = places }
    }

    func mark(_ marks: [Photo.ID: PhotoSession.Mark]) {
        if marks == self.marks { return }
        self.marks = marks
        for case let cell as PhotoCell in grid.visibleItems() {
            cell.mark = cell.photo.flatMap { photo in marks[photo.id] }
        }
    }

    func collectionView(
        _ collectionView: NSCollectionView, didSelectItemsAt indexPaths: Set<IndexPath>
    ) {
        takeSelection()
    }

    func collectionView(
        _ collectionView: NSCollectionView, didDeselectItemsAt indexPaths: Set<IndexPath>
    ) {
        takeSelection()
    }

    private func takeSelection() {
        let selected = grid.selectionIndexPaths.compactMap { place in
            dataSource.itemIdentifier(for: place)
        }
        photos.selection = Set(selected)
    }

    /// Returns false if there's nothing to start from.
    private func selectRange(to place: IndexPath) -> Bool {
        guard let anchor, let last = dataSource.itemIdentifier(for: place) else { return false }
        photos.selectRange(from: anchor, to: last)
        select(photos.selection)
        return true
    }

    private func makeDataSource() -> DataSource {
        let dataSource = DataSource(collectionView: grid) { [weak self] grid, place, id in
            let cell = grid.makeItem(withIdentifier: PhotoCell.identifier, for: place)
            if let self, let cell = cell as? PhotoCell, let photo = photosById[id] {
                cell.show(photo, images)
                cell.mark = marks[id]
            }
            return cell
        }
        dataSource.supplementaryViewProvider = { [weak self] grid, kind, place in
            let header = grid.makeSupplementaryView(
                ofKind: kind, withIdentifier: DayHeader.identifier, for: place)
            if let header = header as? DayHeader { self?.fill(header, at: place) }
            return header as? DayHeader
        }
        return dataSource
    }

    /// A day can get more photos while its header is on the screen.
    private func updateHeaders() {
        let kind = NSCollectionView.elementKindSectionHeader
        for place in grid.indexPathsForVisibleSupplementaryElements(ofKind: kind) {
            let header = grid.supplementaryView(forElementKind: kind, at: place)
            if let header = header as? DayHeader { fill(header, at: place) }
        }
    }

    private func fill(_ header: DayHeader, at place: IndexPath) {
        if days.indices.contains(place.section) { header.show(days[place.section], photos) }
    }
}
