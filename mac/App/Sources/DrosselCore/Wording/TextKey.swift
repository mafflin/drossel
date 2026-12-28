/// The names of the texts in one group of `Resources/en.json`.
public protocol TextKey: RawRepresentable<String>, CaseIterable, Sendable {
    static var group: String { get }
}

/// What a text can have a placeholder for, such as `{name}`.
public enum Placeholder: String, CaseIterable, Sendable {
    case count
    case current
    case day
    case folder
    case name
    case parts
    case reason
    case saved
    case time
    case total
    case value
}

extension TextKey {
    public var text: String { text(count: nil, [:]) }

    public func text(_ values: [Placeholder: String]) -> String { text(count: nil, values) }

    /// Also fills in the count.
    public func text(count: Int, _ values: [Placeholder: String] = [:]) -> String {
        var allValues = values
        allValues[.count] = "\(count)"
        return text(count: Optional(count), allValues)
    }

    private func text(count: Int?, _ values: [Placeholder: String]) -> String {
        guard let entry = Wording.current.groups[Self.group]?[rawValue] else {
            assertionFailure("No text for \(Self.group).\(rawValue)")
            return rawValue
        }
        // In one pass, because a camera's name could look like a placeholder.
        return entry.text(count: count).replacing(/\{(\w+)\}/) { match in
            let placeholder = Placeholder(rawValue: String(match.output.1))
            guard let placeholder, let value = values[placeholder] else {
                assertionFailure("\(Self.group).\(rawValue) lacks \(match.output.1)")
                return String(match.output.0)
            }
            return value
        }
    }
}
