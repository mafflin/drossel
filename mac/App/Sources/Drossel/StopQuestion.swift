import AppKit
import DrosselCore

/// Asks before something ends that the user has started. A Mac dialog, because it also works
/// without a window.
@MainActor
enum StopQuestion {
    private struct Buttons {
        var stop = QuestionText.stop.text
        let keep: String
    }

    /// Returns whether to stop.
    static func askAboutPhotos() -> Bool {
        ask(.transferTitle, .transferText, Buttons(keep: QuestionText.keepSaving.text))
    }

    /// Returns whether to stop.
    static func askAboutVideo() -> Bool {
        ask(.recordingTitle, .recordingText, Buttons(keep: QuestionText.keepRecording.text))
    }

    /// Returns whether to disconnect.
    static func askAboutDisconnecting(isSaving: Bool) -> Bool {
        ask(
            .disconnectTitle, isSaving ? .disconnectWhileSavingText : .disconnectText,
            Buttons(stop: CommonText.disconnect.text, keep: CommonText.cancel.text))
    }

    private static func ask(
        _ title: QuestionText, _ text: QuestionText, _ buttons: Buttons
    ) -> Bool {
        let question = NSAlert()
        question.messageText = title.text
        question.informativeText = text.text
        question.addButton(withTitle: buttons.stop).hasDestructiveAction = true
        question.addButton(withTitle: buttons.keep).keyEquivalent = KeyCharacter.escape
        return question.runModal() == .alertFirstButtonReturn
    }
}
