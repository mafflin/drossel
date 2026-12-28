import Testing

@testable import DrosselCore

struct CameraMenusTests {
    @Test(arguments: [
        ("ILCE-5100", MenuText.smartRemote, MenuText.wireless),
        ("ILCE-6400", .connection, .network),
        ("ILCE-6400A", .connection, .network),
        ("ILCE-9", .connectionInfo, .network),
        ("ILCA-77M2", .controlWithSmartphone, .wireless),
        ("ZV-1", .connection, .network),
        ("ILCE-7M9", .ownRemoteControl, .networkOrWireless),
    ])
    func `knows the menus of each model`(code: String, remote: MenuText, send: MenuText) {
        let menus = CameraMenus(of: CameraModel(wifiName: "DIRECT-xxE0:\(code)"))
        #expect(menus.remotePath.last == remote.text)
        #expect(menus.browsePath.first == send.text)
        #expect(menus.browsePath.last == MenuText.selectOnSmartphone.text)
        #expect(menus.pickPath.last == MenuText.selectOnThisDevice.text)
    }

    @Test func `has a general description without a camera`() {
        #expect(CameraMenus(of: nil).browsePath.first == MenuText.networkOrWireless.text)
    }
}
