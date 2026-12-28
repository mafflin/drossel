import Foundation

#if canImport(CoreGraphics)
    import CoreGraphics  // On Linux, it's part of Foundation.
#endif

/// A camera's card on its way to another place. The others make room, but the order only changes
/// once the user lets go.
public struct CardDrag: Sendable {
    public let id: SavedCamera.ID

    private let order: [SavedCamera.ID]
    /// Where the cards are without dragging, in the same order.
    private let slots: [CGRect]
    private let start: Int
    private var target: Int
    private var translation = CGSize.zero

    /// Nil if there's nothing to change places with.
    public init?(
        _ id: SavedCamera.ID, order: [SavedCamera.ID], slots: [SavedCamera.ID: CGRect]
    ) {
        let knownSlots = order.compactMap { other in slots[other] }
        guard order.count > 1, knownSlots.count == order.count,
            let start = order.firstIndex(of: id)
        else { return nil }
        self.id = id
        self.order = order
        self.slots = knownSlots
        self.start = start
        target = start
    }

    /// The card whose place it gets.
    public var targetId: SavedCamera.ID { order[target] }

    /// `translation` is from where the drag started.
    public mutating func move(by translation: CGSize) {
        self.translation = translation
        let card = slots[start].offsetBy(dx: translation.width, dy: translation.height)
        let distances = slots.map { slot in hypot(slot.midX - card.midX, slot.midY - card.midY) }
        let nearest = distances.indices.min { first, second in
            distances[first] < distances[second]
        }
        target = nearest ?? start
    }

    /// How far a card is from its usual place.
    public func offset(of card: SavedCamera.ID) -> CGSize {
        if card == id { return translation }
        guard let place = order.firstIndex(of: card) else { return .zero }
        let from = slots[place]
        let to = slots[placeWhileDragging(place)]
        return CGSize(width: to.minX - from.minX, height: to.minY - from.minY)
    }

    /// The ones between the start and the target move by one.
    private func placeWhileDragging(_ place: Int) -> Int {
        if place > start && place <= target { return place - 1 }
        if place < start && place >= target { return place + 1 }
        return place
    }
}
