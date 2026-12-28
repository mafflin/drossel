import DrosselCore
import SwiftUI

/// The smallest width of a photo in the grid. Kept for the next start.
enum PhotoSize {
    static let key = "photoSize"
    static let usual = 150.0
    static let range = 100.0...280.0
}

struct PhotoFilterPicker: View {
    @Bindable var photos: PhotoList

    var body: some View {
        Picker(PhotosText.filter.text, selection: $photos.filter) {
            Text(verbatim: PhotosText.filterAll.text).tag(PhotoList.Filter.all)
            Text(verbatim: PhotosText.filterNotSaved.text).tag(PhotoList.Filter.notSaved)
        }
        .pickerStyle(.segmented)
        .labelsHidden()
    }
}

struct PhotoSizeSlider: View {
    private static let width: CGFloat = 110
    private static let sideMargin: CGFloat = 10

    @AppStorage(PhotoSize.key) private var photoSize = PhotoSize.usual

    var body: some View {
        Slider(value: $photoSize, in: PhotoSize.range)
            .frame(width: Self.width)
            .padding(.horizontal, Self.sideMargin)
            .accessibilityLabel(PhotosText.photoSize.text)
            .help(PhotosText.photoSize.text)
    }
}
