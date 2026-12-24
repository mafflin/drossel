package app.drossel.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.drossel.PhotoResult
import app.drossel.Problem
import app.drossel.R
import app.drossel.Remote
import drossel.camera.ExposureCompensation
import drossel.camera.Focus
import drossel.camera.RemoteStatus
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

class RemoteActions(
    /** The live view only runs while the screen is visible. */
    val setWatched: (Boolean) -> Unit,
    val shoot: () -> Unit,
    val holdFocus: () -> Unit,
    val releaseFocus: () -> Unit,
    val setSelfTimer: (seconds: Int) -> Unit,
    val setExposureCompensation: (step: Int) -> Unit,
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
    Scaffold(topBar = { TopBar(remote.camera.name, actions.leave) }) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            Connecting(remote.step, R.string.step_live, remote.problem, R.string.keep_remote_open) {
                remote.problem?.let { ProblemCard(it, remote.camera, CameraMode.REMOTE, folderName = "", problemActions) }
            }
        }
    }
}

private enum class Drawer {
    TIMER, EXPOSURE;

    /** While the camera is busy, it offers less. That's no reason to close it. */
    fun isOffered(status: RemoteStatus?): Boolean = when (this) {
        TIMER -> status?.selfTimer != null && (status.canSetSelfTimer || !status.isIdle)
        EXPOSURE -> status?.exposureCompensation != null && (status.canSetExposureCompensation || !status.isIdle)
    }
}

@Composable
private fun LiveScreen(remote: Remote, pictures: StateFlow<ByteArray?>, onRetry: () -> Unit, actions: RemoteActions) {
    LightStatusBarIcons()
    var drawer by rememberSaveable { mutableStateOf<Drawer?>(null) }
    var press by remember { mutableStateOf(Press.NONE) }
    // While it's busy, a camera offers less. That's not worth redrawing the screen for.
    var canFocus by remember { mutableStateOf(remote.status?.canFocus == true) }
    LaunchedEffect(remote.status, remote.canShoot, remote.isFocusHeld) {
        val status = remote.status ?: return@LaunchedEffect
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
            if (remote.problem == null) Message(remote, pictures)
            when {
                openDrawer != null -> Panel(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.93f)) {
                    when (openDrawer) {
                        Drawer.TIMER -> TimerChoices(remote.status) {
                            actions.setSelfTimer(it)
                            drawer = null
                        }
                        Drawer.EXPOSURE -> ExposureSlider(remote.status, actions.setExposureCompensation)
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
        Settings(remote.status, openDrawer, isLocked) { drawer = if (drawer == it) null else it }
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
                        for ((label, value) in readings(remote.status)) Reading(label, value)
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
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        for ((label, value) in readings(remote.status)) Reading(label, value)
                    }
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

private suspend fun decode(jpeg: ByteArray): ImageBitmap? =
    withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.asImageBitmap() }

private const val PICTURE_SHAPE = 640f / 424

@Composable
private fun LivePicture(remote: Remote, pictures: StateFlow<ByteArray?>, onTap: () -> Unit) = Box(
    Modifier.aspectRatio(PICTURE_SHAPE).background(Color(0xFF111111)).pointerInput(Unit) { detectTapGestures { onTap() } },
    contentAlignment = Alignment.Center,
) {
    val image by produceState<ImageBitmap?>(null, pictures) {
        // Skips pictures if the phone can't keep up.
        pictures.collect { picture -> if (picture != null) decode(picture)?.let { value = it } }
    }
    val label = stringResource(R.string.live_view)
    image?.let {
        Image(
            it,
            contentDescription = label,
            Modifier.fillMaxSize().alpha(if (remote.problem == null) 1f else 0.35f),
            contentScale = ContentScale.Fit,
        )
    }

    val isExposing = remote.isShooting && remote.countdown == null
    val blink = remember { Animatable(0f) }
    LaunchedEffect(isExposing) {
        if (isExposing) blink.animateTo(1f, tween(70))
        blink.animateTo(0f, tween(150))
    }
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = blink.value) })

    remote.countdown?.let { Text("$it", fontSize = 110.sp, fontWeight = FontWeight.Light) }
}

/** How the focus or the photo went, or why there's no picture. */
@Composable
private fun BoxScope.Message(remote: Remote, pictures: StateFlow<ByteArray?>) {
    val picture by pictures.collectAsStateWithLifecycle()
    val isLate by produceState(false, picture) {
        value = false
        delay(LATE_MS)
        value = true
    }
    val focus = remote.status?.focus.takeIf { remote.isFocusHeld }
    val (text, color) = when {
        remote.result == PhotoResult.TAKEN -> R.string.photo_taken to Good
        remote.result == PhotoResult.NO_FOCUS -> R.string.no_focus to Bad
        remote.result == PhotoResult.DECLINED -> R.string.no_photo to Bad
        isLate && !remote.isShooting -> R.string.waiting_for_picture to Color.White
        focus == Focus.FOCUSED -> R.string.focused to Good
        focus == Focus.FAILED -> R.string.cannot_focus to Bad
        focus != null -> R.string.focusing to Color.White
        else -> return
    }
    Row(
        Modifier.align(Alignment.TopCenter).abovePicture().padding(10.dp)
            .background(Color.Black.copy(alpha = 0.7f), CircleShape)
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Just above the picture in the middle of this space, or on its upper edge if there's no room. */
private fun Modifier.abovePicture() = layout { content, space ->
    val message = content.measure(space.copy(minWidth = 0, minHeight = 0))
    val picture = minOf(space.maxHeight.toFloat(), space.maxWidth / PICTURE_SHAPE)
    val room = ((space.maxHeight - picture) / 2).roundToInt()
    layout(message.width, message.height) {
        message.place(0, if (room >= message.height) room - message.height else room)
    }
}

private val Good = Color(0xFF7EE095)
private val Bad = Color(0xFFFFB4AB)
private const val LATE_MS = 1_000L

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

@Composable
private fun timerText(seconds: Int) = if (seconds == 0) stringResource(R.string.off) else stringResource(R.string.seconds, seconds)

/** The buttons for what this camera can change. */
@Composable
private fun Settings(status: RemoteStatus?, open: Drawer?, isLocked: Boolean, onToggle: (Drawer) -> Unit) = FlowRow(
    Modifier.fillMaxWidth().padding(bottom = 14.dp).heightIn(min = 48.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    val timer = status?.selfTimer
    if (timer != null && status.selfTimerChoices.isNotEmpty()) {
        SettingButton(
            R.drawable.ic_timer, R.string.self_timer, timerText(timer),
            isOpen = open == Drawer.TIMER,
            enabled = !isLocked && status.canSetSelfTimer,
        ) { onToggle(Drawer.TIMER) }
    }
    val exposure = status?.exposureCompensation
    if (exposure != null) {
        SettingButton(
            R.drawable.ic_exposure, R.string.exposure_compensation, exposure.text(),
            isOpen = open == Drawer.EXPOSURE,
            enabled = !isLocked && status.canSetExposureCompensation,
        ) { onToggle(Drawer.EXPOSURE) }
    }
}

@Composable
private fun SettingButton(icon: Int, label: Int, value: String, isOpen: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val name = stringResource(label)
    Button(
        onClick,
        Modifier.heightIn(min = 48.dp).semantics { contentDescription = name },
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isOpen) colors.primary else colors.secondaryContainer,
            contentColor = if (isOpen) colors.onPrimary else colors.onSecondaryContainer,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(24.dp))
        Spacer(Modifier.width(6.dp))
        Text(value, maxLines = 1)
    }
}

@Composable
private fun TimerChoices(status: RemoteStatus?, onChoose: (Int) -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val colors = MaterialTheme.colorScheme
        for (seconds in status?.selfTimerChoices.orEmpty()) {
            val isChosen = seconds == status?.selfTimer
            Button(
                { onChoose(seconds) },
                Modifier.weight(1f).heightIn(min = 48.dp).semantics { selected = isChosen },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isChosen) colors.primary else colors.surfaceContainerHighest,
                    contentColor = if (isChosen) colors.onPrimary else colors.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 4.dp),
            ) { Text(timerText(seconds), maxLines = 1) }
        }
    }

@Composable
private fun ExposureSlider(status: RemoteStatus?, onChange: (Int) -> Unit) {
    val exposure = status?.exposureCompensation ?: return
    // Only tells the camera once the finger is up. Until the new value arrives here, this is it.
    var dragged by remember { mutableStateOf<Int?>(null) }
    var isDragging by remember { mutableStateOf(false) }
    LaunchedEffect(exposure) { if (!isDragging) dragged = null }
    val shown = exposure.copy(step = dragged ?: exposure.step)
    val slider = remember(exposure.steps) {
        SliderState(
            value = exposure.step.toFloat(),
            steps = (exposure.steps.last - exposure.steps.first - 1).coerceAtLeast(0),
            exposure.steps.first.toFloat()..exposure.steps.last.toFloat(),
        )
    }
    LaunchedEffect(slider, shown.step) { slider.value = shown.step.toFloat() }
    val name = stringResource(R.string.exposure_compensation)
    val text = shown.text()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Slider(
            slider,
            onValueChange = {
                slider.value = it
                dragged = it.roundToInt()
                isDragging = true
            },
            modifier = Modifier.weight(1f).semantics {
                contentDescription = name
                stateDescription = text
            },
            onValueChangeFinished = {
                isDragging = false
                dragged?.let(onChange)
            },
            // A mark for each of up to 31 values would only be noise.
            colors = SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
        )
        Text(text, Modifier.widthIn(min = 52.dp), textAlign = TextAlign.Center)
        TextButton({
            dragged = null
            onChange(0)
        }) { Text(stringResource(R.string.reset)) }
    }
}

/** For example −1⅓, like on the camera. */
fun ExposureCompensation.text(): String {
    if (step == 0) return "0"
    val whole = abs(step) / stepsPerStop
    val part = when (abs(step) % stepsPerStop * 6 / stepsPerStop) {
        2 -> "⅓"
        3 -> "½"
        4 -> "⅔"
        else -> ""
    }
    return (if (step > 0) "+" else "−") + (if (whole > 0) "$whole" else "") + part
}

@Composable
private fun Reading(label: String, value: String) = Column(
    Modifier.semantics(mergeDescendants = true) {},
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(value, style = MaterialTheme.typography.bodyLarge)
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Label and value of what can only be changed on the camera. */
@Composable
private fun readings(status: RemoteStatus?): List<Pair<String, String>> {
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
    return listOf(
        R.string.exposure_mode to mode,
        R.string.aperture to status?.aperture?.let { stringResource(R.string.aperture_value, it) },
        R.string.shutter_speed to status?.shutterSpeed,
        R.string.iso to status?.iso?.let { if (it == "AUTO") auto else it },
    ).mapNotNull { (label, value) -> value?.let { stringResource(label) to it } }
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
