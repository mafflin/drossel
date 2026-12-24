package app.drossel

import drossel.camera.CameraException
import drossel.camera.Focus
import drossel.camera.RemoteStatus
import drossel.camera.SonyRemote
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** How a photo went. */
enum class PhotoResult { TAKEN, NO_FOCUS, DECLINED }

/** Controlling a camera, from joining its Wi-Fi until leaving it. */
data class Remote(
    val camera: SavedCamera,
    /** [Step.LIST] waits for the first picture, [Step.DONE] is the live view. */
    val step: Step = Step.JOIN,
    /** If set, it has stopped at [step]. */
    val problem: Problem? = null,
    /** Null until the camera has said something. */
    val status: RemoteStatus? = null,
    /** From pressing the shutter until the photo is done, including the self-timer. */
    val isShooting: Boolean = false,
    /** Seconds until the self-timer goes off, while it's running. */
    val countdown: Int? = null,
    val isFocusHeld: Boolean = false,
    /** Set for a moment after each photo. */
    val result: PhotoResult? = null,
) {
    val isLive: Boolean get() = step == Step.DONE
    val canShoot: Boolean get() = isLive && problem == null && !isShooting && status?.isContinuous != true
}

/**
 * Controls one camera at a time. Except for [open], which runs until the connection ends, the
 * functions return right away and do nothing without a connection. Call them from the main thread.
 */
class RemoteControl(
    private val wifi: CameraWifi,
    /** How long to keep trying to reach the camera, and then how long to wait for a picture. */
    private val patience: Duration = 10.seconds,
    private val retryDelay: Duration = 1.seconds,
    private val statusDelay: Duration = 1.seconds,
    private val focusStatusDelay: Duration = 200.milliseconds,
    /** How long to say that a photo was taken, and why it wasn't. */
    private val takenTime: Duration = 2.seconds,
    private val messageTime: Duration = 3.5.seconds,
    /** How long the camera may still report the old value after a setting was changed. */
    private val confirmTime: Duration = 2.seconds,
    /** Rotating the phone closes the screen for less than this. */
    private val hiddenDelay: Duration = 1.seconds,
) {
    private val _state = MutableStateFlow<Remote?>(null)
    val state: StateFlow<Remote?> = _state.asStateFlow()

    private val _picture = MutableStateFlow<ByteArray?>(null)

    /** The newest picture of the live view, as a JPEG. */
    val picture: StateFlow<ByteArray?> = _picture.asStateFlow()

    /** Usually 0 or 1, but a new screen may start before the old one stops. */
    private val watchers = MutableStateFlow(0)

    private var link: CameraLink? = null

    /** What runs while connected. */
    private var session: CoroutineScope? = null

    /** Whether the camera still has to be told to let go of the focus. */
    private var needsRelease = false

    /** Counts what was changed here, to recognise a status from before that. */
    private var changes = 0
    private var message: Job? = null

    private enum class Setting { SELF_TIMER, EXPOSURE, APERTURE, SHUTTER_SPEED, ISO }

    /** A setting that was changed here, but that the camera doesn't report yet. */
    private class Pending(val apply: (RemoteStatus) -> RemoteStatus) {
        /** Null until the camera has answered. */
        var giveUp: TimeMark? = null
    }

    private val pending = mutableMapOf<Setting, Pending>()

    /** Settings are sent one at a time, in order. */
    private val sending = Mutex()

    /** The live view only runs while someone is watching. Each true needs a false later. */
    fun setWatched(watched: Boolean) {
        watchers.update { if (watched) it + 1 else it - 1 }
    }

    /** Connects to [camera] and stays connected until there's a problem or this is cancelled. */
    suspend fun open(camera: SavedCamera, onLive: () -> Unit = {}) {
        close()
        _state.value = Remote(camera)
        try {
            run(camera, onLive)
        } catch (e: CameraException) {
            stop(problem(e))
        } finally {
            session = null
        }
    }

    /** Leaves the camera's Wi-Fi. Cancel [open] first. */
    fun close() {
        disconnect()
        pending.clear()
        _state.value = null
        _picture.value = null
    }

    private fun disconnect() {
        link?.close()
        link = null
    }

    private suspend fun run(camera: SavedCamera, onLive: () -> Unit) {
        val link = wifi.join(camera) ?: return stop(Problem.WIFI)
        this.link = link
        val lost = CompletableDeferred<Unit>()
        link.onLost { lost.complete(Unit) }
        val remote = link.remote

        change { it.copy(step = Step.FIND) }
        link.untilItAnswers(patience, retryDelay) { remote.connect() }

        change { it.copy(step = Step.LIST) }
        try {
            coroutineScope {
                session = this
                launch {
                    lost.await()
                    throw CameraException.Unreachable(IOException("The Wi-Fi is gone"))
                }
                refresh(remote)
                launch { showWhileWatched(remote) }
                // Pauses are normal, so without a picture the screen says that it's waiting for one.
                withTimeoutOrNull(patience) { _picture.first { it != null } }
                change { it.copy(step = Step.DONE) }
                onLive()
                while (true) {
                    delay(statusDelay)
                    watchers.first { it > 0 }
                    refresh(remote)
                }
            }
        } finally {
            if (needsRelease) withContext(NonCancellable) { withTimeoutOrNull(RELEASE_TIMEOUT) { release(remote) } }
            needsRelease = false
        }
    }

    private suspend fun showWhileWatched(remote: SonyRemote): Unit = coroutineScope {
        var view: Job? = null
        watchers.map { it > 0 }.distinctUntilChanged().collectLatest { watched ->
            if (watched) {
                if (view?.isActive == true) return@collectLatest
                val old = view
                view = launch {
                    old?.join() // It may still be telling the camera to stop.
                    remote.liveView().collect { _picture.value = it }
                }
            } else {
                delay(hiddenDelay)
                releaseFocus()
                view?.cancelAndJoin()
            }
        }
    }

    private suspend fun refresh(remote: SonyRemote) {
        val before = changes
        val status = try {
            remote.status()
        } catch (_: CameraException.Declined) {
            return // It's busy. If it's more than that, the live view fails too.
        }
        if (before != changes) return
        // While the focus is held, the a6400 leaves out what can be changed. That says nothing new.
        if (needsRelease && !status.isContinuous) {
            return change { it.copy(status = it.status?.copy(focus = status.focus) ?: status) }
        }
        // Until it's sent, a change stays, even if the camera still has the same value from before.
        pending.values.removeAll { one -> one.giveUp?.let { one.apply(status) == status || it.hasPassedNow() } == true }
        val shown = pending.values.fold(status) { all, one -> one.apply(all) }
        change { it.copy(status = shown) }
    }

    /** Focuses, and holds it until [takePhoto] or [releaseFocus]. The result is in [Remote.status]. */
    fun holdFocus() {
        val session = session ?: return
        val remote = link?.remote ?: return
        if (_state.value?.canShoot != true || needsRelease) return
        needsRelease = true
        changes++
        change { old ->
            // The last result has nothing to do with this one.
            old.copy(isFocusHeld = true, result = null, status = old.status?.run { copy(focus = focus?.let { Focus.NONE }) })
        }
        session.launch {
            // While the focus is held, the camera declines settings. So first send those just chosen.
            sending.withLock {}
            if (_state.value?.isFocusHeld != true) return@launch
            try {
                remote.holdFocus()
            } catch (_: CameraException.Declined) {
                // The shutter still works, it just focuses then.
                needsRelease = false
                return@launch change { it.copy(isFocusHeld = false) }
            }
            while (_state.value?.isFocusHeld == true) {
                refresh(remote)
                delay(focusStatusDelay)
            }
        }
    }

    fun releaseFocus() {
        val remote = link?.remote ?: return
        if (_state.value?.isFocusHeld != true) return
        change { it.copy(isFocusHeld = false) }
        session?.launch {
            sending.withLock {} // After holdFocus, which may still be waiting for this.
            release(remote)
        }
    }

    private suspend fun release(remote: SonyRemote) {
        try {
            remote.releaseFocus()
        } catch (_: CameraException) {
            // It had nothing to release, or it's gone, which the status finds out.
        }
        changes++ // A status from before is still about the held focus.
        needsRelease = false
    }

    /** Takes one photo. Does nothing while another one is being taken. */
    fun takePhoto() {
        val session = session ?: return
        val remote = link?.remote ?: return
        val now = _state.value ?: return
        if (!now.canShoot) return releaseFocus() // It may have changed since the focus was held.
        change { it.copy(isShooting = true, isFocusHeld = false, result = null) }
        session.launch {
            try {
                sending.withLock {} // The photo should have the settings that were just chosen.
                val timer = launch { countDown(now.status?.selfTimer ?: 0) }
                try {
                    remote.takePhoto()
                } finally {
                    timer.cancel()
                    change { it.copy(countdown = null) }
                }
                say(PhotoResult.TAKEN)
            } catch (_: CameraException.NoPhotoTaken) {
                say(PhotoResult.NO_FOCUS)
            } catch (_: CameraException.Declined) {
                say(PhotoResult.DECLINED)
            } finally {
                change { it.copy(isShooting = false) }
            }
            if (needsRelease) release(remote)
        }
    }

    private suspend fun countDown(seconds: Int) {
        for (left in seconds downTo 1) {
            change { it.copy(countdown = left) }
            delay(1.seconds)
        }
        change { it.copy(countdown = null) }
    }

    private fun say(result: PhotoResult) {
        message?.cancel()
        change { it.copy(result = result) }
        message = session?.launch {
            delay(if (result == PhotoResult.TAKEN) takenTime else messageTime)
            change { it.copy(result = null) }
        }
    }

    /** One of [RemoteStatus.selfTimerChoices]. */
    fun setSelfTimer(seconds: Int) = set(Setting.SELF_TIMER, { it.copy(selfTimer = seconds) }) { setSelfTimer(seconds) }

    /** One of [drossel.camera.ExposureCompensation.steps]. */
    fun setExposureCompensation(step: Int) =
        set(Setting.EXPOSURE, { it.copy(exposureCompensation = it.exposureCompensation?.copy(step = step)) }) { setExposureCompensation(step) }

    /** One of [RemoteStatus.apertureChoices]. */
    fun setAperture(value: String) = set(Setting.APERTURE, { it.copy(aperture = value) }) { setAperture(value) }

    /** One of [RemoteStatus.shutterSpeedChoices]. */
    fun setShutterSpeed(value: String) = set(Setting.SHUTTER_SPEED, { it.copy(shutterSpeed = value) }) { setShutterSpeed(value) }

    /** One of [RemoteStatus.isoChoices]. */
    fun setIso(value: String) = set(Setting.ISO, { it.copy(iso = value) }) { setIso(value) }

    /**
     * Shows the new value right away. The camera may take a moment to report it, or may not accept
     * it, and then its own value comes back. After several quick changes, the ones in between are
     * skipped.
     */
    private fun set(setting: Setting, edit: (RemoteStatus) -> RemoteStatus, send: suspend SonyRemote.() -> Unit) {
        val session = session ?: return
        val remote = link?.remote ?: return
        val change = Pending(edit)
        pending[setting] = change
        changes++
        change { it.copy(status = it.status?.let(edit)) }
        session.launch {
            sending.withLock {
                if (pending[setting] !== change) return@launch // It was changed again meanwhile.
                try {
                    remote.send()
                    change.giveUp = TimeSource.Monotonic.markNow() + confirmTime
                } catch (_: CameraException.Declined) {
                    if (pending[setting] === change) pending -= setting
                }
            }
            refresh(remote)
        }
    }

    private fun problem(e: CameraException): Problem = when {
        _state.value?.isLive == true -> Problem.DISCONNECTED
        e is CameraException.Unreachable -> Problem.NO_ANSWER
        e is CameraException.NotInRemoteMode -> Problem.WRONG_MODE
        else -> Problem.BAD_REPLY
    }

    private fun stop(problem: Problem) {
        disconnect()
        change { it.copy(problem = problem, isShooting = false, countdown = null, isFocusHeld = false, result = null) }
    }

    private fun change(edit: (Remote) -> Remote) = _state.update { it?.let(edit) }

    private companion object {
        /** Leaving shouldn't take long, even if the camera is gone. */
        val RELEASE_TIMEOUT = 500.milliseconds
    }
}
