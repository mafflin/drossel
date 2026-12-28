public enum PhotosText: String, TextKey {
    public static let group = "photos"

    case loadingCount, count, pickedCount, skipped, skippedRaw, skippedSmall
    case nothingPickedTitle, nothingPickedAdvice
    case onlyRawTitle, onlyRawAdvice
    case onlyRawPickedTitle, onlyRawPickedAdvice
    case emptyCardTitle, emptyCardAdvice
    case everythingIsSavedTitle, everythingIsSavedAdvice
    case browseAll, filter, filterAll, filterNotSaved, photoSize
    case noDate, today, yesterday
    case selectDay, clearDay, selectNamedDay, clearNamedDay
    case photoIsSaved, photoIsWaiting, photoIsSaving, photoHasFailed
}

public enum SavingText: String, TextKey {
    public static let group = "saving"

    case saveTo, folder, otherFolder, chooseFolder
    case selected, selectedWithSaved
    case loadingPhotos, nothingToSave, saveAll, saveSelected, saveMore
    case position, positionWithTime, minutesLeft, secondsLeft
    case savedSoFar, savedTitle, savedIn, showInFinder, done
    case reconnecting, reconnect, reopenAdvice, reopenAndPickAdvice
    case incompleteTitle, canRetryAdvice, cannotRetryAdvice
    case cannotSaveTitle, cannotSaveAdvice
    case folderIsMissingTitle, folderIsMissingAdvice
}

/// Before something ends that the user has started.
public enum QuestionText: String, TextKey {
    public static let group = "questions"

    case stop
    case transferTitle, transferText, keepSaving
    case recordingTitle, recordingText, keepRecording
    case disconnectTitle, disconnectText, disconnectWhileSavingText
}
