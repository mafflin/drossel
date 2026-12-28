import DrosselCore
import SwiftUI

/// Why connecting failed, and what helps.
struct ProblemView: View {
    let camera: SavedCamera
    let problem: ConnectionProblem
    let model: AppModel

    var body: some View {
        CenteredMessage(model: camera.model, title: problem.title, text: problem.advice) {
            HStack {
                if problem.isAboutPassword {
                    Button(ProblemText.checkPassword.text, action: checkPassword)
                }
                if problem.canJoinByHand {
                    Button(CommonText.joinByHand.text) {
                        model.connection.connect(to: camera, .byHand)
                    }
                }
                if problem == .localNetworkIsBlocked {
                    PrivacySettingsButton(page: .localNetwork)
                }
                Button(CommonText.tryAgain.text) { model.connection.connect(to: camera) }
                    .mainButton()
                    .keyboardShortcut(.defaultAction)
            }
            if case .cannotJoin(let reason) = problem {
                Text(verbatim: ProblemText.macosReason.text([.reason: reason]))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
    }

    /// Closes the connection first, because its camera could change.
    private func checkPassword() {
        model.connection.disconnect()
        model.editWifi(of: camera)
    }
}

extension ConnectionProblem {
    fileprivate var isAboutPassword: Bool {
        switch self {
        case .cannotJoin, .cameraIsMissing, .noPassword: true
        default: false
        }
    }

    fileprivate var canJoinByHand: Bool {
        switch self {
        case .cannotJoin, .noAddress, .cameraIsMissing: true
        default: false
        }
    }
}
