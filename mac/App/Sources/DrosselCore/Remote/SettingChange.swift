import Camera

/// What the user can change from here, in the order it's shown.
public enum RemoteSetting: CaseIterable, Sendable {
    case whiteBalance
    case shutterSpeed
    case aperture
    case exposure
    case iso
    case selfTimer
    /// Single photos or bursts.
    case burst
    /// Photos or videos. Changed with `VideoTrigger`.
    case video

    func canChange(_ status: RemoteStatus) -> Bool {
        switch self {
        case .whiteBalance: status.canSetWhiteBalance
        case .shutterSpeed: status.canSetShutterSpeed && status.shutterSpeedChoices.count > 1
        case .aperture: status.canSetAperture && status.apertureChoices.count > 1
        case .exposure:
            status.canSetExposureCompensation && status.exposureCompensation?.canChange == true
        case .iso: status.canSetIso && status.isoChoices.count > 1
        case .selfTimer:
            status.canSetSelfTimer && status.selfTimer != nil && status.selfTimerChoices.count > 1
        case .burst: status.canSetBurst
        case .video: status.canSetVideo
        }
    }
}

public enum SettingChange: Hashable, Sendable {
    case whiteBalance(WhiteBalance)
    case shutterSpeed(String)
    case aperture(String)
    case exposure(step: Int)
    case iso(String)
    case selfTimer(seconds: Int)
    case burst(isOn: Bool)

    public var setting: RemoteSetting {
        switch self {
        case .whiteBalance: .whiteBalance
        case .shutterSpeed: .shutterSpeed
        case .aperture: .aperture
        case .exposure: .exposure
        case .iso: .iso
        case .selfTimer: .selfTimer
        case .burst: .burst
        }
    }

    /// What the camera will report after the change.
    func applied(to status: RemoteStatus) -> RemoteStatus {
        var changed = status
        switch self {
        case .whiteBalance(let value): changed.whiteBalance = value.rawValue
        case .shutterSpeed(let value): changed.shutterSpeed = value
        case .aperture(let value): changed.aperture = value
        case .exposure(let step): changed.exposureCompensation?.step = step
        case .iso(let value): changed.iso = value
        case .selfTimer(let seconds): changed.selfTimer = seconds
        case .burst(let isBurst): changed = status.withBurst(isBurst)
        }
        return changed
    }

    func isIn(_ status: RemoteStatus) -> Bool {
        switch self {
        case .exposure(let step): status.exposureCompensation?.step == step
        case .burst(let isBurst): status.isBurst == isBurst && status.isContinuous == isBurst
        default: applied(to: status) == status
        }
    }

    func send(to camera: SonyRemote) async throws {
        switch self {
        case .whiteBalance(let value): try await camera.setWhiteBalance(value)
        case .shutterSpeed(let value): try await camera.setShutterSpeed(value)
        case .aperture(let value): try await camera.setAperture(value)
        case .exposure(let step): try await camera.setExposureCompensation(step)
        case .iso(let value): try await camera.setIso(value)
        case .selfTimer(let seconds): try await camera.setSelfTimer(seconds)
        case .burst(let isBurst): try await camera.setBurst(isOn: isBurst)
        }
    }
}
