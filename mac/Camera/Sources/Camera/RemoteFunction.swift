/// Sony's names of the remote control's functions.
enum RemoteFunction: String {
    case getVersions
    case getAvailable = "getAvailableApiList"
    case getStatus = "getEvent"
    case startShootingMode = "startRecMode"
    case startLiveView = "startLiveview"
    case stopLiveView = "stopLiveview"
    case holdFocus = "actHalfPressShutter"
    case releaseFocus = "cancelHalfPressShutter"
    case takePhoto = "actTakePicture"
    case awaitPhoto = "awaitTakePicture"
    case startBurst = "startContShooting"
    case stopBurst = "stopContShooting"
    case setBurst = "setContShootingMode"
    case setShootingKind = "setShootMode"
    case startVideo = "startMovieRec"
    case stopVideo = "stopMovieRec"
    case setSelfTimer
    case setExposureCompensation
    case setAperture = "setFNumber"
    case setShutterSpeed
    case setIso = "setIsoSpeedRate"
    case setWhiteBalance
    case getWhiteBalances = "getAvailableWhiteBalance"
}
