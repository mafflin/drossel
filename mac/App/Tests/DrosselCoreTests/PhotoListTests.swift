import Camera
import FakeCamera
import Foundation
import Testing

@testable import DrosselCore

@MainActor
struct PhotoListTests {
    private let fake = FakeCamera()
    private let list: PhotoList

    init() {
        list = PhotoList(camera: SonyCamera(address: fake.address))
    }

    @Test func `groups photos by day, newest first`() async throws {
        fake.playA5100Card()
        try await list.load()
        let days = list.days.compactMap(\.day)
        #expect(days.count == list.days.count)
        #expect(days == days.sorted(by: >))
        #expect(list.days.flatMap(\.photos) == list.photos)
        let times = list.photos.compactMap(\.takenAt)
        #expect(times == times.sorted(by: >))
        #expect(list.selection.isEmpty)
    }

    @Test func `only shows picked photos, already selected`() async throws {
        fake.fillFolder(
            FakeCamera.pickedFolder, [fake.photo("1", "DSC1.JPG"), fake.photo("2", "DSC2.JPG")])
        fake.fillFolder(FakeCamera.cardFolder, [fake.photo("3", "DSC3.JPG")])
        let list = pickedList()
        try await list.load()
        #expect(list.isPickedOnly)
        #expect(list.photos.map(\.id) == ["2", "1"])
        #expect(list.selection == ["1", "2"])
    }

    @Test func `new picks are selected after reconnecting`() async throws {
        fake.fillFolder(
            FakeCamera.pickedFolder, [fake.photo("1", "DSC1.JPG"), fake.photo("2", "DSC2.JPG")])
        let list = pickedList()
        try await list.load()
        list.selection = ["1"]
        fake.fillFolder(
            FakeCamera.pickedFolder,
            [
                fake.photo("7", "DSC1.JPG"), fake.photo("8", "DSC2.JPG"),
                fake.photo("9", "DSC3.JPG"),
            ])
        let newList = pickedList()
        try await newList.load()
        newList.takeOver(from: list)
        #expect(newList.selection == ["7", "9"])
    }

    @Test func `counts the picks that the camera can't send`() async throws {
        fake.fillFolder(
            FakeCamera.pickedFolder,
            [
                fake.photo("1", "DSC1.JPG"), fake.photo("2", "DSC2.ARW", original: nil),
                fake.photo("3", "DSC3.JPG", original: nil),
            ])
        let list = pickedList()
        try await list.load()
        #expect(list.rawCount == 1)
        #expect(list.smallCopyCount == 1)
    }

    @Test func `says if only RAW photos are picked`() async throws {
        fake.fillFolder(FakeCamera.pickedFolder, [fake.photo("1", "DSC1.ARW", original: nil)])
        let list = pickedList()
        try await list.load()
        #expect(list.emptyReason == .onlyRawPicked)
    }

    @Test func `leaves out RAW photos`() async throws {
        fake.fillFolder(
            FakeCamera.cardFolder,
            [fake.photo("1", "DSC1.JPG"), fake.photo("2", "DSC1.ARW", original: nil)])
        try await list.load()
        #expect(list.photos.map(\.id) == ["1"])
    }

    @Test func `says why nothing is shown`() async throws {
        fake.fillFolder(FakeCamera.cardFolder, [fake.photo("1", "DSC1.ARW", original: nil)])
        try await list.load()
        #expect(list.emptyReason == .onlyRaw)
    }

    @Test func `empty card is not mistaken for nothing picked`() async throws {
        fake.fillFolder(FakeCamera.cardFolder, [])
        try await list.load()
        #expect(list.emptyReason == .emptyCard)
    }

    @Test func `refuses small copies`() async {
        fake.fillFolder(FakeCamera.cardFolder, [fake.photo("1", "DSC1.JPG", original: nil)])
        await #expect(throws: ConnectionProblem.smallCopies) { try await list.load() }
    }

    @Test func `selects and clears a day`() async throws {
        fake.playA5100Card()
        try await list.load()
        let day = try #require(list.days.first)
        list.toggle(day)
        #expect(list.selection == Set(day.photos.map(\.id)))
        #expect(list.isSelected(day))
        list.toggle(day)
        #expect(list.selection.isEmpty)
    }

    @Test func `selects a range in either direction`() async throws {
        fake.playA5100Card()
        try await list.load()
        let ids = list.photos.map(\.id)
        list.selectRange(from: ids[5], to: ids[2])
        #expect(list.selection == Set(ids[2...5]))
        list.selectRange(from: ids[2], to: ids[2])
        #expect(list.selection == [ids[2]])
    }

    @Test func `can hide saved photos`() async throws {
        let list = PhotoList(camera: SonyCamera(address: fake.address)) { _ in ["1"] }
        fake.fillFolder(
            FakeCamera.cardFolder, [fake.photo("1", "DSC1.JPG"), fake.photo("2", "DSC2.JPG")])
        try await list.load()
        list.selection = ["1", "2"]
        list.filter = .notSaved
        #expect(list.shownPhotos.map(\.id) == ["2"])
        #expect(list.selection.isEmpty)
        list.markSaved(try #require(list.shownPhotos.first))
        #expect(list.emptyReason == .everythingIsSaved)
    }

    @Test func `saves the selected photos, or all without a selection`() async throws {
        let list = PhotoList(camera: SonyCamera(address: fake.address)) { _ in ["1"] }
        let names = ["DSC1.JPG", "DSC2.JPG", "DSC3.JPG"]
        fake.fillFolder(
            FakeCamera.cardFolder, zip(1..., names).map { id, name in fake.photo("\(id)", name) })
        try await list.load()
        #expect(Set(list.photosToSave.map(\.id)) == ["2", "3"])
        list.selection = ["1", "2"]
        #expect(list.photosToSave.map(\.id) == ["2"])
    }

    @Test func `notices that the user deleted a file`() async throws {
        let saved = Locked<Set<Photo.ID>>(["1"])
        let list = PhotoList(camera: SonyCamera(address: fake.address)) { _ in
            saved.use { saved in saved }
        }
        fake.fillFolder(FakeCamera.cardFolder, [fake.photo("1", "DSC1.JPG")])
        try await list.load()
        #expect(list.savedIds == ["1"])
        saved.use { saved in saved = [] }
        await list.refreshSaved()
        #expect(list.savedIds.isEmpty)
    }

    @Test func `loads the medium preview`() async throws {
        fake.fillFolder(FakeCamera.cardFolder, [fake.photo("1", "DSC1.JPG")])
        fake.setPhoto("SM_DSC1.JPG") { _ in Reply(body: Data("jpeg".utf8)) }
        try await list.load()
        let photo = try #require(list.photos.first)
        #expect(await list.preview(of: photo) == Data("jpeg".utf8))
    }

    @Test func `missing preview is not a problem`() async throws {
        fake.fillFolder(FakeCamera.cardFolder, [fake.photo("1", "DSC1.JPG")])
        try await list.load()
        let photo = try #require(list.photos.first)
        #expect(await list.preview(of: photo) == nil)
        #expect(fake.photoRequests == ["SM_DSC1.JPG"])
    }

    private func pickedList() -> PhotoList {
        PhotoList(camera: SonyCamera(address: fake.address), source: .pickedPhotos)
    }
}
