import SwiftUI

private let innerMargin: CGFloat = 12
private let cardCorner: CGFloat = 10

extension View {
    /// The background for a problem with the remote control.
    func remoteProblemCard() -> some View {
        foregroundStyle(.white)
            .padding(innerMargin)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Palette.remoteProblem, in: .rect(cornerRadius: cardCorner))
    }
}
