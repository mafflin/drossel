package app.drossel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One value of the strip. */
@Composable
fun DialStop(
    strip: DialStrip,
    values: DialValues,
    index: Int,
    enabled: Boolean,
    isVertical: Boolean,
    spacing: Dp,
) {
    val hasText = values.ruler == null || index in values.ruler.labels
    val hasChosen = values.current >= 0 || strip.dial.isMoving
    val size =
        if (isVertical) {
            Modifier.height(spacing).fillMaxWidth()
        } else {
            Modifier.width(spacing).fillMaxHeight()
        }
    Stop(
        values.texts[index].takeIf { hasText },
        isChosen = hasChosen && index == strip.middle,
        isVertical,
        size.clickable(interactionSource = null, indication = null, enabled = enabled) {
            strip.dial.isMoving = false
            strip.choose(index)
        },
    )
}

@Composable
private fun Stop(text: String?, isChosen: Boolean, isVertical: Boolean, modifier: Modifier) {
    // Without a text, it's one of the short lines of a ruler.
    val length = if (text == null) SHORT_LINE else LONG_LINE
    val alpha = if (text == null) SHORT_LINE_ALPHA else LONG_LINE_ALPHA
    val line = Modifier.background(Color.White.copy(alpha = alpha))
    if (isVertical) {
        Row(
            modifier.padding(end = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StopText(text.orEmpty(), isChosen)
            Box(Modifier.size(length, LINE_THICKNESS).then(line))
        }
    } else {
        Column(
            modifier.padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            StopText(text.orEmpty(), isChosen)
            Box(Modifier.size(LINE_THICKNESS, length).then(line))
        }
    }
}

/** Takes no space if it's empty. */
@Composable
private fun StopText(text: String, isChosen: Boolean) {
    if (text.isEmpty()) {
        Spacer(Modifier)
        return
    }
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    Text(
        text,
        Modifier.wrapContentSize(unbounded = true), // On a ruler, it's wider than its stop.
        style = if (isChosen) typography.titleMedium else typography.bodyMedium,
        color = if (isChosen) colors.primary else colors.onSurfaceVariant,
        softWrap = false,
        maxLines = 1,
    )
}

private val SHORT_LINE = 7.dp
private val LONG_LINE = 12.dp
private val LINE_THICKNESS = 1.dp
private const val SHORT_LINE_ALPHA = 0.35f
private const val LONG_LINE_ALPHA = 0.5f
