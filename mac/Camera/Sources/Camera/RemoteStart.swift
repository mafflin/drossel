/// Waits until the camera has started its remote control. It adds functions in the first seconds.
struct RemoteStart {
    private enum ShootingMode {
        case off
        /// The reply got lost.
        case unsure
        case started
    }

    let calls: RemoteCalls

    func waitUntilReady() async throws {
        let start = ContinuousClock.now
        let timing = calls.timing
        var shootingMode = ShootingMode.off
        while true {
            let functions = try await calls.callRepeatedly(.getAvailable).first?.texts ?? []
            if functions.contains(RemoteFunction.startLiveView.rawValue) { return }
            // The a5100 needs this first.
            let canStart = functions.contains(RemoteFunction.startShootingMode.rawValue)
            if canStart { shootingMode = try await startShootingMode(shootingMode) }
            // Not an error: the status says what works.
            if start.duration(to: .now) + timing.retryDelay > timing.patience { return }
            try await Task.sleep(for: timing.retryDelay)
        }
    }

    private func startShootingMode(_ current: ShootingMode) async throws -> ShootingMode {
        if current == .started { return current }
        do {
            try await calls.callQuickly(.startShootingMode)
            return .started
        } catch CameraError.unreachable {
            return .unsure
        } catch let error as CameraError where error.isDeclined && current == .unsure {
            return current  // It may be starting already.
        }
    }
}
