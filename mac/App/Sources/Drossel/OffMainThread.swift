import Foundation

/// For macOS functions that block, such as joining a Wi-Fi or waiting for the user's answer.
func offMainThread<Value: Sendable>(
    _ step: @escaping @Sendable () throws -> Value
) async throws -> Value {
    try await withCheckedThrowingContinuation { continuation in
        DispatchQueue.global(qos: .userInitiated).async {
            continuation.resume(with: Result(catching: step))
        }
    }
}
