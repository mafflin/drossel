import Camera
import FakeCamera
import Foundation
import Testing

/// Records what each attempt of a download wrote, and whether its destination was closed.
final class Attempts: Sendable {
    final class Attempt: PhotoDestination, Sendable {
        private let written = Locked(Data())
        private let closings = Locked(0)

        var bytes: Data { written.use { data in data } }
        var closedTimes: Int { closings.use { count in count } }

        func write(_ bytes: Data) {
            written.use { data in data += bytes }
        }

        func close() {
            closings.use { count in count += 1 }
        }
    }

    private let list = Locked<[Attempt]>([])

    var all: [Attempt] { list.use { attempts in attempts } }

    @Sendable func open() -> any PhotoDestination {
        let attempt = Attempt()
        list.use { attempts in attempts.append(attempt) }
        return attempt
    }

    func expectAllClosed(sourceLocation: SourceLocation = #_sourceLocation) {
        #expect(
            all.allSatisfy { attempt in attempt.closedTimes == 1 },
            "Every destination must be closed once", sourceLocation: sourceLocation
        )
    }
}

/// Fails either on writing or only on closing.
final class FullDestination: PhotoDestination {
    private let isFullOnWriting: Bool

    init(isFullOnWriting: Bool) {
        self.isFullOnWriting = isFullOnWriting
    }

    func write(_ bytes: Data) throws {
        if isFullOnWriting { throw CocoaError(.fileWriteOutOfSpace) }
    }

    func close() throws {
        if !isFullOnWriting { throw CocoaError(.fileWriteOutOfSpace) }
    }
}
