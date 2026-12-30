package drossel.camera

/** What the cameras call the values in their status. */
object StatusField {
    const val CAMERA = "cameraStatus"
    const val FOCUS = "focusStatus"
    const val EXPOSURE_MODE = "currentExposureMode"
    const val EXPOSURE_COMPENSATION = "currentExposureCompensation"

    /** Whether it goes in thirds or halves. 0 if it can't be changed. */
    const val EXPOSURE_COMPENSATION_STEPS = "stepIndexOfExposureCompensation"
    const val SELF_TIMER = "currentSelfTimer"
    const val APERTURE = "currentFNumber"
    const val SHUTTER_SPEED = "currentShutterSpeed"
    const val ISO = "currentIsoSpeedRate"
    const val WHITE_BALANCE = "currentWhiteBalanceMode"
    const val RECORDING_TIME = "recordingTime"
}

/** What the cameras call the settings in their status, each with its value and choices. */
object StatusEntry {
    const val EXPOSURE_COMPENSATION = "exposureCompensation"
    const val SELF_TIMER = "selfTimer"
    const val APERTURE = "fNumber"
    const val SHUTTER_SPEED = "shutterSpeed"
    const val ISO = "isoSpeedRate"
    const val WHITE_BALANCE = "whiteBalance"
}

/** What the cameras say in [StatusField.CAMERA] and [StatusField.FOCUS]. */
object StatusValue {
    const val SAVING = "StillCapturing"
    const val NOT_FOCUSING = "Not Focusing"
    const val FOCUSING = "Focusing"
    const val FOCUSED = "Focused"
    const val FOCUSED_ON_MOVING_SUBJECT = "Focused With Following Subject Movement"
    const val FOCUS_FAILED = "Failed"
}
