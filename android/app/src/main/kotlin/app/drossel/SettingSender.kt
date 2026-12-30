package app.drossel

import app.drossel.StatusMonitor.PendingChange
import drossel.camera.CameraException
import drossel.camera.WhiteBalance
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Changes the camera's settings, and makes sure that it takes them over. */
class SettingSender(
    private val connection: RemoteConnection,
    private val monitor: StatusMonitor,
    private val message: OutcomeMessage,
    private val times: SettingTimes,
) {
    /** Settings are sent one at a time, in order. */
    private val oneAtATime = Mutex()

    /** Since when the shutter waits for the settings. */
    private var urgentSince: TimeMark? = null

    /** Calls currently in [awaitSent]. */
    private var waitingCalls = 0

    val isSending: Boolean
        get() = oneAtATime.isLocked

    /**
     * Shows the new value right away, and the camera's own again if the change fails. Of several
     * quick changes, only the last one is sure to be sent.
     */
    fun change(wanted: SettingChange) {
        val pending = PendingChange(wanted)
        monitor.add(pending)
        connection.scope.launch { oneAtATime.withLock { send(pending) } }
    }

    /**
     * Takes about [SettingTimes.resendTime] at most, or a few seconds if a request is never
     * answered.
     */
    suspend fun awaitSent() {
        if (waitingCalls++ == 0) urgentSince = TimeSource.Monotonic.markNow()
        try {
            oneAtATime.withLock {}
        } finally {
            if (--waitingCalls == 0) urgentSince = null
        }
    }

    /** Fills [Remote.whiteBalances], which aren't in the status. */
    fun loadWhiteBalances() {
        val display = connection.display
        display.change { remote ->
            remote.copy(whiteBalances = remote.whiteBalances?.ifEmpty { null })
        }
        connection.scope.launch {
            val choices = fetchWhiteBalances()
            display.change { remote -> remote.withWhiteBalances(choices) }
        }
    }

    private enum class Reply {
        ACCEPTED,
        DECLINED,
        LOST,
    }

    /** The requests for one change so far. */
    private class Attempts {
        private var start = TimeSource.Monotonic.markNow()
        private var lostReplies = 0

        var count = 0
            private set

        fun add(reply: Reply) {
            count++
            if (reply != Reply.LOST) return
            lostReplies++
            // Failing may have used up the time.
            if (lostReplies <= MOST_LOST) start = TimeSource.Monotonic.markNow()
        }

        fun haveLasted(time: Duration): Boolean = start.elapsedNow() >= time
    }

    /** Repeats the change until the status confirms it, because a reply can be wrong or lost. */
    private suspend fun send(pending: PendingChange) {
        val attempts = Attempts()
        do {
            if (!monitor.isNewest(pending)) return
            if (attempts.count > 0) connection.log("Sending again: ${pending.change}")
            val reply = request(pending.change)
            attempts.add(reply)
            val isSettled = reply != Reply.DECLINED && awaitSettled(pending)
            if (isSettled) return
        } while (!attempts.haveLasted(times.confirmTime) && !isUrgent())
        giveUp(pending)
    }

    /** If the camera declines it, this waits until it may accept another request. */
    private suspend fun request(change: SettingChange): Reply {
        try {
            change.sendTo(connection.remote)
            return Reply.ACCEPTED
        } catch (_: CameraException.Declined) {
            delay(times.busyDelay)
            return Reply.DECLINED
        } catch (_: CameraException) {
            return Reply.LOST
        }
    }

    /** Returns whether the camera has confirmed the change in time, or a newer one replaces it. */
    private suspend fun awaitSettled(pending: PendingChange): Boolean {
        val answered = TimeSource.Monotonic.markNow()
        do {
            if (!monitor.isNewest(pending)) return true
            if (confirmIfReported(pending)) return true
            delay(times.checkDelay)
        } while (answered.elapsedNow() < times.resendTime && !isUrgent())
        return false
    }

    /** Returns whether the camera's status has the change. */
    private suspend fun confirmIfReported(pending: PendingChange): Boolean {
        val status = monitor.fetchStatus() ?: return false
        val isReported = pending.change.isIn(status) && monitor.isNewest(pending)
        if (isReported) monitor.confirm(pending, status)
        return isReported
    }

    /** Whether the shutter has waited long enough. */
    private fun isUrgent(): Boolean {
        val waited = urgentSince?.elapsedNow() ?: return false
        return waited >= times.resendTime
    }

    private suspend fun giveUp(pending: PendingChange) {
        if (!monitor.isNewest(pending)) return
        monitor.discard(pending)
        message.show(Outcome.NOT_CHANGED)
        monitor.refresh()
    }

    /** Null if the camera has none, or is busy for too long. */
    private suspend fun fetchWhiteBalances(): List<WhiteBalance>? {
        val start = TimeSource.Monotonic.markNow()
        while (start.elapsedNow() < times.confirmTime) {
            val choices = requestWhiteBalances()
            if (choices.isNotEmpty()) return choices
            delay(times.busyDelay)
        }
        return null
    }

    private suspend fun requestWhiteBalances(): List<WhiteBalance> {
        try {
            return connection.remote.fetchWhiteBalances()
        } catch (e: CameraException.Unreachable) {
            throw e
        } catch (_: CameraException) {
            return emptyList() // Probably busy. Everything else works without them.
        }
    }

    private fun Remote.withWhiteBalances(choices: List<WhiteBalance>?) =
        copy(whiteBalances = choices ?: whiteBalances.orEmpty())

    private companion object {
        /** Lost replies that give a change more time. */
        const val MOST_LOST = 3
    }
}
