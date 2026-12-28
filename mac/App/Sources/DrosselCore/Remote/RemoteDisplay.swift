import Foundation
import Observation

/// What the camera sees and reports, for the screen.
@MainActor
@Observable
public final class RemoteDisplay {
    public internal(set) var remote = Remote()
    public internal(set) var changeable = ChangeableSettings()
    /// The live view's newest picture, as a JPEG.
    public private(set) var picture: Data?
    /// Whether no picture has come for a moment.
    public private(set) var isPictureLate = false

    private static let lateTime: Duration = .seconds(1)
    @ObservationIgnored private var pictureTime = ContinuousClock.now

    func show(_ picture: Data) {
        self.picture = picture
        pictureTime = .now
        if isPictureLate { isPictureLate = false }
    }

    func checkForLatePicture() {
        let isLate = pictureTime.duration(to: .now) >= Self.lateTime
        if isLate != isPictureLate { isPictureLate = isLate }
    }
}
