/// The remote control's functions as real cameras name them. Not taken from the app, so the tests
/// notice a wrong name there.
public enum CameraFunction {
    public static let getVersions = "getVersions"
    public static let getAvailable = "getAvailableApiList"
    public static let getStatus = "getEvent"
    public static let getWhiteBalances = "getAvailableWhiteBalance"
    public static let startShootingMode = "startRecMode"
    public static let startLiveView = "startLiveview"
    public static let stopLiveView = "stopLiveview"

    public static let holdFocus = "actHalfPressShutter"
    public static let releaseFocus = "cancelHalfPressShutter"
    public static let takePhoto = "actTakePicture"
    public static let awaitPhoto = "awaitTakePicture"
    public static let startBurst = "startContShooting"
    public static let stopBurst = "stopContShooting"
    public static let startVideo = "startMovieRec"
    public static let stopVideo = "stopMovieRec"

    public static let setBurst = "setContShootingMode"
    public static let setShootingKind = "setShootMode"
    public static let setAperture = "setFNumber"
    public static let setExposureCompensation = "setExposureCompensation"
    public static let setIso = "setIsoSpeedRate"
    public static let setSelfTimer = "setSelfTimer"
    public static let setShutterSpeed = "setShutterSpeed"
    public static let setWhiteBalance = "setWhiteBalance"
}
