import Foundation

/// JSON as the remote control uses it. Cameras may send a number as a text, or the other way round.
enum JsonValue: Hashable, Sendable {
    case null
    case flag(Bool)
    case number(Int)
    case text(String)
    case list([JsonValue])
    case object([String: JsonValue])

    /// Nil for other fields, and for empty texts.
    func text(_ field: String) -> String? {
        guard let text = self[field].asText, !text.isEmpty else { return nil }
        return text
    }

    func number(_ field: String) -> Int? { self[field].asNumber }

    /// Nil for anything but numbers and texts.
    var asText: String? {
        switch self {
        case .text(let text): text
        case .number(let number): String(number)
        default: nil
        }
    }

    /// Nil for anything but whole numbers.
    var asNumber: Int? {
        switch self {
        case .number(let number): number
        case .text(let text): Int(text)
        default: nil
        }
    }

    subscript(_ field: String) -> JsonValue {
        if case .object(let fields) = self { fields[field] ?? .null } else { .null }
    }

    /// Empty if it isn't a list.
    var items: [JsonValue] {
        if case .list(let items) = self { items } else { [] }
    }

    /// The texts in a list.
    var texts: [String] { items.compactMap(\.asText) }
}

extension JsonValue: Codable {
    init(from decoder: any Decoder) throws {
        let value = try decoder.singleValueContainer()
        if let flag = try? value.decode(Bool.self) {
            self = .flag(flag)
        } else if let number = try? value.decode(Int.self) {
            self = .number(number)
        } else if let fraction = try? value.decode(Double.self) {
            self = .text(String(fraction))
        } else if let text = try? value.decode(String.self) {
            self = .text(text)
        } else if let items = try? value.decode([JsonValue].self) {
            self = .list(items)
        } else if let fields = try? value.decode([String: JsonValue].self) {
            self = .object(fields)
        } else {
            self = .null
        }
    }

    func encode(to encoder: any Encoder) throws {
        var value = encoder.singleValueContainer()
        switch self {
        case .null: try value.encodeNil()
        case .flag(let flag): try value.encode(flag)
        case .number(let number): try value.encode(number)
        case .text(let text): try value.encode(text)
        case .list(let items): try value.encode(items)
        case .object(let fields): try value.encode(fields)
        }
    }
}
