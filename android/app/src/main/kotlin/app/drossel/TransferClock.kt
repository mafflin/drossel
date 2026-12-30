package app.drossel

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** Estimates the time left. Starts with the transfer. */
class TransferClock {
    private val start = TimeSource.Monotonic.markNow()
    private var finishedBytes = 0L

    fun onFinished(bytes: Long) {
        finishedBytes += bytes
    }

    /** Null while it's too early to say. [received] are the bytes of the current photo. */
    fun estimateTimeLeft(browse: Browse, received: Long): Duration? {
        val done = finishedBytes + received
        val elapsed = start.elapsedNow()
        if (done < ENOUGH_BYTES || elapsed < ENOUGH_TIME) return null
        val unfinishedBytes =
            browse.items
                .filter { photoItem -> photoItem.status in UNFINISHED }
                .sumOf { photoItem -> photoItem.photo.original?.size ?: 0L }
        val left = unfinishedBytes - received
        return elapsed * (left.coerceAtLeast(0).toDouble() / done)
    }

    private companion object {
        const val ENOUGH_BYTES = 1_000_000
        val ENOUGH_TIME = 500.milliseconds
        val UNFINISHED = setOf(PhotoStatus.WAITING, PhotoStatus.SAVING)
    }
}
