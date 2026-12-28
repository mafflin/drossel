package drossel.camera

/**
 * What the cameras call their functions. Separate from the app's own list, so that tests notice
 * typos in it.
 */
object SonyFunction {
    const val GET_VERSIONS = "getVersions"
    const val GET_AVAILABLE = "getAvailableApiList"
    const val GET_STATUS = "getEvent"
    const val START_SHOOTING_MODE = "startRecMode"
    const val START_LIVE_VIEW = "startLiveview"
    const val STOP_LIVE_VIEW = "stopLiveview"
    const val HOLD_FOCUS = "actHalfPressShutter"
    const val RELEASE_FOCUS = "cancelHalfPressShutter"
    const val TAKE_PHOTO = "actTakePicture"
    const val AWAIT_PHOTO = "awaitTakePicture"
    const val START_CONTINUOUS = "startContShooting"
    const val SET_SHOOTING_KIND = "setShootMode"
    const val START_VIDEO = "startMovieRec"
    const val STOP_VIDEO = "stopMovieRec"
    const val SET_SELF_TIMER = "setSelfTimer"
    const val SET_EXPOSURE_COMPENSATION = "setExposureCompensation"
    const val SET_APERTURE = "setFNumber"
    const val SET_SHUTTER_SPEED = "setShutterSpeed"
    const val SET_ISO = "setIsoSpeedRate"
    const val STOP_CONTINUOUS = "stopContShooting"
    const val SET_CONTINUOUS = "setContShootingMode"
    const val SET_WHITE_BALANCE = "setWhiteBalance"
    const val GET_WHITE_BALANCES = "getAvailableWhiteBalance"
}
