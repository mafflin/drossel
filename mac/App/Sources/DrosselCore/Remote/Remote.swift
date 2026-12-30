import Camera

/// How something went that the user has started.
public enum Outcome: Sendable {
    case taken
    case noFocus
    case declined
    /// The reply got lost, so there may be a photo or not.
    case unsure
    case notChanged
    case burstTaken
    /// Explains `LastPhoto.burst` after a click on it.
    case noBurstPreview
    case videoSaved
    case notRecorded
    /// The camera hasn't stopped the video.
    case stillRecording
}

/// What `VideoTrigger` is waiting for.
public enum VideoStep: Sendable {
    case switchingToVideo
    case switchingToPhoto
    case starting
    case saving
}

/// What the screen shows of a `RemoteSession`.
public struct Remote: Equatable, Sendable {
    public enum Stage: Equatable, Sendable {
        case startingLiveView
        case live
        case lost(mayBeRecording: Bool)
    }

    public enum Activity: Equatable, Sendable {
        case none
        case holdingFocus
        /// `countdown` has the seconds left on the self-timer.
        case takingPhoto(countdown: Int?)
        /// Once the shutter isn't held any more, the photos are still being saved.
        case takingBurst(isHeld: Bool)
        case video(VideoStep)
    }

    public internal(set) var stage = Stage.startingLiveView
    public internal(set) var activity = Activity.none
    public internal(set) var status: RemoteStatus?
    /// Whether `status` may still lack some values.
    public internal(set) var isLoadingSettings = true
    /// Nil if it isn't recording, or if the start isn't known.
    public internal(set) var recordingStart: ContinuousClock.Instant?
    /// Whether the current recording couldn't be stopped, so that leaving is possible.
    var isStopRefused = false
    /// Nil until loaded.
    public internal(set) var whiteBalances: [WhiteBalance]?
    /// Only set for a moment.
    public internal(set) var outcome: Outcome?
    /// Nil if there's nothing to show, for example if the camera has no preview.
    public internal(set) var lastPhoto: LastPhoto?
}

extension Remote {
    public var canShoot: Bool { stage == .live && !isBusy && !isBlocked }

    public var isLost: Bool {
        if case .lost = stage { true } else { false }
    }

    var isFocusHeld: Bool { activity == .holdingFocus }

    /// Whether the camera is taking photos, or switching, starting or saving a video.
    public var isBusy: Bool {
        switch activity {
        case .none, .holdingFocus: false
        case .takingPhoto, .takingBurst, .video: true
        }
    }

    /// Whether settings and the last photo have to wait.
    var isLocked: Bool { isBusy || isFocusHeld || isLost }

    /// Seconds left on the self-timer.
    public var countdown: Int? {
        if case .takingPhoto(let countdown) = activity { countdown } else { nil }
    }

    /// False while recording, even if the camera is set to bursts.
    var shootsBursts: Bool { status?.isBurst == true && !showsVideo }

    public var showsVideo: Bool { status?.showsVideo == true }

    public var isRecording: Bool { status?.isRecording == true }

    var mayBeRecording: Bool { isRecording || activity == .video(.starting) }

    /// Whether to stop the video before leaving.
    public var mustStopVideo: Bool { !isLost && mayBeRecording && !isStopRefused }

    /// Whether the camera is set to continuous shooting, but doesn't support it remotely.
    public var isBlocked: Bool {
        guard let status else { return false }
        return status.isContinuous && status.isBurst != true && !status.isRecording
    }
}

extension RemoteStatus {
    /// Some cameras can also record while they're set to photos.
    public var showsVideo: Bool { isVideo || isRecording }
}
