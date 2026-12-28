import Camera
import Foundation

/// Between the parts of a saved photo's key. Changing one of these would make the app forget which
/// photos are saved.
let keySeparator = "|"
private let timeSeparator = "-"

extension Photo {
    /// Stays the same when the camera connects again, unlike its ID.
    var key: String {
        guard let time = takenAt else { return name + keySeparator }
        let numbers = [
            time.day.year, time.day.month, time.day.day, time.hour, time.minute, time.second,
        ]
        return name + keySeparator + numbers.map(String.init).joined(separator: timeSeparator)
    }
}
