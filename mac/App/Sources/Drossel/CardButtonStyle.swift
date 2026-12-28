import SwiftUI

/// Black or white over the card, so the card's color shows through.
private let usualShade = (black: 0.07, white: 0.18)
private let hoveredShade = (black: 0.15, white: 0.35)
private let pressedShade = (black: 0.22, white: 0.45)

struct CardButtonColors {
    let usual: Color
    let hovered: Color
    let pressed: Color

    private static let mainOpacity = 0.92

    /// The white button on a colored card.
    static let main = CardButtonColors(
        usual: .white.opacity(mainOpacity), hovered: .white, pressed: Palette.color(0xDCDCE0))

    /// The round button in the corner.
    static let cornerOnBright = CardButtonColors(
        usual: .black.opacity(usualShade.black), hovered: .black.opacity(hoveredShade.black),
        pressed: .black.opacity(pressedShade.black))
    static let cornerOnDark = CardButtonColors(
        usual: .white.opacity(usualShade.white), hovered: .white.opacity(hoveredShade.white),
        pressed: .white.opacity(pressedShade.white))
}

/// A capsule that reacts to the pointer. Round if it's as wide as it's high.
struct CardButtonStyle: ButtonStyle {
    let colors: CardButtonColors

    func makeBody(configuration: Configuration) -> some View {
        CardButton(label: configuration.label, isPressed: configuration.isPressed, colors: colors)
    }
}

/// A style can't remember the pointer itself.
private struct CardButton<Label: View>: View {
    let label: Label
    let isPressed: Bool
    let colors: CardButtonColors

    @State private var isHovered = false

    var body: some View {
        label
            .background(color, in: .capsule)
            .contentShape(.capsule)
            .onHover { isInside in isHovered = isInside }
            .animation(.snappy, value: color)
    }

    private var color: Color {
        if isPressed { return colors.pressed }
        return isHovered ? colors.hovered : colors.usual
    }
}
