import Camera
import Observation

/// The list of settings next to the live view, for the mouse and the arrow keys.
@MainActor
@Observable
public final class RemoteInspector {
    public struct Row: Equatable, Sendable {
        public let setting: RemoteSetting
        public let values: SettingValues
        /// False if only the camera itself can change it.
        public let isChangeable: Bool
    }

    private static let listedSettings: [RemoteSetting] = [
        .whiteBalance, .shutterSpeed, .aperture, .exposure, .iso, .selfTimer,
    ]

    /// What the arrow keys change. Nil until the user chooses one.
    public var selected: RemoteSetting? {
        rows.contains { row in row.setting == chosen && row.isChangeable } ? chosen : nil
    }

    private var chosen: RemoteSetting?
    private let session: RemoteSession

    public init(_ session: RemoteSession) {
        self.session = session
    }

    public var isLoading: Bool { remote.isLoadingSettings && !remote.isLost }

    /// Empty while loading. Otherwise the missing settings would look broken.
    public var rows: [Row] {
        Self.listedSettings.compactMap { setting in
            let isHidden = setting == .selfTimer && remote.showsVideo
            return isHidden ? nil : row(setting)
        }
    }

    /// Above the others. The arrow keys skip it, because switching to videos takes seconds.
    public var shootingRow: ShootingRow? {
        isLoading ? nil : ShootingRow(remote, session.display.changeable)
    }

    public func canChange(_ setting: RemoteSetting) -> Bool {
        let isLocked = remote.isBusy || remote.isFocusHeld || remote.isLost || isLoading
        let isStuck = setting == .video && remote.isRecording
        return !isLocked && !isStuck && isChangeable(setting)
    }

    public func change(_ wanted: SettingChange) {
        guard canChange(wanted.setting) else { return }
        chosen = wanted.setting
        session.change(wanted)
    }

    public func switchShooting(to kind: ShootingRow.Kind) {
        guard let row = shootingRow, canChange(row.setting) else { return }
        guard row.choices.contains(kind), kind != row.current else { return }
        if row.setting == .burst {
            session.change(.burst(isOn: kind == .burst))
        } else {
            session.switchVideoMode()
        }
    }

    /// Selects the setting that many rows further down. The first press selects the first one.
    public func moveSelection(by count: Int) {
        let settings = rows.filter { row in row.isChangeable }.map { row in row.setting }
        guard !settings.isEmpty else { return }
        guard let selected, let index = settings.firstIndex(of: selected) else {
            chosen = settings[0]
            return
        }
        chosen = settings[min(max(index + count, 0), settings.count - 1)]
    }

    public func changeSelected(by steps: Int) {
        guard let selected else { return }
        change(selected, by: steps)
    }

    func change(_ setting: RemoteSetting, by steps: Int) {
        guard let wanted = row(setting)?.values.change(by: steps) else { return }
        change(wanted)
    }

    /// Whether there's a usual value to go back to.
    public func canReset(_ setting: RemoteSetting) -> Bool { usualValue(of: setting) != nil }

    public func reset(_ setting: RemoteSetting) {
        if let usual = usualValue(of: setting) { change(usual) }
    }

    /// Nil if there is none, or the camera doesn't offer it.
    private func usualValue(of setting: RemoteSetting) -> SettingChange? {
        let usual: SettingChange? =
            switch setting {
            case .exposure: .exposure(step: 0)
            case .iso: .iso(RemoteStatus.autoIso)
            default: nil
            }
        let choices = row(setting)?.values.choices ?? []
        return choices.first { choice in choice.change == usual }?.change
    }

    private var remote: Remote { session.display.remote }

    private func row(_ setting: RemoteSetting) -> Row? {
        guard !isLoading, let values = SettingValues(setting, remote) else { return nil }
        return Row(setting: setting, values: values, isChangeable: isChangeable(setting))
    }

    private func isChangeable(_ setting: RemoteSetting) -> Bool {
        session.display.changeable.settings.contains(setting)
    }
}
