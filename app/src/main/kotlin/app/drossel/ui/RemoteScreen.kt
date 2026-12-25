package app.drossel.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import app.drossel.R
import app.drossel.Remote
import app.drossel.RemoteSetting
import app.drossel.SettingChange
import drossel.camera.RemoteStatus
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

class RemoteActions(
    /** The live view only runs while the screen is visible. */
    val setWatched: (Boolean) -> Unit,
    val shoot: () -> Unit,
    val startBurst: () -> Unit,
    val stopBurst: () -> Unit,
    val holdFocus: () -> Unit,
    val releaseFocus: () -> Unit,
    val change: (SettingChange) -> Unit,
    val loadWhiteBalances: () -> Unit,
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
    BackHandler(!LocalIsLeaving.current, actions.leave)
    if (remote.problem == null) KeepScreenOn()

    if (remote.isLive) {
        // Always dark, so the picture can be judged and the screen doesn't glare at night.
        DrosselTheme(dark = true) { LiveScreen(remote, pictures, problemActions.retry, actions) }
        return
    }
    Scaffold(
        topBar = { TopBar(remote.camera.name, actions.leave) },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            Connecting(remote.step, R.string.step_live, remote.problem, R.string.keep_remote_open) {
                remote.problem?.let {
                    ProblemCard(
                        it,
                        remote.camera,
                        CameraMode.REMOTE,
                        folderName = "",
                        problemActions,
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveScreen(
    remote: Remote,
    pictures: StateFlow<ByteArray?>,
    onRetry: () -> Unit,
    actions: RemoteActions,
) {
    LightStatusBarIcons()
    var opened by rememberSaveable { mutableStateOf<RemoteSetting?>(null) }
    val dialState = remember { DialState() }
    var press by remember { mutableStateOf(Press.NONE) }
    // While it's busy, a camera offers less. That's not worth redrawing the screen for.
    var canFocus by remember { mutableStateOf(remote.status?.canFocus == true) }
    var changeable by remember { mutableStateOf(changeableSettings(remote.status)) }
    val changeableNow =
        remote.status
            ?.takeIf { !remote.isShooting && !remote.isFocusHeld && it.isIdle }
            ?.let(::changeableSettings)
    LaunchedEffect(changeableNow) {
        if (changeableNow == null) return@LaunchedEffect
        changeable = changeable + changeableNow
        delay(GAP)
        changeable = changeableNow
    }
    LaunchedEffect(remote.status, remote.canShoot, remote.isFocusHeld) {
        val status = remote.status ?: return@LaunchedEffect
        if (remote.canShoot && !remote.isFocusHeld && status.isIdle) canFocus = status.canFocus
    }

    val isLost = remote.problem != null
    val isLoading = remote.isLoadingSettings && !isLost
    val isLocked = remote.isShooting || remote.isFocusHeld || isLost
    // It stays open while a photo is taken.
    val isOffered = !isLost && !isLoading && opened?.let { it in changeable || isLocked } == true
    LaunchedEffect(isOffered) { if (!isOffered) opened = null }
    LaunchedEffect(remote.whiteBalances) {
        val hasNone = remote.whiteBalances?.isEmpty() == true
        if (hasNone && opened == RemoteSetting.WHITE_BALANCE) opened = null
    }
    val open = opened.takeIf { isOffered }
    // Not only after a tap, because Android may also restore the open dial.
    LaunchedEffect(open) {
        if (open == RemoteSetting.WHITE_BALANCE) actions.loadWhiteBalances()
    }
    val show = { setting: RemoteSetting? ->
        dialState.stop()
        opened = setting
    }
    BackHandler(enabled = open != null && !LocalIsLeaving.current) { show(null) }

    val view: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier, contentAlignment = Alignment.Center) {
            LivePicture(remote, pictures, onTap = { show(null) })
            if (!isLost) LiveMessage(remote, pictures)
            if (remote.isBlocked && !remote.isShooting) {
                Panel(MaterialTheme.colorScheme.errorContainer) {
                    Text(
                        stringResource(R.string.continuous),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
    val values = open?.let { setting ->
        remote.status?.let {
            dialValues(setting, it, remote.whiteBalances.orEmpty(), actions.change)
        }
    }
    val latestValues by rememberUpdatedState(open?.let { it to values?.texts })
    val dial: @Composable (isVertical: Boolean) -> Unit = { isVertical ->
        // Always takes its space, so nothing jumps when it opens.
        val thickness = dialThickness(isVertical)
        Box(
            if (isVertical) Modifier.width(thickness).fillMaxHeight()
            else Modifier.fillMaxWidth().height(thickness)
        ) {
            if (open != null && values != null && values.texts.isNotEmpty()) {
                // With other values, for example after zooming, the same position means
                // something else.
                key(open, values.texts) {
                    ValueDial(
                        dialState,
                        stringResource(open.label),
                        values.texts,
                        values.current,
                        currentText = remote.status?.let { fullValueText(open, it) }.orEmpty(),
                        enabled = !isLocked && open in changeable,
                        isVertical,
                        values.ruler,
                        // Otherwise the dial only closes because its values have changed, and
                        // the same position means something else.
                        isCurrent = { latestValues == open to values.texts },
                        onChoose = values.choose,
                    )
                }
            }
        }
    }
    val lastTap = remember { LastTap() }
    val reading: @Composable (Reading, Modifier) -> Unit = { shown, modifier ->
        val setting = shown.setting
        if (setting !in changeable) {
            FixedReading(shown, modifier)
        } else {
            val usual = remote.status?.let { usualValue(setting, it) }
            val reset = usual?.let {
                {
                    actions.change(it)
                    opened = setting
                }
            }
            ReadingButton(
                shown,
                preview =
                    if (setting == open) dialState.preview?.let { values?.texts?.getOrNull(it) }
                    else null,
                previewIcon =
                    if (setting == open && setting == RemoteSetting.WHITE_BALANCE)
                        dialState.preview
                            ?.let { remote.whiteBalances?.getOrNull(it) }
                            ?.let(::whiteBalanceIcon)
                    else null,
                isOpen = setting == open,
                enabled = !isLocked && setting in changeable,
                onReset = reset,
                modifier,
            ) {
                // Waiting for a second tap would make every first one slow.
                val isSecond = lastTap.isSecond(setting)
                when {
                    setting == RemoteSetting.BURST ->
                        actions.change(SettingChange.Burst(!remote.isBurst))
                    isSecond && reset != null -> reset()
                    else -> show(if (setting == open) null else setting)
                }
            }
        }
    }
    val shutter =
        @Composable {
            ShutterButton(
                press,
                onPress = {
                    press = it
                    if (it == Press.ON) dialState.stop()
                },
                enabled = remote.canShoot,
                isBusy = remote.isShooting && !remote.isBursting,
                canHold = canFocus,
                isBurst = remote.isBurst,
                isBursting = remote.isBursting,
                onShoot = {
                    dialState.stop()
                    actions.shoot()
                },
                onHold = actions.holdFocus,
                onCancelHold = actions.releaseFocus,
                onStartBurst = {
                    dialState.stop()
                    actions.startBurst()
                },
                onStopBurst = actions.stopBurst,
            )
        }
    // They all appear at once, because only some of them would look as if the others didn't work.
    val loaded = remote.status.takeIf { !isLoading }
    val beside: @Composable (RemoteSetting) -> Unit = { setting ->
        readingOf(setting, loaded)?.let {
            reading(it, Modifier.widthIn(min = 54.dp).heightIn(min = 54.dp))
        }
    }
    val allReadings = readings(loaded)

    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        BoxWithConstraints(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
            // Sideways, it's the upright layout turned counterclockwise: rows become columns, and
            // left becomes down. So everything keeps its place next to the shutter.
            if (maxWidth > maxHeight) {
                val height = maxHeight
                val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
                Row {
                    Column(
                        Modifier.width(48.dp * fontScale)
                            .fillMaxHeight()
                            .padding(top = 6.dp, bottom = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        LeaveButton(actions.leave)
                        ModeText(loaded, isNarrow = true)
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        view(Modifier.fillMaxSize())
                        if (isLost) {
                            Box(
                                Modifier.align(Alignment.BottomCenter)
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp)
                            ) {
                                LostCard(onRetry)
                            }
                        }
                    }
                    Column(
                        Modifier.width(76.dp * fontScale)
                            .verticalScroll(rememberScrollState())
                            .heightIn(min = height),
                        verticalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        if (isLoading) LoadingReadings(isVertical = true)
                        for (one in allReadings.asReversed()) reading(
                            one,
                            Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        )
                    }
                    dial(true)
                    Column(
                        Modifier.width(HINT_WIDTH)
                            .verticalScroll(rememberScrollState())
                            .heightIn(min = height),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (!isLost) ShutterColumn(beside, shutter) { Hint(remote, press) }
                    }
                }
            } else {
                Column {
                    Row(
                        Modifier.height(64.dp).fillMaxWidth().padding(start = 4.dp, end = 20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LeaveButton(actions.leave)
                        ModeText(loaded, isNarrow = false)
                    }
                    view(Modifier.weight(1f).fillMaxWidth())
                    if (isLoading) LoadingReadings(isVertical = false)
                    else ReadingRows(allReadings, reading)
                    dial(false)
                    // Keeps its place, so the picture doesn't jump.
                    Column(
                        Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp)
                            .heightIn(min = 142.dp)
                    ) {
                        if (isLost) {
                            LostCard(onRetry)
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    beside(RemoteSetting.BURST)
                                }
                                shutter()
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    beside(RemoteSetting.TIMER)
                                }
                            }
                            Hint(remote, press, Modifier.padding(top = 12.dp))
                        }
                    }
                }
            }
        }
    }
}

/** The shutter is in the middle, because there's as much space above it as below. */
@Composable
private fun ShutterColumn(
    beside: @Composable (RemoteSetting) -> Unit,
    shutter: @Composable () -> Unit,
    hint: @Composable () -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    val sideHeight = 38.dp + 20.dp * fontScale
    val hintHeight = tallestHint(HINT_WIDTH)
    Box(
        Modifier.padding(top = hintHeight, bottom = 28.dp).height(sideHeight),
        contentAlignment = Alignment.BottomCenter,
    ) {
        beside(RemoteSetting.TIMER)
    }
    shutter()
    Box(
        Modifier.padding(top = 28.dp).height(sideHeight),
        contentAlignment = Alignment.TopCenter,
    ) {
        beside(RemoteSetting.BURST)
    }
    Box(Modifier.height(hintHeight)) { hint() }
}

/** What a double tap on a value sets, so that nobody has to turn a long dial all the way back. */
private fun usualValue(setting: RemoteSetting, status: RemoteStatus): SettingChange? =
    when (setting) {
        RemoteSetting.EXPOSURE -> SettingChange.Exposure(0)
        RemoteSetting.ISO ->
            SettingChange.Iso(RemoteStatus.AUTO_ISO).takeIf { it.value in status.isoChoices }
        else -> null
    }

/** How long the camera may leave out a setting before it counts as not changeable. */
private val GAP = 2.seconds

private val HINT_WIDTH = 108.dp

/** Reserved from the start, so that the shutter doesn't move under the finger. */
@Composable
private fun tallestHint(width: Dp): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodySmall
    val hints =
        listOf(
            R.string.hint_release,
            R.string.hint_cancel,
            R.string.hint_stop,
            R.string.taking_photo,
        )
    return with(LocalDensity.current) {
        val space = Constraints(maxWidth = width.roundToPx())
        hints
            .map { measurer.measure(stringResource(it), style, constraints = space).size.height }
            .max()
            .toDp()
    }
}

/** On a dark background, whatever the phone's theme is. */
@Composable
private fun LightStatusBarIcons() {
    // The next screen needs its own colors while this one still fades out.
    if (LocalIsLeaving.current) return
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
private fun LeaveButton(onLeave: () -> Unit) =
    IconButton(onLeave) {
        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.leave))
    }

/** Lies over the bottom of the picture, so that the picture stays where it is. */
@Composable
private fun BoxScope.Panel(color: Color, content: @Composable () -> Unit) =
    Surface(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp).announced(),
        shape = CardShape,
        color = color,
        contentColor = Color.White,
    ) {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) { content() }
    }

/** Takes the place of the controls, which don't work now. */
@Composable
private fun LostCard(onRetry: () -> Unit) =
    Surface(
        Modifier.fillMaxWidth().announced(),
        shape = CardShape,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = Color.White,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                stringResource(R.string.problem_lost_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(R.string.lost_remote), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Button(onRetry) { Text(stringResource(R.string.connect_again)) }
        }
    }

/** What letting go of the shutter does, or what's going on. Nothing most of the time. */
@Composable
private fun Hint(remote: Remote, press: Press, modifier: Modifier = Modifier) {
    val text =
        when {
            remote.isBursting -> R.string.hint_stop
            remote.isShooting && remote.isBurst -> null
            remote.isShooting -> if (remote.countdown == null) R.string.taking_photo else null
            remote.isBlocked -> null
            press == Press.AWAY -> R.string.hint_cancel
            remote.isFocusHeld -> R.string.hint_release
            else -> null
        }
    Text(
        text?.let { stringResource(it) }.orEmpty(),
        modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}
