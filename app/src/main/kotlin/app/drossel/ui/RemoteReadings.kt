package app.drossel.ui

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.drossel.R
import app.drossel.RemoteSetting
import drossel.camera.ExposureMode
import drossel.camera.RemoteStatus

/** One of the camera's values. The mode has no [setting], because only the camera can change it. */
class Reading(
    val label: String,
    val name: String,
    val value: String,
    val setting: RemoteSetting? = null,
)

fun changeableSettings(status: RemoteStatus?): Set<RemoteSetting> =
    RemoteSetting.entries.filterTo(mutableSetOf()) { status != null && it.canSet(status) }

/** One row, or two if the text is too large for that. */
@Composable
fun ReadingRows(readings: List<Reading>, reading: @Composable (Reading, Modifier) -> Unit) =
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 10.dp)) {
        val isOneRow = maxWidth / READINGS >= 56.dp * LocalDensity.current.fontScale
        Column {
            for (row in readings.chunked(if (isOneRow) READINGS else READINGS / 2)) {
                Row { for (one in row) reading(one, Modifier.weight(1f).heightIn(min = 48.dp)) }
            }
        }
    }

@Composable
fun FixedReading(reading: Reading, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.outline
    ReadingText(
        reading,
        reading.value,
        color,
        color,
        modifier.semantics(mergeDescendants = true) {},
    )
}

@Composable
fun ReadingButton(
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
        modifier
            .alpha(if (enabled) 1f else 0.6f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = reading.name
                stateDescription = reading.value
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
    color: Color,
    labelColor: Color,
    modifier: Modifier,
) =
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            value,
            color = color,
            style = MaterialTheme.typography.bodyLarge,
            softWrap = false,
            maxLines = 1,
        )
        Text(
            reading.label,
            color = labelColor,
            style = MaterialTheme.typography.labelSmall,
            softWrap = false,
            maxLines = 1,
        )
    }

@Composable
fun readings(status: RemoteStatus?): List<Reading> {
    val auto = stringResource(R.string.auto)
    val mode =
        status?.exposureMode?.let {
            when (ExposureMode.of(it)) {
                ExposureMode.PROGRAM -> "P"
                ExposureMode.APERTURE -> "A"
                ExposureMode.SHUTTER -> "S"
                ExposureMode.MANUAL -> "M"
                ExposureMode.INTELLIGENT_AUTO -> auto
                ExposureMode.SUPERIOR_AUTO -> "$auto+"
                null -> it
            }
        }
    val modeLabel = stringResource(R.string.exposure_mode)
    val settings =
        RemoteSetting.entries.mapNotNull { setting ->
            val value = status?.let { valueText(setting, it) }
            value?.let {
                Reading(
                    stringResource(setting.label),
                    stringResource(setting.longName),
                    it,
                    setting,
                )
            }
        }
    return listOfNotNull(mode?.let { Reading(modeLabel, modeLabel, it) }) + settings
}

/** The mode and every setting. */
private val READINGS = 1 + RemoteSetting.entries.size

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
