import DrosselCore
import Foundation
import Security

struct Keychain: PasswordStore {
    struct Failure: Error {
        let status: OSStatus
    }

    /// Changing it would lose the user's passwords.
    private static let service = "app.drossel.camera-wifi"

    func password(for wifiName: String) async throws -> String {
        try await offMainThread { try read(wifiName) }
    }

    func save(_ password: String, for wifiName: String) async throws {
        try await offMainThread { try write(password, for: wifiName) }
    }

    func delete(for wifiName: String) async throws {
        try await offMainThread {
            let status = SecItemDelete(query(wifiName) as CFDictionary)
            if status != errSecItemNotFound { try check(status) }
        }
    }

    private func read(_ wifiName: String) throws -> String {
        var search = query(wifiName)
        search[kSecReturnData] = true
        var found: CFTypeRef?
        try check(SecItemCopyMatching(search as CFDictionary, &found))
        guard let bytes = found as? Data else { throw Failure(status: errSecDecode) }
        return String(decoding: bytes, as: UTF8.self)
    }

    private func write(_ password: String, for wifiName: String) throws {
        let change = [kSecValueData: Data(password.utf8)] as [CFString: Any]
        let status = SecItemUpdate(query(wifiName) as CFDictionary, change as CFDictionary)
        if status != errSecItemNotFound { return try check(status) }
        let newEntry = query(wifiName).merging(change) { _, changed in changed }
        try check(SecItemAdd(newEntry as CFDictionary, nil))
    }

    private func query(_ wifiName: String) -> [CFString: Any] {
        [
            kSecClass: kSecClassGenericPassword,
            kSecAttrService: Self.service,
            kSecAttrAccount: wifiName,
        ]
    }

    private func check(_ status: OSStatus) throws {
        if status != errSecSuccess { throw Failure(status: status) }
    }
}
