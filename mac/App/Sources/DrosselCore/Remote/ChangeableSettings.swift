import Camera

/// Which settings can be changed from here. A busy camera offers less for a moment, which isn't
/// worth a change on the screen.
public struct ChangeableSettings: Equatable, Sendable {
    /// How long the camera may leave out a setting before it counts as not changeable.
    private static let longestGap: Duration = .seconds(2)

    public private(set) var settings: Set<RemoteSetting> = []
    /// Whether holding the shutter focuses.
    private(set) var canFocus = false
    private var missingSince: [RemoteSetting: ContinuousClock.Instant] = [:]

    /// Call this with each status.
    mutating func update(_ remote: Remote, now: ContinuousClock.Instant = .now) {
        // A recording lasts longer than being busy, and offers other settings.
        guard let status = remote.status, remote.activity == .none,
            status.isIdle || status.isRecording
        else {
            missingSince = [:]
            return
        }
        if remote.canShoot && status.isIdle { canFocus = status.canFocus }
        for setting in RemoteSetting.allCases {
            update(setting, isOffered: setting.canChange(status), now)
        }
    }

    private mutating func update(
        _ setting: RemoteSetting, isOffered: Bool, _ now: ContinuousClock.Instant
    ) {
        if isOffered {
            settings.insert(setting)
            missingSince[setting] = nil
            return
        }
        let start = missingSince[setting] ?? now
        missingSince[setting] = start
        if start.duration(to: now) >= Self.longestGap { settings.remove(setting) }
    }
}
