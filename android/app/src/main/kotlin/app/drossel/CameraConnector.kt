package app.drossel

import drossel.camera.CameraException
import drossel.camera.CameraFinder
import drossel.camera.CameraMode
import kotlin.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What the screen shows until it's known what's open on the camera. */
data class Connection(
    val camera: SavedCamera,
    /** Only [Step.JOIN] or [Step.FIND]. */
    val step: Step = Step.JOIN,
    val problem: Problem? = null,
)

class FoundCamera(val mode: CameraMode, val link: CameraLink)

/** Joins a camera's Wi-Fi and finds out what's open on the camera. */
class CameraConnector(
    private val wifi: CameraWifi,
    private val patience: Duration = PATIENCE,
    private val retryDelay: Duration = RETRY_DELAY,
) {
    private val _state = MutableStateFlow<Connection?>(null)

    /** Null while there's nothing to show. */
    val state: StateFlow<Connection?> = _state.asStateFlow()

    private var link: CameraLink? = null

    /** Null after a problem. Otherwise call [handOver] or [close] next. */
    suspend fun connect(camera: SavedCamera): FoundCamera? {
        close()
        _state.value = Connection(camera)
        val newLink = wifi.join(camera)
        if (newLink == null) {
            stop(Problem.WIFI)
            return null
        }
        link = newLink
        _state.update { connection -> connection?.copy(step = Step.FIND) }
        return findOrStop(newLink)
    }

    /** From now on, someone else has to close the found camera's link. */
    fun handOver() {
        link = null
        _state.value = null
    }

    /** Cancel [connect] first. */
    fun close() {
        disconnect()
        _state.value = null
    }

    /** Shows a problem and disconnects if the camera doesn't answer as expected. */
    private suspend fun findOrStop(link: CameraLink): FoundCamera? {
        val finder = CameraFinder(link.camera, link.remote)
        try {
            val mode = link.untilItAnswers(patience, retryDelay, finder::findMode)
            return FoundCamera(mode, link)
        } catch (_: CameraException.Unreachable) {
            stop(Problem.NO_ANSWER)
        } catch (_: CameraException) {
            stop(Problem.BAD_REPLY)
        }
        return null
    }

    private fun stop(problem: Problem) {
        disconnect()
        _state.update { connection -> connection?.copy(problem = problem) }
    }

    private fun disconnect() {
        link?.close()
        link = null
    }
}
