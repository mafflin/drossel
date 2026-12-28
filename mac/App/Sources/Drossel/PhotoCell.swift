import AppKit
import Camera
import DrosselCore

/// One photo in the grid.
final class PhotoCell: NSCollectionViewItem {
    static let identifier = NSUserInterfaceItemIdentifier("photo")

    private(set) var photo: Photo?
    var mark: PhotoSession.Mark? {
        didSet {
            picture.mark = mark
            picture.setAccessibilityLabel(accessibilityText)
        }
    }

    private let picture = PhotoCellView()
    /// Starts loading, unless the photo is there already.
    private var load: () -> Task<Void, Never>? = { nil }
    private var loading: Task<Void, Never>?

    override func loadView() {
        view = picture
    }

    override var isSelected: Bool {
        didSet { updateFrame() }
    }

    /// Changes while the user drags a frame.
    override var highlightState: NSCollectionViewItem.HighlightState {
        didSet { updateFrame() }
    }

    func show(_ photo: Photo, _ images: PhotoImages) {
        stopLoading()
        self.photo = photo
        picture.toolTip = photo.name
        picture.setAccessibilityElement(true)
        picture.setAccessibilityRole(.image)
        picture.image = images.recent(photo)
        updateFrame()
        load = { [picture] in
            if picture.image != nil { return nil }
            return Task {
                let image = await images.load(photo)
                if !Task.isCancelled { picture.image = image }
            }
        }
        loading = load()
    }

    override func prepareForReuse() {
        super.prepareForReuse()
        stopLoading()
        load = { nil }
        picture.image = nil
        photo = nil
        mark = nil
    }

    override func viewWillAppear() {
        super.viewWillAppear()
        if loading == nil { loading = load() }
    }

    /// Otherwise the camera would send photos that aren't on the screen any more.
    override func viewDidDisappear() {
        super.viewDidDisappear()
        stopLoading()
    }

    private func stopLoading() {
        loading?.cancel()
        loading = nil
    }

    private var accessibilityText: String {
        let name = photo?.name ?? ""
        switch mark {
        case .saved: return PhotosText.photoIsSaved.text([.name: name])
        case .waiting: return PhotosText.photoIsWaiting.text([.name: name])
        case .saving: return PhotosText.photoIsSaving.text([.name: name])
        case .failed: return PhotosText.photoHasFailed.text([.name: name])
        case nil: return name
        }
    }

    private func updateFrame() {
        let willBeSelected = highlightState == .forSelection
        let willBeCleared = highlightState == .forDeselection
        picture.hasFrame = willBeSelected || (isSelected && !willBeCleared)
    }
}
