package app.drossel

import drossel.camera.SonyRemote
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the parts of a [RemoteSession] have in common. */
class RemoteConnection(
    /** Ends with the connection. */
    val scope: CoroutineScope,
    val remote: SonyRemote,
    val display: RemoteDisplay,
    val log: (String) -> Unit,
    /** For what goes on while the phone sleeps. */
    val clock: TimeSource,
)

private val GOOD_OUTCOMES = setOf(Outcome.TAKEN, Outcome.BURST_TAKEN, Outcome.VIDEO_SAVED)

/** Shows results for a moment. */
class OutcomeMessage(private val connection: RemoteConnection, private val times: MessageTimes) {
    private var hideJob: Job? = null

    fun show(outcome: Outcome) {
        val display = connection.display
        // A failed setting matters more than a taken photo or video.
        val isGood = outcome in GOOD_OUTCOMES
        if (isGood && display.current?.result == Outcome.NOT_CHANGED) return
        hideJob?.cancel()
        display.change { remote -> remote.copy(result = outcome) }
        hideJob =
            connection.scope.launch {
                delay(if (isGood) times.successTime else times.problemTime)
                display.change { remote -> remote.copy(result = null) }
            }
    }
}

/**
 * Suggests turning off Bluetooth if the connection is slow, but only once. Many phones share one
 * antenna for Bluetooth and Wi-Fi.
 */
class BluetoothTip(
    private val connection: RemoteConnection,
    private val times: MessageTimes,
    private val isBluetoothOn: () -> Boolean,
) {
    private enum class Progress {
        NOT_NEEDED,
        /** Waits for the camera's next answer, because it may just be switched off. */
        DUE,
        SHOWN,
    }

    private var progress = Progress.NOT_NEEDED

    suspend fun watchForSlowness() {
        var lastUnanswered: TimeMark? = null
        connection.remote.unanswered.collect {
            val sinceLast = lastUnanswered?.elapsedNow()
            val isSlow = sinceLast != null && sinceLast <= times.slowTime
            if (isSlow) checkBluetooth()
            lastUnanswered = TimeSource.Monotonic.markNow()
        }
    }

    private fun checkBluetooth() {
        if (progress != Progress.NOT_NEEDED) return
        val isOn = isBluetoothOn()
        connection.log("The connection is slow, Bluetooth is ${if (isOn) "on" else "off"}")
        if (isOn) progress = Progress.DUE
    }

    fun onAnswer() {
        if (progress != Progress.DUE) return
        progress = Progress.SHOWN
        val display = connection.display
        display.change { remote -> remote.copy(showsBluetoothTip = true) }
        connection.scope.launch {
            delay(times.tipTime)
            display.change { remote -> remote.copy(showsBluetoothTip = false) }
        }
    }
}
