import AppKit
import DrosselCore
import SwiftUI

struct CameraIcon: View {
    let model: CameraModel

    /// In the app's resources.
    private static let folder = "cameras"
    private static let fileType = "svg"

    var body: some View {
        if let drawing {
            Image(nsImage: drawing)
                .resizable()
                .scaledToFit()
                .accessibilityHidden(true)
        }
    }

    private var drawing: NSImage? {
        let file = Bundle.main.url(
            forResource: model.shape.rawValue, withExtension: Self.fileType,
            subdirectory: Self.folder)
        return file.flatMap { file in NSImage(contentsOf: file) }
    }
}
