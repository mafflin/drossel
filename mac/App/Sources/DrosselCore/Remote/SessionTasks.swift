/// Tasks that end together. If one fails, the session is over.
@MainActor
final class SessionTasks {
    private var running: [Int: Task<Void, Never>] = [:]
    private var startedCount = 0
    private var hasEnded = false
    private let failures: AsyncThrowingStream<Never, any Error>
    private let failure: AsyncThrowingStream<Never, any Error>.Continuation

    init() {
        (failures, failure) = AsyncThrowingStream.makeStream()
    }

    /// Does nothing after `end`. The result only says when the work is over.
    @discardableResult
    func start(_ work: @escaping @MainActor () async throws -> Void) -> Task<Void, Never> {
        if hasEnded { return Task {} }
        startedCount += 1
        let number = startedCount
        let task = Task {
            do {
                try Task.checkCancellation()
                try await work()
            } catch  where !(error is CancellationError) {
                failure.finish(throwing: error)
            } catch {
                // Cancelled on purpose.
            }
            running[number] = nil
        }
        running[number] = task
        return task
    }

    /// Never returns. Throws the first error of a task, or when it's cancelled.
    func waitForFailure() async throws {
        for try await _ in failures {}
        throw CancellationError()
    }

    /// Returns once all tasks have ended.
    func end() async {
        hasEnded = true
        let tasks = running.values
        for task in tasks { task.cancel() }
        for task in tasks { await task.value }
    }
}

/// Unlike `Task.sleep`, it never returns after a cancellation.
@MainActor
func pause(_ time: Duration) async throws {
    try await Task.sleep(for: time)
    try Task.checkCancellation()
}
