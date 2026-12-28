import Camera
import FakeCamera
import Foundation

/// Much longer than the app waits for an answer in these tests.
let hangTime = 3.0

/// Timeouts are whole seconds because Linux rounds them down.
func connect(
    _ fakes: FakeRemote..., timeout: Duration = .seconds(1),
    repeatTime: Duration = .milliseconds(100)
) async throws -> SonyRemote {
    let timing = RemoteTiming(
        timeout: timeout, quickTimeout: .seconds(1), shootingTimeout: .seconds(2),
        patience: .milliseconds(200), retryDelay: .milliseconds(10), repeatTime: repeatTime)
    return try await SonyRemote.connect(
        descriptions: fakes.map { fake in fake.description }, timing: timing)
}

func isDeclined(_ error: any Error) -> Bool {
    if case CameraError.declined = error { true } else { false }
}

func isInOtherMode(_ error: any Error) -> Bool {
    if case CameraError.notInRemoteMode = error { true } else { false }
}
