/// The Mac's Wi-Fi.
public protocol CameraWifi: Sendable {
    /// Of the Wi-Fi that the Mac is on. Nil without a Wi-Fi or without Location access.
    var currentName: String? { get }

    /// The Mac's own address in the Wi-Fi, or nil.
    var address: String? { get }

    /// The names of all networks nearby. Empty if Wi-Fi is off or Location access is missing.
    func findNames() async -> [String]

    /// Needs Location access. Returns once the Mac has an address there.
    func join(_ name: String, password: String) async throws(WifiProblem)

    /// Leaves any Wi-Fi, so that the Mac returns to its usual one.
    func leave() async
}

public enum WifiProblem: Error {
    case isOff
    case isMissing
    /// With what macOS says about it.
    case cannotJoin(reason: String)
    /// The Mac was on the Wi-Fi, but couldn't use it.
    case noAddress
}

/// macOS hides Wi-Fi names from apps without Location access. The location itself isn't used.
@MainActor
public protocol LocationPermission {
    /// Whether the user still has to decide.
    var isUndecided: Bool { get }

    var isAllowed: Bool { get }

    /// Asks if needed, and returns whether it's allowed. Only throws when cancelled.
    func request() async throws -> Bool
}
