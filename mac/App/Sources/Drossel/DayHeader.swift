import AppKit
import Camera
import DrosselCore
import SwiftUI

/// The title above a day's photos.
final class DayHeader: NSView, NSCollectionViewElement {
    static let identifier = NSUserInterfaceItemIdentifier("day")

    private var content: NSHostingView<DayTitle>?

    func show(_ day: PhotoDay, _ photos: PhotoList) {
        let title = DayTitle(day: day, photos: photos)
        if let content {
            content.rootView = title
            return
        }
        let newContent = NSHostingView(rootView: title)
        newContent.frame = bounds
        newContent.autoresizingMask = [.width, .height]
        addSubview(newContent)
        content = newContent
    }
}

private struct DayTitle: View {
    let day: PhotoDay
    let photos: PhotoList

    var body: some View {
        HStack {
            Text(verbatim: day.title()).font(.headline)
            Spacer()
            Button(buttonText.text) { photos.toggle(day) }
                .buttonStyle(.link)
                .accessibilityLabel(spokenButtonText.text([.day: day.title()]))
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        // Photos scroll below it.
        .background(Color(nsColor: .windowBackgroundColor))
    }

    private var buttonText: PhotosText { photos.isSelected(day) ? .clearDay : .selectDay }

    /// For screen readers.
    private var spokenButtonText: PhotosText {
        photos.isSelected(day) ? .clearNamedDay : .selectNamedDay
    }
}
