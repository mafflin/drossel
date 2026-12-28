package drossel.camera

import java.util.concurrent.TimeUnit

/** The burst of a [FakeRemote]. It takes photos once it has focused. */
class FakeBurst {
    /** Milliseconds before it takes its first photo. */
    @Volatile var focusTime = 0L

    /** The part of [focusTime] before it starts to focus. */
    @Volatile var idleTime = 0L

    /** Whether the last burst took photos. */
    @Volatile
    var hasShot = false
        private set

    @Volatile private var startedAt: Long? = null

    internal fun start() {
        hasShot = false
        startedAt = nowMs()
    }

    internal fun stop() {
        startedAt?.let { start -> hasShot = nowMs() - start >= focusTime }
        startedAt = null
    }

    /** The [status] during a burst, and otherwise the same. */
    internal fun showIn(status: String): String {
        val start = startedAt ?: return status
        val time = nowMs() - start
        val focus =
            when {
                time < idleTime -> StatusValue.NOT_FOCUSING
                time < focusTime -> StatusValue.FOCUSING
                else -> StatusValue.FOCUS_FAILED
            }
        return status.with(StatusField.CAMERA, StatusValue.SAVING).with(StatusField.FOCUS, focus)
    }

    private fun nowMs() = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())
}
