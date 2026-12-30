import DrosselCore
import SwiftUI

/// Between a title and the text below it.
private let titleGap: CGFloat = 2

/// The bar below the photos: what to save, how far it is, and what went wrong.
struct PhotoFooter: View {
    let session: PhotoSession
    let model: AppModel

    /// The photos don't move when the content changes.
    private static let minHeight: CGFloat = 56
    private static let gap: CGFloat = 12
    private static let sideMargin: CGFloat = 16
    private static let topMargin: CGFloat = 10

    var body: some View {
        VStack(spacing: 0) {
            Divider()
            HStack(spacing: Self.gap) { content }
                .padding(.horizontal, Self.sideMargin)
                .padding(.vertical, Self.topMargin)
                .frame(minHeight: Self.minHeight)
        }
    }

    @ViewBuilder private var content: some View {
        switch session.footer {
        case .choosing: SaveBar(session: session, model: model)
        case .saving:
            ProgressBar(saving: session.saving)
            addButton
            Button(CommonText.cancel.text) { model.cancelSaving(session) }
        case .reconnecting: reconnecting
        case .lost(let problem): lost(problem)
        case .stopped(let problem): stopped(problem)
        case .incomplete: incomplete
        case .saved: saved
        }
    }

    /// For photos selected while others are being saved.
    @ViewBuilder private var addButton: some View {
        let count = session.photosToAdd.count
        if count > 0 {
            Button(SavingText.saveMore.text(count: count)) { model.save(session) }
        }
    }

    private var reconnecting: some View {
        FooterMessage(title: SavingText.reconnecting.text, text: savedCount ?? "") {
            ProgressView().controlSize(.small)
            disconnectButton
        }
    }

    /// Without unsaved photos, the toolbar's button is enough.
    @ViewBuilder private var disconnectButton: some View {
        if session.saving.isUnfinished { Button(CommonText.cancel.text) { model.disconnect() } }
    }

    private func lost(_ problem: ConnectionProblem) -> some View {
        let isDisconnected = problem == .disconnected
        let text = withSavedCount(isDisconnected ? reopenAdvice : problem.advice)
        return FooterMessage(title: problem.title, text: text, isProblem: true) {
            if problem == .localNetworkIsBlocked { PrivacySettingsButton(page: .localNetwork) }
            disconnectButton
            Button(SavingText.reconnect.text) { model.connection.connectAgain() }.mainButton()
        }
    }

    /// The camera forgets what was picked on it.
    private var reopenAdvice: String {
        let key: SavingText = session.list.isPickedOnly ? .reopenAndPickAdvice : .reopenAdvice
        return key.text
    }

    private func stopped(_ problem: SaveProblem) -> some View {
        FooterMessage(
            title: problem.title.text,
            text: withSavedCount(problem.advice.text([.folder: folderName])),
            isProblem: true
        ) {
            FolderMenu(folders: model.folders)
            Button(CommonText.cancel.text) { model.cancelSaving(session) }
            Button(CommonText.tryAgain.text) { model.retrySaving(session) }.mainButton()
        }
    }

    @ViewBuilder private var incomplete: some View {
        let canRetry = (session.saving.transfer?.count(.failed) ?? 0) > 0
        let advice: SavingText = canRetry ? .canRetryAdvice : .cannotRetryAdvice
        FooterMessage(
            title: SavingText.incompleteTitle.text, text: withSavedCount(advice.text),
            isProblem: true
        ) {
            Button(CommonText.close.text) { session.saving.dismiss() }
            if canRetry {
                Button(CommonText.tryAgain.text) { model.retrySaving(session) }.mainButton()
            }
        }
    }

    private var saved: some View {
        let count = session.saving.transfer?.total ?? 0
        return FooterMessage(
            title: SavingText.savedTitle.text(count: count),
            text: SavingText.savedIn.text([.folder: folderName])
        ) {
            Button(SavingText.showInFinder.text, action: showInFinder)
            Button(SavingText.done.text) { session.saving.dismiss() }.mainButton()
        }
    }

    private func withSavedCount(_ advice: String) -> String {
        [savedCount, advice].joinedAsSentences
    }

    /// Nil if nothing was being saved.
    private var savedCount: String? {
        guard let transfer = session.saving.transfer else { return nil }
        return SavingText.savedSoFar.text([
            .saved: "\(transfer.count(.saved))", .total: "\(transfer.total)",
        ])
    }

    private var folderName: String { session.saving.transfer?.folder.name ?? "" }

    private func showInFinder() {
        if let folder = session.saving.transfer?.folder { NSWorkspace.shared.open(folder.url) }
    }
}

private struct FooterMessage<Actions: View>: View {
    let title: String
    let text: String
    var isProblem = false
    @ViewBuilder let actions: Actions

    var body: some View {
        if isProblem {
            Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.red)
        }
        VStack(alignment: .leading, spacing: titleGap) {
            Text(verbatim: title).font(.headline)
            Text(verbatim: text).font(.callout).foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        actions
    }
}

/// Redraws several times a second, so it's separate from the rest.
private struct ProgressBar: View {
    let saving: PhotoSaving

    private static let barGap: CGFloat = 6

    var body: some View {
        VStack(alignment: .leading, spacing: Self.barGap) {
            Text(verbatim: status)
            ProgressView(value: saving.fractionDone)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var status: String {
        guard let transfer = saving.transfer else { return "" }
        let current = min(transfer.total - transfer.unfinishedCount + 1, transfer.total)
        guard let timeLeft = saving.progress.timeLeft else {
            return SavingText.position.text([.current: "\(current)", .total: "\(transfer.total)"])
        }
        return SavingText.positionWithTime.text([
            .current: "\(current)", .total: "\(transfer.total)", .time: timeLeft.asTimeLeft,
        ])
    }
}

extension SaveProblem {
    fileprivate var title: SavingText {
        switch self {
        case .cannotSave: .cannotSaveTitle
        case .folderIsMissing: .folderIsMissingTitle
        }
    }

    fileprivate var advice: SavingText {
        switch self {
        case .cannotSave: .cannotSaveAdvice
        case .folderIsMissing: .folderIsMissingAdvice
        }
    }
}

extension Duration {
    private static let secondsInMinute = 60.0
    /// Shorter times are in seconds.
    private static let shortestInMinutes = 90.0

    /// For example `about 2 min left`.
    fileprivate var asTimeLeft: String {
        let seconds = self / .seconds(1)
        if seconds > Self.shortestInMinutes {
            let minutes = Int((seconds / Self.secondsInMinute).rounded())
            return SavingText.minutesLeft.text(count: minutes)
        }
        return SavingText.secondsLeft.text(count: max(1, Int(seconds.rounded(.up))))
    }
}
