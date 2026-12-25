package app.drossel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Runs what the app does with a camera, one thing at a time. It belongs to the app and not to a
 * screen, so transfers go on when the screen is closed. Call it from the main thread only.
 */
class CameraWork(
    private val scope: CoroutineScope,
    /** Called when a transfer starts, to keep the app running. */
    private val onTransfer: () -> Unit,
) {
    private var job: Job? = null
    private var leaving: Job? = null
    private var afterTransfer: (() -> Unit)? = null
    private var users = 0

    private val _isTransferring = MutableStateFlow(false)

    /** From connecting to the last photo. */
    val isTransferring: StateFlow<Boolean> = _isTransferring.asStateFlow()

    val isBusy: Boolean
        get() = job?.isActive == true || leaving?.isActive == true

    /** For work that only matters while the user is looking. Does nothing if busy. */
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
                _isTransferring.value = false
                afterTransfer?.invoke()
                afterTransfer = null
            }
        }
    }

    /** Stops what's running, waits until it has cleaned up, and then runs [block]. */
    fun stop(block: suspend () -> Unit) {
        if (leaving?.isActive == true) return
        leaving = scope.launch {
            job?.cancelAndJoin()
            block()
        }
    }

    /**
     * The app was opened, so stay connected after the transfer. Each call needs a [close] later.
     */
    fun open() {
        users++
        afterTransfer = null
    }

    /**
     * The app was closed: calls [disconnect] after the transfer. If there is none, stops everything
     * and calls [forget]. Android may open the app again before it closes the old screen, so this
     * does nothing until the last one is closed.
     */
    fun close(disconnect: () -> Unit, forget: () -> Unit) {
        if (--users > 0) return
        if (isTransferring.value) {
            afterTransfer = disconnect
            return
        }
        val before = leaving
        leaving = scope.launch {
            before?.join()
            job?.cancelAndJoin()
            forget()
        }
    }
}
