/// Used on several screens, or by the whole app.
public enum CommonText: String, TextKey {
    public static let group = "common"

    case appName, appHelp, help
    case addCamera, addCameraWithDots, cancel, close, disconnect, joinByHand, tryAgain
    case openSystemSettings, keepAwakeReason
}

/// Only in the menu bar.
public enum CommandText: String, TextKey {
    public static let group = "commands"

    case camera, savePhotos, biggerPhotos, smallerPhotos
}

public enum CamerasText: String, TextKey {
    public static let group = "cameras"

    case firstCameraTitle, firstCameraText
    case connect, connectTo, notUsedYet, lastUsed
    case moreOptions, renameWithDots, wifiDetailsWithDots, moveLeft, moveRight, color
    case renameTitle, nameLabel, rename
    case forgetWithDots, forgetQuestion, forgetText, forget
}

extension CameraColor: TextKey {
    public static let group = "colors"
}

public enum WifiFormText: String, TextKey {
    public static let group = "wifiForm"

    case title, wifiName, password, passwordHint, passwordNotSaved
    case enterManually, lookAgain, add, save
    case looking, lookingHint, nothingFound, nothingFoundHint, chooseCamera
}

public enum ConnectionText: String, TextKey {
    public static let group = "connection"

    case joining, finding, startingLiveView, offlineHint
    case locationTitle, locationText, localNetworkTitle, localNetworkText
    case joinTitle, joinText, joinPassword, copyPassword, joinLocationHint
}

public enum ProblemText: String, TextKey {
    public static let group = "problems"

    case checkPassword, macosReason
    case noPasswordTitle, noPasswordAdvice
    case wifiIsOffTitle, wifiIsOffAdvice
    case cameraIsMissingTitle, cameraIsMissingAdvice
    case cannotJoinTitle, cannotJoinAdvice
    case noAddressTitle, noAddressAdvice
    case noAnswerTitle, noAnswerAdvice
    case localNetworkIsBlockedTitle, localNetworkIsBlockedAdvice
    case badReplyTitle, badReplyAdvice
    case noLiveViewTitle, noLiveViewAdvice
    case wrongModeTitle, wrongModeAdvice
    case smallCopiesTitle, smallCopiesAdvice
    case disconnectedTitle, disconnectedAdvice
    case remoteControlIsOpenTitle, remoteControlIsOpenAdvice
}
