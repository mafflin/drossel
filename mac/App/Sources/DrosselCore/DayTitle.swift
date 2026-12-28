import Camera
import Foundation

extension PhotoDay {
    /// For example `Today` or `Sun, 20 Dec`, in the order that's usual for the language.
    public func title(now: Date = .now) -> String {
        let calendar = Calendar(identifier: .gregorian)
        guard let day, let date = calendar.date(from: day.parts) else {
            return PhotosText.noDate.text
        }
        if calendar.isDate(date, inSameDayAs: now) { return PhotosText.today.text }
        let yesterday = calendar.date(byAdding: .day, value: -1, to: now)
        if let yesterday, calendar.isDate(date, inSameDayAs: yesterday) {
            return PhotosText.yesterday.text
        }

        let format = Date.FormatStyle.dateTime.weekday(.abbreviated).day().month(.abbreviated)
        let isThisYear = calendar.component(.year, from: now) == day.year
        return date.formatted(isThisYear ? format : format.year())
    }
}

extension CameraDay {
    fileprivate var parts: DateComponents { DateComponents(year: year, month: month, day: day) }
}
