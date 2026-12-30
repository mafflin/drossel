/// How long the remote control waits. Tests use shorter times.
struct RemoteTimes: Sendable {
    var connection = ConnectionTimes()
    var settings = SettingTimes()
    var shooting = ShootingTimes()
    var messages = MessageTimes()
    var video = VideoTimes()
}

struct ConnectionTimes: Sendable {
    /// For the first picture.
    var patience: Duration = .seconds(10)
    var statusDelay: Duration = .seconds(1)
    /// Replaces `statusDelay` until all settings have arrived.
    var loadingDelay: Duration = .milliseconds(300)
    /// Until a camera that didn't list its white balances is asked again.
    var whiteBalanceDelay: Duration = .seconds(4)
}

struct SettingTimes: Sendable {
    private static let checksWhileBusy = 3

    /// How long to keep trying to change a setting.
    var confirmTime: Duration = .seconds(4)
    /// How long the camera may report the old value before the new one is sent again.
    var resendTime: Duration = .seconds(1)
    var checkDelay: Duration = .milliseconds(100)
    /// Until a busy camera may accept a request.
    var busyDelay: Duration { checkDelay * Self.checksWhileBusy }
}

struct ShootingTimes: Sendable {
    var focusStatusDelay: Duration = .milliseconds(200)
    var checkDelay: Duration = .milliseconds(100)
    /// Short, because the camera goes on taking photos until it's told to stop.
    var releaseCheckDelay: Duration = .milliseconds(10)
    /// Gives the camera time for one photo if the shutter is let go early.
    var shortestBurst: Duration = .seconds(2)
    /// A camera that isn't focusing by then doesn't need to, for example with manual focus.
    var focusStartTime: Duration = .milliseconds(500)
    var savingTime: Duration = .seconds(30)
    /// How long the camera may take to report the previews of a saved burst.
    var burstPreviewTime: Duration = .seconds(3)
}

struct VideoTimes: Sendable {
    var checkDelay: Duration = .milliseconds(200)
    /// The a5100 needs about 3 seconds.
    var switchTime: Duration = .seconds(8)
    /// How long the camera may take to report the recording.
    var startTime: Duration = .seconds(5)
    /// How long the camera may take to stop before it's told again.
    var resendTime: Duration = .seconds(3)
    var savingTime: Duration = .seconds(30)
}

struct MessageTimes: Sendable {
    var successTime: Duration = .seconds(2)
    var problemTime: Duration = .milliseconds(3500)
}
