import DrosselCore
import SwiftUI

extension View {
    /// The Mac doesn't go to sleep by itself meanwhile. The screen may, unless it's needed.
    func keepsMacAwake(_ isNeeded: Bool, withScreen: Bool = false) -> some View {
        task(id: isNeeded) {
            if isNeeded { await stayAwake(withScreen: withScreen) }
        }
    }
}

/// Any long time. A cancellation ends it early.
private let sleepTime: Duration = .seconds(60)

/// Until the task is cancelled.
private func stayAwake(withScreen: Bool) async {
    let options: ProcessInfo.ActivityOptions =
        withScreen ? [.userInitiated, .idleDisplaySleepDisabled] : .userInitiated
    let activity = ProcessInfo.processInfo.beginActivity(
        options: options, reason: CommonText.keepAwakeReason.text)
    defer { ProcessInfo.processInfo.endActivity(activity) }
    while !Task.isCancelled {
        try? await Task.sleep(for: sleepTime)
    }
}
