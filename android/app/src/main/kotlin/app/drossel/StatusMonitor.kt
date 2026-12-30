package app.drossel

import drossel.camera.CameraException
import drossel.camera.ExposureCompensation
import drossel.camera.Focus
import drossel.camera.RemoteStatus
import kotlin.time.TimeSource

/** Shows the camera's status, together with the changes that it hasn't confirmed yet. */
class StatusMonitor(private val connection: RemoteConnection, private val tip: BluetoothTip) {
    /** A change that the camera hasn't confirmed yet. Two equal ones are still different. */
    class PendingChange(val change: SettingChange)

    private val pendingChanges = mutableMapOf<RemoteSetting, PendingChange>()

    /** The camera's last status, without [pendingChanges]. */
    private var reported: RemoteStatus? = null

    /** Counts local changes, to recognise an outdated status. */
    private var changeCount = 0

    private var loading: Loading? = Loading()

    /**
     * Whether the camera may hold the focus, even if the user has let go. The a6400 leaves out
     * settings then.
     */
    var mayHoldFocus = false
        private set

    private val recordingStart = RecordingStart(connection.clock)

    /** Whether some settings may still be missing. */
    val isLoading: Boolean
        get() = loading != null

    /** Asks the camera and shows the answer. Null if it's busy. */
    suspend fun refresh(): RemoteStatus? {
        val countBefore = changeCount
        val status = fetchStatus()
        finishLoadingIfComplete(status)
        if (status == null) return null
        tip.onAnswer()
        if (countBefore != changeCount) return status
        if (mayHoldFocus && !status.isContinuous) {
            reported = reported?.copy(focus = status.focus) ?: status
            show()
        } else {
            take(status)
        }
        return status
    }

    /** Asks the camera without showing the answer. Null if it's busy. */
    suspend fun fetchStatus(): RemoteStatus? {
        try {
            return connection.remote.fetchStatus()
        } catch (_: CameraException.Declined) {
            return null // Probably busy. Otherwise the live view fails too.
        }
    }

    /** A status that was requested before this is outdated. */
    fun onLocalChange() {
        changeCount++
    }

    /** Before asking the camera to hold the focus, because the reply can get lost. */
    fun expectHeldFocus() {
        mayHoldFocus = true
        forgetFocus()
    }

    fun onFocusReleased() {
        mayHoldFocus = false
    }

    /** Until the camera has focused again. */
    fun forgetFocus() {
        onLocalChange()
        val status = reported
        if (status?.focus != null) reported = status.copy(focus = Focus.NONE)
        show()
    }

    fun add(pending: PendingChange) {
        pendingChanges[pending.change.setting] = pending
        onLocalChange()
        show()
    }

    /** Whether no other change of the same setting has replaced it. */
    fun isNewest(pending: PendingChange): Boolean =
        pendingChanges[pending.change.setting] === pending

    /** The camera's new [status] contains the change. */
    fun confirm(pending: PendingChange, status: RemoteStatus) {
        pendingChanges -= pending.change.setting
        onLocalChange()
        reported = reported?.let(pending.change::applyTo)
        if (mayHoldFocus) show() else take(status)
    }

    /** Shows the camera's own value again. */
    fun discard(pending: PendingChange) {
        pendingChanges -= pending.change.setting
        onLocalChange()
        show()
    }

    private class Loading {
        val start = TimeSource.Monotonic.markNow()
        var replies = 0

        /** What the first status lacked. */
        var late: List<String>? = null
    }

    private fun finishLoadingIfComplete(status: RemoteStatus?) {
        val loading = loading ?: return
        if (mayHoldFocus) return // Some are always missing then.
        loading.replies++
        if (loading.late == null) loading.late = status?.missing
        val missing = status?.missing
        if (missing?.isEmpty() != true && loading.replies < MOST_LOADING) return
        this.loading = null
        connection.display.change { remote -> remote.copy(isLoadingSettings = false) }
        if (loading.replies > 1) {
            val time = loading.start.elapsedNow().inWholeMilliseconds
            connection.log(
                "Settings took $time ms, ${loading.replies} replies. " +
                    "Late: ${loading.late}, missing: $missing"
            )
        }
    }

    private fun take(status: RemoteStatus) {
        reported = status.withGapsFilledFrom(reported)
        recordingStart.onStatus(status.isRecording)
        show()
    }

    private fun show() {
        val status = reported ?: return
        val expected =
            pendingChanges.values.fold(status) { changed, pending ->
                pending.change.applyTo(changed)
            }
        connection.display.change { remote ->
            remote.copy(
                status = expected,
                recordingSince = recordingStart.mark,
                isStopRefused = remote.isStopRefused && expected.isRecording,
            )
        }
    }

    private companion object {
        /** Replies to wait for all settings. Some cameras may never send them. */
        const val MOST_LOADING = 10
    }
}

/** Keeps values that the camera leaves out for now, for example during a burst. */
private fun RemoteStatus.withGapsFilledFrom(last: RemoteStatus?): RemoteStatus {
    // A busy camera sends empty lists, which would close the dial.
    val isSameExposureMode = exposureMode == null || exposureMode == last?.exposureMode
    val isSameMode = isSameExposureMode && isVideo == last?.isVideo
    val lastInSameMode = if (isSameMode) last else null
    return copy(
        whiteBalance = whiteBalance ?: last?.whiteBalance,
        selfTimer = timerAfter(last),
        exposureCompensation = exposureAfter(last?.exposureCompensation),
        apertureChoices = apertureChoices.ifEmpty { lastInSameMode?.apertureChoices.orEmpty() },
        shutterSpeedChoices =
            shutterSpeedChoices.ifEmpty { lastInSameMode?.shutterSpeedChoices.orEmpty() },
        isoChoices = isoChoices.ifEmpty { lastInSameMode?.isoChoices.orEmpty() },
    )
}

private fun RemoteStatus.timerAfter(last: RemoteStatus?): Int? {
    if (isBurst != true) return selfTimer ?: last?.selfTimer
    // Bursts have no self-timer.
    return if (last?.selfTimer == null) null else RemoteStatus.TIMER_OFF
}

private fun RemoteStatus.exposureAfter(last: ExposureCompensation?): ExposureCompensation? {
    val current = exposureCompensation
    if (last == null || current?.canChange == true) return current
    return last.copy(step = current?.step ?: last.step, canChange = false)
}
