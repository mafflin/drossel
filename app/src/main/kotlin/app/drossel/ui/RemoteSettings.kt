package app.drossel.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.drossel.R
import drossel.camera.ExposureCompensation
import drossel.camera.RemoteStatus
import kotlin.math.abs
import kotlin.math.roundToInt

/** The settings that open over the picture. */
enum class Drawer {
    TIMER, EXPOSURE, APERTURE, SHUTTER_SPEED, ISO;

    fun canSet(status: RemoteStatus): Boolean = when (this) {
        TIMER -> status.canSetSelfTimer && status.selfTimer != null
        EXPOSURE -> status.canSetExposureCompensation && status.exposureCompensation != null
        APERTURE -> status.canSetAperture && status.apertureChoices.isNotEmpty()
        SHUTTER_SPEED -> status.canSetShutterSpeed && status.shutterSpeedChoices.isNotEmpty()
        ISO -> status.canSetIso && status.isoChoices.isNotEmpty()
    }

    /** While the camera is busy, it offers less. That's no reason to close it. */
    fun isOffered(status: RemoteStatus?): Boolean = when {
        status == null -> false
        this == TIMER && status.selfTimer == null -> false
        this == EXPOSURE && status.exposureCompensation == null -> false
        else -> canSet(status) || !status.isIdle
    }
}

@Composable
private fun timerText(seconds: Int) = if (seconds == 0) stringResource(R.string.off) else stringResource(R.string.seconds, seconds)

/** The buttons for what this camera can change. */
@Composable
fun RemoteSettings(status: RemoteStatus?, open: Drawer?, isLocked: Boolean, onToggle: (Drawer) -> Unit) = FlowRow(
    Modifier.fillMaxWidth().padding(bottom = 14.dp).heightIn(min = 48.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    val timer = status?.selfTimer
    if (timer != null && status.selfTimerChoices.isNotEmpty()) {
        SettingButton(
            R.string.self_timer, R.drawable.ic_timer, timerText(timer),
            isOpen = open == Drawer.TIMER,
            enabled = !isLocked && status.canSetSelfTimer,
        ) { onToggle(Drawer.TIMER) }
    }
    val exposure = status?.exposureCompensation
    if (exposure != null) {
        SettingButton(
            R.string.exposure_compensation, R.drawable.ic_exposure, exposure.text(),
            isOpen = open == Drawer.EXPOSURE,
            enabled = !isLocked && status.canSetExposureCompensation,
        ) { onToggle(Drawer.EXPOSURE) }
    }
}

@Composable
private fun SettingButton(
    @StringRes label: Int,
    @DrawableRes icon: Int,
    value: String,
    isOpen: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val name = stringResource(label)
    Button(
        onClick,
        Modifier.heightIn(min = 48.dp).semantics {
            contentDescription = name
            stateDescription = value
        },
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
fun TimerChoices(status: RemoteStatus?, onChoose: (Int) -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (seconds in status?.selfTimerChoices.orEmpty()) {
            Choice(timerText(seconds), seconds == status?.selfTimer, Modifier.weight(1f), padding = 4.dp) { onChoose(seconds) }
        }
    }

/** A row to swipe through, because there can be more than 50. It starts near the [current] one. */
@Composable
fun ValueChoices(choices: List<String>, current: String?, text: @Composable (String) -> String, onChoose: (String) -> Unit) {
    // Some before it stay visible, to show that there are more on that side.
    val state = rememberLazyListState((choices.indexOf(current) - 2).coerceAtLeast(0))
    LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(choices) { value ->
            Choice(text(value), value == current, Modifier.widthIn(min = 56.dp), padding = 14.dp) { onChoose(value) }
        }
    }
}

@Composable
private fun Choice(text: String, isChosen: Boolean, modifier: Modifier, padding: Dp, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick,
        modifier.heightIn(min = 48.dp).semantics { selected = isChosen },
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isChosen) colors.primary else colors.surfaceContainerHighest,
            contentColor = if (isChosen) colors.onPrimary else colors.onSurface,
        ),
        contentPadding = PaddingValues(horizontal = padding),
    ) { Text(text, maxLines = 1) }
}

@Composable
fun ExposureSlider(status: RemoteStatus?, onChange: (Int) -> Unit) {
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
