import Camera

/// What the pill on the live view says.
public struct RemoteMessage: Equatable, Sendable {
    public enum Mood: Sendable {
        case good
        case neutral
        case bad
    }

    public let text: String
    public let mood: Mood

    /// Nil most of the time. A recording has its own pill.
    public init?(_ remote: Remote, isPictureLate: Bool) {
        if remote.isLost { return nil }
        if let outcome = remote.outcome {
            self.init(outcome.message, mood: outcome.mood)
            return
        }
        if let message = Self.progress(of: remote, isPictureLate: isPictureLate) {
            self = message
            return
        }
        return nil
    }

    private init(_ key: MessageText, mood: Mood = .neutral) {
        text = key.text
        self.mood = mood
    }

    private static func progress(of remote: Remote, isPictureLate: Bool) -> RemoteMessage? {
        switch remote.activity {
        case .video(let step): return RemoteMessage(step.message)
        case .takingBurst: return RemoteMessage(.takingPhotos)
        case .takingPhoto: return nil
        case .none, .holdingFocus: break
        }
        if isPictureLate && !remote.isRecording { return RemoteMessage(.waitingForPicture) }
        return remote.isFocusHeld ? focus(remote.status?.focus) : nil
    }

    private static func focus(_ focus: Focus?) -> RemoteMessage? {
        switch focus {
        case .focused: RemoteMessage(.focused, mood: .good)
        case .failed: RemoteMessage(.cannotFocus, mood: .bad)
        case .some(.none), .focusing: RemoteMessage(.focusing)
        case nil: nil
        }
    }
}

extension Outcome {
    fileprivate var mood: RemoteMessage.Mood {
        if self == .noBurstPreview { return .neutral }
        return isGood ? .good : .bad
    }

    fileprivate var message: MessageText {
        switch self {
        case .taken: .taken
        case .noFocus: .noFocus
        case .declined: .declined
        case .unsure: .unsure
        case .notChanged: .notChanged
        case .burstTaken: .burstTaken
        case .noBurstPreview: .noBurstPreview
        case .videoSaved: .videoSaved
        case .notRecorded: .notRecorded
        case .stillRecording: .stillRecording
        }
    }
}

extension VideoStep {
    fileprivate var message: MessageText {
        switch self {
        case .switchingToVideo: .switchingToVideo
        case .switchingToPhoto: .switchingToPhoto
        case .starting: .startingVideo
        case .saving: .savingVideo
        }
    }
}
