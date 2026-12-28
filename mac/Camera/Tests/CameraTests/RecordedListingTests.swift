import Camera
import FakeCamera
import Testing

/// With replies recorded from real cameras.
struct RecordedListingTests {
    private let fake = FakeCamera()
    private let camera: SonyCamera

    init() {
        camera = SonyCamera(address: fake.address, timeout: .seconds(2))
    }

    @Test func `a5100 picked photo offers the original`() async throws {
        fake.playA5100()
        let photos = try await camera.pickedPhotos()
        let photo = try #require(photos.first)
        #expect(photos.count == 1)
        #expect(photo.name == "DSC00029.JPG")
        let day = try #require(CameraDay(year: 2025, month: 1, day: 10))
        #expect(photo.takenAt == CameraTime(day: day, hour: 10, minute: 2, second: 0))
        #expect(photo.isPicked)
        #expect(!photo.isOriginalWithheld)
        #expect(photo.previews.map(\.kind) == [.thumbnail, .small, .large])
        let original = try #require(photo.original)
        #expect(original.kind == .original)
        #expect(original.size == 4_456_448)
        #expect(original.saveName == "DSC00029.JPG")
        // The camera needs this odd query back exactly as it sent it.
        let query = "%3aimage%2fjpeg%3a%2a%214456448%21%21%21%21"
        #expect(original.url.absoluteString.hasSuffix(query))
    }

    @Test func `a5100 photo in both lists appears once and counts as picked`() async throws {
        fake.playA5100()
        let photos = try await camera.everyPhoto()
        #expect(photos.map(\.isPicked) == [true])
    }

    @Test func `a5100 card is listed from the newest day, without its videos`() async throws {
        fake.playA5100Card()
        #expect(try await camera.connect().model == "ILCE-5100")
        #expect(try await camera.pickedPhotos().isEmpty)
        let photos = try await camera.everyPhoto()
        #expect(photos.count == FakeCamera.a5100CardPhotos)
        #expect(photos.allSatisfy { photo in !photo.isPicked && !photo.isOriginalWithheld })
        #expect(try days(of: photos) == [10, 9, 8, 7, 6, 5])
    }

    @Test func `a6400 card is listed from the newest day, with originals`() async throws {
        fake.playA6400Card()
        #expect(try await camera.connect().model == "ILCE-6400")
        #expect(try await camera.pickedPhotos().isEmpty)
        var pages: [[Photo]] = []
        for try await page in camera.allPhotos().prefix(3) { pages.append(page) }
        #expect(try pages.map(days) == [[21], [20], [19]])
        #expect(pages.map(\.count) == [5, 6, 4])
        #expect(pages.joined().allSatisfy { photo in photo.original?.size != nil })
    }

    @Test func `day that can't be read is an error, not a shorter card`() async throws {
        fake.playA6400Card()
        await expectRefused { try await camera.everyPhoto() }
        // Also if there are picked photos.
        fake.fillFolder(FakeCamera.pickedFolder, [fake.photo("1", "DSC1.JPG")])
        await expectRefused { try await camera.everyPhoto() }
    }

    /// Without repeating a day.
    private func days(of photos: [Photo]) throws -> [Int] {
        var days: [Int] = []
        for photo in photos {
            let day = try #require(photo.takenAt).day.day
            if days.last != day { days.append(day) }
        }
        return days
    }
}
