/// The cameras' Wi-Fi passwords, by Wi-Fi name.
///
/// Everything can take long, because macOS may ask the user.
public protocol PasswordStore: Sendable {
    /// Throws if there's no password.
    func password(for wifiName: String) async throws -> String
    func save(_ password: String, for wifiName: String) async throws
    func delete(for wifiName: String) async throws
}
