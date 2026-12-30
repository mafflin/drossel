import Camera

extension Remote {
    private static let secondsInMinute = 60
    /// Shorter ones get a zero in front.
    private static let firstTwoDigitNumber = 10

    /// For example `1:05`. Nil if neither the Mac nor the camera knows.
    public func recordingTime(at now: ContinuousClock.Instant = .now) -> String? {
        let ownTime = recordingStart.map { start in
            Int(start.duration(to: now).components.seconds)
        }
        // The a6400 sends 0 if it doesn't know.
        let cameraTime = status?.recordingTime.flatMap { seconds in seconds > 0 ? seconds : nil }
        guard let time = ownTime ?? cameraTime else { return nil }
        let (minutes, seconds) = time.quotientAndRemainder(dividingBy: Self.secondsInMinute)
        return seconds < Self.firstTwoDigitNumber
            ? "\(minutes):0\(seconds)" : "\(minutes):\(seconds)"
    }
}
