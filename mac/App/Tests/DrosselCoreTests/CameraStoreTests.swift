import DrosselCore
import Foundation
import Testing

private let storeKey = "cameras"

@MainActor
struct CameraStoreTests {
    private let passwords = FakePasswords()
    private let defaults = emptyDefaults()
    private let store: CameraStore

    init() async throws {
        store = CameraStore(defaults: defaults, passwords: passwords)
        try await store.add(wifiName: testWifiName, password: "password1")
        try await store.add(wifiName: otherWifiName, password: "password2")
    }

    @Test func `keeps cameras for the next start`() throws {
        store.rename(try first, to: "Travel")
        store.setColor(.teal, of: try first)
        let reopened = CameraStore(defaults: defaults, passwords: passwords)
        #expect(reopened.cameras == store.cameras)
        #expect(reopened.cameras.map(\.name) == ["Travel", "Sony a6400"])
    }

    @Test func `keeps cameras with a color from a newer version`() throws {
        let saved = String(decoding: try #require(defaults.data(forKey: storeKey)), as: UTF8.self)
        let newer = saved.replacing("\"blue\"", with: "\"pink\"")
        defaults.set(Data(newer.utf8), forKey: storeKey)
        let reopened = CameraStore(defaults: defaults, passwords: passwords)
        #expect(reopened.cameras.map(\.wifiName) == [testWifiName, otherWifiName])
        #expect(reopened.cameras.map(\.color) == [.grey, .grey])
    }

    @Test func `passwords are only in the password store`() throws {
        let saved = try #require(defaults.data(forKey: storeKey))
        #expect(!String(decoding: saved, as: UTF8.self).contains("password"))
        #expect(passwords.all.values.sorted() == ["password1", "password2"])
    }

    @Test func `every new camera gets another color`() {
        #expect(store.cameras.map(\.color) == [.grey, .blue])
    }

    @Test func `adding a known camera only changes its password`() async throws {
        try await store.add(wifiName: testWifiName, password: "changed12")
        #expect(store.cameras.count == 2)
        #expect(passwords.all[testWifiName] == "changed12")
    }

    @Test func `new Wi-Fi details keep the camera's place and color`() async throws {
        try await store.change(try first, wifiName: "DIRECT-zzE0:ILCE-5100", password: "changed12")
        #expect(store.cameras.map(\.wifiName).first == "DIRECT-zzE0:ILCE-5100")
        #expect(store.cameras.map(\.color) == [.grey, .blue])
        #expect(passwords.all[testWifiName] == nil)
    }

    @Test func `empty name brings back the model's name`() throws {
        store.rename(try first, to: "Travel")
        store.rename(try first, to: "  ")
        #expect(try first.name == "Sony a5100")
    }

    @Test func `forgetting a camera deletes its password`() async throws {
        await store.forget(try first)
        #expect(store.cameras.map(\.name) == ["Sony a6400"])
        #expect(passwords.all.count == 1)
    }

    @Test func `the user can move a camera to the end and back`() async throws {
        let ids = try await addThirdCamera()

        store.move(ids[0], toPlaceOf: ids[2])
        #expect(store.cameras.map(\.id) == [ids[1], ids[2], ids[0]])
        store.move(ids[0], toPlaceOf: ids[1])

        #expect(store.cameras.map(\.id) == ids)
    }

    @Test func `keeps the order for the next start`() async throws {
        let ids = try await addThirdCamera()

        store.move(ids[0], toPlaceOf: ids[2])

        let reopened = CameraStore(defaults: defaults, passwords: passwords)
        #expect(reopened.cameras.map(\.id) == [ids[1], ids[2], ids[0]])
    }

    @Test func `moving an unknown camera changes nothing`() async throws {
        let ids = try await addThirdCamera()

        store.move("unknown", toPlaceOf: ids[1])

        let reopened = CameraStore(defaults: defaults, passwords: passwords)
        #expect(reopened.cameras.map(\.id) == ids)
    }

    @Test func `knows the cameras next to one`() throws {
        #expect(store.neighbor(of: try first, by: 1)?.name == "Sony a6400")
        #expect(store.neighbor(of: try first, by: -1) == nil)
    }

    @Test func `names have at most 30 characters`() throws {
        store.rename(try first, to: String(repeating: "👩‍🚀", count: 31))
        #expect(try first.name == String(repeating: "👩‍🚀", count: 30))
    }

    /// Returns the IDs of all cameras, in their order.
    private func addThirdCamera() async throws -> [SavedCamera.ID] {
        try await store.add(wifiName: "DIRECT-zzE2:ILCE-7M3", password: "password3")
        return store.cameras.map(\.id)
    }

    private var first: SavedCamera {
        get throws { try #require(store.cameras.first) }
    }
}
