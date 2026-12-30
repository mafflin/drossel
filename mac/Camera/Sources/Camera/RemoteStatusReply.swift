import Foundation

/// The entries of a `getEvent` reply by type, because their number varies.
struct RemoteStatusReply {
    /// The entry with a value, and the value's field in it.
    private struct Field {
        let entry: String
        let name: String

        static let exposureMode = Field(entry: "exposureMode", name: "currentExposureMode")
        static let aperture = Field(entry: "fNumber", name: "currentFNumber")
        static let shutterSpeed = Field(entry: "shutterSpeed", name: "currentShutterSpeed")
        static let iso = Field(entry: "isoSpeedRate", name: "currentIsoSpeedRate")
        static let whiteBalance = Field(entry: "whiteBalance", name: "currentWhiteBalanceMode")
        /// Every camera has these.
        static let usual = [exposureMode, aperture, shutterSpeed, iso, whiteBalance]

        static let activity = Field(sameName: "cameraStatus")
        static let focus = Field(sameName: "focusStatus")
        static let recordingTime = Field(sameName: "recordingTime")
        static let burst = Field(sameName: SonyRemote.burstModeField)

        static let functions = Field(entry: "availableApiList", name: "names")
        static let shootingKind = Field(entry: "shootMode", name: "currentShootMode")
        static let selfTimer = Field(entry: "selfTimer", name: "currentSelfTimer")
        static let burstPhotos = Field(entry: "contShooting", name: "contShootingUrl")

        static let selfTimerChoices = selfTimer.sibling("selfTimerCandidates")
        static let burstChoices = burst.sibling("candidate")
        static let apertureChoices = aperture.sibling("fNumberCandidates")
        static let shutterSpeedChoices = shutterSpeed.sibling("shutterSpeedCandidates")
        static let isoChoices = iso.sibling("isoSpeedRateCandidates")

        init(entry: String, name: String) {
            self.entry = entry
            self.name = name
        }

        private init(sameName: String) {
            self.init(entry: sameName, name: sameName)
        }

        /// Another field in the same entry.
        private func sibling(_ name: String) -> Field {
            Field(entry: entry, name: name)
        }
    }

    private enum CompensationField {
        static let entry = "exposureCompensation"
        static let step = "currentExposureCompensation"
        static let lowest = "minExposureCompensation"
        static let highest = "maxExposureCompensation"
        static let stepSize = "stepIndexOfExposureCompensation"
    }

    /// In every entry.
    private static let typeField = "type"

    /// In every photo of a burst.
    private static let previewField = "postviewUrl"

    /// Sent if the lens doesn't report its aperture.
    private static let noAperture = "--"
    private static let bulb = "BULB"
    private static let idle = "IDLE"
    private static let recording = "MovieRecording"
    /// Values of `stepIndexOfExposureCompensation`. It's 0 if the exposure can't be changed.
    private static let thirdSteps = 1
    private static let halfSteps = 2
    private static let thirdsPerStop = 3
    /// Cameras have up to 5 stops.
    private static let plausibleSteps = -100...100

    private let entries: [String: JsonValue]

    init(_ result: [JsonValue]) {
        let typedEntries = result.compactMap { entry in
            entry.text(Self.typeField).map { type in (type, entry) }
        }
        entries = Dictionary(typedEntries, uniquingKeysWith: { _, last in last })
    }

    var status: RemoteStatus {
        var status = RemoteStatus()
        readActivity(to: &status)
        readTimerAndBurst(to: &status)
        readExposure(to: &status)
        status.whiteBalance = current(.whiteBalance)
        status.lacksValues = Field.usual.contains { field in current(field) == nil }
        return status
    }

    private func readActivity(to status: inout RemoteStatus) {
        status.functions = Set(choices(.functions))
        status.isIdle = current(.activity) == Self.idle
        status.isRecording = current(.activity) == Self.recording
        status.recordingTime = number(.recordingTime)
        status.isVideo = current(.shootingKind) == SonyRemote.videoKind
        status.focus = current(.focus).flatMap { name in Focus(rawValue: name) }
        status.exposureMode = current(.exposureMode)
    }

    private func readTimerAndBurst(to status: inout RemoteStatus) {
        status.selfTimer = number(.selfTimer)
        status.selfTimerChoices = value(.selfTimerChoices).items.compactMap(\.asNumber)
        let modes = Set(choices(.burstChoices))
        status.isBurst = current(.burst).map { mode in mode != SonyRemote.singleMode }
        status.hasBurst = modes.isSuperset(of: [SonyRemote.singleMode, SonyRemote.burstMode])
        status.burstPreviews = value(.burstPhotos).items.compactMap { photo in
            photo.text(Self.previewField).flatMap { address in URL(string: address) }
        }
    }

    private func readExposure(to status: inout RemoteStatus) {
        status.exposureCompensation = entries[CompensationField.entry]
            .flatMap(readCompensation)
        let aperture = current(.aperture)
        status.aperture = aperture == Self.noAperture ? nil : aperture
        status.apertureChoices = choices(.apertureChoices)
            .filter { choice in choice != Self.noAperture }
        status.shutterSpeed = current(.shutterSpeed)
        status.shutterSpeedChoices = choices(.shutterSpeedChoices)
            .filter { choice in choice != Self.bulb }
        status.iso = current(.iso)
        status.isoChoices = choices(.isoChoices)
    }

    private func readCompensation(_ entry: JsonValue) -> ExposureCompensation? {
        guard let step = entry.number(CompensationField.step),
            let lowest = entry.number(CompensationField.lowest),
            let highest = entry.number(CompensationField.highest), lowest <= highest,
            Self.plausibleSteps.contains(lowest), Self.plausibleSteps.contains(highest)
        else { return nil }
        let stepSize = entry.number(CompensationField.stepSize)
        let hasHalfSteps = stepSize == Self.halfSteps
        return ExposureCompensation(
            step: step, steps: lowest...highest,
            stepsPerStop: hasHalfSteps ? ExposureCompensation.halvesPerStop : Self.thirdsPerStop,
            canChange: stepSize == Self.thirdSteps || stepSize == Self.halfSteps)
    }

    /// Nil if it's empty.
    private func current(_ field: Field) -> String? {
        entries[field.entry]?.text(field.name)
    }

    private func number(_ field: Field) -> Int? { value(field).asNumber }

    private func choices(_ field: Field) -> [String] { value(field).texts }

    private func value(_ field: Field) -> JsonValue {
        entries[field.entry]?[field.name] ?? .null
    }
}
