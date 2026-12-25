package app.drossel

import drossel.camera.CameraException
import drossel.camera.ExposureCompensation
import drossel.camera.Focus
import drossel.camera.RemoteStatus
import drossel.camera.SonyRemote
import drossel.camera.WhiteBalance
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

/** How a photo went, or that a setting couldn't be changed. */
enum class Outcome {
    TAKEN,
    NO_FOCUS,
    DECLINED,
    /** The reply got lost, so there may be a photo or not. */
    UNSURE,
    NOT_CHANGED,
    BURST_TAKEN,
}

/** Controlling a camera, from joining its Wi-Fi until leaving it. */
data class Remote(
    val camera: SavedCamera,
    /** [Step.LIST] waits for the first picture, [Step.DONE] is the live view. */
    val step: Step = Step.JOIN,
    /** If set, it has stopped at [step]. */
    val problem: Problem? = null,
    /** Null until the camera has said something. */
    val status: RemoteStatus? = null,
    /** Whether [status] may still lack some values, because the camera has only just started. */
    val isLoadingSettings: Boolean = false,
    /** From pressing the shutter until the photo is done, including the self-timer. */
    val isShooting: Boolean = false,
    /** Seconds until the self-timer goes off, while it's running. */
    val countdown: Int? = null,
    val isFocusHeld: Boolean = false,
    /** While the shutter is held in a burst. */
    val isBursting: Boolean = false,
    /** Null until they're loaded, empty if the camera has none or declined. */
    val whiteBalances: List<WhiteBalance>? = null,
    /** Set for a moment after each photo, and if a setting couldn't be changed. */
    val result: Outcome? = null,
    /** Set for a while if Bluetooth may be slowing down the connection. */
    val showsBluetoothTip: Boolean = false,
) {
    val isLive: Boolean
        get() = step == Step.DONE

    val canShoot: Boolean
        get() = isLive && problem == null && !isShooting && !isBlocked

    /** Whether the shutter takes photos for as long as it's held. */
    val isBurst: Boolean
        get() = status?.isBurst == true

    /** Whether the camera is set to continuous shooting, but doesn't say enough to use that. */
    val isBlocked: Boolean
        get() = status?.isContinuous == true && !isBurst
}

/**
 * Controls one camera at a time. Except for [open], which runs until the connection ends, the
 * functions return right away and do nothing without a connection. Call them from the main thread.
 */
class RemoteControl(
    private val wifi: CameraWifi,
    /** How long to keep trying to reach the camera, and then how long to wait for a picture. */
    private val patience: Duration = PATIENCE,
    private val retryDelay: Duration = RETRY_DELAY,
    private val statusDelay: Duration = 1.seconds,
    /** The same until the camera has sent all settings. */
    private val loadingDelay: Duration = 300.milliseconds,
    private val focusStatusDelay: Duration = 200.milliseconds,
    /** How long to say that a photo was taken, and why it wasn't. */
    private val takenTime: Duration = 2.seconds,
    private val messageTime: Duration = 3.5.seconds,
    /** How long to keep trying to change a setting. */
    private val confirmTime: Duration = 4.seconds,
    /** How long the camera may still report the old value before the new one is sent again. */
    private val resendTime: Duration = 1.seconds,
    private val checkDelay: Duration = 100.milliseconds,
    /** How long a burst that's let go early may go on, until the camera has taken a photo. */
    private val shortestBurst: Duration = 2.seconds,
    /** After that, a camera that isn't focusing doesn't need to, for example with manual focus. */
    private val focusStartTime: Duration = 500.milliseconds,
    private val savingTime: Duration = 30.seconds,
    /** Rotating the phone closes the screen for less than this. */
    private val hiddenDelay: Duration = 1.seconds,
    /** The connection is slow if two requests get no answer within this time. */
    private val slowTime: Duration = 30.seconds,
    /** How long to suggest turning off Bluetooth then. */
    private val tipTime: Duration = 10.seconds,
    /** Makes the phone's Wi-Fi answer faster until the result is closed. */
    private val speedUp: () -> AutoCloseable = { AutoCloseable {} },
    private val isBluetoothOn: () -> Boolean = { false },
    /** Is told why a connection ended or is slow, and if a setting is sent again or came late. */
    private val log: (String) -> Unit = {},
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

    /** Whether the camera still has to be told to end a burst. */
    private val needsStop = MutableStateFlow(false)

    /** Completed when the shutter is let go. Null once the burst is saved. */
    private var burst: CompletableDeferred<Unit>? = null

    /** Counts what was changed here, to recognise a status from before that. */
    private var changes = 0
    private var message: Job? = null

    /** A setting that was changed here, but that the camera doesn't report yet. */
    private class Pending(val change: SettingChange)

    private val pending = mutableMapOf<RemoteSetting, Pending>()

    /** What the camera itself has said last. */
    private var reported: RemoteStatus? = null

    /** Waiting for the camera to send all settings. */
    private class Loading {
        val start = TimeSource.Monotonic.markNow()
        var replies = 0

        /** What the first status lacked. */
        var late: List<String>? = null
    }

    private var loading: Loading? = null

    private enum class Tip {
        /** Shown once the camera answers again. Otherwise it may just be switched off. */
        DUE,
        SHOWN,
    }

    /** The one about Bluetooth, at most once per connection. */
    private var tip: Tip? = null

    /** Since when the shutter waits for the settings. */
    private var urgentSince: TimeMark? = null

    /** How many wait for that, for example a photo while the focus still does. */
    private var waiting = 0

    /** Settings are sent one at a time, in order. */
    private val sending = Mutex()

    /** The live view only runs while someone is watching. Each true needs a false later. */
    fun setWatched(watched: Boolean) {
        watchers.update { if (watched) it + 1 else it - 1 }
    }

    /** Connects to [camera] and stays connected until there's a problem or this is cancelled. */
    suspend fun open(camera: SavedCamera, onLive: () -> Unit = {}) {
        close()
        _state.value = Remote(camera, isLoadingSettings = true)
        try {
            run(camera, onLive)
        } catch (e: CameraException) {
            log("Disconnected: ${e.reason}")
            stop(problem(e))
        } finally {
            session = null
        }
    }

    /** Leaves the camera's Wi-Fi. Cancel [open] first. */
    fun close() {
        disconnect()
        pending.clear()
        reported = null
        urgentSince = null
        burst = null
        loading = null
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
        speedUp().use { run(link, onLive) }
    }

    private suspend fun run(link: CameraLink, onLive: () -> Unit) {
        val lost = CompletableDeferred<Unit>()
        link.onLost { lost.complete(Unit) }
        val remote = link.remote

        change { it.copy(step = Step.FIND) }
        link.untilItAnswers(patience, retryDelay) { remote.connect() }

        change { it.copy(step = Step.LIST) }
        try {
            coroutineScope {
                session = this
                loading = Loading()
                tip = null
                launch { watchForSlowness(remote) }
                launch {
                    lost.await()
                    throw CameraException.Unreachable(IOException("The Wi-Fi is gone"))
                }
                refresh(remote)
                launch { showWhileWatched(remote) }
                // Pauses are normal, so without a picture the screen says that it's waiting for
                // one.
                withTimeoutOrNull(patience) { _picture.first { it != null } }
                change { it.copy(step = Step.DONE) }
                onLive()
                while (true) {
                    delay(if (loading == null) statusDelay else loadingDelay)
                    watchers.first { it > 0 }
                    // Bursts and settings ask for the status themselves. Another request would only
                    // make them wait, and with them the stop or the next photo.
                    if (burst == null && !sending.isLocked) refresh(remote)
                }
            }
        } finally {
            if (needsStop.value && link.isUp)
                withContext(NonCancellable) {
                    withTimeoutOrNull(STOP_TIMEOUT) {
                        try {
                            endBurst(remote)
                        } catch (_: CameraException) {} // It's gone.
                    }
                }
            needsStop.value = false
            if (needsRelease && link.isUp)
                withContext(NonCancellable) {
                    withTimeoutOrNull(RELEASE_TIMEOUT) { release(remote) }
                }
            needsRelease = false
        }
    }

    private suspend fun showWhileWatched(remote: SonyRemote): Unit = coroutineScope {
        var view: Job? = null
        watchers
            .map { it > 0 }
            .distinctUntilChanged()
            .collectLatest { watched ->
                if (watched) {
                    if (view?.isActive == true) return@collectLatest
                    val old = view
                    view = launch {
                        old?.join() // It may still be telling the camera to stop.
                        // Starting it again during a burst could hold up the stop.
                        remote.liveView(awaitTurn = { needsStop.first { !it } }).collect {
                            _picture.value = it
                        }
                    }
                } else {
                    delay(hiddenDelay)
                    releaseFocus()
                    stopBurst()
                    view?.cancelAndJoin()
                }
            }
    }

    /** On many phones, Bluetooth and the camera's Wi-Fi share the antenna. */
    private suspend fun watchForSlowness(remote: SonyRemote) {
        var last: TimeMark? = null
        remote.unanswered.collect {
            if (tip == null && last?.let { it.elapsedNow() <= slowTime } == true) {
                val isOn = isBluetoothOn()
                log("The connection is slow, Bluetooth is ${if (isOn) "on" else "off"}")
                if (isOn) tip = Tip.DUE
            }
            last = TimeSource.Monotonic.markNow()
        }
    }

    private fun showTipIfDue() {
        if (tip != Tip.DUE) return
        tip = Tip.SHOWN
        change { it.copy(showsBluetoothTip = true) }
        session?.launch {
            delay(tipTime)
            change { it.copy(showsBluetoothTip = false) }
        }
    }

    /** Shows what the camera says now, and returns it. */
    private suspend fun refresh(remote: SonyRemote): RemoteStatus? {
        val before = changes
        val status = statusOrNull(remote)
        checkLoaded(status)
        if (status != null) showTipIfDue()
        if (status == null || before != changes) return status
        // While the focus is held, the a6400 leaves out what can be changed. That says nothing new.
        if (needsRelease && !status.isContinuous) {
            reported = reported?.copy(focus = status.focus) ?: status
            show()
        } else {
            take(status)
        }
        return status
    }

    /** Some cameras may never send everything, so this only waits for a few replies. */
    private fun checkLoaded(status: RemoteStatus?) {
        val loading = loading ?: return
        if (needsRelease) return // Then some are always missing.
        loading.replies++
        if (loading.late == null) loading.late = status?.missing
        val missing = status?.missing
        if (missing?.isEmpty() != true && loading.replies < MOST_LOADING) return
        this.loading = null
        change { it.copy(isLoadingSettings = false) }
        if (loading.replies > 1) {
            val time = loading.start.elapsedNow().inWholeMilliseconds
            log(
                "Settings took $time ms, ${loading.replies} replies. " +
                    "Late: ${loading.late}, missing: $missing"
            )
        }
    }

    /**
     * Some things never disappear, even if the camera leaves them out, for example in a burst, or
     * the exposure compensation with a fixed ISO on the a6400.
     */
    private fun take(status: RemoteStatus) {
        val last = reported
        // While it's busy, the camera sends empty lists. Without values, the dial would close.
        val known = last?.takeIf { it.exposureMode == (status.exposureMode ?: it.exposureMode) }
        reported =
            status.copy(
                whiteBalance = status.whiteBalance ?: last?.whiteBalance,
                // It doesn't apply to bursts, whatever it was before.
                selfTimer =
                    if (status.isBurst == true) last?.selfTimer?.let { 0 }
                    else status.selfTimer ?: last?.selfTimer,
                exposureCompensation =
                    exposure(status.exposureCompensation, last?.exposureCompensation),
                apertureChoices =
                    status.apertureChoices.ifEmpty { known?.apertureChoices.orEmpty() },
                shutterSpeedChoices =
                    status.shutterSpeedChoices.ifEmpty { known?.shutterSpeedChoices.orEmpty() },
                isoChoices = status.isoChoices.ifEmpty { known?.isoChoices.orEmpty() },
            )
        show()
    }

    private fun exposure(new: ExposureCompensation?, last: ExposureCompensation?) =
        if (last == null || new?.canChange == true) new
        else last.copy(step = new?.step ?: last.step, canChange = false)

    /** Shows what the camera has said, with the changes that it doesn't report yet. */
    private fun show() {
        val shown = pending.values.fold(reported ?: return) { all, one -> one.change.applyTo(all) }
        change { it.copy(status = shown) }
    }

    /**
     * Focuses, and holds it until [takePhoto] or [releaseFocus]. The result is in [Remote.status].
     */
    fun holdFocus() {
        val session = session ?: return
        val remote = link?.remote ?: return
        if (_state.value?.canShoot != true || needsRelease) return
        needsRelease = true
        changes++
        // The last result has nothing to do with this one.
        change { it.copy(isFocusHeld = true, result = null) }
        reported = reported?.run { copy(focus = focus?.let { Focus.NONE }) }
        show()
        session.launch {
            // While the focus is held, the camera declines settings. So first send those just
            // chosen.
            waitForSettings()
            if (_state.value?.isFocusHeld != true) return@launch
            try {
                remote.holdFocus()
            } catch (_: CameraException.Declined) {
                // The shutter still works, it just focuses then.
                needsRelease = false
                return@launch change { it.copy(isFocusHeld = false) }
            } catch (_: CameraException) {
                // The camera may hold it anyway, so it's still released later. If the camera is
                // gone, the status finds out.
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
            waitForSettings() // After holdFocus, which may still be waiting for this.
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
        if (_state.value?.canShoot != true)
            return releaseFocus() // It may have changed since the focus was held.
        change { it.copy(isShooting = true, isFocusHeld = false, result = null) }
        session.launch {
            try {
                waitForSettings() // The photo should have those that were just chosen.
                val timer = launch { countDown(_state.value?.status?.selfTimer ?: 0) }
                try {
                    remote.takePhoto()
                } finally {
                    timer.cancel()
                    change { it.copy(countdown = null) }
                }
                say(Outcome.TAKEN)
            } catch (_: CameraException.NoPhotoTaken) {
                say(Outcome.NO_FOCUS)
            } catch (_: CameraException.Declined) {
                say(Outcome.DECLINED)
            } catch (_: CameraException) {
                // It isn't sent again, because that could take another photo. If the camera is
                // gone, the status finds out.
                say(Outcome.UNSURE)
            } finally {
                change { it.copy(isShooting = false) }
            }
            if (needsRelease) release(remote)
        }
    }

    /**
     * About a second for all of them together, if the camera doesn't take them over. A request
     * that's never answered makes it a few seconds, because the photo has to wait for its end too.
     */
    private suspend fun waitForSettings() {
        if (waiting++ == 0) urgentSince = TimeSource.Monotonic.markNow()
        try {
            sending.withLock {}
        } finally {
            if (--waiting == 0) urgentSince = null
        }
    }

    /** Takes photos until [stopBurst]. */
    fun startBurst() {
        val session = session ?: return
        val remote = link?.remote ?: return
        if (_state.value?.run { canShoot && isBurst } != true || needsRelease) return
        val released = CompletableDeferred<Unit>()
        burst = released
        change { it.copy(isShooting = true, isBursting = true, result = null) }
        session.launch {
            try {
                waitForSettings()
                // Otherwise the camera hasn't switched to bursts, and that's already been said.
                if (_state.value?.isBurst == true)
                    say(if (shootBurst(remote, released)) Outcome.BURST_TAKEN else Outcome.DECLINED)
            } catch (_: CameraException.Declined) {
                say(Outcome.DECLINED)
            } finally {
                burst = null
                change { it.copy(isShooting = false, isBursting = false) }
            }
        }
    }

    fun stopBurst() {
        burst?.complete(Unit)
        change { it.copy(isBursting = false) }
    }

    /** Returns whether the camera has taken photos. */
    private suspend fun shootBurst(
        remote: SonyRemote,
        released: CompletableDeferred<Unit>,
    ): Boolean {
        needsStop.value = true // Even if the reply gets lost.
        var start = TimeSource.Monotonic.markNow()
        var hasShot = false
        coroutineScope {
            // The camera focuses first. If it was stopped then, it wouldn't take any photo.
            val shooting = launch {
                try {
                    remote.startBurst()
                    start = TimeSource.Monotonic.markNow()
                } catch (e: CameraException.Declined) {
                    needsStop.value = false
                    throw e
                } catch (_: CameraException) {
                    // It may have started anyway. If the camera is gone, the status finds out.
                }
                awaitShot(remote)
                hasShot = true
            }
            // The stop must not wait for a reply that never comes.
            val limit = launch {
                released.await()
                while (start.elapsedNow() < shortestBurst) delay(shortestBurst - start.elapsedNow())
                shooting.cancel()
            }
            shooting.join()
            limit.cancel()
        }
        released.await()
        endBurst(remote)
        withTimeoutOrNull(savingTime) {
            while (true) {
                val status = refresh(remote)
                if (status?.isIdle == true) break
                if (status != null && status.focus != Focus.FOCUSING) hasShot = true
                delay(focusStatusDelay)
            }
        }
        return hasShot
    }

    /** Returns once a burst has taken its first photo. */
    private suspend fun awaitShot(remote: SonyRemote) {
        val start = TimeSource.Monotonic.markNow()
        var hasFocused = false
        while (true) {
            val status = statusOrNull(remote)
            if (status?.focus == Focus.FOCUSING) hasFocused = true
            val hasShot =
                when {
                    status == null || status.isIdle || status.focus == Focus.FOCUSING -> false
                    status.focus == Focus.FOCUSED || status.focus == Focus.FAILED -> true
                    // It may only be about to focus.
                    else -> hasFocused || start.elapsedNow() >= focusStartTime
                }
            if (hasShot) return
            delay(checkDelay)
        }
    }

    /**
     * The camera must not go on, so this tries until it has accepted it or has nothing to stop.
     * Right after the start it's still idle, so that only counts after a few times.
     */
    private suspend fun endBurst(remote: SonyRemote) {
        var declined = 0
        while (true) {
            try {
                remote.stopBurst()
                break
            } catch (_: CameraException.Declined) {
                if (++declined >= 5 && statusOrNull(remote)?.isIdle == true) break
                delay(checkDelay)
            }
        }
        needsStop.value = false
    }

    private suspend fun countDown(seconds: Int) {
        for (left in seconds downTo 1) {
            change { it.copy(countdown = left) }
            delay(1.seconds)
        }
        change { it.copy(countdown = null) }
    }

    private fun say(result: Outcome) {
        // It's more important that the photo doesn't have the chosen setting.
        val isPhoto = result == Outcome.TAKEN || result == Outcome.BURST_TAKEN
        if (isPhoto && _state.value?.result == Outcome.NOT_CHANGED) return
        message?.cancel()
        change { it.copy(result = result) }
        message = session?.launch {
            delay(if (isPhoto) takenTime else messageTime)
            change { it.copy(result = null) }
        }
    }

    /**
     * Shows the new value right away and sends it until the camera reports it. If it never does,
     * its own value comes back. After several quick changes, the ones in between are skipped.
     */
    fun set(wanted: SettingChange) {
        val session = session ?: return
        val remote = link?.remote ?: return
        val sent = Pending(wanted)
        pending[wanted.setting] = sent
        changes++
        show()
        session.launch { sending.withLock { send(sent, remote) } }
    }

    /**
     * The camera may decline a change while it's busy. When it accepts one, it has usually taken it
     * over, which can take a second. But only its status says so for sure. That's also how to find
     * out whether a change has arrived if the reply got lost.
     */
    private suspend fun send(sent: Pending, remote: SonyRemote) {
        val setting = sent.change.setting
        val isNewest = { pending[setting] === sent }
        var start = TimeSource.Monotonic.markNow()
        var lost = 0
        var tries = 0
        do {
            if (!isNewest()) return
            if (++tries > 1) log("Sending again: ${sent.change}")
            try {
                sent.change.sendTo(remote)
            } catch (_: CameraException.Declined) {
                delay(checkDelay * 3)
                continue
            } catch (_: CameraException) {
                // Failing may have taken all the time. If the camera is gone, the status throws.
                if (++lost <= MOST_LOST) start = TimeSource.Monotonic.markNow()
            }
            val answered = TimeSource.Monotonic.markNow()
            do {
                if (!isNewest()) return
                val status = statusOrNull(remote)
                if (status != null && sent.change.isIn(status) && isNewest()) {
                    pending -= setting
                    changes++ // A status from before may still have the old value.
                    reported = reported?.let(sent.change::applyTo)
                    return if (needsRelease) show() else take(status)
                }
                delay(checkDelay)
            } while (answered.elapsedNow() < resendTime && !isUrgent())
        } while (start.elapsedNow() < confirmTime && !isUrgent())
        if (!isNewest()) return
        pending -= setting
        changes++
        show() // The camera's own value, also while the focus is held.
        say(Outcome.NOT_CHANGED)
        refresh(remote)
    }

    /** Whether the shutter has waited long enough. */
    private fun isUrgent() = urgentSince?.let { it.elapsedNow() >= resendTime } == true

    private suspend fun statusOrNull(remote: SonyRemote): RemoteStatus? =
        try {
            remote.status()
        } catch (_: CameraException.Declined) {
            null // It's busy. If it's more than that, the live view fails too.
        }

    /** Fills [Remote.whiteBalances], which aren't in the status. Until then, the old ones stay. */
    fun loadWhiteBalances() {
        val session = session ?: return
        val remote = link?.remote ?: return
        change { it.copy(whiteBalances = it.whiteBalances?.ifEmpty { null }) }
        session.launch {
            val start = TimeSource.Monotonic.markNow()
            var choices: List<WhiteBalance>? = null
            while (choices == null && start.elapsedNow() < confirmTime) {
                try {
                    choices = remote.whiteBalances().ifEmpty { null }
                } catch (_: CameraException.Declined) {}
                if (choices == null) delay(checkDelay * 3) // It may only be busy.
            }
            change { it.copy(whiteBalances = choices ?: it.whiteBalances.orEmpty()) }
        }
    }

    private fun problem(e: CameraException): Problem =
        when {
            _state.value?.isLive == true -> Problem.DISCONNECTED
            e is CameraException.Unreachable -> Problem.NO_ANSWER
            e is CameraException.NotInRemoteMode -> Problem.WRONG_MODE
            else -> Problem.BAD_REPLY
        }

    private fun stop(problem: Problem) {
        disconnect()
        change {
            it.copy(
                problem = problem,
                isShooting = false,
                countdown = null,
                isFocusHeld = false,
                isBursting = false,
                result = null,
            )
        }
    }

    private fun change(edit: (Remote) -> Remote) = _state.update { it?.let(edit) }

    private companion object {
        /** After this many replies, what's still missing won't come. */
        const val MOST_LOADING = 10

        /** After this many failures, a change gets no more time than others. */
        const val MOST_LOST = 3

        /** Leaving shouldn't take long, even if the camera is gone. */
        val RELEASE_TIMEOUT = 500.milliseconds

        /** Longer, because otherwise the camera would go on taking photos. */
        val STOP_TIMEOUT = 3.seconds
    }
}
