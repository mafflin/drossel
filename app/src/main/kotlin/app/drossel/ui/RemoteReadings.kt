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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.drossel.R
import app.drossel.RemoteSetting
import drossel.camera.ExposureMode
import drossel.camera.RemoteStatus
import drossel.camera.WhiteBalance

/** One of the camera's values. */
class Reading(
    val setting: RemoteSetting,
    val value: String,
    /** For screen readers, because [value] may be shortened. */
    val fullValue: String,
    /** If null, there's no fitting one, and [sign] is shown instead. */
    @DrawableRes val icon: Int?,
    @StringRes val sign: Int,
) {
    /** Whether it's next to the shutter. */
    val isBeside
        get() = setting == RemoteSetting.TIMER || setting == RemoteSetting.BURST
}

fun changeableSettings(status: RemoteStatus?): Set<RemoteSetting> =
    RemoteSetting.entries.filterTo(mutableSetOf()) { status != null && it.canSet(status) }

/** One row, or two if the text is too large for that. */
@Composable
fun ReadingRows(readings: List<Reading>, reading: @Composable (Reading, Modifier) -> Unit) =
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 10.dp)) {
        val count = readings.size.coerceAtLeast(1)
        val isOneRow = maxWidth / count >= 62.dp * LocalDensity.current.fontScale
        Column {
            for (row in readings.chunked(if (isOneRow) count else (count + 1) / 2)) {
                Row { for (one in row) reading(one, Modifier.weight(1f).heightIn(min = 52.dp)) }
            }
        }
    }

/** Takes the place of the values, and as much space as one row or column of them. */
@Composable
fun LoadingReadings(isVertical: Boolean) {
    val content: @Composable () -> Unit = {
        CircularProgressIndicator(
            Modifier.size(20.dp),
            color = Color.White,
            strokeWidth = 3.dp,
            trackColor = RemoteColors.track,
        )
        Text(
            stringResource(R.string.loading_settings),
            color = MaterialTheme.colorScheme.outline,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
    if (isVertical)
        Column(
            Modifier.fillMaxWidth().announced(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            content()
        }
    else
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 52.dp).announced(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
}

@Composable
fun FixedReading(reading: Reading, modifier: Modifier) {
    val label = stringResource(reading.setting.label)
    ReadingText(
        reading,
        reading.value,
        reading.icon,
        MaterialTheme.colorScheme.outline,
        modifier.clearAndSetSemantics {
            contentDescription = label
            stateDescription = reading.fullValue
        },
    )
}

@Composable
fun ReadingButton(
    reading: Reading,
    /** What the dial is passing at the moment. */
    preview: String?,
    /** Null if the icon stays the same. */
    @DrawableRes previewIcon: Int?,
    isOpen: Boolean,
    enabled: Boolean,
    /** What a double tap does. */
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
        // Still readable while it's disabled, because it's also what the photo is taken with.
        modifier
            .alpha(if (enabled) 1f else 0.6f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                stateDescription = reading.fullValue
                // Screen readers use the double tap for something else.
                if (onReset != null && enabled) {
                    customActions =
                        listOf(
                            CustomAccessibilityAction(resetLabel) {
                                onReset()
                                true
                            }
                        )
                }
            },
    )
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
        val typography = MaterialTheme.typography
        if (icon != null) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                // As large as the one on the other side of the shutter.
                Modifier.size(if (reading.isBeside) 28.dp else 24.dp),
                tint = color,
            )
        } else {
            // Like the icons, it doesn't grow with the text.
            val [size, height] = with(LocalDensity.current) { 14.dp.toSp() to 20.dp.toSp() }
            Box(Modifier.height(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(reading.sign),
                    Modifier.clearAndSetSemantics {},
                    color = color,
                    fontWeight = FontWeight.Bold,
                    style = typography.labelLarge.copy(fontSize = size, lineHeight = height),
                    maxLines = 1,
                )
            }
        }
        Text(
            value,
            color = color,
            style = if (reading.isBeside) typography.bodySmall else typography.bodyLarge,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
            maxLines = 1,
        )
    }

/** Null if the camera doesn't say. */
@Composable
fun readingOf(setting: RemoteSetting, status: RemoteStatus?): Reading? {
    val value = status?.let { valueText(setting, it) } ?: return null
    val icon =
        when (setting) {
            RemoteSetting.WHITE_BALANCE ->
                status.whiteBalance?.let(WhiteBalance::of)?.let(::whiteBalanceIcon)
            RemoteSetting.SHUTTER_SPEED -> R.drawable.ic_shutter_speed
            RemoteSetting.APERTURE -> R.drawable.ic_aperture
            RemoteSetting.EXPOSURE -> R.drawable.ic_exposure
            // Google's icon for it is the same as for the exposure.
            RemoteSetting.ISO -> null
            RemoteSetting.TIMER -> R.drawable.ic_timer
            RemoteSetting.BURST ->
                if (status.isBurst == true) R.drawable.ic_burst else R.drawable.ic_single
        }
    val sign = if (setting == RemoteSetting.WHITE_BALANCE) R.string.wb else setting.label
    return Reading(setting, value, fullValueText(setting, status).orEmpty(), icon, sign)
}

/** What's in the row, in that order. */
@Composable
fun readings(status: RemoteStatus?): List<Reading> =
    (RemoteSetting.entries - RemoteSetting.TIMER - RemoteSetting.BURST).mapNotNull {
        readingOf(it, status)
    }

@DrawableRes
fun whiteBalanceIcon(value: WhiteBalance): Int =
    when (value) {
        WhiteBalance.AUTO -> R.drawable.ic_wb_auto
        WhiteBalance.DAYLIGHT -> R.drawable.ic_wb_daylight
        WhiteBalance.SHADE -> R.drawable.ic_wb_shade
        WhiteBalance.CLOUDY -> R.drawable.ic_wb_cloudy
        WhiteBalance.INCANDESCENT -> R.drawable.ic_wb_incandescent
        WhiteBalance.FLUORESCENT_WARM_WHITE,
        WhiteBalance.FLUORESCENT_COOL_WHITE,
        WhiteBalance.FLUORESCENT_DAY_WHITE,
        WhiteBalance.FLUORESCENT_DAYLIGHT -> R.drawable.ic_wb_fluorescent
        WhiteBalance.FLASH -> R.drawable.ic_wb_flash
    }

/** The exposure mode, which only the camera can change. */
@Composable
fun ModeText(status: RemoteStatus?, isNarrow: Boolean, modifier: Modifier = Modifier) {
    val auto = stringResource(R.string.auto)
    val text =
        when (status?.exposureMode?.let(ExposureMode::of)) {
            ExposureMode.PROGRAM -> "P"
            ExposureMode.APERTURE -> "A"
            ExposureMode.SHUTTER -> "S"
            ExposureMode.MANUAL -> "M"
            ExposureMode.INTELLIGENT_AUTO -> auto
            ExposureMode.SUPERIOR_AUTO -> "$auto+"
            null -> status?.exposureMode ?: return
        }
    val label = stringResource(R.string.exposure_mode)
    val typography = MaterialTheme.typography
    Text(
        text,
        modifier.clearAndSetSemantics {
            contentDescription = label
            stateDescription = text
        },
        color = MaterialTheme.colorScheme.outline,
        style = if (isNarrow && text.length > 2) typography.bodyMedium else typography.titleLarge,
        overflow = TextOverflow.Ellipsis,
        softWrap = false,
        maxLines = 1,
    )
}

/** Recognises a double tap. */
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

private const val DOUBLE_TAP_MS = 350L
