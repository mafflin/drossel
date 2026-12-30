package app.drossel

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** How long [RemoteControl] waits. Tests use shorter times. */
class RemoteTimes(
    val connection: ConnectionTimes = ConnectionTimes(),
    val settings: SettingTimes = SettingTimes(),
    val shooting: ShootingTimes = ShootingTimes(),
    val messages: MessageTimes = MessageTimes(),
    val video: VideoTimes = VideoTimes(),
)

class ConnectionTimes(
    /** For reaching the camera, and again for the first picture. */
    val patience: Duration = PATIENCE,
    val retryDelay: Duration = RETRY_DELAY,
    val statusDelay: Duration = 1.seconds,
    /** Replaces [statusDelay] until all settings have arrived. */
    val loadingDelay: Duration = 300.milliseconds,
    /** Longer than rotating the phone hides the screen. */
    val hiddenDelay: Duration = 1.seconds,
)

class SettingTimes(
    /** How long to keep trying to change a setting. */
    val confirmTime: Duration = 4.seconds,
    /** How long the camera may report the old value before the new one is sent again. */
    val resendTime: Duration = 1.seconds,
    val checkDelay: Duration = 100.milliseconds,
) {
    /** Until a busy camera may accept a request. */
    val busyDelay: Duration = checkDelay * CHECKS_WHILE_BUSY

    private companion object {
        const val CHECKS_WHILE_BUSY = 3
    }
}

class ShootingTimes(
    val focusStatusDelay: Duration = 200.milliseconds,
    val checkDelay: Duration = 100.milliseconds,
    /** Gives the camera time for one photo if the shutter is let go early. */
    val shortestBurst: Duration = 2.seconds,
    /** A camera that isn't focusing by then doesn't need to, for example with manual focus. */
    val focusStartTime: Duration = 500.milliseconds,
    val savingTime: Duration = 30.seconds,
    /** How long the camera may take to report the previews of a saved burst. */
    val burstPreviewTime: Duration = 3.seconds,
)

class VideoTimes(
    val checkDelay: Duration = 200.milliseconds,
    /** The a5100 needs about 3 seconds. */
    val switchTime: Duration = 8.seconds,
    /** How long the camera may take to report the recording. */
    val startTime: Duration = 5.seconds,
    /** How long the camera may take to stop before it's told again. */
    val resendTime: Duration = 3.seconds,
    val savingTime: Duration = 30.seconds,
)

class MessageTimes(
    val successTime: Duration = 2.seconds,
    val problemTime: Duration = 3.5.seconds,
    /** Two unanswered requests within this time mean a slow connection. */
    val slowTime: Duration = 30.seconds,
    val tipTime: Duration = 10.seconds,
)
