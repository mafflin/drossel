import Camera

/// What the shutter takes: single photos or bursts, or else photos or videos.
public struct ShootingRow: Equatable, Sendable {
    public enum Kind: String, CaseIterable, Sendable {
        case single
        case burst
        case photo
        case video
    }

    public let setting: RemoteSetting
    public let current: Kind
    /// Empty if only the camera itself can change it.
    public let choices: [Kind]

    /// Nil if the camera only takes photos, or doesn't say.
    init?(_ remote: Remote, _ changeable: ChangeableSettings) {
        guard let status = remote.status else { return nil }
        if status.isBurst != nil && !remote.showsVideo {
            setting = .burst
            current = remote.shootsBursts ? .burst : .single
            choices = changeable.settings.contains(.burst) ? [.single, .burst] : []
            return
        }
        // A camera without a dial for videos may not offer the switch during a recording.
        let isLockedByRecording = remote.isRecording && status.isBurst == nil
        let hasSwitch = changeable.settings.contains(.video) || isLockedByRecording
        guard hasSwitch || remote.showsVideo else { return nil }
        setting = .video
        current = remote.showsVideo ? .video : .photo
        choices = hasSwitch ? [.photo, .video] : []
    }
}
