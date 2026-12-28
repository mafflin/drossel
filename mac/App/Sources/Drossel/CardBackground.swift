import SwiftUI

/// The colored tile of a camera's card.
struct CardBackground: View {
    let colors: CardColors
    let isHovered: Bool

    private static let corner: CGFloat = 24
    /// The text is on the darker end.
    private static let gradientStart = 0.1
    private static let gradientEnd = 0.72
    private static let rimOpacity = 0.35

    private static let shadowOpacity = 0.18
    private static let shadowRadius: CGFloat = 2
    private static let shadowDrop: CGFloat = 1
    private static let hoverShadowOpacity = 0.22
    private static let hoverShadowRadius: CGFloat = 8
    private static let hoverShadowDrop: CGFloat = 5

    var body: some View {
        shape
            .fill(gradient)
            .overlay { shape.fill(.white.opacity(isHovered ? colors.shine : 0)) }
            .overlay { shape.strokeBorder(rim) }
            .shadow(
                color: .black.opacity(isHovered ? Self.hoverShadowOpacity : Self.shadowOpacity),
                radius: isHovered ? Self.hoverShadowRadius : Self.shadowRadius,
                y: isHovered ? Self.hoverShadowDrop : Self.shadowDrop
            )
            .animation(.snappy, value: isHovered)
    }

    private var shape: RoundedRectangle { RoundedRectangle(cornerRadius: Self.corner) }

    private var gradient: LinearGradient {
        LinearGradient(
            stops: [
                Gradient.Stop(color: colors.top, location: Self.gradientStart),
                Gradient.Stop(color: colors.bottom, location: Self.gradientEnd),
            ],
            startPoint: .top, endPoint: .bottom)
    }

    /// Light from above.
    private var rim: LinearGradient {
        LinearGradient(
            colors: [.white.opacity(Self.rimOpacity), .clear], startPoint: .top, endPoint: .center)
    }
}
