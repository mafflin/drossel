import CoreLocation
import DrosselCore

final class LocationAccess: NSObject, LocationPermission, CLLocationManagerDelegate {
    private static let pollInterval: Duration = .milliseconds(200)

    private let manager = CLLocationManager()

    override init() {
        super.init()
        manager.delegate = self
    }

    var isUndecided: Bool { manager.authorizationStatus == .notDetermined }

    var isAllowed: Bool {
        ![.notDetermined, .denied, .restricted].contains(manager.authorizationStatus)
    }

    func request() async throws -> Bool {
        if isUndecided { manager.requestWhenInUseAuthorization() }
        while isUndecided { try await Task.sleep(for: Self.pollInterval) }
        return isAllowed
    }

    /// `request` reads the status itself, but macOS only tells apps that have this function.
    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {}
}
