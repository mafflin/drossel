import Foundation

/// The password is in the `PasswordStore`.
public struct SavedCamera: Codable, Hashable, Identifiable, Sendable {
    public static let mostNameCharacters = 30

    public internal(set) var wifiName: String
    /// Nil if it never connected.
    public internal(set) var lastUsed: Date?
    /// Nil to use `defaultName`.
    var customName: String?
    public internal(set) var color: CameraColor

    public var id: String { wifiName }
    public var model: CameraModel { CameraModel(wifiName: wifiName) }
    public var defaultName: String { model.displayName ?? wifiName }
    public var name: String { customName ?? defaultName }

    /// An empty name brings back the default one.
    mutating func rename(_ name: String) {
        let trimmed = name.firstLineWithText.trimmingCharacters(in: .whitespaces)
        let shortened = String(trimmed.prefix(Self.mostNameCharacters))
        // The default name can be a longer Wi-Fi name.
        let isDefault = shortened == defaultName.prefix(Self.mostNameCharacters)
        customName = isDefault || shortened.isEmpty ? nil : shortened
    }
}
