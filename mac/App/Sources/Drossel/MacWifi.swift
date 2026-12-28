import CoreWLAN
import DrosselCore
import Foundation

struct MacWifi: CameraWifi {
    /// A Mac gives itself such an address if it gets none.
    private static let selfAssignedStart = "169.254."
    /// How long to look for the Wi-Fi. The camera may still be starting it.
    private static let searchTimeout: Duration = .seconds(90)
    private static let firstAddressTimeout: Duration = .seconds(20)
    private static let secondAddressTimeout: Duration = .seconds(70)
    private static let ownJoinTimeout: Duration = .seconds(10)
    private static let pollInterval: Duration = .milliseconds(500)

    var currentName: String? { CWWiFiClient.shared().interface()?.ssid() }

    var address: String? {
        CWWiFiClient.shared().interface()?.interfaceName.flatMap(ipv4Address)
    }

    func findNames() async -> [String] {
        let names = try? await offMainThread {
            try activeInterface().scanForNetworks(withName: nil).compactMap(\.ssid)
        }
        return names ?? []
    }

    func join(_ name: String, password: String) async throws(WifiProblem) {
        let oldAddress = currentName == name ? nil : address
        try await associate(with: name, password: password)
        if await waitUntil(Self.firstAddressTimeout, { hasNewAddress(oldAddress) }) { return }
        // Two cameras can give the same address.
        if hasAddress { return }
        try await associateAgain(with: name, password: password)
        if await waitUntil(Self.secondAddressTimeout, { hasAddress }) { return }
        throw .noAddress
    }

    func leave() async {
        CWWiFiClient.shared().interface()?.disassociate()
    }

    private func activeInterface() throws(WifiProblem) -> CWInterface {
        guard let interface = CWWiFiClient.shared().interface(), interface.powerOn() else {
            throw .isOff
        }
        return interface
    }

    private var hasAddress: Bool {
        address.map { address in !address.hasPrefix(Self.selfAssignedStart) } ?? false
    }

    /// Right after joining, the Mac can still have the address from its last Wi-Fi.
    private func hasNewAddress(_ oldAddress: String?) -> Bool {
        hasAddress && address != oldAddress
    }

    private func associate(with name: String, password: String) async throws(WifiProblem) {
        do {
            try await associateOnceFound(name, password: password)
        } catch let problem as WifiProblem {
            throw problem
        } catch {
            try await waitForOwnJoin(name, after: error)
        }
    }

    /// If macOS knows the Wi-Fi, it may still join it by itself.
    private func waitForOwnJoin(
        _ name: String, after error: any Error
    ) async throws(WifiProblem) {
        let hasJoined = await waitUntil(Self.ownJoinTimeout, { currentName == name })
        if !hasJoined { throw .cannotJoin(reason: describe(error)) }
    }

    /// Looks for the Wi-Fi again and again, because the camera may still be starting it.
    private func associateOnceFound(_ name: String, password: String) async throws {
        let end = ContinuousClock.now + Self.searchTimeout
        while currentName != name {
            let isFound = try await offMainThread {
                try associateIfFound(name, password: password)
            }
            if isFound { return }
            if ContinuousClock.now > end { throw WifiProblem.isMissing }
            try await Task.sleep(for: Self.pollInterval)
        }
    }

    /// A second try can get an address when the first didn't.
    private func associateAgain(with name: String, password: String) async throws(WifiProblem) {
        if Task.isCancelled { return }
        CWWiFiClient.shared().interface()?.disassociate()
        try await associate(with: name, password: password)
    }

    /// Blocks for seconds. Returns false if the Wi-Fi isn't there.
    private func associateIfFound(_ name: String, password: String) throws -> Bool {
        let interface = try activeInterface()
        // The scan can fail while macOS itself is scanning.
        let networks = (try? interface.scanForNetworks(withName: name)) ?? []
        let strongest = networks.max { first, second in first.rssiValue < second.rssiValue }
        guard let strongest else { return false }
        try interface.associate(to: strongest, password: password)
        return true
    }

    /// The code is easier to look up than the text.
    private func describe(_ error: any Error) -> String {
        "\(error.localizedDescription) (\((error as NSError).code))"
    }

    /// Returns false after the timeout or a cancellation.
    private func waitUntil(
        _ timeout: Duration, _ isDone: () -> Bool
    ) async -> Bool {
        let end = ContinuousClock.now + timeout
        while !isDone() {
            if Task.isCancelled || ContinuousClock.now > end { return false }
            try? await Task.sleep(for: Self.pollInterval)
        }
        return true
    }
}
