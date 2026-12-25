package app.drossel.ui

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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

/** Leaves room for the text, also for a large one. */
@Composable fun dialHeight(): Dp = 40.dp + 24.dp * LocalDensity.current.fontScale

/**
 * A strip of [values] to swipe through. The one under the mark in the middle is chosen when the
 * strip stops. Tapping a value works too. The [current] one is -1 if it's not in the list.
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
    onChoose: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyListState(current.coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val stop = 64.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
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
                delay(SETTLE_TIME) // Letting go is also a short stop, before it rolls on.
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
            state.isMoving = false
            state.preview = null
            state.onStop = {}
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(dialHeight())
            .alpha(if (enabled) 1f else 0.4f)
            .clearAndSetSemantics {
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
        val side = ((maxWidth - stop) / 2).coerceAtLeast(0.dp)
        LazyRow(
            Modifier.fillMaxSize().fadeSides(),
            state = list,
            contentPadding = PaddingValues(horizontal = side),
            flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Center),
            userScrollEnabled = enabled,
        ) {
            items(values.size) { index ->
                Stop(
                    values[index],
                    isChosen = index == middle && (current >= 0 || state.isMoving),
                    Modifier.width(stop).fillMaxHeight().clickable(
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
        Box(
            Modifier.align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
                .size(3.dp, 20.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape)
        )
    }
}

@Composable
private fun Stop(text: String, isChosen: Boolean, modifier: Modifier) =
    Column(
        modifier.padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        val colors = MaterialTheme.colorScheme
        Text(
            text,
            style =
                if (isChosen) MaterialTheme.typography.titleMedium
                else MaterialTheme.typography.bodyMedium,
            color = if (isChosen) colors.primary else colors.onSurfaceVariant,
            softWrap = false,
            maxLines = 1,
        )
        Box(Modifier.size(1.dp, 12.dp).background(Color.White.copy(alpha = 0.5f)))
    }

/** Shows that there's more on both sides. */
private fun Modifier.fadeSides() =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        drawRect(
            Brush.horizontalGradient(
                0f to Color.Transparent,
                0.25f to Color.Black,
                0.75f to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

private val SETTLE_TIME = 50.milliseconds
