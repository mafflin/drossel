package drossel.camera

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** How long [SonyRemote] waits for the camera. */
public class RemoteTiming(
    internal val timeout: Duration = REQUEST_TIMEOUT,
    /**
     * For all but shooting, videos and the live view. Short, because a lost reply blocks the rest.
     */
    internal val quickTimeout: Duration = 3.seconds,
    /** Includes a long exposure. */
    internal val shootingTimeout: Duration = 90.seconds,
    /** How long the camera may take to get ready after connecting. */
    internal val patience: Duration = 10.seconds,
    internal val retryDelay: Duration = 500.milliseconds,
    /** How long to repeat a failed request, if that can't take another photo. */
    internal val repeatTime: Duration = 10.seconds,
) {
    /** For starting a video or switching to videos. Cameras took up to 2.1 seconds. */
    internal val videoTimeout: Duration = minOf(timeout, VIDEO_TIMEOUT)

    private companion object {
        val VIDEO_TIMEOUT = 5.seconds
    }
}

/** Counts failures in a row. */
internal class Failures {
    var count = 0
        private set

    private var start: TimeMark? = null

    fun add() {
        count++
        start = start ?: TimeSource.Monotonic.markNow()
    }

    fun reset() {
        count = 0
        start = null
    }

    /** Whether the first one was at least [time] ago. */
    fun haveLasted(time: Duration): Boolean {
        val sinceFirst = start?.elapsedNow() ?: return false
        return sinceFirst >= time
    }
}
