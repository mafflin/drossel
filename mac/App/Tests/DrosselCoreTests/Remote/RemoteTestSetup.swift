import Camera
import FakeCamera
import Foundation

@testable import DrosselCore

/// Longer than the app waits for an answer in these tests.
let hangTime = 3.0

/// Two last photos that can be told apart.
let oldPreview = Data("old".utf8)
let newPreview = Data("new".utf8)

/// Timeouts are whole seconds because Linux rounds them down.
func connector(to fake: FakeRemote) -> @Sendable () async throws -> SonyRemote {
    let timing = RemoteTiming(
        timeout: .seconds(2), quickTimeout: .seconds(1), patience: .seconds(1),
        retryDelay: .milliseconds(10), repeatTime: .seconds(1))
    return { try await SonyRemote.connect(descriptions: [fake.description], timing: timing) }
}

let shortTimes = RemoteTimes(
    connection: ConnectionTimes(
        patience: .milliseconds(300), statusDelay: .milliseconds(20),
        loadingDelay: .milliseconds(50), whiteBalanceDelay: .milliseconds(300)),
    settings: SettingTimes(
        confirmTime: .seconds(1), resendTime: .milliseconds(100),
        checkDelay: .milliseconds(10)),
    shooting: ShootingTimes(
        focusStatusDelay: .milliseconds(20), checkDelay: .milliseconds(10),
        releaseCheckDelay: .milliseconds(5), shortestBurst: .milliseconds(400),
        focusStartTime: .milliseconds(200), burstPreviewTime: .seconds(1)),
    messages: MessageTimes(successTime: .milliseconds(200), problemTime: .milliseconds(200)),
    video: VideoTimes(
        checkDelay: .milliseconds(10), switchTime: .milliseconds(400),
        startTime: .milliseconds(400), resendTime: .milliseconds(200), savingTime: .seconds(1)))

/// With the app's own time for the first photo. Otherwise a busy computer misses it.
let burstTimes: RemoteTimes = {
    var times = shortTimes
    times.shooting.shortestBurst = ShootingTimes().shortestBurst
    return times
}()

/// A session with a fake camera.
@MainActor
final class LiveRemote {
    private static let enoughWifiChecks = 3

    let fake: FakeRemote
    let session: RemoteSession
    private(set) var isLive = false
    /// Whether the Wi-Fi is up.
    var isAtCamera = true
    private var wifiCheckCount = 0
    private var running: Task<Void, any Error>?

    /// `prepare` runs before the app connects. Returns once it shows the live view.
    init(
        _ model: FakeRemote.Model = .a6400, times: RemoteTimes = shortTimes,
        prepare: (FakeRemote) -> Void = { _ in }
    ) async throws {
        fake = FakeRemote(model)
        prepare(fake)
        session = RemoteSession(try await connector(to: fake)(), times)
        // Ends by itself if a test fails before `leave`.
        running = Task { [session, weak self] in
            try await session.run(
                isAtCamera: { self?.checkWifi() ?? false }, onLive: { self?.isLive = true })
        }
        try await waitUntil { isLive }
    }

    private func checkWifi() -> Bool {
        wifiCheckCount += 1
        return isAtCamera
    }

    var now: Remote { session.display.remote }
    var exposureStep: Int? { now.status?.exposureCompensation?.step }

    /// Returns once the session has let go of the camera.
    func leave() async {
        running?.cancel()
        await waitForEnd()
    }

    func waitForEnd() async {
        _ = await running?.result
    }

    func waitUntilCalled(_ function: String, times: Int = 1) async throws {
        try await waitUntil { fake.count(function) >= times }
    }

    /// What the camera sends of each new photo.
    func setPreview(_ preview: @escaping @Sendable () -> Data?) {
        fake.behavior.use { behavior in behavior.preview = preview }
    }

    func takeAndLoad(_ preview: Data) async throws {
        setPreview { preview }
        session.takePhoto()
        try await waitUntil { now.lastPhoto == .loaded(preview) && now.canShoot }
    }

    /// Returns once the burst is saved. Use `burstTimes`.
    func takeBurst() async throws {
        session.change(.burst(isOn: true))
        try await waitUntil { reports(CameraFunction.startBurst) }
        session.holdBurst()
        session.releaseBurst()
        try await waitUntil { now.outcome == .burstTaken }
    }

    /// Gives the app time for a wrong request.
    func waitForMoreStatuses() async throws {
        let statusCount = fake.count(CameraFunction.getStatus)
        try await waitUntilCalled(CameraFunction.getStatus, times: statusCount + 2)
    }

    /// Also gives the app time, but works during a burst, when it doesn't ask for the status.
    func waitForWifiChecks() async throws {
        let enough = wifiCheckCount + Self.enoughWifiChecks
        try await waitUntil { wifiCheckCount >= enough }
    }

    func reports(_ text: String) -> Bool {
        fake.state.values.use { values in values.status.contains(text) }
    }

    func reportsExposure(step: Int) -> Bool {
        reports("\"currentExposureCompensation\":\(step)")
    }

    /// The values that were sent for a setting.
    func sent(_ function: String) -> [String] {
        fake.bodies
            .filter { body in body.contains("\"\(function)\"") }
            .compactMap { body in
                body.firstMatch(of: /"params":\["?([^"\],]*)/).map { match in
                    String(match.output.1)
                }
            }
    }
}

let declined: FakeRemote.Answer = { _ in FakeRemote.error(FakeRemote.notAvailable) }
