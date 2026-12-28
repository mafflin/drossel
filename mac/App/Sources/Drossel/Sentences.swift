private let sentenceSeparator = " "

extension [String?] {
    /// Leaves out those that are nil.
    var joinedAsSentences: String {
        compactMap(\.self).joined(separator: sentenceSeparator)
    }
}
