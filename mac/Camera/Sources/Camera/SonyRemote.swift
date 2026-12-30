import Foundation

/// A Sony camera in remote control mode: Smart Remote Embedded on the a5100, Ctrl w/ Smartphone on
/// the a6400.
///
/// The Mac must already be on the camera's Wi-Fi. Functions that the status doesn't offer throw
/// `CameraError.declined`.
public actor SonyRemote {
    /// For the a6400 and the a5100.
    public static let defaultDescriptions = [
        CameraAddress.photos.appending(path: DescriptionPath.device),
        CameraAddress.remoteControl.appending(path: DescriptionPath.remoteControl),
    ]

    static let burstModeField = "contShootingMode"
    static let singleMode = "Single"
    static let burstMode = "Continuous"
    static let photoKind = "still"
    static let videoKind = "movie"

    /// Newest first. 1.1 added the focus, 1.2 bursts.
    private static let statusVersions = ["1.2", "1.1", RemoteCalls.firstVersion]
    /// For error messages.
    private static let previewSubject = "the preview"
    private static let noColorTemperature = -1
    private static let whiteBalanceField = "whiteBalanceMode"

    public nonisolated let camera: CameraIdentity
    private let calls: RemoteCalls
    private var statusVersion = RemoteCalls.firstVersion

    private init(camera: CameraIdentity, calls: RemoteCalls) {
        self.camera = camera
        self.calls = calls
    }

    /// Throws `CameraError.notInRemoteMode` if the camera is in another mode.
    public static func connect(
        descriptions: [URL] = defaultDescriptions, timing: RemoteTiming = RemoteTiming()
    ) async throws -> SonyRemote {
        let clients = RemoteClients(timing)
        let found = try await RemoteFinder(descriptions: descriptions, client: clients.quick).find()
        let calls = RemoteCalls(address: found.address, clients: clients, timing: timing)
        let remote = SonyRemote(camera: CameraIdentity(model: found.model), calls: calls)
        try await remote.chooseStatusVersion()
        try await RemoteStart(calls: calls).waitUntilReady()
        return remote
    }

    public func status() async throws -> RemoteStatus {
        while true {
            let version = statusVersion
            do {
                return try await fetchStatus(version)
            } catch let error as CameraError where error.isUnknownFunction {
                // Not every function has every version that the camera lists.
                guard let older = Self.olderVersion(than: version) else { throw error }
                statusVersion = older
            }
        }
    }

    /// Reports JPEGs of what the camera sees, on a background thread. Never returns.
    ///
    /// Restarts a broken stream, and only fails after a while without pictures. Pauses of a few
    /// seconds are normal. Once cancelled, it still tells the camera to stop.
    ///
    /// Calls `awaitTurn` before each start, because starting blocks other requests.
    public nonisolated func showLiveView(
        awaitTurn: @Sendable () async throws -> Void = {},
        onPicture: @escaping @Sendable (Data) -> Void
    ) async throws -> Never {
        try await LiveView(calls: calls).show(awaitTurn: awaitTurn, onPicture: onPicture)
    }

    /// The result is in `RemoteStatus.focus`. Always call `releaseFocus` later.
    public func holdFocus() async throws {
        try await calls.callQuickly(.holdFocus)
    }

    public func releaseFocus() async throws {
        _ = try await calls.callRepeatedly(.releaseFocus)
    }

    /// Returns once the photo is on the camera's card, including the self-timer. The camera may
    /// still take it if this fails or is cancelled.
    ///
    /// The result is for `fetchPreview`, or nil if the camera has no preview.
    @discardableResult
    public func takePhoto() async throws -> URL? {
        try await RemoteShutter(calls: calls).takePhoto()
    }

    /// A JPEG of about 2 megapixels. Doesn't hold up other requests.
    public func fetchPreview(_ url: URL) async throws -> Data {
        try await calls.fetchFile(url, subject: Self.previewSubject)
    }

    public func setBurst(isOn isBurst: Bool) async throws {
        let mode = isBurst ? Self.burstMode : Self.singleMode
        try await calls.callQuickly(.setBurst, [.object([Self.burstModeField: .text(mode)])])
    }

    /// Always call `stopBurst` later, even if this gets no answer.
    public func startBurst() async throws {
        try await calls.callOnce(.startBurst)
    }

    public func stopBurst() async throws {
        _ = try await calls.callRepeatedly(.stopBurst)
    }

    /// The status follows after a few seconds.
    public func setVideoMode(isOn isVideo: Bool) async throws {
        let kind = isVideo ? Self.videoKind : Self.photoKind
        try await calls.callForVideo(.setShootingKind, [.text(kind)])
    }

    /// The camera records until `stopVideo`, even if it loses the connection.
    public func startVideo() async throws {
        try await calls.callForVideo(.startVideo)
    }

    /// The video is saved once the camera is idle.
    public func stopVideo() async throws {
        _ = try await calls.callRepeatedly(.stopVideo)
    }

    public func setSelfTimer(_ seconds: Int) async throws {
        try await calls.callQuickly(.setSelfTimer, [.number(seconds)])
    }

    public func setExposureCompensation(_ step: Int) async throws {
        try await calls.callQuickly(.setExposureCompensation, [.number(step)])
    }

    public func setAperture(_ value: String) async throws {
        try await calls.callQuickly(.setAperture, [.text(value)])
    }

    public func setShutterSpeed(_ value: String) async throws {
        try await calls.callQuickly(.setShutterSpeed, [.text(value)])
    }

    public func setIso(_ value: String) async throws {
        try await calls.callQuickly(.setIso, [.text(value)])
    }

    /// The status only has the current one.
    public func whiteBalances() async throws -> [WhiteBalance] {
        // The current one, then a list of all.
        let result = try await calls.callRepeatedly(.getWhiteBalances)
        return result.dropFirst().first?.items.compactMap { entry in
            entry.text(Self.whiteBalanceField).flatMap { name in WhiteBalance(rawValue: name) }
        } ?? []
    }

    public func setWhiteBalance(_ value: WhiteBalance) async throws {
        let hasColorTemperature = JsonValue.flag(false)
        let arguments = [
            .text(value.rawValue), hasColorTemperature, .number(Self.noColorTemperature),
        ]
        try await calls.callQuickly(.setWhiteBalance, arguments)
    }

    private func fetchStatus(_ version: String) async throws -> RemoteStatus {
        // "false" means now, instead of at the next change.
        let now = JsonValue.flag(false)
        let reply = try await calls.callRepeatedly(.getStatus, [now], version: version)
        return RemoteStatusReply(reply).status
    }

    /// The a5100 only has the first version.
    private func chooseStatusVersion() async throws {
        let versions = try await calls.callRepeatedly(.getVersions).first?.texts ?? []
        statusVersion =
            Self.statusVersions.first { version in versions.contains(version) }
            ?? RemoteCalls.firstVersion
    }

    private static func olderVersion(than version: String) -> String? {
        statusVersions.drop { other in other != version }.dropFirst().first
    }
}

extension CameraError {
    /// Sony's codes for a function or version that the camera doesn't have.
    private static let unknownFunctionCodes: Set<Int> = [12, 14]

    fileprivate var isUnknownFunction: Bool {
        guard case .declined(_, let code) = self else { return false }
        return Self.unknownFunctionCodes.contains(code)
    }
}
