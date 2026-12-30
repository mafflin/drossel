/// Cameras may have others.
public enum ExposureMode: String, Sendable {
    case program = "Program Auto"
    case aperture = "Aperture"
    case shutter = "Shutter"
    case manual = "Manual"
    case intelligentAuto = "Intelligent Auto"
    case superiorAuto = "Superior Auto"
}

/// Without those that need more input, such as a color temperature. The raw values are Sony's.
public enum WhiteBalance: String, Sendable {
    case auto = "Auto WB"
    case daylight = "Daylight"
    case shade = "Shade"
    case cloudy = "Cloudy"
    case incandescent = "Incandescent"
    case fluorescentWarmWhite = "Fluorescent: Warm White (-1)"
    case fluorescentCoolWhite = "Fluorescent: Cool White (0)"
    case fluorescentDayWhite = "Fluorescent: Day White (+1)"
    case fluorescentDaylight = "Fluorescent: Daylight (+2)"
    case flash = "Flash"
}

public enum Focus: String, Sendable {
    case none = "Not Focusing"
    case focusing = "Focusing"
    case focused = "Focused"
    case failed = "Failed"

    /// The a6400 also says it in bursts.
    private static let focusedOnMovingSubject = "Focused With Following Subject Movement"

    init?(sonyName: String) {
        let isOnMovingSubject = sonyName == Self.focusedOnMovingSubject
        self.init(rawValue: isOnMovingSubject ? Self.focused.rawValue : sonyName)
    }
}

/// A step is a third or half a stop (EV).
public struct ExposureCompensation: Hashable, Sendable {
    public static let halvesPerStop = 2

    public var step: Int
    public let steps: ClosedRange<Int>
    public let stepsPerStop: Int
    public var canChange: Bool
}
