import AppKit
import SwiftUI

/// Closes a popover with Esc, a click elsewhere, or when the user switches to another app. Belongs
/// behind the button of the popover, and only while it's open.
///
/// macOS could do that too, but then the button doesn't get the click that closes the popover.
struct PopoverCloser: NSViewRepresentable {
    let close: () -> Void

    func makeNSView(context: Context) -> PopoverCloserView {
        PopoverCloserView(close: close)
    }

    func updateNSView(_ view: PopoverCloserView, context: Context) {}
}

final class PopoverCloserView: NSView {
    private static let escapeKey: UInt16 = 53
    private static let watchedEvents: NSEvent.EventTypeMask = [
        .leftMouseDown, .rightMouseDown, .otherMouseDown, .keyDown,
    ]

    private let close: () -> Void
    private var monitor: Any?

    init(close: @escaping () -> Void) {
        self.close = close
        super.init(frame: .zero)
        NotificationCenter.default.addObserver(
            self, selector: #selector(closeNow), name: NSApplication.didResignActiveNotification,
            object: nil)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("Only created in code")
    }

    override func viewWillMove(toWindow newWindow: NSWindow?) {
        super.viewWillMove(toWindow: newWindow)
        stopWatching()
        if newWindow != nil { startWatching() }
    }

    private func startWatching() {
        monitor = NSEvent.addLocalMonitorForEvents(matching: Self.watchedEvents) {
            [weak self] event in
            guard let self else { return event }
            return passOn(event)
        }
    }

    private func stopWatching() {
        if let monitor { NSEvent.removeMonitor(monitor) }
        monitor = nil
    }

    /// Nil if nothing else should get the event.
    private func passOn(_ event: NSEvent) -> NSEvent? {
        if event.type != .keyDown {
            closeAfterClickElsewhere(event)
            return event
        }
        guard event.keyCode == Self.escapeKey else { return event }
        close()
        return nil
    }

    private func closeAfterClickElsewhere(_ click: NSEvent) {
        if isOnButton(click) || isInPopover(click) { return }
        // Only after the click has arrived, so that the shutter still knows about the popover.
        Task { close() }
    }

    /// The button closes the popover by itself.
    private func isOnButton(_ click: NSEvent) -> Bool {
        click.window === window && bounds.contains(convert(click.locationInWindow, from: nil))
    }

    private func isInPopover(_ click: NSEvent) -> Bool {
        guard let parent = click.window?.parent else { return false }
        return parent === window
    }

    @objc private func closeNow() {
        close()
    }
}
