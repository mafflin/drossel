import Foundation

/// What the camera reports. Values are nil if it leaves them out.
public struct RemoteStatus: Hashable, Sendable {
    public static let autoIso = "AUTO"
    public static let timerOff = 0

    /// Sony's names of the functions that work right now.
    var functions: Set<String> = []
    /// False while taking or saving a photo, or recording a video, for example.
    public internal(set) var isIdle = false
    public internal(set) var isRecording = false
    /// Seconds since the start of the recording. Not every camera reports it.
    public internal(set) var recordingTime: Int?
    /// Whether the camera is set to videos instead of photos.
    public internal(set) var isVideo = false
    /// The a5100 never reports it.
    public var focus: Focus?
    /// For example `Manual`. See `ExposureMode`.
    public internal(set) var exposureMode: String?

    /// Seconds, or `timerOff`.
    public var selfTimer: Int?
    public internal(set) var selfTimerChoices: [Int] = []
    public internal(set) var isBurst: Bool?
    /// Whether the camera supports both single photos and bursts.
    public internal(set) var hasBurst = false
    /// For `SonyRemote.fetchPreview`, the newest photo last. May still be those of an older burst.
    public internal(set) var burstPreviews: [URL] = []

    public var exposureCompensation: ExposureCompensation?
    /// For example `4.5`. Depends on the lens.
    public var aperture: String?
    /// Like the other choices, also filled if only the camera itself can change it.
    public var apertureChoices: [String] = []
    /// For example `1/80` or `2"`.
    public var shutterSpeed: String?
    /// Without BULB, which would expose until told to stop.
    public var shutterSpeedChoices: [String] = []
    /// For example `400` or `autoIso`.
    public var iso: String?
    public var isoChoices: [String] = []
    /// For example `Daylight`. See `WhiteBalance`.
    public var whiteBalance: String?

    /// Whether usual values weren't sent, as on the a6400 in the first seconds. Without the
    /// exposure compensation, which is also left out with a fixed ISO.
    public internal(set) var lacksValues = false
}

extension RemoteStatus {
    public var canShoot: Bool { offers(.takePhoto) }
    /// Whether focusing can be separate from shooting.
    public var canFocus: Bool { offers(.holdFocus) }
    public var canSetSelfTimer: Bool { offers(.setSelfTimer) }
    public var canSetExposureCompensation: Bool { offers(.setExposureCompensation) }
    public var canSetAperture: Bool { offers(.setAperture) }
    public var canSetShutterSpeed: Bool { offers(.setShutterSpeed) }
    public var canSetIso: Bool { offers(.setIso) }
    public var canSetWhiteBalance: Bool { offers(.setWhiteBalance) }
    public var canSetBurst: Bool { hasBurst && offers(.setBurst) }
    /// Whether `SonyRemote.setVideoMode` works. Otherwise only the camera itself can change it.
    public var canSetVideo: Bool { offers(.setShootingKind) }

    /// In continuous shooting, the camera doesn't offer single photos.
    public var isContinuous: Bool { !canShoot && offers(.startBurst) }

    /// What the camera will report after this change.
    public func withBurst(_ isBurst: Bool) -> RemoteStatus {
        var changed = self
        let single = RemoteFunction.takePhoto.rawValue
        let burst = RemoteFunction.startBurst.rawValue
        changed.isBurst = isBurst
        changed.functions.remove(isBurst ? single : burst)
        changed.functions.insert(isBurst ? burst : single)
        // Bursts have no timer.
        if isBurst && selfTimer != nil { changed.selfTimer = Self.timerOff }
        return changed
    }

    private func offers(_ function: RemoteFunction) -> Bool {
        functions.contains(function.rawValue)
    }
}
