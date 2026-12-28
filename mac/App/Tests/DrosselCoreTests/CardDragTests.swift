import Foundation
import Testing

@testable import DrosselCore

#if canImport(CoreGraphics)
    import CoreGraphics  // On Linux, it's part of Foundation.
#endif

/// Three cards: two in the first row, one in the second.
struct CardDragTests {
    private let order = ["a", "b", "c"]
    private let slots = [
        "a": CGRect(x: 0, y: 0, width: 200, height: 100),
        "b": CGRect(x: 210, y: 0, width: 200, height: 100),
        "c": CGRect(x: 0, y: 110, width: 200, height: 100),
    ]

    @Test func `the card follows the pointer`() throws {
        var drag = try #require(CardDrag("a", order: order, slots: slots))
        drag.move(by: CGSize(width: 30, height: 20))
        #expect(drag.offset(of: "a") == CGSize(width: 30, height: 20))
    }

    @Test func `a short drag changes nothing`() throws {
        var drag = try #require(CardDrag("a", order: order, slots: slots))
        drag.move(by: CGSize(width: 90, height: 0))
        #expect(drag.targetId == "a")
        #expect(drag.offset(of: "b") == .zero)
    }

    @Test func `the cards in between make room`() throws {
        var drag = try #require(CardDrag("a", order: order, slots: slots))
        drag.move(by: CGSize(width: 0, height: 100))
        #expect(drag.targetId == "c")
        #expect(drag.offset(of: "b") == CGSize(width: -210, height: 0))
        #expect(drag.offset(of: "c") == CGSize(width: 210, height: -110))
    }

    @Test func `cards also make room backwards`() throws {
        var drag = try #require(CardDrag("b", order: order, slots: slots))
        drag.move(by: CGSize(width: -200, height: 0))
        #expect(drag.targetId == "a")
        #expect(drag.offset(of: "a") == CGSize(width: 210, height: 0))
        #expect(drag.offset(of: "c") == .zero)
    }

    @Test func `letting go outside the cards uses the nearest place`() throws {
        var drag = try #require(CardDrag("a", order: order, slots: slots))
        drag.move(by: CGSize(width: 900, height: -300))
        #expect(drag.targetId == "b")
    }

    @Test func `a single card can't be dragged`() {
        #expect(CardDrag("a", order: ["a"], slots: slots) == nil)
    }
}
