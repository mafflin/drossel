package app.drossel.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.drossel.LastPhoto
import app.drossel.Remote
import app.drossel.RemoteSetting
import app.drossel.SettingChange
import drossel.camera.RemoteStatus
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** How long the camera may leave out a setting before it counts as not changeable. */
private val GAP = 2.seconds

/** What stays the same when the camera sends news. */
class LiveInput(opened: MutableState<RemoteSetting?>, isLastPhotoOpen: MutableState<Boolean>) {
    var opened by opened
    var isLastPhotoOpen by isLastPhotoOpen
    var press by mutableStateOf(Press.NONE)
    val dial = DialState()
    val lastTap = LastTap()
}

/** The camera's latest news, together with what the user is doing. */
class LiveState(
    val remote: Remote,
    val actions: RemoteActions,
    val changeable: Set<RemoteSetting>,
    val canFocus: Boolean,
    val miniature: Miniature?,
    private val input: LiveInput,
) {
    val dial = input.dial

    val isLost = remote.problem != null
    val isLoading = remote.isLoadingSettings && !isLost
    private val isLocked = remote.isBusy || remote.isFocusHeld || isLost

    /** All at once. Otherwise the missing settings would look broken. */
    val loadedStatus = remote.status.takeIf { !isLoading }

    var press
        get() = input.press
        set(newPress) {
            input.press = newPress
            if (newPress == Press.ON) dial.stop()
        }

    /** The setting on the dial. It stays open while a photo is taken. */
    val open: RemoteSetting?
        get() {
            if (isLost || isLoading) return null
            val opened = input.opened ?: return null
            val canStayOpen = opened in changeable || isLocked
            return if (canStayOpen) opened else null
        }

    val isLastPhotoOpen: Boolean
        get() = input.isLastPhotoOpen

    /** Not while recording, so that nothing gets in the way of stopping. */
    val canTapLastPhoto: Boolean
        get() {
            val hasAnswer = miniature?.loadedImage != null || remote.lastPhoto is LastPhoto.Burst
            return hasAnswer && !isLocked && !remote.isRecording
        }

    fun openLastPhoto() {
        input.isLastPhotoOpen = true
    }

    fun closeLastPhoto() {
        input.isLastPhotoOpen = false
    }

    fun canChange(setting: RemoteSetting): Boolean {
        val isStuck =
            when (setting) {
                RemoteSetting.VIDEO -> remote.isRecording
                // The camera needs a moment to say so itself.
                RemoteSetting.TIMER -> remote.shootsBursts
                else -> false
            }
        return !isLocked && !isStuck && setting in changeable
    }

    fun show(setting: RemoteSetting?) {
        dial.stop()
        input.opened = setting
    }

    /** Unlike [show], doesn't choose what's under the mark. */
    fun forgetOpened() {
        input.opened = null
    }

    /** [usual] is for a double tap, and null if there is no usual value. */
    fun tap(setting: RemoteSetting, usual: SettingChange?) {
        // Waiting for a second tap would slow down the first.
        val isSecond = input.lastTap.recordTap(setting)
        if (isSecond && usual != null) {
            reset(setting, usual)
        } else {
            show(if (setting == open) null else setting)
        }
    }

    fun switchShooting(setting: RemoteSetting) {
        if (setting == RemoteSetting.VIDEO) {
            switchVideoMode()
        } else {
            actions.change(SettingChange.Burst(!remote.shootsBursts))
        }
    }

    fun reset(setting: RemoteSetting, usual: SettingChange) {
        actions.change(usual)
        input.opened = setting
    }

    /** Photos and videos have other values for the same setting. */
    private fun switchVideoMode() {
        show(setting = null)
        actions.video.switchVideoMode()
    }
}

@Composable
fun rememberLiveState(remote: Remote, actions: RemoteActions): LiveState {
    val opened = rememberSaveable { mutableStateOf<RemoteSetting?>(null) }
    val isLastPhotoOpen = rememberSaveable { mutableStateOf(false) }
    val input = remember(opened, isLastPhotoOpen) { LiveInput(opened, isLastPhotoOpen) }
    return LiveState(
        remote,
        actions,
        rememberChangeable(remote),
        rememberCanFocus(remote),
        rememberMiniature(remote.lastPhoto),
        input,
    )
}

/** A busy camera offers less, which isn't worth a redraw. */
@Composable
private fun rememberChangeable(remote: Remote): Set<RemoteSetting> {
    var changeable by remember { mutableStateOf(changeableSettings(remote.status)) }
    val isNothingRunning = !remote.isBusy && !remote.isFocusHeld
    val changeableNow =
        remote.status
            ?.takeIf { status -> isNothingRunning && isSettled(status) }
            ?.let(::changeableSettings)
    LaunchedEffect(changeableNow) {
        if (changeableNow == null) return@LaunchedEffect
        changeable = changeable + changeableNow
        delay(GAP)
        changeable = changeableNow
    }
    return changeable
}

/** A recording lasts longer than being busy, and offers other settings. */
private fun isSettled(status: RemoteStatus) = status.isIdle || status.isRecording

/** Like the settings, only updated while the camera isn't busy. */
@Composable
private fun rememberCanFocus(remote: Remote): Boolean {
    var canFocus by remember { mutableStateOf(remote.status?.canFocus == true) }
    LaunchedEffect(remote.status, remote.canShoot, remote.isFocusHeld) {
        val status = remote.status ?: return@LaunchedEffect
        val isCameraFree = remote.canShoot && !remote.isFocusHeld && status.isIdle
        if (isCameraFree) canFocus = status.canFocus
    }
    return canFocus
}

/** Closes the dial when its setting goes away, and loads what it needs. */
@Composable
fun KeepDialUpToDate(live: LiveState) {
    val open = live.open
    LaunchedEffect(open == null) { if (open == null) live.forgetOpened() }
    KeepWhiteBalancesUpToDate(live)
    BackHandler(enabled = open != null && !LocalIsLeaving.current) { live.show(setting = null) }
}

@Composable
private fun KeepWhiteBalancesUpToDate(live: LiveState) {
    val open = live.open
    val whiteBalances = live.remote.whiteBalances
    LaunchedEffect(whiteBalances) {
        val hasNone = whiteBalances?.isEmpty() == true
        if (hasNone && open == RemoteSetting.WHITE_BALANCE) live.forgetOpened()
    }
    // Not on tap, because Android may also restore the open dial.
    LaunchedEffect(open) {
        if (open == RemoteSetting.WHITE_BALANCE) live.actions.loadWhiteBalances()
    }
}

class OpenDial(
    val setting: RemoteSetting,
    val values: DialValues,
    /** With other values, the same position means something else. */
    val isCurrent: () -> Boolean,
)

/** Null while the dial is closed. */
@Composable
fun rememberOpenDial(live: LiveState): OpenDial? {
    val remote = live.remote
    val setting = live.open
    val status = remote.status
    val values =
        if (setting == null || status == null) {
            null
        } else {
            dialValues(setting, status, remote.whiteBalances.orEmpty(), live.actions.change)
        }
    val latest by rememberUpdatedState(setting to values?.texts)
    if (setting == null || values == null) return null
    return OpenDial(setting, values, isCurrent = { latest == setting to values.texts })
}
