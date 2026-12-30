package app.drossel.ui

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch

private val SETTLE_TIME = 50.milliseconds

/** How long the dial must stand still. */
private val PAUSE = 500.milliseconds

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

/** The values that move under the mark. */
@Stable
class DialStrip(
    val dial: DialState,
    val list: LazyListState,
    latestValues: State<DialValues>,
    latestStopPx: State<Float>,
) {
    private val values by latestValues
    private val stopPx by latestStopPx

    /** What's under the mark. The padding puts the first visible item there. */
    val middle by derivedStateOf {
        val next = if (list.firstVisibleItemScrollOffset > stopPx / 2) 1 else 0
        (list.firstVisibleItemIndex + next).coerceAtMost(values.texts.lastIndex)
    }

    /** Whether it moves by itself. */
    var isFollowing by mutableStateOf(false)
        private set

    fun choose(index: Int) {
        if (index != values.current) values.choose(index)
    }

    suspend fun follow(move: suspend () -> Unit) {
        isFollowing = true
        try {
            move()
        } finally {
            isFollowing = false
        }
    }
}

/** [isCurrent] says whether [values] are still the right ones when the dial goes away. */
@Composable
fun rememberDialStrip(
    state: DialState,
    values: DialValues,
    stop: Dp,
    isCurrent: () -> Boolean,
): DialStrip {
    val list = rememberLazyListState(values.current.coerceAtLeast(0))
    val latestValues = rememberUpdatedState(values)
    val latestStopPx = rememberUpdatedState(with(LocalDensity.current) { stop.toPx() })
    val strip = remember(state, list) { DialStrip(state, list, latestValues, latestStopPx) }
    NoticeTouches(strip)
    ChooseWhenStopped(strip)
    FollowCamera(strip, values.current)
    ReportMiddle(strip)
    StopOnRequest(strip)
    StopWhenClosed(strip, isCurrent)
    return strip
}

@Composable
private fun NoticeTouches(strip: DialStrip) {
    val list = strip.list
    LaunchedEffect(strip) {
        list.interactionSource.interactions.filterIsInstance<DragInteraction.Start>().collect {
            strip.dial.isMoving = true
        }
    }
    // A mouse wheel or a trackpad scrolls without dragging.
    LaunchedEffect(strip) {
        snapshotFlow { list.isScrollInProgress && !strip.isFollowing }
            .collect { isScrolledByUser -> if (isScrolledByUser) strip.dial.isMoving = true }
    }
}

@Composable
private fun ChooseWhenStopped(strip: DialStrip) {
    val dial = strip.dial
    LaunchedEffect(strip, dial.isMoving) {
        if (!dial.isMoving) return@LaunchedEffect
        snapshotFlow { strip.list.isScrollInProgress }
            .collectLatest { isScrolling -> if (!isScrolling) chooseAfterPause(strip) }
    }
}

private suspend fun chooseAfterPause(strip: DialStrip) {
    delay(PAUSE) // There may be another swipe.
    strip.choose(strip.middle)
    delay(SETTLE_TIME) // Until the new value has arrived here.
    strip.dial.isMoving = false
}

/** For example if it declined the new value. */
@Composable
private fun FollowCamera(strip: DialStrip, current: Int) {
    val isMoving = strip.dial.isMoving
    LaunchedEffect(strip, current, isMoving) {
        if (isMoving || current < 0) return@LaunchedEffect
        delay(SETTLE_TIME)
        val list = strip.list
        if (strip.middle != current || list.firstVisibleItemScrollOffset != 0) {
            strip.follow { list.animateScrollToItem(current) }
        }
    }
}

/** Ticks for each value that passes the mark, and shows it. */
@Composable
private fun ReportMiddle(strip: DialStrip) {
    val dial = strip.dial
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(strip) {
        snapshotFlow { strip.middle }
            .drop(1)
            .filter { dial.isMoving }
            .collect { haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }
    }
    LaunchedEffect(strip) {
        snapshotFlow { if (dial.isMoving) strip.middle else null }
            .collect { preview -> dial.preview = preview }
    }
}

@Composable
private fun StopOnRequest(strip: DialStrip) {
    val dial = strip.dial
    val scope = rememberCoroutineScope()
    SideEffect { dial.onStop = { if (dial.isMoving) stop(strip, scope) } }
}

private fun stop(strip: DialStrip, scope: CoroutineScope) {
    strip.choose(strip.middle)
    strip.dial.isMoving = false
    scope.launch { strip.follow { strip.list.stopScroll(MutatePriority.PreventUserInput) } }
}

@Composable
private fun StopWhenClosed(strip: DialStrip, isCurrent: () -> Boolean) {
    val dial = strip.dial
    val stillCurrent by rememberUpdatedState(isCurrent)
    DisposableEffect(strip) {
        onDispose {
            // For example when the phone is rotated right after turning the dial.
            if (dial.isMoving && stillCurrent()) strip.choose(strip.middle)
            dial.isMoving = false
            dial.preview = null
            dial.onStop = {}
        }
    }
}
