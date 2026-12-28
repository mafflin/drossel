/// Lets one task work at a time. The others wait in line, and can be cancelled meanwhile.
public actor Turns {
    private struct Waiting {
        let number: Int
        let continuation: CheckedContinuation<Void, any Error>
    }

    private var isTaken = false
    private var line: [Waiting] = []
    private var lastNumber = 0

    public init() {}

    public nonisolated func wait<Value: Sendable>(
        _ work: @Sendable () async throws -> Value
    ) async throws -> Value {
        try await take()
        do {
            let value = try await work()
            await giveBack()
            return value
        } catch {
            await giveBack()
            throw error
        }
    }

    private func take() async throws {
        if !isTaken {
            isTaken = true
            return
        }
        lastNumber += 1
        let number = lastNumber
        try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                lineUp(Waiting(number: number, continuation: continuation))
            }
        } onCancel: {
            Task { await self.leave(number) }
        }
    }

    private func lineUp(_ waiting: Waiting) {
        // Cancelled too early for `leave` to find it.
        if Task.isCancelled { return waiting.continuation.resume(throwing: CancellationError()) }
        line.append(waiting)
    }

    private func leave(_ number: Int) {
        guard let place = line.firstIndex(where: { waiting in waiting.number == number }) else {
            return
        }
        line.remove(at: place).continuation.resume(throwing: CancellationError())
    }

    /// Hands the turn directly to the next one, if there is one.
    private func giveBack() {
        if line.isEmpty { isTaken = false } else { line.removeFirst().continuation.resume() }
    }
}
