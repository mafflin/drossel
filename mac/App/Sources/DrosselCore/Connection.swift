import Camera
import Observation

/// Joins a camera's Wi-Fi, finds out what's open on the camera, and stays until the user leaves.
@MainActor
@Observable
public final class Connection {
    public enum JoinMethod: Sendable {
        case automatic
        /// The user joins in the Mac's Wi-Fi menu.
        case byHand
    }

    /// Nil if there's no connection, and none is being made.
    public private(set) var camera: SavedCamera?
    public private(set) var state: ConnectionState = .joining
    /// Nil until the camera offers photos.
    public private(set) var photoSession: PhotoSession?

    private static let closeTimeout: Duration = .seconds(3)
    /// For recognizing the camera while the user joins its Wi-Fi.
    private static let answerTimeout: Duration = .seconds(5)
    private static let finishPollInterval: Duration = .milliseconds(50)
    @ObservationIgnored private var method = JoinMethod.automatic
    /// Whether to close Send to Smartphone on the camera before leaving its Wi-Fi.
    @ObservationIgnored private var closesPhotos = false
    /// An attempt lasts until the Mac has left the Wi-Fi.
    private let attempts = LatestTask()
    private let store: CameraStore
    private let savedPhotos: SavedPhotos
    private let link: CameraLink
    private let location: any LocationPermission
    private let access: CameraAccess

    public init(
        store: CameraStore, savedPhotos: SavedPhotos, wifi: any CameraWifi,
        location: any LocationPermission, access: CameraAccess = CameraAccess()
    ) {
        self.store = store
        self.savedPhotos = savedPhotos
        link = CameraLink(wifi)
        self.location = location
        self.access = access
    }

    public func connect(to camera: SavedCamera, _ method: JoinMethod = .automatic) {
        photoSession?.saving.stop()
        photoSession = nil
        self.camera = camera
        self.method = method
        state = .joining
        attempts.start { [self] in await run(camera, method) }
    }

    /// Goes on with the same photos.
    public func reconnect() {
        guard let camera, let photoSession else { return }
        photoSession.startReconnecting()
        state = .photos(photoSession)
        attempts.start { [self] in await run(camera, method) }
    }

    /// Photos already saved stay on the Mac. May also close Send to Smartphone on the camera.
    public func disconnect() {
        if camera == nil { return }
        if photoSession?.closesCamera == true { closesPhotos = true }
        stop()
    }

    /// Whether the Mac may be on the camera's Wi-Fi, or about to join it.
    public var isActive: Bool { attempts.isActive }

    /// For quitting. Send to Smartphone stays open on the camera. Returns once the Mac has left its
    /// Wi-Fi, or after `timeout`, because joining can't be interrupted.
    public func finish(timeout: Duration) async {
        stop()
        let end = ContinuousClock.now + timeout
        while isActive && ContinuousClock.now < end {
            try? await Task.sleep(for: Self.finishPollInterval)
        }
    }

    private func stop() {
        attempts.cancel()
        photoSession?.saving.stop()
        camera = nil
    }

    /// Before it starts, the attempt before it has left the Wi-Fi.
    private func run(_ camera: SavedCamera, _ method: JoinMethod) async {
        closesPhotos = false
        link.choose(camera)
        do {
            try Task.checkCancellation()
            try await join(camera, method)
            let found = try await repeatUntilAnswered(showing: .finding, access.find)
            try await use(found, on: camera)
        } catch  where Task.isCancelled {
            // The state belongs to the next attempt.
        } catch {
            fail(problem(for: error))
        }
        await photoSession?.saving.finish()
        if closesPhotos && link.isAtCamera { await closePhotosOnCamera() }
        await link.leave()
    }

    private func closePhotosOnCamera() async {
        // In its own task, because this one is cancelled.
        await Task { [access] in
            // The camera may switch off its Wi-Fi before answering.
            _ = try? await withTimeout(Self.closeTimeout) {
                try await access.camera.finishTransfer()
            }
        }.value
    }

    /// The camera can stop answering before its Wi-Fi is gone.
    private var hasLostCamera: Bool {
        photoSession?.saving.transfer?.state == .waitingForCamera
    }

    private func fail(_ problem: ConnectionProblem) {
        if case .remoteControl = state { return }  // Its session says so.
        guard let photoSession, photoSession.hasPhotos else {
            state = .failed(problem)
            return
        }
        photoSession.lose(problem)
        state = .photos(photoSession)
    }

    private func join(_ camera: SavedCamera, _ method: JoinMethod) async throws {
        let password = try await loadPassword(for: camera)
        guard method == .automatic, try await requestLocation() else {
            show(
                .waitingForUserToJoin(
                    password: password, canUseLocation: location.isAllowed))
            return try await waitForUserToJoin()
        }
        show(.joining)
        try await link.join(password: password)
        try Task.checkCancellation()
    }

    private func waitForUserToJoin() async throws {
        while !link.isAtCamera {
            if link.isNameHidden, await isCameraAnswering() { link.rememberAddress() }
            try await Task.sleep(for: access.retryDelay)
        }
    }

    /// Doesn't wait long, because the user may join the camera's Wi-Fi meanwhile.
    private func isCameraAnswering() async -> Bool {
        let found = try? await withTimeout(Self.answerTimeout, access.find)
        return found != nil
    }

    private func loadPassword(for camera: SavedCamera) async throws -> String {
        do {
            return try await store.password(for: camera)
        } catch {
            throw ConnectionProblem.noPassword
        }
    }

    /// Returns whether it's allowed.
    private func requestLocation() async throws -> Bool {
        if location.isUndecided { show(.askingForLocation) }
        return try await location.request()
    }

    /// The camera may need a moment after the Wi-Fi is up, and the user may have to answer macOS's
    /// question about the local network.
    private func repeatUntilAnswered<Answer: Sendable>(
        showing step: ConnectionState, _ ask: @Sendable () async throws -> Answer
    ) async throws -> Answer {
        show(step)
        let end = ContinuousClock.now + access.patience
        while true {
            do {
                return try await ask()
            } catch let error as CameraError where error.mayPass {
                let canGoOn = link.isAtCamera && ContinuousClock.now < end
                guard canGoOn else { throw error }
                show(error.isNoNetwork ? .waitingForLocalNetwork : step)
            }
            try await Task.sleep(for: access.retryDelay)
        }
    }

    /// Stays until the camera is gone. Never returns.
    private func use(_ found: FoundCamera, on camera: SavedCamera) async throws {
        try Task.checkCancellation()
        switch found {
        case .remoteControl: try await controlCamera(camera)
        case .pickedPhotos: try await showPhotos(of: camera, .pickedPhotos)
        case .allPhotos: try await showPhotos(of: camera, .wholeCard)
        }
    }

    /// Never returns.
    private func controlCamera(_ camera: SavedCamera) async throws {
        let mustSavePhotos = photoSession?.saving.transfer?.canGoOn ?? false
        if mustSavePhotos { throw ConnectionProblem.remoteControlIsOpen }
        photoSession = nil
        do {
            let remote = try await repeatUntilAnswered(
                showing: .startingLiveView, access.connectRemote)
            let session = RemoteSession(remote, access.remoteTimes)
            try await session.run(
                isAtCamera: { [link] in link.isAtCamera },
                onLive: { [self] in
                    store.markUsed(camera)
                    show(.remoteControl(session))
                })
        } catch CameraError.notInRemoteMode {
            throw ConnectionProblem.wrongMode
        } catch let error as CameraError where !error.mayPass {
            throw ConnectionProblem.noLiveView
        }
    }

    /// Never returns.
    private func showPhotos(of camera: SavedCamera, _ offered: PhotoList.Source) async throws {
        let session =
            photoSession
            ?? PhotoSession(sonyCamera: access.camera, camera: camera, savedPhotos: savedPhotos)
        photoSession = session
        state = .photos(session)
        try await load(offered, into: session, from: camera)
        while link.isAtCamera && !hasLostCamera {
            // The user wants to see the whole card.
            if session.needsLoading { try await load(.wholeCard, into: session, from: camera) }
            try await Task.sleep(for: access.retryDelay)
        }
        throw ConnectionProblem.disconnected
    }

    private func load(
        _ offered: PhotoList.Source, into session: PhotoSession, from camera: SavedCamera
    ) async throws {
        do {
            try await session.load(offered)
        } catch let error as CameraError where error.mayPass && session.hasPhotos {
            throw ConnectionProblem.disconnected
        }
        if session.hasPhotos { store.markUsed(camera) }
    }

    /// A cancelled attempt must not change what the next one shows.
    private func show(_ newState: ConnectionState) {
        if Task.isCancelled { return }
        let isShownBelowPhotos = newState == .joining || newState == .finding
        if let photoSession, isShownBelowPhotos {
            state = .photos(photoSession)
        } else {
            state = newState
        }
    }

    private func problem(for error: any Error) -> ConnectionProblem {
        switch error {
        case let problem as ConnectionProblem: problem
        case WifiProblem.isOff: .wifiIsOff
        case WifiProblem.isMissing: .cameraIsMissing
        case WifiProblem.cannotJoin(let reason): .cannotJoin(reason: reason)
        case WifiProblem.noAddress: .noAddress
        case CameraError.noNetwork where link.isAtCamera: .localNetworkIsBlocked
        case CameraError.noNetwork, CameraError.unreachable: .noAnswer
        default: .badReply
        }
    }
}

extension CameraError {
    fileprivate var isNoNetwork: Bool {
        if case .noNetwork = self { true } else { false }
    }

    fileprivate var mayPass: Bool {
        switch self {
        case .noNetwork, .unreachable: true
        default: false
        }
    }
}
