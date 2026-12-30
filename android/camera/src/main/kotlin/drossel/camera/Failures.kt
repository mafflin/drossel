package drossel.camera

import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource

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
