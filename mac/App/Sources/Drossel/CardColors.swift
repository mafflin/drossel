import DrosselCore
import SwiftUI

/// How a camera's card is painted.
struct CardColors {
    let top: Color
    let bottom: Color
    /// Bright cards have dark text.
    let isBright: Bool
    /// How much lighter the card gets under the pointer.
    let shine: Double

    static let darkText = Palette.color(0x1D1D1F)

    private static let usualShine = 0.12
    /// The usual one can't be seen on light grey.
    private static let lightGreyShine = 0.4

    private static let lightGrey = CardColors(
        top: .white, bottom: Palette.color(0xDFDFE4), isBright: true, shine: lightGreyShine)
    private static let darkGrey = CardColors(
        top: Palette.color(0x6A6A70), bottom: Palette.color(0x48484C))

    var text: Color { isBright ? Self.darkText : .white }

    private init(top: Color, bottom: Color, isBright: Bool = false, shine: Double = usualShine) {
        self.top = top
        self.bottom = bottom
        self.isBright = isBright
        self.shine = shine
    }

    init(_ camera: CameraColor, in scheme: ColorScheme) {
        let swatch = Palette.swatch(camera)
        switch camera {
        case .grey: self = scheme == .dark ? .darkGrey : .lightGrey
        case .blue: self.init(top: swatch, bottom: Palette.color(0x0A69DC))
        case .orange: self.init(top: swatch, bottom: Palette.color(0xC44F00))
        case .purple: self.init(top: swatch, bottom: Palette.color(0x9A25B5))
        case .teal: self.init(top: swatch, bottom: Palette.color(0x007A87))
        case .yellow: self.init(top: Palette.color(0xFFE066), bottom: swatch, isBright: true)
        }
    }
}
