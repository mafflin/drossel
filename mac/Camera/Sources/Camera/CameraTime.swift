import Foundation

/// A day on the camera's calendar. The camera doesn't say its time zone.
public struct CameraDay: Hashable, Sendable {
    public let year: Int
    public let month: Int
    public let day: Int

    /// Nil if there's no such day.
    public init?(year: Int, month: Int, day: Int) {
        let calendar = Calendar(identifier: .gregorian)
        let parts = DateComponents(calendar: calendar, year: year, month: month, day: day)
        guard year > 0, parts.isValidDate else { return nil }
        self.year = year
        self.month = month
        self.day = day
    }
}

extension CameraDay: Comparable {
    public static func < (first: CameraDay, second: CameraDay) -> Bool {
        (first.year, first.month, first.day) < (second.year, second.month, second.day)
    }
}

/// Camera local time.
public struct CameraTime: Hashable, Sendable {
    private static let hours = 0..<24
    private static let minutes = 0..<60
    private static let seconds = 0..<60

    public let day: CameraDay
    public let hour: Int
    public let minute: Int
    public let second: Int

    /// Nil if there's no such time.
    public init?(day: CameraDay, hour: Int, minute: Int, second: Int) {
        guard Self.hours.contains(hour), Self.minutes.contains(minute),
            Self.seconds.contains(second)
        else { return nil }
        self.day = day
        self.hour = hour
        self.minute = minute
        self.second = second
    }

    /// Reads times like `2025-01-10T10:02:00`. Ignores fractions of a second and the time zone.
    init?(_ text: String) {
        let format = /(\d{4})-(\d\d)-(\d\d)T(\d\d):(\d\d)(?::(\d\d)(?:\.\d+)?)?(?:Z|[+-]\d\d:\d\d)?/
        guard let parts = text.wholeMatch(of: format)?.output,
            let year = Int(parts.1), let month = Int(parts.2), let dayOfMonth = Int(parts.3),
            let hour = Int(parts.4), let minute = Int(parts.5),
            let day = CameraDay(year: year, month: month, day: dayOfMonth)
        else { return nil }
        let second = parts.6.flatMap { digits in Int(digits) } ?? 0
        self.init(day: day, hour: hour, minute: minute, second: second)
    }
}

extension CameraTime: Comparable {
    public static func < (first: CameraTime, second: CameraTime) -> Bool {
        (first.day, first.hour, first.minute, first.second)
            < (second.day, second.hour, second.minute, second.second)
    }
}
