package app.drossel

import android.os.SystemClock
import kotlin.time.AbstractLongTimeSource
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Unlike [TimeSource.Monotonic], it goes on while the phone sleeps. */
object SleeplessClock : AbstractLongTimeSource(DurationUnit.NANOSECONDS) {
    override fun read(): Long = SystemClock.elapsedRealtimeNanos()
}

/** Finds out from each status since when the camera has been recording. */
class RecordingStart(private val clock: TimeSource) {
    private var lastIdle: TimeMark? = null

    /** Null if it isn't recording, or if nobody was watching when it started. */
    var mark: TimeMark? = null
        private set

    fun onStatus(isRecording: Boolean) {
        if (!isRecording) {
            lastIdle = clock.markNow()
            mark = null
            return
        }
        val sinceIdle = lastIdle?.elapsedNow()
        val hasJustStarted = sinceIdle != null && sinceIdle <= LONGEST_START
        if (hasJustStarted) mark = clock.markNow()
        lastIdle = null
    }

    private companion object {
        /** Longer than between two statuses, even while the camera is slow to start. */
        val LONGEST_START = 5.seconds
    }
}
