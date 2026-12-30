package app.drossel

import drossel.camera.RemoteStatus
import drossel.camera.WhiteBalance
import kotlin.time.TimeMark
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
    /** Explains [LastPhoto.Burst] after a tap on it. */
    NO_BURST_PREVIEW,
    VIDEO_SAVED,
    NOT_RECORDED,
    /** The camera hasn't stopped the video. */
    STILL_RECORDING,
}

/** What [VideoTrigger] is waiting for. */
enum class VideoStep {
    SWITCHING_TO_VIDEO,
    SWITCHING_TO_PHOTO,
    STARTING,
    SAVING,
}

/** What the screen shows of [RemoteControl]. */
data class Remote(
    val camera: SavedCamera,
    /** [Step.LIST] waits for the first picture, [Step.DONE] is the live view. */
    val step: Step = Step.FIND,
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
    val videoStep: VideoStep? = null,
    /** Null if it isn't recording, or if the start isn't known. */
    val recordingSince: TimeMark? = null,
    /** Whether the current recording couldn't be stopped, so that leaving is possible. */
    val isStopRefused: Boolean = false,
    /** Whether the camera may have been recording when the connection was lost. */
    val mayHaveBeenRecording: Boolean = false,
    /** Null until loaded, empty if there are none. */
    val whiteBalances: List<WhiteBalance>? = null,
    /** Only set for a moment. */
    val result: Outcome? = null,
    val showsBluetoothTip: Boolean = false,
    /** Null if there's nothing to show, for example if the camera has no preview. */
    val lastPhoto: LastPhoto? = null,
) {
    val isLive: Boolean
        get() = step == Step.DONE

    val canShoot: Boolean
        get() {
            val isReady = isLive && problem == null
            return isReady && !isBusy && !isBlocked
        }

    /** Whether the camera is taking a photo, or switching, starting or saving a video. */
    val isBusy: Boolean
        get() = isShooting || videoStep != null

    /** False while recording, even if the camera is set to bursts. */
    val shootsBursts: Boolean
        get() = status?.isBurst == true && !showsVideo

    val showsVideo: Boolean
        get() = status?.showsVideo == true

    val isRecording: Boolean
        get() = status?.isRecording == true

    val mayBeRecording: Boolean
        get() = isRecording || videoStep == VideoStep.STARTING

    /** Whether to stop the video before leaving. */
    val mustStopVideo: Boolean
        get() = problem == null && mayBeRecording && !isStopRefused

    /** Whether the camera is set to continuous shooting, but doesn't support it remotely. */
    val isBlocked: Boolean
        get() = status?.isContinuous == true && status.isBurst != true && !isRecording
}

/** Some cameras can also record while they're set to photos. */
val RemoteStatus.showsVideo: Boolean
    get() = isVideo || isRecording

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
