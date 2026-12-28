/// Runs one task at a time. A new one cancels the one before it, and starts once that has ended.
@MainActor
final class LatestTask {
    private var task: Task<Void, Never>?
    private var unfinishedCount = 0

    /// Cancelled tasks count until they have ended.
    var isActive: Bool { unfinishedCount > 0 }

    func start(_ work: @escaping @MainActor () async -> Void) {
        let previous = task
        previous?.cancel()
        unfinishedCount += 1
        task = Task {
            await previous?.value
            await work()
            unfinishedCount -= 1
        }
    }

    func cancel() {
        task?.cancel()
    }

    /// Returns once the task has ended.
    func finish() async {
        await task?.value
    }
}
