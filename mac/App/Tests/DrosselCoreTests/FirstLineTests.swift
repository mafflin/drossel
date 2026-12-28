import DrosselCore
import Testing

struct FirstLineTests {
    @Test(arguments: [
        ("abcd1234\nsecond\nthird", "abcd1234"),
        ("\r\n\n  abcd1234  \r\nsecond", "abcd1234"),
        ("abcd1234\n", "abcd1234"),
        ("\n \n", ""),
    ])
    func `pasting several lines keeps the first one with text`(pasted: String, kept: String) {
        #expect(pasted.firstLineWithText == kept)
    }

    @Test func `spaces can be typed`() {
        #expect("My camera ".firstLineWithText == "My camera ")
    }
}
