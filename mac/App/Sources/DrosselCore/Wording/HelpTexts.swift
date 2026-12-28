public enum HelpText: String, TextKey {
    public static let group = "help"

    case camera, otherCamera
    case openMenuTitle, pickGoal, browseGoal, remoteGoal
    case connectTitle, connectText
}

/// What's written in Sony's menus.
enum MenuText: String, TextKey {
    static let group = "cameraMenus"

    case sendToSmartphone, sendToSmartphoneFunction, selectOnSmartphone, selectOnThisDevice
    case network, wireless, networkOrWireless, anyRemoteMenu, ownRemoteControl
    case controlWithSmartphone, turnedOn, connection, connectionInfo, singleConnection
    case application, applicationList, smartRemote
}
