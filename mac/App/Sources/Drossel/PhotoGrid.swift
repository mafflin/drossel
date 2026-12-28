import AppKit
import Camera
import DrosselCore
import SwiftUI

/// Apple's grid, because SwiftUI's can't select like the Finder.
struct PhotoGrid: NSViewRepresentable {
    let photos: PhotoList
    let days: [PhotoDay]
    let selection: Set<Photo.ID>
    let marks: [Photo.ID: PhotoSession.Mark]
    let photoSize: Double

    func makeCoordinator() -> PhotoGridController {
        PhotoGridController(photos)
    }

    func makeNSView(context: Context) -> NSScrollView {
        context.coordinator.scrollView
    }

    func updateNSView(_ view: NSScrollView, context: Context) {
        context.coordinator.show(days, photoSize: photoSize)
        context.coordinator.select(selection)
        context.coordinator.mark(marks)
    }
}
