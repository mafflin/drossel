import AppKit
import DrosselCore
import SwiftUI

/// Lets the user hold the shutter with the mouse or the space bar. SwiftUI's buttons can't be
/// held, and wouldn't notice when the app loses the keyboard.
struct ShutterInput: NSViewRepresentable {
    let controls: RemoteControls
    let label: String

    func makeNSView(context: Context) -> ShutterInputView {
        ShutterInputView(controls)
    }

    func updateNSView(_ view: ShutterInputView, context: Context) {
        view.setAccessibilityLabel(label)
    }
}

/// Also gets the arrow keys for the settings. While the last photo is open, it only closes that.
final class ShutterInputView: NSView {
    private enum Key {
        static let space: UInt16 = 49
        static let left: UInt16 = 123
        static let right: UInt16 = 124
        static let down: UInt16 = 125
        static let up: UInt16 = 126
    }

    /// From the button's middle, compared to its width. A bit outside still counts as on it.
    private static let awayDistance = 0.85

    private let shutter: ShutterPress
    private let inspector: RemoteInspector
    private let lastPhoto: LastPhotoViewer

    init(_ controls: RemoteControls) {
        shutter = controls.shutter
        inspector = controls.inspector
        lastPhoto = controls.lastPhoto
        super.init(frame: .zero)
        setAccessibilityElement(true)
        setAccessibilityRole(.button)
        cancelWhen(NSWindow.didResignKeyNotification)
        // A menu swallows the end of a press.
        cancelWhen(NSMenu.didBeginTrackingNotification)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("Only created in code")
    }

    override var acceptsFirstResponder: Bool { true }

    /// So that the keys work right away.
    override func viewDidMoveToWindow() {
        super.viewDidMoveToWindow()
        window?.makeFirstResponder(self)
    }

    override func viewWillMove(toWindow newWindow: NSWindow?) {
        super.viewWillMove(toWindow: newWindow)
        if newWindow == nil { shutter.cancel() }
    }

    override func resignFirstResponder() -> Bool {
        shutter.cancel()
        return super.resignFirstResponder()
    }

    override func mouseDown(with event: NSEvent) {
        window?.makeFirstResponder(self)
        if lastPhoto.isOpen { return lastPhoto.close() }
        shutter.press()
    }

    override func mouseDragged(with event: NSEvent) {
        let place = convert(event.locationInWindow, from: nil)
        let distance = hypot(place.x - bounds.midX, place.y - bounds.midY)
        shutter.move(isAway: distance > bounds.width * Self.awayDistance)
    }

    override func mouseUp(with event: NSEvent) {
        shutter.release()
    }

    override func keyDown(with event: NSEvent) {
        switch event.keyCode {
        case _ where lastPhoto.isOpen: break
        case Key.space where event.isARepeat: break
        case Key.space: shutter.press()
        case Key.up: inspector.moveSelection(by: -1)
        case Key.down: inspector.moveSelection(by: 1)
        case Key.left: inspector.changeSelected(by: -1)
        case Key.right: inspector.changeSelected(by: 1)
        default: super.keyDown(with: event)
        }
    }

    override func keyUp(with event: NSEvent) {
        if event.keyCode == Key.space { shutter.release() } else { super.keyUp(with: event) }
    }

    /// While Command is down, macOS doesn't tell when another key is let go.
    override func flagsChanged(with event: NSEvent) {
        if event.modifierFlags.contains(.command) { shutter.cancel() }
        super.flagsChanged(with: event)
    }

    override func isAccessibilityEnabled() -> Bool {
        lastPhoto.isOpen || shutter.canClick
    }

    override func accessibilityPerformPress() -> Bool {
        guard isAccessibilityEnabled() else { return false }
        if lastPhoto.isOpen { lastPhoto.close() } else { shutter.click() }
        return true
    }

    private func cancelWhen(_ name: Notification.Name) {
        NotificationCenter.default.addObserver(
            self, selector: #selector(cancelPress), name: name, object: nil)
    }

    @objc private func cancelPress() {
        shutter.cancel()
    }
}
