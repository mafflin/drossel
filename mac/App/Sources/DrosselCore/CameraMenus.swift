/// What to open on a camera, one menu after another. The menus are from Sony's help guides and
/// only partly checked on an a5100 and a6400.
public struct CameraMenus: Sendable {
    private struct ModelGroup {
        let models: Regex<Substring>
        let menus: CameraMenus

        init(_ models: Regex<Substring>, _ menus: CameraMenus) {
            self.models = models
            self.menus = menus
        }
    }

    /// For choosing the photos on the Mac.
    public var browsePath: [String] { (sendMenus + [.selectOnSmartphone]).map(\.text) }
    /// For photos picked on the camera.
    public var pickPath: [String] { (sendMenus + [.selectOnThisDevice]).map(\.text) }
    public var remotePath: [String] { remoteMenus.map(\.text) }

    private let sendMenus: [MenuText]
    private let remoteMenus: [MenuText]

    /// Unknown cameras get a general description.
    public init(of model: CameraModel?) {
        let code = model?.code ?? ""
        self =
            Self.groups.first { group in code.wholeMatch(of: group.models) != nil }?.menus
            ?? Self.general
    }

    private init(send sendMenus: [MenuText], remote remoteMenus: [MenuText]) {
        self.sendMenus = sendMenus
        self.remoteMenus = remoteMenus
    }

    private static let general = CameraMenus(
        send: [.networkOrWireless, .sendToSmartphone],
        remote: [.anyRemoteMenu, .ownRemoteControl])

    /// Cameras with the same menus. Computed, because a `Regex` can't be shared between threads.
    private static var groups: [ModelGroup] {
        let interchangeableNetwork = /ILCE-(?:6[14]00A?|6600|7M3|7RM[34]A?|7C|9M2)/
        let fixedLensNetwork =
            /DSC-(?:RX100M5A|RX100M6|RX100M7A?|RX10M4|HX9[59]|WX[78]00)|ZV-1A?/
        return [
            ModelGroup(/ILCE-(?:5[01]00|6[035]00|7M2|7RM2|7S|7SM2)/, application),
            ModelGroup(
                /DSC-(?:RX100M[345]|RX10M[23]|RX1RM2|HX[69]0V?|HX80|HX400V?|WX500)/, application),
            ModelGroup(/ILCA-77M2/, wireless),
            ModelGroup(/ILCA-99M2/, wirelessInfo),
            ModelGroup(interchangeableNetwork, network),
            ModelGroup(fixedLensNetwork, network),
            ModelGroup(/ILCE-9/, networkInfo),
            ModelGroup(/DSC-RX0/, networkSingle),
        ]
    }

    private static let application = CameraMenus(
        send: [.wireless, .sendToSmartphone],
        remote: [.application, .applicationList, .smartRemote])
    private static let wireless = CameraMenus(
        send: [.wireless, .sendToSmartphone], remote: [.wireless, .controlWithSmartphone])
    private static let wirelessInfo = CameraMenus(
        send: [.wireless, .sendToSmartphone],
        remote: [.wireless, .controlWithSmartphone, .turnedOn, .connectionInfo])
    private static let network = CameraMenus(
        send: [.network, .sendToSmartphoneFunction, .sendToSmartphone],
        remote: [.network, .controlWithSmartphone, .turnedOn, .connection])
    private static let networkInfo = CameraMenus(
        send: [.network, .sendToSmartphone],
        remote: [.network, .controlWithSmartphone, .turnedOn, .connectionInfo])
    private static let networkSingle = CameraMenus(
        send: [.network, .sendToSmartphone],
        remote: [
            .network, .controlWithSmartphone, .turnedOn, .singleConnection, .connectionInfo,
        ])
}
