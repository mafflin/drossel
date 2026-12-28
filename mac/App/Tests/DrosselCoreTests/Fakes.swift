import DrosselCore
import FakeCamera
import Foundation

struct NoPassword: Error {}

final class FakePasswords: PasswordStore {
    private let passwords = Locked<[String: String]>([:])
    /// Whether nothing can be saved.
    let isLocked: Locked<Bool>

    init(isLocked: Bool = false) {
        self.isLocked = Locked(isLocked)
    }

    var all: [String: String] { passwords.use { passwords in passwords } }

    func password(for wifiName: String) async throws -> String {
        guard let password = all[wifiName] else { throw NoPassword() }
        return password
    }

    func save(_ password: String, for wifiName: String) throws {
        if isLocked.use({ isLocked in isLocked }) { throw NoPassword() }
        passwords.use { passwords in passwords[wifiName] = password }
    }

    func delete(for wifiName: String) {
        passwords.use { passwords in passwords[wifiName] = nil }
    }
}

final class FakeWifi: CameraWifi {
    struct State {
        /// Nil without a Wi-Fi, or if macOS hides it.
        var currentName: String?
        var address: String?
        var nearby: [String] = []
        var joinProblem: WifiProblem?
        /// Holds up joining, like the real one, which can't be cancelled.
        var isJoiningBlocked = false
        var calls: [String] = []
    }

    static let leaveCall = "leave"

    let state = Locked(State())
    private let nameChecks = Locked(0)

    /// How often the app has asked for `currentName`.
    var nameCheckCount: Int { nameChecks.use { count in count } }

    var currentName: String? {
        nameChecks.use { count in count += 1 }
        return state.use { state in state.currentName }
    }
    var address: String? { state.use { state in state.address } }
    var calls: [String] { state.use { state in state.calls } }

    func findNames() async -> [String] {
        state.use { state in state.nearby }
    }

    func join(_ name: String, password: String) async throws(WifiProblem) {
        state.use { state in state.calls.append("join \(name) \(password)") }
        while state.use({ state in state.isJoiningBlocked }) { await Task.yield() }
        if let problem = state.use({ state in state.joinProblem }) { throw problem }
        connect(to: name)
    }

    func leave() async {
        state.use { state in state.calls.append(Self.leaveCall) }
        disconnect()
    }

    /// `name` is nil if macOS hides it.
    func connect(to name: String?, address: String = "10.0.0.5") {
        state.use { state in
            state.currentName = name
            state.address = address
        }
    }

    func disconnect() {
        state.use { state in
            state.currentName = nil
            state.address = nil
        }
    }
}

@MainActor
final class FakeLocation: LocationPermission {
    /// Nil while the user hasn't decided.
    var answer: Bool?
    private(set) var wasAsked = false

    init(answer: Bool?) {
        self.answer = answer
    }

    var isUndecided: Bool { answer == nil }
    var isAllowed: Bool { answer == true }

    func request() async throws -> Bool {
        wasAsked = true
        while true {
            if let answer { return answer }
            try await Task.sleep(for: .milliseconds(1))
        }
    }
}

@MainActor
func emptyStore(_ passwords: any PasswordStore = FakePasswords()) -> CameraStore {
    CameraStore(defaults: emptyDefaults(), passwords: passwords)
}

func emptyDefaults() -> UserDefaults {
    let name = "drossel-test-\(UUID().uuidString)"
    guard let defaults = UserDefaults(suiteName: name) else {
        preconditionFailure("No defaults for \(name)")
    }
    return defaults
}

private let longestWait: Duration = .seconds(5)
private let checkDelay: Duration = .milliseconds(2)

struct TookTooLong: Error {
    /// Which wait it was.
    let line: Int
}

/// Waits for a condition, but not forever.
@MainActor
func waitUntil(line: Int = #line, _ condition: () -> Bool) async throws {
    let end = ContinuousClock.now + longestWait
    while !condition() {
        if ContinuousClock.now > end { throw TookTooLong(line: line) }
        try await Task.sleep(for: checkDelay)
    }
}
