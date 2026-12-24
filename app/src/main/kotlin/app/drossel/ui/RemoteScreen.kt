package app.drossel.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import app.drossel.Problem
import app.drossel.R
import app.drossel.Remote
import drossel.camera.RemoteStatus
import kotlinx.coroutines.flow.StateFlow

class RemoteActions(
    /** The live view only runs while the screen is visible. */
    val setWatched: (Boolean) -> Unit,
    val shoot: () -> Unit,
    val holdFocus: () -> Unit,
    val releaseFocus: () -> Unit,
    val setSelfTimer: (seconds: Int) -> Unit,
    val setExposureCompensation: (step: Int) -> Unit,
    val setAperture: (String) -> Unit,
    val setShutterSpeed: (String) -> Unit,
    val setIso: (String) -> Unit,
    val leave: () -> Unit,
)

@Composable
fun RemoteScreen(
    remote: Remote,
    pictures: StateFlow<ByteArray?>,
    problemActions: ProblemActions,
    actions: RemoteActions,
) {
    LifecycleStartEffect(Unit) {
        actions.setWatched(true)
        onStopOrDispose { actions.setWatched(false) }
    }
    BackHandler(onBack = actions.leave)
    if (remote.problem == null) KeepScreenOn()

    if (remote.isLive) {
        // Always dark, so the picture can be judged and the screen doesn't glare at night.
        DrosselTheme(dark = true) { LiveScreen(remote, pictures, problemActions.retry, actions) }
        return
    }
    Scaffold(topBar = { TopBar(remote.camera.name, actions.leave) }, contentWindowInsets = ScreenInsets) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            Connecting(remote.step, R.string.step_live, remote.problem, R.string.keep_remote_open) {
                remote.problem?.let { ProblemCard(it, remote.camera, CameraMode.REMOTE, folderName = "", problemActions) }
            }
        }
    }
}

@Composable
private fun LiveScreen(remote: Remote, pictures: StateFlow<ByteArray?>, onRetry: () -> Unit, actions: RemoteActions) {
    LightStatusBarIcons()
    var opened by rememberSaveable { mutableStateOf<RemoteSetting?>(null) }
    val dialState = remember { DialState() }
    var press by remember { mutableStateOf(Press.NONE) }
    // While it's busy, a camera offers less. That's not worth redrawing the screen for.
    var canFocus by remember { mutableStateOf(remote.status?.canFocus == true) }
    var changeable by remember { mutableStateOf(changeableSettings(remote.status)) }
    LaunchedEffect(remote.status, remote.canShoot, remote.isFocusHeld) {
        val status = remote.status ?: return@LaunchedEffect
        if (!remote.isShooting && !remote.isFocusHeld && status.isIdle) changeable = changeableSettings(status)
        if (remote.canShoot && !remote.isFocusHeld && status.isIdle) canFocus = status.canFocus
    }

    val isLost = remote.problem != null
    val isLocked = remote.isShooting || remote.isFocusHeld || isLost
    // It stays open while a photo is taken.
    val isOffered = !isLost && opened?.let { it.isOffered(remote.status) || isLocked } == true
    LaunchedEffect(isOffered) { if (!isOffered) opened = null }
    val open = opened.takeIf { isOffered }
    val show = { setting: RemoteSetting? ->
        dialState.stop()
        opened = setting
    }
    BackHandler(enabled = open != null) { show(null) }

    val view: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier, contentAlignment = Alignment.Center) {
            LivePicture(remote, pictures, onTap = { show(null) })
            if (!isLost) LiveMessage(remote, pictures)
            if (remote.status?.isContinuous == true && !remote.isShooting) {
                Panel(MaterialTheme.colorScheme.errorContainer) {
                    Text(stringResource(R.string.continuous), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    val values = open?.let { setting -> remote.status?.let { dialValues(setting, it, actions) } }
    val dial = @Composable {
        // Always takes its space, so nothing jumps when it opens.
        Box(Modifier.fillMaxWidth().height(dialHeight())) {
            if (open != null && values != null && values.texts.isNotEmpty()) {
                // With other values, for example after zooming, the same position means something else.
                key(open, values.texts) {
                    ValueDial(
                        dialState, stringResource(open.longName), values.texts, values.current,
                        currentText = remote.status?.let { valueText(open, it) }.orEmpty(),
                        enabled = !isLocked && remote.status?.let(open::canSet) == true,
                        onChoose = values.choose,
                    )
                }
            }
        }
    }
    val lastTap = remember { LastTap() }
    val reading: @Composable (Reading, Modifier) -> Unit = { shown, modifier ->
        val setting = shown.setting?.takeIf { it in changeable }
        if (setting == null) {
            FixedReading(shown, modifier)
        } else {
            val reset = {
                actions.setExposureCompensation(0)
                opened = setting
            }
            ReadingButton(
                shown,
                preview = if (setting == open) dialState.preview?.let { values?.texts?.getOrNull(it) } else null,
                isOpen = setting == open,
                enabled = !isLocked && remote.status?.let(setting::canSet) == true,
                onReset = if (setting == RemoteSetting.EXPOSURE) reset else null,
                modifier,
            ) {
                // Waiting for a second tap would make every first one slow.
                if (lastTap.isSecond(setting) && setting == RemoteSetting.EXPOSURE) reset() else show(if (setting == open) null else setting)
            }
        }
    }
    val shutter = @Composable {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ShutterButton(
                press,
                onPress = {
                    press = it
                    if (it == Press.ON) dialState.stop()
                },
                enabled = remote.canShoot,
                isBusy = remote.isShooting,
                canHold = canFocus,
                onShoot = {
                    dialState.stop()
                    actions.shoot()
                },
                onHold = actions.holdFocus,
                onCancelHold = actions.releaseFocus,
            )
        }
    }
    val hint = @Composable { Hint(remote, press, canFocus) }
    val allReadings = readings(remote.status)
    val fontScale = LocalDensity.current.fontScale

    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        BoxWithConstraints(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
            if (maxWidth > maxHeight) {
                Row {
                    Column(
                        Modifier.width(92.dp * fontScale.coerceIn(1f, 1.3f)).fillMaxHeight()
                            .verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        LeaveButton(actions.leave)
                        Name(remote, Modifier.padding(start = 6.dp, end = 6.dp, bottom = 4.dp), isSmall = true)
                        // A bit lower than usual, so that all of them fit.
                        for (one in allReadings) reading(one, Modifier.fillMaxWidth().heightIn(min = 40.dp))
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        view(Modifier.weight(1f).fillMaxWidth())
                        dial()
                    }
                    Column(
                        Modifier.width(216.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (isLost) {
                            LostCard(onRetry)
                        } else {
                            shutter()
                            hint()
                        }
                    }
                }
            } else {
                Column {
                    Row(Modifier.height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        LeaveButton(actions.leave)
                        Name(remote, Modifier.padding(horizontal = 4.dp), isSmall = false)
                    }
                    view(Modifier.weight(1f).fillMaxWidth())
                    ReadingRows(allReadings, reading)
                    dial()
                    // Keeps its place, so the picture doesn't jump.
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp).heightIn(min = 142.dp)) {
                        if (isLost) {
                            LostCard(onRetry)
                        } else {
                            shutter()
                            hint()
                        }
                    }
                }
            }
        }
    }
}

/** On a dark background, whatever the phone's theme is. */
@Composable
private fun LightStatusBarIcons() {
    val view = LocalView.current
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, view) {
        val bars = WindowCompat.getInsetsController(window, view)
        val wasStatusLight = bars.isAppearanceLightStatusBars
        val wasNavigationLight = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = wasStatusLight
            bars.isAppearanceLightNavigationBars = wasNavigationLight
        }
    }
}

@Composable
private fun LeaveButton(onLeave: () -> Unit) = IconButton(onLeave) {
    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.leave))
}

@Composable
private fun Name(remote: Remote, modifier: Modifier, isSmall: Boolean) = Text(
    remote.camera.name,
    modifier.semantics { heading() },
    style = if (isSmall) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleLarge,
    textAlign = if (isSmall) TextAlign.Center else TextAlign.Start,
    maxLines = if (isSmall) 2 else 1,
    overflow = TextOverflow.Ellipsis,
)

/** Lies over the bottom of the picture, so that the picture stays where it is. */
@Composable
private fun BoxScope.Panel(color: Color, content: @Composable () -> Unit) = Surface(
    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp).semantics { liveRegion = LiveRegionMode.Polite },
    shape = RoundedCornerShape(20.dp),
    color = color,
    contentColor = Color.White,
) {
    Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) { content() }
}

/** Takes the place of the controls, which don't work now. */
@Composable
private fun LostCard(onRetry: () -> Unit) = Surface(
    Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.errorContainer,
    contentColor = Color.White,
) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(stringResource(R.string.problem_lost_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.lost_remote), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(6.dp))
        Button(onRetry) { Text(stringResource(R.string.connect_again)) }
    }
}

/** One of the camera's values. The mode has no [setting], because only the camera can change it. */
private class Reading(val label: String, val name: String, val value: String, val setting: RemoteSetting? = null)

private fun changeableSettings(status: RemoteStatus?): Set<RemoteSetting> =
    RemoteSetting.entries.filterTo(mutableSetOf()) { status != null && it.canSet(status) }

/** Recognises a double tap. */
private class LastTap {
    private var setting: RemoteSetting? = null
    private var time = 0L

    fun isSecond(tapped: RemoteSetting): Boolean {
        val now = SystemClock.uptimeMillis()
        val isSecond = tapped == setting && now - time < 350
        setting = tapped
        time = now
        return isSecond
    }
}

/** One row, or two if the text is too large for that. */
@Composable
private fun ReadingRows(readings: List<Reading>, reading: @Composable (Reading, Modifier) -> Unit) =
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 10.dp)) {
        val isOneRow = maxWidth / 6 >= 56.dp * LocalDensity.current.fontScale
        Column {
            for (row in readings.chunked(if (isOneRow) 6 else 3)) {
                Row { for (one in row) reading(one, Modifier.weight(1f).heightIn(min = 48.dp)) }
            }
        }
    }

@Composable
private fun ReadingText(reading: Reading, value: String, color: Color, labelColor: Color, modifier: Modifier) = Column(
    modifier,
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
) {
    Text(value, color = color, style = MaterialTheme.typography.bodyLarge, softWrap = false, maxLines = 1)
    Text(reading.label, color = labelColor, style = MaterialTheme.typography.labelSmall, softWrap = false, maxLines = 1)
}

@Composable
private fun FixedReading(reading: Reading, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.outline
    ReadingText(reading, reading.value, color, color, modifier.semantics(mergeDescendants = true) {})
}

@Composable
private fun ReadingButton(
    reading: Reading,
    /** What the dial is passing at the moment. */
    preview: String?,
    isOpen: Boolean,
    enabled: Boolean,
    onReset: (() -> Unit)?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val resetLabel = stringResource(R.string.reset)
    ReadingText(
        reading,
        preview ?: reading.value,
        color = if (isOpen) colors.primary else Color.White,
        labelColor = if (isOpen) colors.primary else colors.onSurfaceVariant,
        // Still readable while it's disabled, because it's also what the photo is taken with.
        modifier.alpha(if (enabled) 1f else 0.6f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = reading.name
                stateDescription = reading.value
                // Screen readers use the double tap for something else.
                if (onReset != null && enabled) {
                    customActions = listOf(
                        CustomAccessibilityAction(resetLabel) {
                            onReset()
                            true
                        },
                    )
                }
            },
    )
}

@Composable
private fun readings(status: RemoteStatus?): List<Reading> {
    val auto = stringResource(R.string.auto)
    val mode = status?.exposureMode?.let {
        when (it) {
            "Program Auto" -> "P"
            "Aperture" -> "A"
            "Shutter" -> "S"
            "Manual" -> "M"
            "Intelligent Auto" -> auto
            "Superior Auto" -> "$auto+"
            else -> it
        }
    }
    val modeLabel = stringResource(R.string.exposure_mode)
    val settings = RemoteSetting.entries.mapNotNull { setting ->
        val value = status?.let { valueText(setting, it) }
        value?.let { Reading(stringResource(setting.label), stringResource(setting.longName), it, setting) }
    }
    return listOfNotNull(mode?.let { Reading(modeLabel, modeLabel, it) }) + settings
}

@Composable
private fun Hint(remote: Remote, press: Press, canFocus: Boolean) {
    val text = when {
        remote.isShooting -> if (remote.countdown == null) R.string.taking_photo else null
        remote.status?.isContinuous == true || remote.problem == Problem.DISCONNECTED -> null
        press == Press.AWAY -> R.string.hint_cancel
        remote.isFocusHeld -> R.string.hint_release
        canFocus -> R.string.hint_hold
        else -> R.string.hint_tap
    }
    Text(
        text?.let { stringResource(it) }.orEmpty(),
        Modifier.fillMaxWidth().padding(top = 12.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}
