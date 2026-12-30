import Foundation

/// What a camera's remote control reports and changes.
public final class FakeRemoteState: Sendable {
    public struct Values: Sendable {
        /// The reply to `getEvent`.
        public var status: String
        /// How long a burst focuses before it takes its first photo.
        public var focusTime: Duration = .zero
        /// How often the camera accepts the end of a recording, but goes on.
        public var ignoredStops = 0
        /// Whether the last burst took photos.
        public fileprivate(set) var hasShot = false
        fileprivate var burstStart: ContinuousClock.Instant?
        fileprivate var isShootingModeOn: Bool
        fileprivate var isFocusHeld = false
    }

    /// Recordings.
    private static let photoStatus = "status"
    private static let videoStatus = "status-video"

    /// Settings, and the field with their value.
    private static let settings = [
        CameraFunction.setExposureCompensation: "currentExposureCompensation",
        CameraFunction.setSelfTimer: "currentSelfTimer",
        CameraFunction.setAperture: "currentFNumber",
        CameraFunction.setShutterSpeed: "currentShutterSpeed",
        CameraFunction.setIso: "currentIsoSpeedRate",
        CameraFunction.setWhiteBalance: "currentWhiteBalanceMode",
    ]
    private static let videoKind = #""movie""#
    private static let burstMode = "Continuous"
    private static let firstVersion = #""version":"1.0""#
    private static let missingEntry = "null"
    private static let statusStart = #""result":["#
    private static let focused = "Focused"
    private static let focusing = "Focusing"
    private static let focusFailed = "Failed"
    private static let idleActivity = #""cameraStatus":"IDLE""#
    private static let recordingActivity = #""cameraStatus":"MovieRecording""#
    private static let capturingActivity = #""cameraStatus":"StillCapturing""#
    private static let notFocusing = "Not Focusing"
    /// In the list of what the camera can do now.
    private static let startFunction = "\"\(CameraFunction.startVideo)\""
    private static let stopFunction = "\"\(CameraFunction.stopVideo)\""
    private static let kindFunction = "\"\(CameraFunction.setShootingKind)\""
    /// What differs in the status between single photos and bursts, in the same order.
    private static let singleParts = [
        "\"\(CameraFunction.takePhoto)\"", "\"\(CameraFunction.setSelfTimer)\",",
        #""contShootingMode":"Single""#,
    ]
    private static let burstParts = [
        "\"\(CameraFunction.startBurst)\"", #""noSelfTimer","#,
        #""contShootingMode":"\#(burstMode)""#,
    ]
    private static let stopped = #"{"id":1,"result":[""]}"#

    public let values: Locked<Values>
    let model: FakeRemote.Model

    init(_ model: FakeRemote.Model) {
        self.model = model
        values = Locked(
            Values(
                status: Self.recorded(model, Self.photoStatus),
                isShootingModeOn: model == .a6400))
    }

    /// Leaves an entry out of the status, like the a6400 in the first seconds.
    public func leaveOut(_ type: String) {
        guard let entry = try? Regex(#"\{[^{}]*"type":\s*"\#(type)"[^{}]*\}"#) else { return }
        values.use { values in values.status.replace(entry, with: Self.missingEntry) }
    }

    /// Adds the photos of a burst to the status. Not recorded, but as Sony describes it.
    public func showBurst(previews: [URL]) {
        let photos = previews.map { url in #"{"postviewUrl":"\#(url)"}"# }.joined(separator: ",")
        let entry = #"{"type":"contShooting","contShootingUrl":[\#(photos)]}"#
        replace([Self.statusStart: Self.statusStart + entry + ","])
    }

    /// Like the dial of the a6400, or an accepted switch on the a5100.
    public func show(isVideo: Bool) {
        let status = self.recorded(isVideo ? Self.videoStatus : Self.photoStatus)
        values.use { values in values.status = status }
    }

    /// Also what happens when someone presses the camera's own button.
    public func startRecording() {
        replace([
            Self.idleActivity: Self.recordingActivity,
            Self.startFunction: Self.stopFunction,
        ])
    }

    /// Also what happens when the card is full.
    public func stopRecording() {
        replace([
            Self.recordingActivity: Self.idleActivity,
            Self.stopFunction: Self.startFunction,
        ])
    }

    func answer(_ function: String, _ body: String) -> String {
        switch function {
        case CameraFunction.getVersions: recorded("versions")
        case CameraFunction.getAvailable:
            recorded(
                values.use { values in values.isShootingModeOn }
                    ? "functions" : "functions-before")
        case CameraFunction.getStatus: answerStatus(body)
        // Only recorded from the a6400.
        case CameraFunction.getWhiteBalances: Self.recorded(.a6400, "white-balances")
        case CameraFunction.setShootingKind: has(Self.kindFunction) ? FakeRemote.ok : declined
        case CameraFunction.startVideo:
            has(Self.startFunction) && !has(Self.recordingActivity) ? FakeRemote.ok : declined
        case CameraFunction.stopVideo: stopVideo()
        default: FakeRemote.ok
        }
    }

    func apply(_ function: String, _ body: String) {
        switch function {
        case CameraFunction.startShootingMode:
            values.use { values in values.isShootingModeOn = true }
        case CameraFunction.holdFocus: values.use { values in values.isFocusHeld = true }
        case CameraFunction.releaseFocus: values.use { values in values.isFocusHeld = false }
        case CameraFunction.setBurst: setBurst(body.contains(Self.burstMode))
        case CameraFunction.startBurst: startBurst()
        case CameraFunction.stopBurst: stopBurst()
        case CameraFunction.setShootingKind: show(isVideo: body.contains(Self.videoKind))
        case CameraFunction.startVideo: startRecording()
        default: applySetting(function, body)
        }
    }

    private var declined: String { FakeRemote.error(FakeRemote.notAvailable) }

    private func recorded(_ name: String) -> String { Self.recorded(model, name) }

    private static func recorded(_ model: FakeRemote.Model, _ name: String) -> String {
        recording("\(model.rawValue)/\(name)", type: "json")
    }

    private func has(_ text: String) -> Bool {
        values.use { values in values.status.contains(text) }
    }

    private func replace(_ replacements: [String: String]) {
        values.use { values in
            for (text, newText) in replacements { values.status.replace(text, with: newText) }
        }
    }

    private func stopVideo() -> String {
        if !has(Self.recordingActivity) { return declined }
        let isIgnored = values.use { values in
            values.ignoredStops -= 1
            return values.ignoredStops >= 0
        }
        if !isIgnored { stopRecording() }
        return Self.stopped
    }

    private func setBurst(_ isBurst: Bool) {
        let changes =
            isBurst
            ? zip(Self.singleParts, Self.burstParts) : zip(Self.burstParts, Self.singleParts)
        replace(Dictionary(uniqueKeysWithValues: Array(changes)))
    }

    private func startBurst() {
        values.use { values in
            values.hasShot = false
            values.burstStart = .now
        }
    }

    private func stopBurst() {
        values.use { values in
            guard let start = values.burstStart else { return }
            values.hasShot = start.duration(to: .now) >= values.focusTime
            values.burstStart = nil
        }
    }

    private func applySetting(_ function: String, _ body: String) {
        guard let field = Self.settings[function],
            let value = body.firstMatch(of: /"params":\[("(?:[^"\\]|\\.)*"|-?\d+)/)?.output.1,
            let current = try? Regex(#""\#(field)":\s*("(?:[^"\\]|\\.)*"|-?\d+)"#)
        else { return }
        values.use { values in values.status.replace(current, with: "\"\(field)\":\(value)") }
    }

    private func answerStatus(_ body: String) -> String {
        let isTooNew = model == .a5100 && !body.contains(Self.firstVersion)
        if isTooNew { return FakeRemote.error(FakeRemote.noSuchVersion) }
        let current = values.use { values in values }
        if current.isFocusHeld { return Self.statusWhileHeld(current.status) }
        guard let burstStart = current.burstStart else { return current.status }
        let isFocusing = burstStart.duration(to: .now) < current.focusTime
        return current.status
            .replacing(Self.idleActivity, with: Self.capturingActivity)
            .replacing(Self.notFocusing, with: isFocusing ? Self.focusing : Self.focusFailed)
    }

    /// The a6400 leaves out settings, the self-timer and the white balance.
    private static func statusWhileHeld(_ status: String) -> String {
        status
            .replacing(/"set\w+",/, with: "")
            .replacing(/"currentWhiteBalanceMode":"[^"]*"/, with: #""currentWhiteBalanceMode":"""#)
            .replacing(/"\w+Candidates":\[[^\]]*\]/) { match in
                "\(match.output.prefix { letter in letter != ":" }):[]"
            }
            .replacing(/\{[^{}]*"type":"selfTimer"[^{}]*\}/, with: missingEntry)
            .replacing(notFocusing, with: focused)
    }
}
