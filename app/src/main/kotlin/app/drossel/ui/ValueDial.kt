package app.drossel.ui

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** What the rest of the screen needs to know about a dial that's being moved. */
@Stable
class DialState {
    /** From touching the dial until its value was passed on. */
    internal var isMoving by mutableStateOf(false)

    /** What's under the mark while it's moving. */
    var preview by mutableStateOf<Int?>(null)
        internal set

    internal var onStop: () -> Unit = {}

    /** If it's moving, stops it and chooses what's under the mark. */
    fun stop() = onStop()
}

/** How high it is, or how wide if [isVertical]. Leaves room for the text, also for a large one. */
@Composable
fun dialThickness(isVertical: Boolean): Dp {
    val fontScale = LocalDensity.current.fontScale
    return if (isVertical) 34.dp + 58.dp * fontScale.coerceAtLeast(1f)
    else 40.dp + 24.dp * fontScale
}

/**
 * A strip of [values] to swipe through. The one under the mark in the middle is chosen when the
 * strip stops. Tapping a value works too. The [current] one is -1 if it's not in the list. If it's
 * vertical, the first value is at the bottom. With a [ruler], the values are close together, so
 * that one swipe gets far.
 */
@Composable
fun ValueDial(
    state: DialState,
    name: String,
    values: List<String>,
    current: Int,
    /** For screen readers, because [current] may not be in the list. */
    currentText: String,
    enabled: Boolean,
    isVertical: Boolean,
    ruler: Ruler?,
    /** Whether [values] are still the right ones when the dial goes away. */
    isCurrent: () -> Boolean,
    onChoose: (Int) -> Unit,
) {
    val list = rememberLazyListState(current.coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val spacing =
        when {
            ruler != null -> (if (isVertical) 48.dp else 60.dp) / ruler.gap
            isVertical -> 44.dp
            else -> 64.dp
        }
    val stop = spacing * fontScale
    val stopPx = with(LocalDensity.current) { stop.toPx() }
    // The padding puts the first visible item in the middle.
    val middle by
        remember(stopPx) {
            derivedStateOf {
                val next = if (list.firstVisibleItemScrollOffset > stopPx / 2) 1 else 0
                (list.firstVisibleItemIndex + next).coerceAtMost(values.lastIndex)
            }
        }
    val latest by rememberUpdatedState(current)
    val tell by rememberUpdatedState(onChoose)
    val stillCurrent by rememberUpdatedState(isCurrent)
    val choose = { index: Int -> if (index != latest) tell(index) }

    // Set while the dial moves by itself.
    var isFollowing by remember { mutableStateOf(false) }
    val follow: suspend (suspend () -> Unit) -> Unit = { move ->
        isFollowing = true
        try {
            move()
        } finally {
            isFollowing = false
        }
    }

    LaunchedEffect(list) {
        list.interactionSource.interactions.collect {
            if (it is DragInteraction.Start) state.isMoving = true
        }
    }
    // A mouse wheel or a trackpad scrolls without dragging.
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress && !isFollowing }
            .collect { if (it) state.isMoving = true }
    }
    LaunchedEffect(list, state.isMoving) {
        if (!state.isMoving) return@LaunchedEffect
        snapshotFlow { list.isScrollInProgress }
            .collectLatest { isScrolling ->
                if (isScrolling) return@collectLatest
                delay(PAUSE) // There may be another swipe.
                choose(middle)
                delay(SETTLE_TIME) // Until the new value has arrived here.
                state.isMoving = false
            }
    }
    // Follows the camera, for example back to the old value if it declined the new one.
    LaunchedEffect(list, current, state.isMoving) {
        if (state.isMoving || current < 0) return@LaunchedEffect
        delay(SETTLE_TIME)
        if (middle != current || list.firstVisibleItemScrollOffset != 0)
            follow { list.animateScrollToItem(current) }
    }
    LaunchedEffect(list) {
        snapshotFlow { middle }
            .drop(1)
            .collect {
                if (state.isMoving)
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            }
    }
    LaunchedEffect(list) {
        snapshotFlow { if (state.isMoving) middle else null }.collect { state.preview = it }
    }
    SideEffect {
        state.onStop = {
            if (state.isMoving) {
                choose(middle)
                state.isMoving = false
                scope.launch { follow { list.stopScroll(MutatePriority.PreventUserInput) } }
            }
        }
    }
    DisposableEffect(state) {
        onDispose {
            // For example when the phone is rotated right after turning the dial.
            if (state.isMoving && stillCurrent()) choose(middle)
            state.isMoving = false
            state.preview = null
            state.onStop = {}
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().alpha(if (enabled) 1f else 0.4f).clearAndSetSemantics {
            contentDescription = name
            stateDescription = currentText
            progressBarRangeInfo =
                ProgressBarRangeInfo(
                    current.coerceAtLeast(0).toFloat(),
                    0f..values.lastIndex.toFloat(),
                    steps = (values.size - 2).coerceAtLeast(0),
                )
            if (!enabled) disabled()
            setProgress { target ->
                val index = target.roundToInt().coerceIn(values.indices)
                val isNew = enabled && index != latest
                if (isNew) tell(index)
                isNew
            }
        }
    ) {
        val side = (((if (isVertical) maxHeight else maxWidth) - stop) / 2).coerceAtLeast(0.dp)
        val snap = rememberSnapFlingBehavior(list, SnapPosition.Center)
        // Otherwise an ordinary swipe would roll from one end of a ruler to the other.
        val fling = remember(snap, ruler != null) { if (ruler == null) snap else Slower(snap) }
        val stopSize =
            if (isVertical) Modifier.height(stop).fillMaxWidth()
            else Modifier.width(stop).fillMaxHeight()
        val stops: LazyListScope.() -> Unit = {
            items(values.size) { index ->
                Stop(
                    values[index].takeIf { ruler == null || index in ruler.labels },
                    isChosen = index == middle && (current >= 0 || state.isMoving),
                    isVertical,
                    stopSize.clickable(
                        interactionSource = null,
                        indication = null,
                        enabled = enabled,
                    ) {
                        state.isMoving = false
                        choose(index)
                    },
                )
            }
        }
        val mark = Modifier.background(MaterialTheme.colorScheme.primary, CircleShape)
        if (isVertical) {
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
                Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).size(20.dp, 3.dp).then(mark)
            )
        } else {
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
                    .size(3.dp, 20.dp)
                    .then(mark)
            )
        }
    }
}

@Composable
private fun Stop(text: String?, isChosen: Boolean, isVertical: Boolean, modifier: Modifier) {
    // Without a text, it's one of the short lines of a ruler.
    val length = if (text == null) 7.dp else 12.dp
    val line = Modifier.background(Color.White.copy(alpha = if (text == null) 0.35f else 0.5f))
    if (isVertical) {
        Row(
            modifier.padding(end = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (text != null) StopText(text, isChosen)
            Box(Modifier.size(length, 1.dp).then(line))
        }
    } else {
        Column(
            modifier.padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (text != null) StopText(text, isChosen) else Spacer(Modifier)
            Box(Modifier.size(1.dp, length).then(line))
        }
    }
}

@Composable
private fun StopText(text: String, isChosen: Boolean) {
    val colors = MaterialTheme.colorScheme
    Text(
        text,
        Modifier.wrapContentSize(unbounded = true), // On a ruler, it's wider than its stop.
        style =
            if (isChosen) MaterialTheme.typography.titleMedium
            else MaterialTheme.typography.bodyMedium,
        color = if (isChosen) colors.primary else colors.onSurfaceVariant,
        softWrap = false,
        maxLines = 1,
    )
}

/** Shows that there's more at both ends. */
private fun Modifier.fadeEnds(isVertical: Boolean) =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        val fade =
            arrayOf(
                0f to Color.Transparent,
                0.25f to Color.Black,
                0.75f to Color.Black,
                1f to Color.Transparent,
            )
        drawRect(
            if (isVertical) Brush.verticalGradient(*fade) else Brush.horizontalGradient(*fade),
            blendMode = BlendMode.DstIn,
        )
    }

private class Slower(private val usual: FlingBehavior) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float =
        with(usual) { performFling(initialVelocity / 2) }
}

private val SETTLE_TIME = 50.milliseconds

/** How long the dial has to stand still. */
private val PAUSE = 500.milliseconds
