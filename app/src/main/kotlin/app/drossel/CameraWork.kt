package app.drossel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Runs one thing at a time with a camera. Outlives the screen, so that transfers go on without it.
 * Call it from the main thread only.
 */
class CameraWork(
    private val scope: CoroutineScope,
    /** Has to keep the app running. */
    private val onTransfer: () -> Unit,
) {
    private var job: Job? = null
    private var leaveJob: Job? = null
    private var afterTransfer: (() -> Unit)? = null
    private var users = 0

    private val _isTransferring = MutableStateFlow(false)

    /** From connecting to the last photo. */
    val isTransferring: StateFlow<Boolean> = _isTransferring.asStateFlow()

    val isBusy: Boolean
        get() = job?.isActive == true || leaveJob?.isActive == true

    /** Whether the app is open, even if it's not visible. */
    val hasUser: Boolean
        get() = users > 0

    /** For work that needs the user. Does nothing if busy. */
    fun start(block: suspend () -> Unit) {
        if (!isBusy) job = scope.launch { block() }
    }

    /** For work that goes on without the user. Does nothing if busy. */
    fun transfer(block: suspend () -> Unit) {
        if (isBusy) return
        _isTransferring.value = true
        onTransfer()
        job = scope.launch {
            try {
                block()
            } finally {
                endTransfer()
            }
        }
    }

    /** For work that turns out to need the user. It goes on, but no longer as a transfer. */
    fun endTransfer() {
        _isTransferring.value = false
        afterTransfer?.invoke()
        afterTransfer = null
    }

    /** Runs [block] once the current work has cleaned up. */
    fun stop(block: suspend () -> Unit) {
        if (leaveJob?.isActive == true) return
        leaveJob = scope.launch {
            job?.cancelAndJoin()
            block()
        }
    }

    /** Stays connected after a transfer. Each call needs a [close] later. */
    fun open() {
        users++
        afterTransfer = null
    }

    /**
     * Calls [disconnect] after the transfer. Without one, stops everything and calls [forget]. Only
     * the last screen counts, because Android may open a new one before it closes the old.
     */
    fun close(disconnect: () -> Unit, forget: () -> Unit) {
        if (--users > 0) return
        if (isTransferring.value) {
            afterTransfer = disconnect
            return
        }
        val unfinishedLeave = leaveJob
        leaveJob = scope.launch {
            unfinishedLeave?.join()
            job?.cancelAndJoin()
            forget()
        }
    }
}
