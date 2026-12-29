import Camera
import FakeCamera
import Foundation
import Testing

struct LiveViewTests {
    private let fake = FakeRemote(.a6400)
    private let pictures = Locked<[Data]>([])

    @Test func `live view shows pictures and stops when it's no longer needed`() async throws {
        let view = try await showLiveView()
        try await waitUntil { count > 2 }
        #expect(fake.count(CameraFunction.stopLiveView) == 0)
        view.cancel()
        _ = await view.result
        #expect(fake.count(CameraFunction.stopLiveView) == 1)
    }

    @Test func `live view leaves out what isn't a picture`() async throws {
        fake.behavior.use { behavior in
            behavior.liveView = { stream in
                stream.packet(kind: 2, Data([9]), padding: 3)
                stream.packet(kind: 1, Data([1, 2]), padding: 200)
                stream.packet(kind: 1, Data())
                stream.packet(kind: 1, Data([3]))
                Thread.sleep(forTimeInterval: hangTime)
            }
        }
        let view = try await showLiveView()
        try await waitUntil { count >= 2 }
        #expect(pictures.use { pictures in pictures } == [Data([1, 2]), Data([3])])
        view.cancel()
    }

    @Test func `live view goes on after a broken stream`() async throws {
        fake.behavior.use { behavior in
            behavior.liveView = { stream in stream.picture(FakeRemote.picture) }
        }
        let view = try await showLiveView()
        try await waitUntil { count > 5 }
        #expect(fake.count(CameraFunction.startLiveView) > 5)
        view.cancel()
    }

    @Test func `live view ends when the camera is gone or sends nonsense`() async throws {
        fake.behavior.use { behavior in
            behavior.liveView = { stream in stream.bytes(Data(count: 200)) }
        }
        let nonsense = try await showLiveView().result
        #expect(throws: CameraError.self) { try nonsense.get() }
        let remote = try await connect(fake)
        fake.fallAsleep()
        await #expect(
            performing: { try await remote.showLiveView { _ in } }, throws: isUnreachable)
    }

    @Test func `live view never follows a link to elsewhere`() async throws {
        fake.answer(CameraFunction.startLiveView) { _ in
            #"{"id":1,"result":["http://example.com/live"]}"#
        }
        let result = try await showLiveView().result
        #expect(throws: CameraError.self) { try result.get() }
    }

    private var count: Int { pictures.use { pictures in pictures.count } }

    private func showLiveView() async throws -> Task<Void, any Error> {
        let remote = try await connect(fake)
        return Task { [pictures] in
            try await remote.showLiveView { picture in
                pictures.use { pictures in pictures.append(picture) }
            }
        }
    }
}
