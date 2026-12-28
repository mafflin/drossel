import Camera
import Foundation
import Testing

@testable import DrosselCore

private let folder = SaveFolder(
    url: URL(filePath: "/photos"), name: "photos", isDefault: true)

struct TransferTests {
    @Test func `goes on with the camera's new IDs`() {
        var transfer = Transfer([photo("1", "A.JPG"), photo("2", "B.JPG")], to: folder)
        transfer.mark(photo("1", "A.JPG"), .saved)
        transfer.mark(photo("2", "B.JPG"), .saving)
        transfer.interrupt(.waitingForCamera)
        #expect(transfer.nextPhoto == nil)
        transfer.match([photo("1", "B.JPG"), photo("2", "A.JPG")])
        #expect(transfer.nextPhoto == photo("1", "B.JPG"))
        #expect(transfer.count(.saved) == 1)
    }

    @Test func `tries failed photos again after reconnecting`() {
        var transfer = Transfer([photo("1", "A.JPG"), photo("2", "B.JPG")], to: folder)
        transfer.mark(photo("1", "A.JPG"), .failed)
        transfer.interrupt(.waitingForCamera)
        transfer.match([photo("3", "A.JPG"), photo("4", "B.JPG")])
        #expect(transfer.count(.waiting) == 2)
    }

    @Test func `tries failed photos again even if saving had ended`() {
        var transfer = Transfer([photo("1", "A.JPG")], to: folder)
        transfer.mark(photo("1", "A.JPG"), .failed)
        transfer.state = .ended
        transfer.match([photo("3", "A.JPG")])
        #expect(transfer.state == .running)
        #expect(transfer.nextPhoto == photo("3", "A.JPG"))
    }

    @Test func `a finished transfer stays finished after reconnecting`() {
        var transfer = Transfer([photo("1", "A.JPG")], to: folder)
        transfer.mark(photo("1", "A.JPG"), .saved)
        transfer.state = .ended
        transfer.match([photo("3", "A.JPG")])
        #expect(transfer.state == .ended)
    }

    @Test func `adds new photos and tries failed ones again`() {
        let photos = [photo("1", "A.JPG"), photo("2", "B.JPG"), photo("3", "C.JPG")]
        var transfer = Transfer(Array(photos.prefix(2)), to: folder)
        transfer.mark(photos[0], .saved)
        transfer.mark(photos[1], .failed)
        transfer.add(photos)
        #expect(transfer.total == 3)
        #expect(transfer.count(.saved) == 1)
        #expect(transfer.count(.waiting) == 2)
    }

    @Test func `never saves a photo that the camera no longer lists`() {
        var transfer = Transfer([photo("1", "A.JPG")], to: folder)
        transfer.interrupt(.waitingForCamera)
        transfer.match([photo("1", "OTHER.JPG")])
        #expect(transfer.nextPhoto == nil)
        #expect(transfer.count(.missing) == 1)
        transfer.retry(to: folder)
        #expect(transfer.nextPhoto == nil)
    }

    @Test func `only tries failed photos again`() {
        var transfer = Transfer([photo("1", "A.JPG"), photo("2", "B.JPG")], to: folder)
        transfer.mark(photo("1", "A.JPG"), .saved)
        transfer.mark(photo("2", "B.JPG"), .failed)
        transfer.state = .ended
        transfer.retry(to: folder)
        #expect(transfer.nextPhoto == photo("2", "B.JPG"))
        #expect(transfer.count(.waiting) == 1)
    }

    @Test func `estimates the time left`() {
        let left = TransferClock.estimate(
            elapsed: .seconds(10), done: 2_000_000, left: 6_000_000)
        #expect(left == .seconds(30))
    }

    @Test(arguments: [(Duration.milliseconds(100), Int64(2_000_000)), (.seconds(10), 1_000)])
    func `doesn't estimate too early`(elapsed: Duration, done: Int64) {
        #expect(TransferClock.estimate(elapsed: elapsed, done: done, left: 1_000_000) == nil)
    }

    private func photo(_ id: String, _ name: String) -> Photo {
        Photo(id: id, name: name, takenAt: nil, isPicked: false, original: nil, previews: [])
    }
}
