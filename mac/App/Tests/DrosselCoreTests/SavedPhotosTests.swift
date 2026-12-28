import Camera
import Foundation
import Testing

@testable import DrosselCore

@MainActor
struct SavedPhotosTests {
    private let camera = SavedCamera(wifiName: testWifiName, color: .grey)
    private let savedPhotos = SavedPhotos(defaults: emptyDefaults())
    /// Any file that exists.
    private let file = FileManager.default.temporaryDirectory

    @Test func `another photo at the same place replaces the older one`() async {
        savedPhotos.add(photo("A.JPG"), of: camera, at: file)
        savedPhotos.add(photo("B.JPG"), of: camera, at: file)
        let photos = [photo("A.JPG"), photo("B.JPG")]
        #expect(await savedPhotos.find(among: photos, of: camera) == ["B.JPG"])
    }

    @Test func `remembers the photos when the camera's Wi-Fi name changes`() async throws {
        let store = emptyStore()
        store.onWifiNameChange = { [savedPhotos] oldName, newName in
            savedPhotos.moveAll(from: oldName, to: newName)
        }
        try await store.add(wifiName: camera.wifiName, password: "password")
        savedPhotos.add(photo("A.JPG"), of: camera, at: file)
        try await store.change(
            camera, wifiName: "DIRECT-yyE1:ILCE-5100", password: "password")
        let renamed = try #require(store.cameras.first)
        #expect(await savedPhotos.find(among: [photo("A.JPG")], of: renamed) == ["A.JPG"])
    }

    /// The name is also its ID.
    private func photo(_ name: String) -> Photo {
        Photo(id: name, name: name, takenAt: nil, isPicked: false, original: nil, previews: [])
    }
}
