package app.drossel.ui

import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.drossel.R
import app.drossel.RemoteSetting
import drossel.camera.ExposureMode
import drossel.camera.RemoteStatus

/** Among the widest values. Not the current ones, because the rows would jump when they change. */
private const val WIDE_VALUE = "1/8000"
private val VALUE_GAP = 4.dp
val READING_MIN_HEIGHT = 52.dp

private const val DOUBLE_TAP_MS = 350L

private val ICON_SIZE = 24.dp
private val SIGN_SIZE = 14.dp
private val SIGN_LINE_HEIGHT = 20.dp
private val BUTTON_CORNER = 12.dp
private const val DISABLED_ALPHA = 0.6f

/** Longer modes only fit in small letters if there's little room. */
private const val LARGE_MODE_LENGTH = 2

/** One row, or two for large text. */
@Composable
fun ReadingRows(readings: List<Reading>, reading: @Composable (Reading, Modifier) -> Unit) =
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 10.dp)) {
        val count = readings.size.coerceAtLeast(1)
        val isOneRow = maxWidth / count >= wideValueWidth() + VALUE_GAP
        val perRow = if (isOneRow) count else (count + 1) / 2
        Column {
            for (rowReadings in readings.chunked(perRow)) ReadingRow(rowReadings, reading)
        }
    }

@Composable
private fun wideValueWidth(): Dp {
    val layout = rememberTextMeasurer().measure(WIDE_VALUE, MaterialTheme.typography.bodyLarge)
    return with(LocalDensity.current) { layout.size.width.toDp() }
}

@Composable
private fun ReadingRow(readings: List<Reading>, reading: @Composable (Reading, Modifier) -> Unit) =
    Row {
        for (shown in readings) {
            reading(shown, Modifier.weight(1f).heightIn(min = READING_MIN_HEIGHT))
        }
    }

/** Takes as much space as one row or column of values. */
@Composable
fun LoadingReadings(isVertical: Boolean) {
    if (isVertical) {
        Column(
            Modifier.fillMaxWidth().announced(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LoadingSignAndText()
        }
    } else {
        Row(
            Modifier.fillMaxWidth()
                .padding(top = 10.dp)
                .heightIn(min = READING_MIN_HEIGHT)
                .announced(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LoadingSignAndText()
        }
    }
}

@Composable
private fun LoadingSignAndText() {
    CircularProgressIndicator(
        Modifier.size(SMALL_SPINNER_SIZE),
        color = Color.White,
        strokeWidth = SPINNER_STROKE,
        trackColor = RemoteColors.track,
    )
    Text(
        stringResource(R.string.loading_settings),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
    )
}

@Composable
fun FixedReading(reading: Reading, modifier: Modifier) {
    val label = stringResource(reading.setting.label)
    ReadingText(
        reading,
        reading.value,
        reading.icon,
        MaterialTheme.colorScheme.onSurfaceVariant,
        modifier.clearAndSetSemantics {
            contentDescription = label
            stateDescription = reading.fullValue
        },
    )
}

@Composable
fun ReadingButton(
    reading: Reading,
    /** The value that the dial is passing. */
    preview: String?,
    /** Null if the icon stays the same. */
    @DrawableRes previewIcon: Int?,
    isOpen: Boolean,
    enabled: Boolean,
    /** For a double tap. */
    onReset: (() -> Unit)?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val label = stringResource(reading.setting.label)
    val resetLabel =
        stringResource(if (reading.setting == RemoteSetting.ISO) R.string.auto else R.string.reset)
    ReadingText(
        reading,
        preview ?: reading.value,
        previewIcon ?: reading.icon,
        color = if (isOpen) MaterialTheme.colorScheme.primary else Color.White,
        // Readable while disabled, because the photo is taken with it.
        modifier
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(RoundedCornerShape(BUTTON_CORNER))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                stateDescription = reading.fullValue
                // Screen readers use the double tap for something else.
                if (onReset != null && enabled) {
                    customActions = listOf(resetAction(resetLabel, onReset))
                }
            },
    )
}

private fun resetAction(label: String, onReset: () -> Unit) =
    CustomAccessibilityAction(label) {
        onReset()
        true
    }

@Composable
private fun ReadingText(
    reading: Reading,
    value: String,
    @DrawableRes icon: Int?,
    color: Color,
    modifier: Modifier,
) =
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        if (icon != null) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                Modifier.size(ICON_SIZE),
                tint = color,
            )
        } else {
            ReadingSign(reading.sign, color)
        }
        Text(
            value,
            color = color,
            style = MaterialTheme.typography.bodyLarge,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
            maxLines = 1,
        )
    }

/** Like the icons, it doesn't grow with the text. */
@Composable
private fun ReadingSign(@StringRes sign: Int, color: Color) {
    val density = LocalDensity.current
    val size = with(density) { SIGN_SIZE.toSp() }
    val height = with(density) { SIGN_LINE_HEIGHT.toSp() }
    Box(Modifier.height(ICON_SIZE), contentAlignment = Alignment.Center) {
        Text(
            stringResource(sign),
            Modifier.clearAndSetSemantics {},
            color = color,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = size, lineHeight = height),
            maxLines = 1,
        )
    }
}

/** Can only be changed on the camera. */
@Composable
fun ModeText(status: RemoteStatus?, isNarrow: Boolean, modifier: Modifier = Modifier) {
    val sonyName = status?.exposureMode ?: return
    val mode = ExposureMode.of(sonyName)
    val text = if (mode == null) sonyName else stringResource(shortName(mode))
    val isSmall = isNarrow && text.length > LARGE_MODE_LENGTH
    val label = stringResource(R.string.exposure_mode)
    val typography = MaterialTheme.typography
    Text(
        text,
        modifier.clearAndSetSemantics {
            contentDescription = label
            stateDescription = text
        },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = if (isSmall) typography.bodyMedium else typography.titleLarge,
        overflow = TextOverflow.Ellipsis,
        softWrap = false,
        maxLines = 1,
    )
}

/** Like on the camera's mode dial. */
@StringRes
private fun shortName(mode: ExposureMode): Int =
    when (mode) {
        ExposureMode.PROGRAM -> R.string.mode_program
        ExposureMode.APERTURE -> R.string.mode_aperture
        ExposureMode.SHUTTER -> R.string.mode_shutter
        ExposureMode.MANUAL -> R.string.mode_manual
        ExposureMode.INTELLIGENT_AUTO -> R.string.auto
        ExposureMode.SUPERIOR_AUTO -> R.string.mode_superior_auto
    }

/** Recognises double taps. */
class LastTap {
    private var setting: RemoteSetting? = null
    private var time = 0L

    fun isSecond(tapped: RemoteSetting): Boolean {
        val now = SystemClock.uptimeMillis()
        val isSecond = tapped == setting && now - time < DOUBLE_TAP_MS
        setting = tapped
        time = now
        return isSecond
    }
}
