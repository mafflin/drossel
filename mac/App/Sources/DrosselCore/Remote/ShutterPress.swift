import Observation

/// Turns pressing the shutter, with the mouse or a key, into photos and videos.
@MainActor
@Observable
public final class ShutterPress {
    public enum Position: Sendable {
        case up
        case down
        /// Slid off the button. Letting go does nothing then.
        case away
    }

    public private(set) var position = Position.up

    /// Longer presses hold the focus.
    private static let holdTime: Duration = .milliseconds(300)

    private let session: RemoteSession
    private let holdTime: Duration
    @ObservationIgnored private var holding: Task<Void, Never>?
    /// Whether the last press started a burst, even if the camera has declined it.
    @ObservationIgnored private var isForBurst = false

    public convenience init(_ session: RemoteSession) {
        self.init(session, holdTime: Self.holdTime)
    }

    init(_ session: RemoteSession, holdTime: Duration) {
        self.session = session
        self.holdTime = holdTime
    }

    public func press() {
        if isBursting { return session.releaseBurst() }  // Started by a click.
        guard position == .up, remote.canShoot else { return }
        position = .down
        isForBurst = remote.shootsBursts
        if isForBurst {
            session.holdBurst()
        } else if session.display.changeable.canFocus && !remote.showsVideo {
            focusSoon()
        }
    }

    public func move(isAway: Bool) {
        if position == .up { return }
        if isAway && isBursting { return cancel() }
        position = isAway ? .away : .down
    }

    public func release() {
        if position == .up { return }
        if position == .away { return cancel() }
        end()
        if isForBurst { session.releaseBurst() } else { shoot() }
    }

    /// Lets go without a photo. A burst stops after at least one, even if a click has started it.
    public func cancel() {
        session.releaseBurst()
        if position == .up { return }
        end()
        session.releaseFocus()
    }

    /// For screen readers, which can't hold. The next click ends a burst.
    public func click() {
        guard canClick else { return }
        if isBursting { return session.releaseBurst() }
        if remote.shootsBursts { session.holdBurst() } else { shoot() }
    }

    /// Whether `click` does something.
    public var canClick: Bool { isBursting || (position == .up && remote.canShoot) }

    /// Below the shutter. Nil most of the time.
    public var hint: RemoteText? {
        if remote.isLost || remote.isBlocked { return nil }
        switch remote.activity {
        case .takingBurst(isHeld: true): return .releaseToStop
        case .takingPhoto(countdown: nil): return .takingPhoto
        case .takingPhoto, .takingBurst, .video: return nil
        case .none, .holdingFocus: break
        }
        if position == .away { return .releaseToCancel }
        return remote.isFocusHeld ? .releaseToShoot : nil
    }

    private var remote: Remote { session.display.remote }
    private var isBursting: Bool { remote.activity == .takingBurst(isHeld: true) }

    private func focusSoon() {
        holding = Task { [self] in
            do {
                try await pause(holdTime)
                session.holdFocus()
            } catch {
                // Let go before.
            }
        }
    }

    private func end() {
        holding?.cancel()
        position = .up
    }

    private func shoot() {
        if remote.showsVideo { session.startOrStopVideo() } else { session.takePhoto() }
    }
}
