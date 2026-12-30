import AppKit
import DrosselCore
import SwiftUI

/// The mockup's colors.
enum Palette {
    /// The one chosen in the Mac's settings.
    static let accent = Color.accentColor

    /// For the remote control.
    static let remoteProblem = color(0x55201C)
    static let inactiveShutter = color(0x777777)
    static let blackShutter = color(0x1D1D1F)
    static let shutterGlass = color(0x787880)
    static let recording = color(0xF2453D)
    static let good = color(0x7EE095)
    static let bad = color(0xFFB4AB)

    /// Apple's system colors, for the cameras.
    static func swatch(_ camera: CameraColor) -> Color {
        switch camera {
        case .grey: color(0x8E8E93)
        case .blue: color(0x0088FF)
        case .orange: color(0xFF8D28)
        case .purple: color(0xCB30E0)
        case .teal: color(0x00C3D0)
        case .yellow: color(0xFFCC00)
        }
    }

    static func color(_ rgb: Int) -> Color {
        Color(nsColor: NSColor(rgb: rgb))
    }
}

extension NSColor {
    /// Where red, green and blue are in the number, in bits.
    private static let channelPlaces = [16, 8, 0]
    private static let brightest = 0xFF

    /// For example `0x1F6488`.
    fileprivate convenience init(rgb: Int) {
        let channels = Self.channelPlaces.map { place in
            CGFloat((rgb >> place) & Self.brightest) / CGFloat(Self.brightest)
        }
        self.init(srgbRed: channels[0], green: channels[1], blue: channels[2], alpha: 1)
    }
}

extension View {
    /// The one button on a screen that most people want.
    func mainButton() -> some View {
        buttonStyle(.borderedProminent)
    }
}
