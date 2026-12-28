import DrosselCore
import SwiftUI

private let sheetWidth: CGFloat = 440
private let edgeSpace: CGFloat = 20

/// A sheet in the style of System Settings: a title, grouped rows, and buttons below them.
struct FormSheet<Rows: View, Buttons: View>: View {
    let title: String
    @ViewBuilder let rows: Rows
    @ViewBuilder let buttons: Buttons

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(verbatim: title)
                .font(.headline)
                .padding(.horizontal, edgeSpace)
                .padding(.top, edgeSpace)
            Form { rows }
                .formStyle(.grouped)
                .scrollDisabled(true)
                .fixedSize(horizontal: false, vertical: true)
            HStack { buttons }
                .padding(.horizontal, edgeSpace)
                .padding(.bottom, edgeSpace)
        }
        .frame(width: sheetWidth)
    }
}

/// Small grey text below a group of rows.
struct FormHint: View {
    let text: String

    var body: some View {
        Text(verbatim: text)
            .font(.footnote)
            .foregroundStyle(.secondary)
    }
}

/// Mac text fields accept pasted line breaks, so this one removes them.
struct OneLineField: View {
    let label: String
    @Binding var text: String
    var example = ""
    var mostCharacters = Int.max

    var body: some View {
        TextField(label, text: $text, prompt: Text(verbatim: example))
            .lineLimit(1)
            .autocorrectionDisabled()
            .onChange(of: text) { text = String(text.firstLineWithText.prefix(mostCharacters)) }
    }
}
