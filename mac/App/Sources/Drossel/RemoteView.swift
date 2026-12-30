import DrosselCore
import SwiftUI

/// The live view, with the settings and the shutter next to it.
struct RemoteView: View {
    let session: RemoteSession
    let connectAgain: () -> Void

    /// Narrower, more settings would be cut off.
    private static let narrowestPanel: CGFloat = 300
    /// Until the user drags its edge. Fits the longest white balance.
    private static let usualPanel: CGFloat = 340
    /// Of the window's width, for the opened last photo.
    private static let openPhotoShare: CGFloat = 0.4

    @State private var controls: RemoteControls?
    @State private var windowWidth: CGFloat = 0

    var body: some View {
        LivePicture(display: session.display)
            .inspector(isPresented: .constant(true)) {
                VStack(spacing: 0) {
                    if let controls { panel(controls) }
                }
                .frame(maxHeight: .infinity)
                .inspectorColumnWidth(min: Self.narrowestPanel, ideal: Self.usualPanel)
                // Without the panel, there would be no shutter.
                .interactiveDismissDisabled()
            }
            .navigationSubtitle(RemoteText.title.text)
            .keepsMacAwake(!session.display.remote.isLost, withScreen: true)
            .onChange(of: session, initial: true) { controls = RemoteControls(session) }
            .onGeometryChange(for: CGFloat.self) { geometry in
                geometry.size.width
            } action: { width in
                windowWidth = width
            }
    }

    @ViewBuilder private func panel(_ controls: RemoteControls) -> some View {
        RemoteInspectorView(
            inspector: controls.inspector, mode: session.display.remote.status?.exposureModeText)
        if case .lost(let mayBeRecording) = session.display.remote.stage {
            LostCard(mayBeRecording: mayBeRecording, connectAgain: connectAgain)
        } else {
            ShutterPanel(
                remote: session.display.remote, controls: controls,
                openPhotoSide: windowWidth * Self.openPhotoShare)
        }
    }
}

/// Replaces the shutter.
private struct LostCard: View {
    let mayBeRecording: Bool
    let connectAgain: () -> Void

    private static let lineGap: CGFloat = 6
    private static let outerMargin: CGFloat = 12

    var body: some View {
        VStack(alignment: .leading, spacing: Self.lineGap) {
            Text(verbatim: ConnectionProblem.disconnected.title).font(.headline)
            Text(verbatim: advice.text)
            Button(RemoteText.connectAgain.text, action: connectAgain)
                .mainButton()
                .keyboardShortcut(.defaultAction)
        }
        .remoteProblemCard()
        .padding(Self.outerMargin)
    }

    private var advice: RemoteText { mayBeRecording ? .lostRecordingAdvice : .lostAdvice }
}
