import Camera
import Foundation
import Observation

/// Saves photos one after another.
@MainActor
@Observable
public final class PhotoSaving {
    /// Nil if nothing is being saved, and the user has seen the result.
    public private(set) var transfer: Transfer?
    /// Separate from `transfer`, because it changes several times a second.
    public private(set) var progress = SavingProgress()

    /// Called for each saved photo.
    @ObservationIgnored var onSaved: (Photo, URL) -> Void = { _, _ in }
    @ObservationIgnored private var clock = TransferClock()

    private static let progressInterval: Duration = .milliseconds(200)
    private let camera: SonyCamera
    private let running = LatestTask()

    init(camera: SonyCamera) {
        self.camera = camera
    }

    /// Whether photos would stay unsaved if the user left now.
    public var isUnfinished: Bool {
        guard let transfer else { return false }
        return transfer.state != .ended
    }

    /// From 0 to 1.
    public var fractionDone: Double {
        guard let transfer, transfer.total > 0 else { return 0 }
        let finished = Double(transfer.total - transfer.unfinishedCount)
        return (finished + progress.fractionOfPhoto) / Double(transfer.total)
    }

    func start(_ photos: [Photo], to folder: SaveFolder) {
        if transfer != nil || photos.isEmpty { return }
        transfer = Transfer(photos, to: folder)
        run()
    }

    /// Saves these photos after the others, to the same folder.
    func add(_ photos: [Photo]) {
        if transfer?.state == .running { transfer?.add(photos) }
    }

    /// Tries failed photos again, and goes on after a problem with the folder.
    public func retry(to folder: SaveFolder) {
        transfer?.retry(to: folder)
        run()
    }

    /// Photos already saved stay on the Mac. Does nothing if it's already done.
    public func stop() {
        guard isUnfinished else { return }
        running.cancel()
        transfer = nil
    }

    /// The user has seen the result.
    public func dismiss() {
        if !isUnfinished { transfer = nil }
    }

    /// The camera is gone.
    func pause() {
        guard transfer?.state == .running else { return }
        running.cancel()
        transfer?.interrupt(.waitingForCamera)
    }

    /// The camera is back, and offers these photos.
    func resume(with photos: [Photo]) {
        transfer?.match(photos)
        if transfer?.state == .running { run() }
    }

    /// Returns once no file is being written any more.
    func finish() async {
        await running.finish()
    }

    private func run() {
        running.start { [self] in await saveAll() }
    }

    private func saveAll() async {
        guard !Task.isCancelled, let folder = transfer?.folder else { return }
        let saver = PhotoSaver(camera: camera, folder: folder)
        clock = TransferClock()
        progress = SavingProgress()
        do {
            try await saver.prepare()
        } catch  where Task.isCancelled {
            return
        } catch {
            transfer?.interrupt(.stopped(error))
            return
        }
        // Only shows it on the camera, so a problem doesn't matter.
        if transfer?.nextPhoto?.isPicked == true { _ = try? await camera.startTransfer() }
        while !Task.isCancelled, let photo = transfer?.nextPhoto {
            transfer?.mark(photo, .saving)
            await save(photo, saver)
        }
        if !Task.isCancelled && transfer?.state == .running { transfer?.state = .ended }
    }

    private func save(_ photo: Photo, _ saver: PhotoSaver) async {
        // The list only has photos with an original.
        guard let original = photo.original else { return mark(photo, .failed) }
        let (updates, sender) = AsyncStream.makeStream(
            of: Int64.self, bufferingPolicy: .bufferingNewest(1))
        let showing = Task { await show(updates, of: original) }
        defer {
            sender.finish()
            showing.cancel()
        }
        do {
            let file = try await saver.save(original) { received in sender.yield(received) }
            clock.finish(original.size ?? 0)
            // Even if the user has cancelled meanwhile.
            onSaved(photo, file)
            mark(photo, .saved)
        } catch  where Task.isCancelled {
            // Whoever cancels it also changes the state.
        } catch {
            await interruptOrMarkFailed(photo, after: error, saver)
        }
    }

    private func mark(_ photo: Photo, _ status: Transfer.Status) {
        progress.received = 0
        transfer?.mark(photo, status)
    }

    /// The pauses keep the app from drawing the progress too often.
    private func show(_ updates: AsyncStream<Int64>, of file: PhotoFile) async {
        for await received in updates {
            if Task.isCancelled { return }
            let unfinished = transfer?.unfinishedBytes ?? 0
            progress = SavingProgress(
                received: received, size: file.size,
                timeLeft: clock.timeLeft(received: received, unfinished: unfinished))
            try? await Task.sleep(for: Self.progressInterval)
        }
    }

    private func interruptOrMarkFailed(
        _ photo: Photo, after error: any Error, _ saver: PhotoSaver
    ) async {
        let interruption = await findInterruption(after: error, saver)
        if Task.isCancelled { return }
        if let interruption {
            transfer?.interrupt(interruption)
        } else {
            mark(photo, .failed)
        }
    }

    /// Nil if only this photo is affected.
    private func findInterruption(
        after error: any Error, _ saver: PhotoSaver
    ) async -> Transfer.State? {
        switch error {
        case CameraError.cannotSave: .stopped(await saver.findProblem())
        case CameraError.unreachable, CameraError.noNetwork: .waitingForCamera
        case CameraError.incompleteDownload: await isCameraGone() ? .waitingForCamera : nil
        default: nil
        }
    }

    private func isCameraGone() async -> Bool {
        do {
            _ = try await camera.connect()
            return false
        } catch {
            return true
        }
    }
}

public struct SavingProgress: Equatable, Sendable {
    /// Bytes of the current photo.
    var received: Int64 = 0
    /// Nil if the camera doesn't say.
    var size: Int64?
    /// Nil while it's too early to say.
    public internal(set) var timeLeft: Duration?

    var fractionOfPhoto: Double {
        guard let size, size > 0 else { return 0 }
        return min(Double(received) / Double(size), 1)
    }
}
