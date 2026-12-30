import Testing

@testable import DrosselCore

struct MiniatureTests {
    private let oldDecoded = DecodedPreview(preview: oldPreview, picture: "old picture")

    @Test func `there's none before the first photo`() {
        #expect(Miniature(nil, decoded: oldDecoded) == nil)
    }

    @Test func `there's none after a burst`() {
        #expect(Miniature(.burst, decoded: oldDecoded) == nil)
    }

    @Test func `the first photo loads without a picture`() throws {
        let nothing: DecodedPreview<String>? = nil

        let miniature = try #require(Miniature(.loading(before: nil), decoded: nothing))

        #expect(miniature.isLoading)
        #expect(miniature.picture == nil)
    }

    @Test func `shows the photo before while a new one loads`() throws {
        let miniature = try #require(
            Miniature(.loading(before: oldPreview), decoded: oldDecoded))

        #expect(miniature.isLoading)
        #expect(miniature.picture == "old picture")
        #expect(miniature.loadedPicture == nil)
    }

    @Test func `counts as loading until its own picture can be drawn`() throws {
        let miniature = try #require(Miniature(.loaded(newPreview), decoded: oldDecoded))

        #expect(miniature.isLoading)
        #expect(miniature.loadedPicture == nil)
    }

    @Test func `is ready once its own picture can be drawn`() throws {
        let miniature = try #require(Miniature(.loaded(oldPreview), decoded: oldDecoded))

        #expect(!miniature.isLoading)
        #expect(miniature.loadedPicture == "old picture")
    }

    @Test func `an unreadable photo has none`() {
        let unreadable = DecodedPreview<String>(preview: newPreview, picture: nil)

        #expect(Miniature(.loaded(newPreview), decoded: unreadable) == nil)
    }
}
