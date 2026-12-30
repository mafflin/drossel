public enum RemoteText: String, TextKey {
    public static let group = "remote"

    case title, liveView, loadingSettings
    case takePhoto, recordVideo, stopRecording, shutterKey
    case releaseToShoot, releaseToCancel, releaseToStop, takingPhoto
    case lastPhoto, loadingLastPhoto, lastBurst, previewNote
    case continuousShooting, lostAdvice, lostRecordingAdvice, connectAgain
}

/// On top of the live view, for a moment.
public enum MessageText: String, TextKey {
    public static let group = "messages"

    case recording, takingPhotos, waitingForPicture
    case focused, cannotFocus, focusing
    case taken, noFocus, declined, unsure, notChanged, burstTaken, noBurstPreview
    case videoSaved, notRecorded, stillRecording
    case switchingToVideo, switchingToPhoto, startingVideo, savingVideo
}

/// The camera's settings and their values.
public enum SettingText: String, TextKey {
    public static let group = "settings"

    case mode, shooting, whiteBalance, shutterSpeed, aperture, exposure, iso, selfTimer
    case programMode, apertureMode, shutterMode, manualMode, apertureValue
    case resetHint, reset
    case auto, superiorAuto, timerOff, timerSeconds
    case daylight, shade, cloudy, incandescent, flash
    case fluorescentWarmWhite, fluorescentCoolWhite, fluorescentDayWhite, fluorescentDaylight
}

extension ShootingRow.Kind: TextKey {
    public static let group = "shooting"
}
