package app.drossel.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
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
    var drawer by rememberSaveable { mutableStateOf<Drawer?>(null) }
    var press by remember { mutableStateOf(Press.NONE) }
    // While it's busy, a camera offers less. That's not worth redrawing the screen for.
    var canFocus by remember { mutableStateOf(remote.status?.canFocus == true) }
    var changeable by remember { mutableStateOf(changeableReadings(remote.status)) }
    LaunchedEffect(remote.status, remote.canShoot, remote.isFocusHeld) {
        val status = remote.status ?: return@LaunchedEffect
        if (!remote.isShooting && !remote.isFocusHeld && status.isIdle) changeable = changeableReadings(status)
        if (remote.canShoot && !remote.isFocusHeld && status.isIdle) canFocus = status.canFocus
    }

    val isLocked = remote.isShooting || remote.isFocusHeld || remote.problem != null
    val isOffered = drawer?.isOffered(remote.status) == true
    LaunchedEffect(isOffered) { if (!isOffered) drawer = null }
    val openDrawer = drawer.takeIf { !isLocked && isOffered }
    BackHandler(enabled = openDrawer != null) { drawer = null }

    val view: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier, contentAlignment = Alignment.Center) {
            LivePicture(remote, pictures, onTap = { drawer = null })
            if (remote.problem == null) LiveMessage(remote, pictures)
            when {
                openDrawer != null -> Panel(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.93f)) {
                    when (openDrawer) {
                        Drawer.TIMER -> TimerChoices(remote.status) {
                            actions.setSelfTimer(it)
                            drawer = null
                        }
                        Drawer.EXPOSURE -> ExposureSlider(remote.status, actions.setExposureCompensation)
                        // These stay open, to try several and watch the picture.
                        Drawer.APERTURE -> ValueChoices(
                            remote.status?.apertureChoices.orEmpty(), remote.status?.aperture, { apertureText(it) }, actions.setAperture,
                        )
                        Drawer.SHUTTER_SPEED -> ValueChoices(
                            remote.status?.shutterSpeedChoices.orEmpty(), remote.status?.shutterSpeed, { it }, actions.setShutterSpeed,
                        )
                        Drawer.ISO -> ValueChoices(
                            remote.status?.isoChoices.orEmpty(), remote.status?.iso, { isoText(it) }, actions.setIso,
                        )
                    }
                }
                remote.status?.isContinuous == true && !remote.isShooting ->
                    Panel(MaterialTheme.colorScheme.errorContainer) {
                        Text(stringResource(R.string.continuous), style = MaterialTheme.typography.bodyMedium)
                    }
            }
        }
    }
    val settings = @Composable {
        RemoteSettings(remote.status, openDrawer, isLocked) { drawer = if (drawer == it) null else it }
    }
    val readings = @Composable {
        for (reading in readings(remote.status)) {
            val setting = reading.drawer?.takeIf { it in changeable }
            if (setting == null) {
                FixedReading(reading)
            } else {
                ReadingButton(
                    reading,
                    isOpen = openDrawer == setting,
                    enabled = !isLocked && remote.status?.let(setting::canSet) == true,
                ) { drawer = if (drawer == setting) null else setting }
            }
        }
    }
    val shutter = @Composable {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ShutterButton(
                press,
                onPress = {
                    press = it
                    if (it == Press.ON) drawer = null
                },
                enabled = remote.canShoot,
                isBusy = remote.isShooting,
                canHold = canFocus,
                onShoot = {
                    drawer = null
                    actions.shoot()
                },
                onHold = actions.holdFocus,
                onCancelHold = actions.releaseFocus,
            )
        }
    }
    val hint = @Composable { Hint(remote, press, canFocus) }
    val isLost = remote.problem != null

    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        BoxWithConstraints(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
            if (maxWidth > maxHeight) {
                Row {
                    Column(
                        Modifier.width(92.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LeaveButton(actions.leave)
                        Name(remote, Modifier.padding(horizontal = 6.dp), isSmall = true)
                        readings()
                    }
                    view(Modifier.weight(1f).fillMaxHeight())
                    Column(
                        Modifier.width(216.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (isLost) {
                            LostCard(onRetry)
                        } else {
                            settings()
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
                    FlowRow(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) { readings() }
                    // Keeps its place, so the picture doesn't jump.
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp).heightIn(min = 178.dp)) {
                        if (isLost) {
                            LostCard(onRetry)
                        } else {
                            settings()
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

/** One of the camera's values. The [drawer] is where it's changed, if the camera allows that. */
private class Reading(val label: String, val value: String, val drawer: Drawer? = null)

private fun changeableReadings(status: RemoteStatus?): Set<Drawer> =
    setOf(Drawer.APERTURE, Drawer.SHUTTER_SPEED, Drawer.ISO).filterTo(mutableSetOf()) { status != null && it.canSet(status) }

@Composable
private fun FixedReading(reading: Reading) = Column(
    // As high as the buttons, to line up with them.
    Modifier.heightIn(min = 48.dp).semantics(mergeDescendants = true) {},
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
) {
    Text(reading.value, style = MaterialTheme.typography.bodyLarge)
    Text(reading.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ReadingButton(reading: Reading, isOpen: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick,
        // Still readable while it's disabled, because it's also what the photo is taken with.
        Modifier.alpha(if (enabled) 1f else 0.6f).semantics {
            contentDescription = reading.label
            stateDescription = reading.value
        },
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = if (isOpen) colors.primary else colors.secondaryContainer,
        contentColor = if (isOpen) colors.onPrimary else colors.onSecondaryContainer,
    ) {
        Column(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(reading.value, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(reading.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Composable
private fun apertureText(value: String) = stringResource(R.string.aperture_value, value)

@Composable
private fun isoText(value: String) = if (value == "AUTO") stringResource(R.string.auto) else value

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
    return listOfNotNull(
        mode?.let { Reading(stringResource(R.string.exposure_mode), it) },
        status?.aperture?.let { Reading(stringResource(R.string.aperture), apertureText(it), Drawer.APERTURE) },
        status?.shutterSpeed?.let { Reading(stringResource(R.string.shutter_speed), it, Drawer.SHUTTER_SPEED) },
        status?.iso?.let { Reading(stringResource(R.string.iso), isoText(it), Drawer.ISO) },
    )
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
