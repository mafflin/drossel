import DrosselCore
import Testing

struct PhotoSizeTests {
    @Test func `photos get bigger and smaller in equal steps`() {
        let bigger = PhotoSize.bigger(than: PhotoSize.usual)

        #expect(bigger > PhotoSize.usual)
        #expect(PhotoSize.smaller(than: bigger) == PhotoSize.usual)
    }

    @Test func `photos don't get bigger than with the slider`() {
        let biggest = PhotoSize.range.upperBound

        #expect(PhotoSize.bigger(than: biggest - 1) == biggest)
    }

    @Test func `photos don't get smaller than with the slider`() {
        let smallest = PhotoSize.range.lowerBound

        #expect(PhotoSize.smaller(than: smallest + 1) == smallest)
    }
}
