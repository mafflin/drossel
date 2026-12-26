package app.drossel

import drossel.camera.RemoteStatus
import drossel.camera.WhiteBalance
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class Outcome {
    TAKEN,
    NO_FOCUS,
    DECLINED,
    /** The reply got lost, so there may be a photo or not. */
    UNSURE,
    NOT_CHANGED,
    BURST_TAKEN,
}

/** What the screen shows of [RemoteControl]. */
data class Remote(
    val camera: SavedCamera,
    /** [Step.LIST] waits for the first picture, [Step.DONE] is the live view. */
    val step: Step = Step.JOIN,
    val problem: Problem? = null,
    val status: RemoteStatus? = null,
    /** Whether [status] may still lack some values. */
    val isLoadingSettings: Boolean = false,
    /** Includes the self-timer. */
    val isShooting: Boolean = false,
    /** Seconds left on the self-timer. */
    val countdown: Int? = null,
    val isFocusHeld: Boolean = false,
    val isBursting: Boolean = false,
    /** Null until loaded, empty if there are none. */
    val whiteBalances: List<WhiteBalance>? = null,
    /** Only set for a moment. */
    val result: Outcome? = null,
    val showsBluetoothTip: Boolean = false,
) {
    val isLive: Boolean
        get() = step == Step.DONE

    val canShoot: Boolean
        get() {
            val isReady = isLive && problem == null
            return isReady && !isShooting && !isBlocked
        }

    val isBurst: Boolean
        get() = status?.isBurst == true

    /** Whether the camera is set to continuous shooting, but doesn't support it remotely. */
    val isBlocked: Boolean
        get() = status?.isContinuous == true && !isBurst
}

/** Holds the current [Remote] and the live view. Both are null without a camera. */
class RemoteDisplay {
    private val _remote = MutableStateFlow<Remote?>(null)
    val remote: StateFlow<Remote?> = _remote.asStateFlow()

    private val _picture = MutableStateFlow<ByteArray?>(null)

    /** The newest live view picture, as a JPEG. */
    val picture: StateFlow<ByteArray?> = _picture.asStateFlow()

    val current: Remote?
        get() = _remote.value

    fun open(camera: SavedCamera) {
        _remote.value = Remote(camera, isLoadingSettings = true)
    }

    fun close() {
        _remote.value = null
        _picture.value = null
    }

    /** Does nothing without a camera. */
    fun change(edit: (Remote) -> Remote) = _remote.update { remote -> remote?.let(edit) }

    fun showPicture(jpeg: ByteArray) {
        _picture.value = jpeg
    }
}
