import DrosselCore
import SwiftUI

/// The live view, with the settings and the shutter next to it.
struct RemoteView: View {
    /// What the user does. Belongs to one session.
    @MainActor private struct Controls {
        let inspector: RemoteInspector
        let shutter: ShutterPress

        init(_ session: RemoteSession) {
            inspector = RemoteInspector(session)
            shutter = ShutterPress(session)
        }
    }

    let session: RemoteSession
    let connectAgain: () -> Void

    private static let panelWidth: CGFloat = 300

    @State private var controls: Controls?

    var body: some View {
        HStack(spacing: 0) {
            LivePicture(display: session.display)
            VStack(spacing: 0) {
                if let controls { panel(controls) }
            }
            .frame(width: Self.panelWidth)
            .frame(maxHeight: .infinity)
        }
        .navigationSubtitle(RemoteText.title.text)
        .keepsMacAwake(!session.display.remote.isLost, withScreen: true)
        .onChange(of: session, initial: true) { controls = Controls(session) }
    }

    @ViewBuilder private func panel(_ controls: Controls) -> some View {
        RemoteInspectorView(
            inspector: controls.inspector, mode: session.display.remote.status?.exposureModeText)
        if case .lost(let mayBeRecording) = session.display.remote.stage {
            LostCard(mayBeRecording: mayBeRecording, connectAgain: connectAgain)
        } else {
            ShutterPanel(
                remote: session.display.remote, inspector: controls.inspector,
                shutter: controls.shutter)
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
