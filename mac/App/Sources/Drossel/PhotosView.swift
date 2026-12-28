import DrosselCore
import SwiftUI

/// The photos on the camera.
struct PhotosView: View {
    let session: PhotoSession
    let model: AppModel

    private static let partSeparator = ", "

    @AppStorage(PhotoSize.key) private var photoSize = PhotoSize.usual

    var body: some View {
        VStack(spacing: 0) {
            content
            if hasFooter { PhotoFooter(session: session, model: model) }
        }
        .navigationSubtitle(subtitle)
        .keepsMacAwake(session.footer == .saving)
    }

    private var list: PhotoList { session.list }

    /// An interrupted transfer matters even if the camera lists nothing any more.
    private var hasFooter: Bool { !list.photos.isEmpty || session.saving.transfer != nil }

    @ViewBuilder private var content: some View {
        if let reason = list.emptyReason {
            ContentUnavailableView {
                Label(reason.title, systemImage: "photo.on.rectangle.angled")
            } description: {
                Text(verbatim: reason.advice)
            } actions: {
                if list.canBrowseAll {
                    Button(PhotosText.browseAll.text) { session.browseAll() }
                }
            }
            .frame(maxHeight: .infinity)
        } else if list.shownPhotos.isEmpty {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            PhotoGrid(
                photos: list, days: list.days, selection: list.selection,
                marks: session.marks, photoSize: photoSize
            )
            .id(ObjectIdentifier(list))  // Each list needs its own grid.
        }
    }

    private var subtitle: String {
        let count = list.photos.count
        // The list can stay incomplete if the camera is gone.
        let isLoading = !list.isComplete && session.footer == .choosing
        if isLoading { return PhotosText.loadingCount.text(count: count) }
        if !list.isPickedOnly { return PhotosText.count.text(count: count) }
        return [PhotosText.pickedCount.text(count: count), skipped].joinedAsSentences
    }

    /// Nil if the camera can send everything that was picked.
    private var skipped: String? {
        let raw = list.rawCount > 0 ? PhotosText.skippedRaw.text(count: list.rawCount) : nil
        let copies =
            list.smallCopyCount > 0
            ? PhotosText.skippedSmall.text(count: list.smallCopyCount) : nil
        let parts = [raw, copies].compactMap(\.self)
        if parts.isEmpty { return nil }
        return PhotosText.skipped.text([.parts: parts.joined(separator: Self.partSeparator)])
    }
}

extension PhotoList.EmptyReason {
    fileprivate var title: String { titleKey.text }
    fileprivate var advice: String { adviceKey.text }

    private var titleKey: PhotosText {
        switch self {
        case .nothingPicked: .nothingPickedTitle
        case .onlyRaw: .onlyRawTitle
        case .onlyRawPicked: .onlyRawPickedTitle
        case .emptyCard: .emptyCardTitle
        case .everythingIsSaved: .everythingIsSavedTitle
        }
    }

    private var adviceKey: PhotosText {
        switch self {
        case .nothingPicked: .nothingPickedAdvice
        case .onlyRaw: .onlyRawAdvice
        case .onlyRawPicked: .onlyRawPickedAdvice
        case .emptyCard: .emptyCardAdvice
        case .everythingIsSaved: .everythingIsSavedAdvice
        }
    }
}
