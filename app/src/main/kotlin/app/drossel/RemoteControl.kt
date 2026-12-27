package app.drossel

import drossel.camera.CameraException
import java.io.IOException
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Controls one camera at a time. Only [open] suspends, until the connection ends. The other
 * functions do nothing without a connection. Call them from the main thread.
 */
class RemoteControl(
    private val wifi: CameraWifi,
    private val times: RemoteTimes = RemoteTimes(),
    /** Makes the phone's Wi-Fi answer faster until the result is closed. */
    private val speedUp: () -> AutoCloseable = { AutoCloseable {} },
    private val isBluetoothOn: () -> Boolean = { false },
    private val log: (String) -> Unit = {},
    private val clock: TimeSource = TimeSource.Monotonic,
) {
    private val display = RemoteDisplay()

    val state: StateFlow<Remote?> = display.remote

    /** The newest live view picture, as a JPEG. */
    val picture: StateFlow<ByteArray?> = display.picture

    /** Can exceed 1, because a new screen may start before the old one stops. */
    private val watchers = MutableStateFlow(0)

    private var link: CameraLink? = null

    /** Null while not connected. */
    private var session: RemoteSession? = null

    /** The live view only runs while watched. Each true needs a false later. */
    fun setWatched(watched: Boolean) {
        watchers.update { count -> if (watched) count + 1 else count - 1 }
    }

    /** Stays connected until there's a problem or this is cancelled. */
    suspend fun open(camera: SavedCamera, onLive: () -> Unit = {}) {
        close()
        display.open(camera)
        try {
            joinAndConnect(camera, onLive)
        } catch (e: CameraException) {
            log("Disconnected: ${e.reason}")
            stop(problemFor(e))
        } finally {
            session = null
        }
    }

    /** Leaves the camera's Wi-Fi. Cancel [open] first. */
    fun close() {
        disconnect()
        display.close()
    }

    private fun disconnect() {
        link?.close()
        link = null
    }

    private suspend fun joinAndConnect(camera: SavedCamera, onLive: () -> Unit) {
        val newLink = wifi.join(camera) ?: return stop(Problem.WIFI)
        link = newLink
        speedUp().use { connect(newLink, onLive) }
    }

    private suspend fun connect(link: CameraLink, onLive: () -> Unit) {
        val linkLost = CompletableDeferred<Unit>()
        link.onLost { linkLost.complete(Unit) }

        display.change { remote -> remote.copy(step = Step.FIND) }
        link.untilItAnswers(times.connection.patience, times.connection.retryDelay) {
            link.remote.connect()
        }

        display.change { remote -> remote.copy(step = Step.LIST) }
        try {
            coroutineScope {
                launch { failOnceLost(linkLost) }
                val connection = RemoteConnection(this, link.remote, display, log, clock)
                val newSession = RemoteSession(connection, watchers, times, isBluetoothOn)
                session = newSession
                newSession.run(onLive)
            }
        } finally {
            withContext(NonCancellable) { session?.letGo(link) }
        }
    }

    /** Lasts until [takePhoto] or [releaseFocus]. The result is in [Remote.status]. */
    fun holdFocus() {
        session?.photo?.holdFocus()
    }

    fun releaseFocus() {
        session?.photo?.releaseFocus()
    }

    fun takePhoto() {
        session?.photo?.takePhoto()
    }

    /** Takes photos until [stopBurst]. */
    fun startBurst() {
        session?.burst?.start()
    }

    fun stopBurst() {
        session?.burst?.stop()
    }

    /** Switches between photos and videos. */
    fun switchVideoMode() {
        session?.video?.switchVideoMode()
    }

    fun startOrStopVideo() {
        session?.video?.startOrStop()
    }

    /** Calls [onStopped] once the video is saved, but not if that fails. */
    fun stopVideo(onStopped: () -> Unit) {
        session?.video?.stop(onStopped)
    }

    /** Shows the new value right away, and the camera's own again if the change fails. */
    fun set(wanted: SettingChange) {
        session?.settings?.change(wanted)
    }

    /** Fills [Remote.whiteBalances], which aren't in the status. */
    fun loadWhiteBalances() {
        session?.settings?.loadWhiteBalances()
    }

    private suspend fun failOnceLost(linkLost: CompletableDeferred<Unit>) {
        linkLost.await()
        throw CameraException.Unreachable(IOException("The Wi-Fi is gone"))
    }

    private fun problemFor(e: CameraException): Problem =
        when {
            state.value?.isLive == true -> Problem.DISCONNECTED
            e is CameraException.Unreachable -> Problem.NO_ANSWER
            e is CameraException.NotInRemoteMode -> Problem.WRONG_MODE
            else -> Problem.BAD_REPLY
        }

    private fun stop(problem: Problem) {
        disconnect()
        display.change { remote ->
            remote.copy(
                problem = problem,
                mayHaveBeenRecording = remote.mayBeRecording,
                isShooting = false,
                countdown = null,
                isFocusHeld = false,
                isBursting = false,
                videoStep = null,
                result = null,
            )
        }
    }
}
