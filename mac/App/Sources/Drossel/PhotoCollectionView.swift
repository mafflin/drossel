import AppKit

/// Adds what's missing for selecting like in the Finder.
final class PhotoCollectionView: NSCollectionView {
    var onSelectionChange: () -> Void = {}
    /// A click on a photo without Shift.
    var onClick: (IndexPath) -> Void = { _ in }
    /// Returns false to handle the click like any other.
    var onShiftClick: (IndexPath) -> Bool = { _ in false }

    /// So that ⌘A and the arrow keys work right away.
    override func viewDidMoveToWindow() {
        super.viewDidMoveToWindow()
        window?.makeFirstResponder(self)
    }

    /// By itself, the grid doesn't select everything between two photos.
    override func mouseDown(with event: NSEvent) {
        guard let place = indexPathForItem(at: convert(event.locationInWindow, from: nil)) else {
            return super.mouseDown(with: event)
        }
        let hasShift = event.modifierFlags.contains(.shift)
        if hasShift && onShiftClick(place) { return }
        onClick(place)
        super.mouseDown(with: event)
    }

    override func keyDown(with event: NSEvent) {
        guard event.charactersIgnoringModifiers == KeyCharacter.escape else {
            return super.keyDown(with: event)
        }
        deselectAll(nil)
        onSelectionChange()
    }

    /// Only reports clicks by itself, not the menu.
    override func selectAll(_ sender: Any?) {
        super.selectAll(sender)
        onSelectionChange()
    }
}
