import DrosselCore
import SwiftUI

@main
struct DrosselApp: App {
    /// Until the user changes it.
    private static let windowSize = CGSize(width: 960, height: 680)
    private static let windowId = "main"
    /// Both with the Command key.
    private static let addCameraKey: KeyEquivalent = "n"
    private static let helpKey: KeyEquivalent = "?"

    @NSApplicationDelegateAdaptor private var delegate: AppDelegate

    var body: some Scene {
        Window(CommonText.appName.text, id: Self.windowId) {
            MainView(model: delegate.model)
        }
        .defaultSize(Self.windowSize)
        .commands {
            CommandGroup(replacing: .newItem) {
                Button(CommonText.addCameraWithDots.text) { delegate.model.addCamera() }
                    .keyboardShortcut(Self.addCameraKey)
                    .disabled(!delegate.model.canAddCamera)
            }
            ConnectionCommands(model: delegate.model)
            CommandGroup(replacing: .help) {
                Button(CommonText.appHelp.text) { delegate.model.isHelpOpen = true }
                    .keyboardShortcut(Self.helpKey)
                    .disabled(delegate.model.wifiForm != nil)
            }
        }
    }
}

@MainActor
final class AppDelegate: NSObject, NSApplicationDelegate {
    /// Lazy, because `NSObject` can be created on any thread, but the model can't.
    private(set) lazy var model = AppModel()

    /// Longer than the camera may take to stop a burst.
    private static let leaveTimeout: Duration = .seconds(12)

    func applicationShouldTerminateAfterLastWindowClosed(_ application: NSApplication) -> Bool {
        true
    }

    /// The user may have deleted photos in the Finder.
    func applicationDidBecomeActive(_ notification: Notification) {
        Task { await model.connection.photoSession?.list.refreshSaved() }
    }

    /// Otherwise the Mac could stay on the camera's Wi-Fi, without internet.
    func applicationShouldTerminate(
        _ application: NSApplication
    ) -> NSApplication.TerminateReply {
        guard model.confirmStoppingSaving(), model.confirmStoppingVideo() else {
            showWindow(of: application)
            return .terminateCancel
        }
        guard model.connection.isActive else { return .terminateNow }
        Task {
            let canQuit = await leaveCamera()
            application.reply(toApplicationShouldTerminate: canQuit)
            if !canQuit { showWindow(of: application) }
        }
        return .terminateLater
    }

    /// Returns false if the camera goes on recording.
    private func leaveCamera() async -> Bool {
        guard await model.stopVideo() else { return false }
        await model.connection.finish(timeout: Self.leaveTimeout)
        return true
    }

    /// Closing the window also quits the app, so it may be gone already.
    private func showWindow(of application: NSApplication) {
        let mainWindow = application.windows.first { window in
            window.styleMask.contains(.titled) && !(window is NSPanel)
        }
        mainWindow?.makeKeyAndOrderFront(nil)
    }
}
