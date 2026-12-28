import AppKit
import DrosselCore

/// Fills its area with the photo. Selected photos have a frame around them.
final class PhotoCellView: NSView {
    var image: CGImage? {
        didSet { needsDisplay = true }
    }
    var hasFrame = false {
        didSet { needsDisplay = true }
    }
    var mark: PhotoSession.Mark? {
        didSet { if mark != oldValue { updateMark() } }
    }

    private static let cornerRadius = 6.0
    private static let frameWidth = 3.0
    private static let frameDistance = 5.0
    private static let badgeSize = 22.0
    private static let badgeDistance = 6.0
    private static let dimmedOpacity: Float = 0.45

    private let photoLayer = CALayer()
    private let frameLayer = CALayer()
    private let badge = NSImageView()
    private let spinner = NSProgressIndicator()

    init() {
        super.init(frame: .zero)
        wantsLayer = true
        photoLayer.contentsGravity = .resizeAspectFill
        photoLayer.masksToBounds = true
        photoLayer.cornerRadius = Self.cornerRadius
        frameLayer.borderWidth = Self.frameWidth
        frameLayer.cornerRadius = Self.cornerRadius + Self.frameDistance
        layer?.addSublayer(photoLayer)
        layer?.addSublayer(frameLayer)
        spinner.style = .spinning
        spinner.controlSize = .small
        spinner.isDisplayedWhenStopped = false
        addAbovePhoto(badge)
        addAbovePhoto(spinner)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("Not used with Interface Builder")
    }

    override var wantsUpdateLayer: Bool { true }

    /// Also called when dark mode changes.
    override func updateLayer() {
        withoutAnimation {
            photoLayer.contents = image
            photoLayer.opacity = isDimmed ? Self.dimmedOpacity : 1
            photoLayer.backgroundColor = NSColor.quaternaryLabelColor.cgColor
            frameLayer.borderColor = NSColor.controlAccentColor.cgColor
            frameLayer.isHidden = !hasFrame
        }
    }

    override func layout() {
        super.layout()
        withoutAnimation {
            photoLayer.frame = bounds
            frameLayer.frame = bounds.insetBy(dx: -Self.frameDistance, dy: -Self.frameDistance)
            badge.frame = badgeFrame
            spinner.frame = badgeFrame
        }
    }

    /// The badge must not catch clicks on the photo.
    override func hitTest(_ point: NSPoint) -> NSView? {
        super.hitTest(point) == nil ? nil : self
    }

    private var isDimmed: Bool { mark == .saved || mark == .saving }

    /// At the bottom right.
    private var badgeFrame: NSRect {
        NSRect(
            x: bounds.width - Self.badgeSize - Self.badgeDistance, y: Self.badgeDistance,
            width: Self.badgeSize, height: Self.badgeSize)
    }

    private func updateMark() {
        switch mark {
        case .saved: badge.image = symbol("checkmark.circle.fill", .systemGreen)
        case .failed: badge.image = symbol("exclamationmark.circle.fill", .systemRed)
        case .saving, nil: badge.image = nil
        }
        if mark == .saving { spinner.startAnimation(nil) } else { spinner.stopAnimation(nil) }
        needsDisplay = true
    }

    private func symbol(_ name: String, _ color: NSColor) -> NSImage? {
        let style = NSImage.SymbolConfiguration(paletteColors: [.white, color])
            .applying(NSImage.SymbolConfiguration(textStyle: .title2))
        return NSImage(systemSymbolName: name, accessibilityDescription: nil)?
            .withSymbolConfiguration(style)
    }

    private func addAbovePhoto(_ view: NSView) {
        view.wantsLayer = true
        view.layer?.zPosition = 1
        addSubview(view)
    }

    private func withoutAnimation(_ change: () -> Void) {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        change()
        CATransaction.commit()
    }
}
