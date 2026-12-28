package app.drossel.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.sign
import kotlinx.coroutines.flow.filterNotNull

private val SLIDE_DISTANCE = 32.dp
private const val MOVE_MS = 300
private const val FADE_IN_MS = 240
private const val FADE_IN_DELAY_MS = 60
private const val FADE_OUT_MS = 120

private const val SWIPED_SCALE = 0.9f
private const val SWIPE_FADE_MS = 75
private const val SWIPE_FADE_OUT_DELAY_MS = 150
private const val SWIPE_FADE_IN_DELAY_MS = SWIPE_FADE_OUT_DELAY_MS + SWIPE_FADE_MS

/** The Z index of the screen that a back swipe uncovers. */
private const val BEHIND = -1f

/**
 * Whether this screen is fading out or only a preview behind another. It must not react to Back or
 * ask anything then.
 */
val LocalIsLeaving = compositionLocalOf { false }

@Stable
class BackSwipe {
    /** From 0 to 1, or null while not swiping. */
    var progress by mutableStateOf<Float?>(null)
}

/**
 * Shows where Back leads while the user is still swiping. Only for when Back does nothing else. If
 * that changes during a swipe, the latest [onBack] still runs.
 */
@Composable
fun SwipeBackHandler(swipe: BackSwipe, enabled: Boolean = true, onBack: () -> Unit) {
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnBack by rememberUpdatedState(onBack)
    PredictiveBackHandler(enabled && !LocalIsLeaving.current) { events ->
        var isFinished = false
        try {
            events.collect { event -> swipe.progress = event.progress.coerceIn(0f, 1f) }
            isFinished = true
        } finally {
            if (!isFinished) swipe.progress = null
        }
        // Otherwise keep the preview until the screen has changed.
        if (!latestEnabled) swipe.progress = null
        latestOnBack()
    }
}

private fun Modifier.ignoreTouches() =
    pointerInput(Unit) { awaitPointerEventScope { consumeAll() } }

private suspend fun AwaitPointerEventScope.consumeAll() {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        for (change in event.changes) change.consume()
    }
}

/**
 * New screens slide in from the end if they have a higher [depth], and otherwise from the start.
 * During a [swipe], the [previous] screen appears behind. Each screen needs its own [BackSwipe].
 */
@Composable
fun <S> AnimatedScreens(
    current: S,
    previous: S,
    swipe: BackSwipe,
    depth: (S) -> Int,
    screen: @Composable (S) -> Unit,
) {
    val state = remember { SeekableTransitionState(current) }
    MoveTo(current, previous, swipe, state)

    val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val distance = with(LocalDensity.current) { SLIDE_DISTANCE.roundToPx() } * forward
    val isBehind = LocalIsLeaving.current
    rememberTransition(state).AnimatedContent(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        transitionSpec = {
            val way = (depth(targetState) - depth(initialState)).sign * distance
            if (swipe.progress != null) uncover() else slide(way)
        },
    ) { shown ->
        val isLeaving = shown != current
        CompositionLocalProvider(LocalIsLeaving provides (isBehind || isLeaving)) {
            // After a back swipe, the leaving screen is still on top.
            Box(if (isLeaving) Modifier.ignoreTouches() else Modifier) { screen(shown) }
        }
    }
}

/** During a [swipe], this follows the finger towards the [previous] screen. */
@Composable
private fun <S> MoveTo(
    current: S,
    previous: S,
    swipe: BackSwipe,
    state: SeekableTransitionState<S>,
) {
    val isSwiping by remember(swipe) { derivedStateOf { swipe.progress != null } }
    LaunchedEffect(current, swipe, isSwiping) {
        if (isSwiping) {
            snapshotFlow { swipe.progress }
                .filterNotNull()
                .collect { progress -> state.seekTo(progress, previous) }
        } else {
            state.animateTo(current)
        }
    }
}

/**
 * For a back swipe: the screen shrinks and fades out. Only then the one behind fades in, because
 * two half visible screens are hard to look at while the finger rests.
 */
private fun uncover() =
    ContentTransform(
        fadeIn(tween(SWIPE_FADE_MS, delayMillis = SWIPE_FADE_IN_DELAY_MS)),
        scaleOut(tween(MOVE_MS), targetScale = SWIPED_SCALE) +
            fadeOut(tween(SWIPE_FADE_MS, delayMillis = SWIPE_FADE_OUT_DELAY_MS)),
        targetContentZIndex = BEHIND,
        sizeTransform = null,
    )

private fun slide(way: Int) =
    ContentTransform(
        fadeIn(tween(FADE_IN_MS, delayMillis = FADE_IN_DELAY_MS)) +
            slideInHorizontally(tween(MOVE_MS)) { way },
        fadeOut(tween(FADE_OUT_MS)) + slideOutHorizontally(tween(MOVE_MS)) { -way },
        sizeTransform = null,
    )
