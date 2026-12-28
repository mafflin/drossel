import Camera
import FakeCamera
import Testing

/// With made-up replies.
struct ListingTests {
    private let fake = FakeCamera()
    private let camera: SonyCamera

    init() {
        camera = SonyCamera(address: fake.address, timeout: .seconds(2))
    }

    @Test func `model is found in the a6400's own description file`() async throws {
        fake.setFile(
            "/DmsDescPush.xml", "<root><friendlyName>SonyDigitalMediaServer</friendlyName></root>"
        )
        fake.setFile(FakeCamera.devicePath, "<root><friendlyName>ILCE-6400</friendlyName></root>")
        #expect(try await camera.connect().model == "ILCE-6400")
    }

    @Test func `unknown camera still connects`() async throws {
        #expect(try await camera.connect().model == nil)
    }

    @Test func `camera that is off is unreachable`() async {
        fake.close()
        await expectUnreachable { try await camera.connect() }
        await expectUnreachable { try await camera.pickedPhotos() }
    }

    @Test func `nothing picked never falls back to the whole card`() async throws {
        fake.fillFolder(FakeCamera.cardFolder, [fake.photo("1", "DSC1.JPG")])
        #expect(try await camera.pickedPhotos().isEmpty)
        #expect(fake.soapBodies.count == 1)
        #expect(try await camera.everyPhoto().map(\.isPicked) == [false])
    }

    @Test func `whole card is an error only if nothing at all is offered`() async throws {
        await expectRefused { try await camera.everyPhoto() }
        fake.fillFolder(FakeCamera.pickedFolder, [fake.photo("1", "DSC1.JPG")])
        #expect(try await camera.everyPhoto().count == 1)
    }

    @Test func `one lost reply doesn't lose the list`() async throws {
        let camera = SonyCamera(address: fake.address, retryDelay: .milliseconds(1))
        fake.fillFolder(FakeCamera.pickedFolder, [fake.photo("1", "DSC1.JPG")])
        fake.loseNextListing()
        #expect(try await camera.pickedPhotos().count == 1)
    }

    @Test func `impossible numbers don't crash the app`() async throws {
        fake.setFolder(FakeCamera.pickedFolder) { _, _ in
            "<a><NumberReturned>5000000000000000000</NumberReturned>"
                + "<TotalMatches>9223372036854775807</TotalMatches></a>"
        }
        #expect(try await camera.pickedPhotos().isEmpty)
    }

    @Test func `long lists are read completely when the camera sends short pages`() async throws {
        let folders = [#"<container id="a&amp;b"/>"#, #"<container id="day2"/>"#]
        let firstDay = (1...120).map { number in fake.photo("a\(number)", "DSC\(number).JPG") }
        let secondDay = (1...60).map { number in fake.photo("b\(number)", "DSC9\(number).JPG") }
        fake.fillFolder(FakeCamera.cardFolder, folders, cap: 1)
        fake.fillFolder("a&amp;b", firstDay, cap: 7)
        fake.fillFolder("day2", secondDay)
        let photos = try await camera.everyPhoto()
        #expect(photos.count == 180)
        #expect(Set(photos.map(\.id)).count == 180)
    }

    @Test func `folders that contain each other don't loop forever`() async throws {
        fake.fillFolder(FakeCamera.cardFolder, [#"<container id="x"/>"#])
        fake.fillFolder(
            "x",
            [
                #"<container id="\#(FakeCamera.cardFolder)"/>"#, #"<container id="x"/>"#,
                fake.photo("1", "DSC1.JPG"),
            ]
        )
        #expect(try await camera.everyPhoto().count == 1)
    }

    @Test func `wrong total doesn't loop forever`() async throws {
        let entry = fake.photo("1", "DSC1.JPG").replacing("<", with: "&lt;")
            .replacing("dc:", with: "").replacing("upnp:", with: "")
        fake.setFolder(FakeCamera.pickedFolder) { start, _ in
            let entries = start == 0 ? entry : ""
            return "<a><Result>&lt;list>\(entries)&lt;/list></Result>"
                + "<NumberReturned>\(start == 0 ? 1 : 0)</NumberReturned>"
                + "<TotalMatches>99</TotalMatches></a>"
        }
        #expect(try await camera.pickedPhotos().count == 1)
        #expect(fake.soapBodies.count == 2)
    }

    @Test func `RAW photo has previews but no original`() async throws {
        fake.fillFolder(FakeCamera.pickedFolder, [fake.photo("1", "DSC1.ARW", original: nil)])
        let photo = try await onlyPhoto()
        #expect(photo.isRaw)
        #expect(!photo.isOriginalWithheld)
        #expect(photo.original == nil)
        #expect(photo.previews.count == 3)
    }

    @Test func `unmarked JPEG of a RAW photo is not taken for the original`() async throws {
        let jpeg = #"protocolInfo="http-get:*:image/jpeg:*" size="9""#
        fake.fillFolder(FakeCamera.pickedFolder, [fake.photo("1", "DSC1.ARW", original: jpeg)])
        #expect(try await onlyPhoto().original == nil)
    }

    @Test func `real RAW file is used if a camera offers one`() async throws {
        let raw = #"protocolInfo="http-get:*:image/x-sony-arw:*""#
        fake.fillFolder(FakeCamera.pickedFolder, [fake.photo("1", "DSC1.ARW", original: raw)])
        #expect(try await onlyPhoto().original?.saveName == "DSC1.ARW")
    }

    @Test func `original is recognised without a size`() async throws {
        let withoutSize = #"protocolInfo="http-get:*:image/jpeg:*""#
        fake.fillFolder(
            FakeCamera.pickedFolder, [fake.photo("1", "DSC1.JPG", original: withoutSize)])
        #expect(try await onlyPhoto().original?.saveName == "DSC1.JPG")
    }

    @Test func `JPEG without an original is reported as withheld`() async throws {
        fake.fillFolder(FakeCamera.pickedFolder, [fake.photo("1", "DSC1.JPG", original: nil)])
        #expect(try await onlyPhoto().isOriginalWithheld)
    }

    @Test func `videos and links to other hosts are ignored`() async throws {
        let entries = [
            fake.photo("1", "C0001.MP4", type: "videoItem"),
            fake.photo("2", "DSC2.JPG", host: "http://example.com"),
            fake.photo("3", "DSC3.JPG"),
        ]
        fake.fillFolder(FakeCamera.pickedFolder, entries)
        #expect(try await camera.pickedPhotos().map(\.name) == ["DSC3.JPG"])
    }

    @Test func `photo name can't point to another folder`() async throws {
        fake.fillFolder(FakeCamera.pickedFolder, [fake.photo("1", "../../DSC1.JPG")])
        #expect(try await onlyPhoto().original?.saveName == ".._.._DSC1.JPG")
    }

    @Test(arguments: ["not xml", "", #"<!DOCTYPE a [<!ENTITY b "c">]><a>&b;</a>"#])
    func `garbage and DOCTYPE replies are reported`(reply: String) async {
        fake.setFolder(FakeCamera.pickedFolder) { _, _ in reply }
        await #expect {
            try await camera.pickedPhotos()
        } throws: { error in
            if case CameraError.badReply = error { true } else { false }
        }
    }

    @Test func `transfer start and end use Sony's exact commands`() async throws {
        #expect(try await camera.startTransfer())
        #expect(try await camera.finishTransfer())
        let service = "urn:schemas-sony-com:service:XPushList:1"
        #expect(
            fake.soapActions == ["\"\(service)#X_TransferStart\"", "\"\(service)#X_TransferEnd\""]
        )
        #expect(fake.soapBodies[1].contains("<ErrCode>0</ErrCode>"))
        fake.refusePush()
        #expect(try await !camera.startTransfer())
    }

    private func onlyPhoto() async throws -> Photo {
        let photos = try await camera.pickedPhotos()
        #expect(photos.count == 1)
        return try #require(photos.first)
    }
}
