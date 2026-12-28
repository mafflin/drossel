import DrosselCore
import Testing

struct CameraModelTests {
    @Test(arguments: [
        ("ILCE-5100", "Sony a5100", CameraShape.a5100),
        ("ILCE-6400", "Sony a6400", .a6400),
        ("ILCE-7RM3", "Sony a7R III", .fullSize),
        ("ILCE-7RM4A", "Sony a7R IVA", .fullSize),
        ("ILCE-7", "Sony a7", .fullSizeFirst),
        ("ILCE-7C", "Sony a7C", .a7c),
        ("ILCA-99M2", "Sony a99 II", .aMount),
        ("DSC-RX100M5A", "Sony RX100 VA", .pocket),
        ("DSC-RX0", "Sony RX0", .rx0),
        ("ZV-E10", "Sony ZV-E10", .zvE10),
        ("ILCE-1", "Sony a1", .generic),
    ])
    func `knows the name and shape`(code: String, name: String, shape: CameraShape) {
        let model = CameraModel(wifiName: "DIRECT-xxE0:\(code)")
        #expect(model.displayName == name)
        #expect(model.shape == shape)
    }

    @Test(arguments: ["DIRECT-xx-Printer", "DIRECT-xx:TV", ""])
    func `other networks have no model`(wifiName: String) {
        let model = CameraModel(wifiName: wifiName)
        #expect(model.displayName == nil)
        #expect(model.shape == .generic)
    }
}
