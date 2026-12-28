import Camera
import Foundation
import Testing

@testable import DrosselCore

struct DayTitleTests {
    @Test(arguments: [
        (2027, 1, 1, PhotosText.today),
        (2026, 12, 31, .yesterday),
    ])
    func `recent days have names`(year: Int, month: Int, day: Int, title: PhotosText) throws {
        #expect(try photoDay(year, month, day).title(now: newYear) == title.text)
    }

    @Test func `the year only shows if it's another one`() throws {
        #expect(try !photoDay(2027, 1, 20).title(now: newYear).contains("2027"))
        #expect(try photoDay(2026, 12, 20).title(now: newYear).contains("2026"))
    }

    @Test func `photos without a time have no date`() {
        #expect(PhotoDay(day: nil, photos: []).title() == PhotosText.noDate.text)
    }

    private var newYear: Date {
        get throws {
            let parts = DateComponents(year: 2027, month: 1, day: 1, hour: 0, minute: 5)
            return try #require(Calendar(identifier: .gregorian).date(from: parts))
        }
    }

    private func photoDay(_ year: Int, _ month: Int, _ day: Int) throws -> PhotoDay {
        let cameraDay = try #require(CameraDay(year: year, month: month, day: day))
        return PhotoDay(day: cameraDay, photos: [])
    }
}
