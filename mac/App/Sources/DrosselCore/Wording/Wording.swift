import Foundation

/// The app's whole wording, from `Resources/en.json`. The code only has the keys.
struct Wording: Decodable, Sendable {
    static let current = load()

    private static let language = "en"
    private static let fileType = "json"

    /// By the group's name, then by the key's.
    let groups: [String: [String: WordingEntry]]

    init(from decoder: any Decoder) throws {
        groups = try decoder.singleValueContainer().decode([String: [String: WordingEntry]].self)
    }

    private static func load() -> Wording {
        guard let file, let contents = try? Data(contentsOf: file),
            let wording = try? JSONDecoder().decode(Wording.self, from: contents)
        else { preconditionFailure("\(language).\(fileType) is missing or broken") }
        return wording
    }

    private static var file: URL? {
        let bundled = Bundle.main.url(forResource: language, withExtension: fileType)
        #if DEBUG
            return bundled ?? sourceFile
        #else
            return bundled
        #endif
    }

    #if DEBUG
        /// For tests, which have no app bundle.
        private static let sourceFile = URL(
            filePath: "../../../Resources/\(language).\(fileType)",
            relativeTo: URL(filePath: #filePath))
    #endif
}

/// A text with placeholders such as `{name}`.
enum WordingEntry: Decodable, Sendable {
    case always(String)
    /// With another text for exactly one.
    case counted(one: String, other: String)

    private enum Form: String, CodingKey {
        case one
        case other
    }

    init(from decoder: any Decoder) throws {
        if let text = try? decoder.singleValueContainer().decode(String.self) {
            self = .always(text)
            return
        }
        let forms = try decoder.container(keyedBy: Form.self)
        self = .counted(
            one: try forms.decode(String.self, forKey: .one),
            other: try forms.decode(String.self, forKey: .other))
    }

    /// Without a count, it's the text for many.
    func text(count: Int?) -> String {
        switch self {
        case .always(let text): text
        case .counted(let one, let other): count == 1 ? one : other
        }
    }
}
