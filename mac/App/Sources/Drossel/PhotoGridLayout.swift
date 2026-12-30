import AppKit
import DrosselCore

/// As many equal columns as fit, with each day's header staying at the top.
@MainActor
final class PhotoGridLayout {
    /// The smallest width of a photo.
    var photoSize = PhotoSize.usual {
        didSet {
            if photoSize != oldValue { collectionLayout.invalidateLayout() }
        }
    }

    private(set) lazy var collectionLayout = NSCollectionViewCompositionalLayout {
        [weak self] _, environment in
        self?.makeSection(gridWidth: environment.container.effectiveContentSize.width)
    }

    private static let gap = 14.0
    private static let sideMargin = 20.0
    /// Room for the frame around selected photos.
    private static let topMargin = 5.0
    private static let bottomMargin = 14.0
    private static let headerHeight = 36.0
    private static let heightPerWidth = 2.0 / 3

    private func makeSection(gridWidth: CGFloat) -> NSCollectionLayoutSection {
        let width = max(gridWidth - 2 * Self.sideMargin, photoSize)
        let columns = max(1, Int((width + Self.gap) / (photoSize + Self.gap)))
        let photoWidth = (width - Double(columns - 1) * Self.gap) / Double(columns)

        let photo = NSCollectionLayoutItem(
            layoutSize: NSCollectionLayoutSize(
                widthDimension: .absolute(photoWidth), heightDimension: .fractionalHeight(1)))
        let row = NSCollectionLayoutGroup.horizontal(
            layoutSize: NSCollectionLayoutSize(
                widthDimension: .fractionalWidth(1),
                heightDimension: .absolute(photoWidth * Self.heightPerWidth)),
            subitems: Array(repeating: photo, count: columns))
        row.interItemSpacing = .fixed(Self.gap)

        let section = NSCollectionLayoutSection(group: row)
        section.interGroupSpacing = Self.gap
        section.contentInsets = NSDirectionalEdgeInsets(
            top: Self.topMargin, leading: Self.sideMargin, bottom: Self.bottomMargin,
            trailing: Self.sideMargin)
        section.boundarySupplementaryItems = [makeHeader()]
        return section
    }

    private func makeHeader() -> NSCollectionLayoutBoundarySupplementaryItem {
        let header = NSCollectionLayoutBoundarySupplementaryItem(
            layoutSize: NSCollectionLayoutSize(
                widthDimension: .fractionalWidth(1), heightDimension: .absolute(Self.headerHeight)),
            elementKind: NSCollectionView.elementKindSectionHeader,
            alignment: .top)
        header.pinToVisibleBounds = true
        return header
    }
}
