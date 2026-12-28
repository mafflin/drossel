import Testing

@testable import DrosselCore

/// The user cancels, or the camera is gone for a while.
extension PhotoSessionTests {
    @Test func `cancelling goes back to choosing`() async throws {
        try await startBlockedSaving()

        session.saving.stop()

        #expect(session.footer == .choosing)
        await unblockAndFinish()
    }

    @Test func `cancelling leaves no files behind`() async throws {
        try await startBlockedSaving()

        session.saving.stop()
        await unblockAndFinish()

        #expect(files.isEmpty)
    }

    @Test func `cancelling removes the marks`() async throws {
        try await startBlockedSaving()

        session.saving.stop()

        #expect(session.marks.isEmpty)
        await unblockAndFinish()
    }

    @Test func `keeps the marks while the camera is gone`() async throws {
        try await startBlockedSaving()

        session.lose(.disconnected)

        #expect(session.marks.count == 3)
        #expect(session.marks.values.allSatisfy { mark in mark == .waiting })
        await unblockAndFinish()
    }

    @Test func `isn't finished while the camera is gone`() async throws {
        try await startBlockedSaving()

        session.lose(.disconnected)

        #expect(session.footer == .lost(.disconnected))
        #expect(session.saving.isUnfinished)
        await unblockAndFinish()
    }

    @Test func `marks the same photos after reconnecting`() async throws {
        session.list.selection = [id("DSC1.JPG")]
        try await startBlockedSaving()
        session.lose(.disconnected)
        await unblockAndFinish()
        block()

        try await reconnectWithOtherIDs()

        #expect(Set(session.marks.keys) == [id("DSC1.JPG")])
        await unblockAndFinish()
    }

    @Test func `goes on with the rest after reconnecting`() async throws {
        try await startBlockedSaving()
        session.lose(.disconnected)
        await unblockAndFinish()

        try await reconnectWithOtherIDs()
        try await waitUntil { session.footer == .saved }

        #expect(files == ["DSC1.JPG", "DSC2.JPG", "DSC3.JPG"])
    }

    @Test func `says if the camera lists nothing any more after reconnecting`() async throws {
        try await startBlockedSaving()
        session.lose(.disconnected)
        await unblockAndFinish()
        list([])

        session.startReconnecting()
        try await session.load(.wholeCard)
        try await waitUntil { session.footer == .incomplete }

        #expect(session.saving.transfer?.count(.missing) == 3)
    }
}
