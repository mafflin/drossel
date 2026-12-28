import Camera
import FakeCamera
import Foundation
import Testing

/// For tests with a single photo.
let photoName = "P.JPG"

extension FakeCamera {
    /// `size` is nil if the camera doesn't say.
    func photoFile(size: Int64?) -> PhotoFile {
        PhotoFile(
            url: url("\(mediaAddress)/\(photoName)"), saveName: photoName, kind: .original,
            size: size)
    }
}

extension SonyCamera {
    func everyPhoto() async throws -> [Photo] {
        var photos: [Photo] = []
        for try await page in allPhotos() { photos += page }
        return photos
    }
}

func expectRefused<Value>(
    sourceLocation: SourceLocation = #_sourceLocation, _ step: () async throws -> Value
) async {
    await expectError(sourceLocation, step) { error in
        if case CameraError.refused = error { true } else { false }
    }
}

func expectUnreachable<Value>(
    sourceLocation: SourceLocation = #_sourceLocation, _ step: () async throws -> Value
) async {
    await expectError(sourceLocation, step, isExpected: isUnreachable)
}

func isUnreachable(_ error: any Error) -> Bool {
    if case CameraError.unreachable = error { true } else { false }
}

func expectCannotSave<Value>(
    sourceLocation: SourceLocation = #_sourceLocation, _ step: () async throws -> Value
) async {
    await expectError(sourceLocation, step) { error in
        if case CameraError.cannotSave = error { true } else { false }
    }
}

func expectIncomplete<Value>(
    sourceLocation: SourceLocation = #_sourceLocation, _ step: () async throws -> Value
) async {
    await expectError(sourceLocation, step) { error in
        if case CameraError.incompleteDownload = error { true } else { false }
    }
}

private func expectError<Value>(
    _ sourceLocation: SourceLocation, _ step: () async throws -> Value,
    isExpected: (any Error) -> Bool
) async {
    await #expect(sourceLocation: sourceLocation) {
        _ = try await step()
    } throws: { error in
        isExpected(error)
    }
}

struct TookTooLong: Error {}

/// Waits for a condition, but not forever.
func waitUntil(_ condition: () -> Bool) async throws {
    let end = ContinuousClock.now + .seconds(5)
    while !condition() {
        if ContinuousClock.now > end { throw TookTooLong() }
        try await Task.sleep(for: .milliseconds(5))
    }
}
