/// Takes single photos, and never a second one by accident.
struct RemoteShutter {
    private enum Answer {
        case done
        case stillShooting
        case lost(CameraError)
    }

    /// The first of several requests without an answer.
    private struct Loss {
        let sent: ContinuousClock.Instant
        let failed = ContinuousClock.now
    }

    /// Shooting took longer than any exposure.
    private struct NoPhotoInTime: Error {}

    private static let shootingFailed = 40400
    private static let stillShooting = 40403

    let calls: RemoteCalls

    /// Returns once the photo is on the camera's card.
    func takePhoto() async throws {
        do {
            try await calls.withoutOthers { try await shoot() }
        } catch CameraError.declined(_, code: Self.shootingFailed) {
            throw CameraError.noPhotoTaken
        }
    }

    private func shoot() async throws {
        do {
            try await calls.callPatiently(.takePhoto)
        } catch CameraError.declined(_, code: Self.stillShooting) {
            try await awaitPhoto()
        }
    }

    /// Unlike taking a photo, this can be repeated. After a lost reply, a refusal may also mean
    /// that the photo is done.
    private func awaitPhoto() async throws {
        var firstLoss: Loss?
        while true {
            try await Task.sleep(for: calls.timing.retryDelay)
            let sent = ContinuousClock.now
            switch try await askForPhoto(firstLoss) {
            case .done: return
            case .stillShooting: firstLoss = nil
            case .lost(let error):
                let loss = firstLoss ?? Loss(sent: sent)
                if isHopeless(loss) { throw error }
                firstLoss = loss
            }
        }
    }

    private func isHopeless(_ firstLoss: Loss) -> Bool {
        firstLoss.sent.duration(to: .now) >= calls.timing.shootingTimeout
            || firstLoss.failed.duration(to: .now) >= calls.timing.repeatTime
    }

    private func askForPhoto(_ firstLoss: Loss?) async throws -> Answer {
        let sinceFirstLoss = firstLoss?.sent.duration(to: .now) ?? .zero
        do {
            let time = calls.timing.shootingTimeout - sinceFirstLoss
            let isDone: Void? = try await withTimeout(time) {
                try await calls.callPatiently(.awaitPhoto)
            }
            return isDone == nil ? .lost(.unreachable(cause: NoPhotoInTime())) : .done
        } catch CameraError.declined(_, code: Self.stillShooting) {
            return .stillShooting
        } catch let error as CameraError where error.isDeclined && firstLoss == nil {
            throw error
        } catch let error as CameraError where error.isDeclined {
            throw CameraError.unreachable(cause: error)
        } catch let error as CameraError {
            return .lost(error)
        }
    }
}
