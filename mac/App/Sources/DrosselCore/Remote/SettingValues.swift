import Camera

private let noCompensation = "0"

/// A setting's current value, and what else can be chosen.
public struct SettingValues: Equatable, Sendable {
    public struct Choice: Hashable, Sendable {
        public let text: String
        public let change: SettingChange
    }

    private static let noDecimals = ".0"

    /// The current value.
    public let text: String
    public let choices: [Choice]
    /// Nil if the current value isn't among the choices.
    public let current: SettingChange?

    /// Nil if the camera doesn't say, or for the way of shooting.
    init?(_ setting: RemoteSetting, _ remote: Remote) {
        guard let status = remote.status else { return nil }
        switch setting {
        case .whiteBalance: self.init(whiteBalance: status, remote.whiteBalances ?? [])
        case .shutterSpeed:
            self.init(
                status.shutterSpeed, status.shutterSpeedChoices, { speed in speed },
                change: SettingChange.shutterSpeed)
        case .aperture:
            self.init(
                status.aperture, status.apertureChoices, Self.apertureText,
                change: SettingChange.aperture)
        case .exposure: self.init(exposure: status.exposureCompensation)
        case .iso:
            self.init(status.iso, status.isoChoices, Self.isoText, change: SettingChange.iso)
        case .selfTimer:
            self.init(
                status.selfTimer, status.selfTimerChoices, Self.timerText,
                change: SettingChange.selfTimer(seconds:))
        case .burst, .video: return nil  // In `ShootingRow`.
        }
    }

    /// The choice that many steps further, or the last one there. Nil if that changes nothing.
    func change(by steps: Int) -> SettingChange? {
        guard !choices.isEmpty else { return nil }
        let index = choices.firstIndex { choice in choice.change == current } ?? -1
        let newIndex = min(max(index + steps, 0), choices.count - 1)
        return newIndex == index ? nil : choices[newIndex].change
    }

    private init(text: String, choices: [Choice], current: SettingChange?) {
        self.text = text
        self.choices = choices
        self.current = choices.contains { choice in choice.change == current } ? current : nil
    }

    private init?<Value>(
        _ current: Value?, _ options: [Value], _ text: (Value) -> String,
        change: (Value) -> SettingChange
    ) {
        guard let current else { return nil }
        let choices = options.map { option in Choice(text: text(option), change: change(option)) }
        self.init(text: text(current), choices: choices, current: change(current))
    }

    /// The camera can have others than those that can be chosen from here, such as `Custom 1`.
    private init?(whiteBalance status: RemoteStatus, _ options: [WhiteBalance]) {
        guard let name = status.whiteBalance else { return nil }
        let current = WhiteBalance(rawValue: name)
        self.init(
            text: current?.key.text ?? name,
            choices: options.map { option in
                Choice(text: option.key.text, change: .whiteBalance(option))
            },
            current: current.map { balance in .whiteBalance(balance) })
    }

    private init?(exposure: ExposureCompensation?) {
        guard let exposure else { return nil }
        self.init(exposure.step, Array(exposure.steps), exposure.text) { step in
            .exposure(step: step)
        }
    }

    /// For example F4.5 or F8. The camera sends 8.0.
    private static func apertureText(_ value: String) -> String {
        let isWhole = value.hasSuffix(noDecimals)
        let number = isWhole ? String(value.dropLast(noDecimals.count)) : value
        return SettingText.apertureValue.text([.value: number])
    }

    private static func isoText(_ value: String) -> String {
        value == RemoteStatus.autoIso ? SettingText.auto.text : value
    }

    private static func timerText(_ seconds: Int) -> String {
        let isOff = seconds == RemoteStatus.timerOff
        return isOff ? SettingText.timerOff.text : SettingText.timerSeconds.text(count: seconds)
    }
}

extension RemoteSetting {
    /// What `RemoteInspector.reset` changes it to.
    public var usualText: String { self == .iso ? SettingText.auto.text : noCompensation }
}

extension WhiteBalance {
    fileprivate var key: SettingText {
        switch self {
        case .auto: .auto
        case .daylight: .daylight
        case .shade: .shade
        case .cloudy: .cloudy
        case .incandescent: .incandescent
        case .fluorescentWarmWhite: .fluorescentWarmWhite
        case .fluorescentCoolWhite: .fluorescentCoolWhite
        case .fluorescentDayWhite: .fluorescentDayWhite
        case .fluorescentDaylight: .fluorescentDaylight
        case .flash: .flash
        }
    }
}

extension ExposureCompensation {
    private static let plus = "+"
    private static let minus = "−"
    private static let half = "½"
    private static let oneThird = "⅓"
    private static let twoThirds = "⅔"

    /// For example −1⅓, like on the camera.
    fileprivate func text(_ step: Int) -> String {
        if step == 0 { return noCompensation }
        let (whole, rest) = abs(step).quotientAndRemainder(dividingBy: stepsPerStop)
        let sign = step > 0 ? Self.plus : Self.minus
        return sign + (whole > 0 ? "\(whole)" : "") + fraction(rest)
    }

    private func fraction(_ rest: Int) -> String {
        if rest == 0 { return "" }
        if stepsPerStop == Self.halvesPerStop { return Self.half }
        return rest == 1 ? Self.oneThird : Self.twoThirds
    }
}

extension RemoteStatus {
    /// Like on the camera's dial, for example `M`. Nil if the camera doesn't say.
    public var exposureModeText: String? {
        guard let exposureMode else { return nil }
        return switch ExposureMode(rawValue: exposureMode) {
        case .program: SettingText.programMode.text
        case .aperture: SettingText.apertureMode.text
        case .shutter: SettingText.shutterMode.text
        case .manual: SettingText.manualMode.text
        case .intelligentAuto: SettingText.auto.text
        case .superiorAuto: SettingText.superiorAuto.text
        case nil: exposureMode
        }
    }
}
