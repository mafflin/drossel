package app.drossel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** The height, or the width if [isVertical]. Leaves room for large text. */
@Composable
fun dialThickness(isVertical: Boolean): Dp {
    val fontScale = LocalDensity.current.fontScale
    return if (isVertical) {
        LINES_WIDTH + TEXT_WIDTH * fontScale.coerceAtLeast(1f)
    } else {
        LINES_HEIGHT + TEXT_HEIGHT * fontScale
    }
}

private val LINES_WIDTH = 34.dp
private val LINES_HEIGHT = 40.dp

/** With the usual text size. */
private val TEXT_WIDTH = 58.dp
private val TEXT_HEIGHT = 24.dp

/**
 * Chooses the value under the mark when the strip stops. If it's vertical, the first value is at
 * the bottom.
 */
@Composable
fun ValueDial(
    state: DialState,
    name: String,
    values: DialValues,
    /** For screen readers, because the current value may not be in the list. */
    currentText: String,
    enabled: Boolean,
    isVertical: Boolean,
    /** Whether [values] are still the right ones when the dial goes away. */
    isCurrent: () -> Boolean,
) {
    val stop = stopSpacing(values.ruler, isVertical)
    val strip = rememberDialStrip(state, values, stop)
    NoticeTouches(strip)
    ChooseWhenStopped(strip)
    FollowCamera(strip, values.current)
    ReportMiddle(strip)
    StopOnRequest(strip, isCurrent)

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .dialSemantics(name, currentText, values, enabled)
    ) {
        val length = if (isVertical) maxHeight else maxWidth
        val side = ((length - stop) / 2).coerceAtLeast(0.dp)
        val fling = rememberDialFling(strip.list, hasRuler = values.ruler != null)
        val stops: LazyListScope.() -> Unit = {
            items(values.texts.size) { index ->
                DialStop(strip, values, index, enabled, isVertical, stop)
            }
        }
        if (isVertical) {
            VerticalStrip(strip.list, side, fling, enabled, stops)
        } else {
            HorizontalStrip(strip.list, side, fling, enabled, stops)
        }
    }
}

/** The distance between two values. */
@Composable
private fun stopSpacing(ruler: Ruler?, isVertical: Boolean): Dp {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val labelSpacing = if (isVertical) LABEL_SPACING_VERTICAL else LABEL_SPACING
    val valueSpacing = if (isVertical) VALUE_SPACING_VERTICAL else VALUE_SPACING
    val spacing = if (ruler != null) labelSpacing / ruler.gap else valueSpacing
    return spacing * fontScale
}

/** The first and last value, which Compose doesn't count as steps. */
private const val ENDS = 2

private fun Modifier.dialSemantics(
    name: String,
    currentText: String,
    values: DialValues,
    enabled: Boolean,
) = clearAndSetSemantics {
    val texts = values.texts
    contentDescription = name
    stateDescription = currentText
    progressBarRangeInfo =
        ProgressBarRangeInfo(
            values.current.coerceAtLeast(0).toFloat(),
            0f..texts.lastIndex.toFloat(),
            steps = (texts.size - ENDS).coerceAtLeast(0),
        )
    if (!enabled) disabled()
    setProgress { target ->
        val index = target.roundToInt().coerceIn(texts.indices)
        val isNew = enabled && index != values.current
        if (isNew) values.choose(index)
        isNew
    }
}

@Composable
private fun rememberDialFling(list: LazyListState, hasRuler: Boolean): FlingBehavior {
    val snap = rememberSnapFlingBehavior(list, SnapPosition.Center)
    // Otherwise one swipe would roll across a whole ruler.
    return remember(snap, hasRuler) { if (hasRuler) Slower(snap) else snap }
}

@Composable
private fun BoxScope.VerticalStrip(
    list: LazyListState,
    side: Dp,
    fling: FlingBehavior,
    enabled: Boolean,
    stops: LazyListScope.() -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize().fadeEnds(isVertical = true),
        state = list,
        contentPadding = PaddingValues(vertical = side),
        reverseLayout = true,
        flingBehavior = fling,
        userScrollEnabled = enabled,
        content = stops,
    )
    Box(
        Modifier.align(Alignment.CenterEnd)
            .padding(end = 6.dp)
            .size(MARK_LENGTH, MARK_THICKNESS)
            .background(MaterialTheme.colorScheme.primary, CircleShape)
    )
}

@Composable
private fun BoxScope.HorizontalStrip(
    list: LazyListState,
    side: Dp,
    fling: FlingBehavior,
    enabled: Boolean,
    stops: LazyListScope.() -> Unit,
) {
    LazyRow(
        Modifier.fillMaxSize().fadeEnds(isVertical = false),
        state = list,
        contentPadding = PaddingValues(horizontal = side),
        flingBehavior = fling,
        userScrollEnabled = enabled,
        content = stops,
    )
    Box(
        Modifier.align(Alignment.BottomCenter)
            .padding(bottom = 6.dp)
            .size(MARK_THICKNESS, MARK_LENGTH)
            .background(MaterialTheme.colorScheme.primary, CircleShape)
    )
}

/** Shows that there's more at both ends. */
private fun Modifier.fadeEnds(isVertical: Boolean) =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        val fade =
            arrayOf(
                0f to Color.Transparent,
                FADED_PART to Color.Black,
                1f - FADED_PART to Color.Black,
                1f to Color.Transparent,
            )
        drawRect(
            if (isVertical) Brush.verticalGradient(*fade) else Brush.horizontalGradient(*fade),
            blendMode = BlendMode.DstIn,
        )
    }

private class Slower(private val usual: FlingBehavior) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float =
        with(usual) { performFling(initialVelocity / SLOWDOWN) }
}

private const val SLOWDOWN = 2

/** Between the numbers of a ruler. */
private val LABEL_SPACING = 60.dp
private val LABEL_SPACING_VERTICAL = 48.dp

/** Without a ruler. */
private val VALUE_SPACING = 64.dp
private val VALUE_SPACING_VERTICAL = 44.dp

private val MARK_LENGTH = 20.dp
private val MARK_THICKNESS = 3.dp

/** At each end, compared to the dial's length. */
private const val FADED_PART = 0.25f
private const val DISABLED_ALPHA = 0.4f
