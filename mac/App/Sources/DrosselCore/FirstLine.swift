import Foundation

extension String {
    /// The first line with text, without spaces around it. Text without line breaks stays as it is,
    /// so that the user can type spaces.
    public var firstLineWithText: String {
        guard contains(where: \.isNewline) else { return self }
        let lines = split(whereSeparator: \.isNewline)
            .map { line in line.trimmingCharacters(in: .whitespaces) }
        return lines.first { line in !line.isEmpty } ?? ""
    }
}
