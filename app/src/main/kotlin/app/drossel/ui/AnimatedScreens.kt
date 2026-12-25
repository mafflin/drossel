package app.drossel.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.sign
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.filterNotNull

/**
 * Whether this isn't the current screen: it's either fading out, or only a preview behind one that
 * is being swiped away. It must not react to Back or ask anything then.
 */
val LocalIsLeaving = compositionLocalOf { false }

/** How far the user has swiped back. */
@Stable
class BackSwipe {
    /** From 0 to 1, or null while not swiping. */
    var progress by mutableStateOf<Float?>(null)
}

/**
 * Like a `BackHandler`, but shows where Back leads while the user is still swiping. Only for when
 * Back does nothing but go there. If that changes during a swipe, the latest [onBack] still runs.
 */
@Composable
fun SwipeBackHandler(swipe: BackSwipe, enabled: Boolean = true, onBack: () -> Unit) {
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnBack by rememberUpdatedState(onBack)
    PredictiveBackHandler(enabled && !LocalIsLeaving.current) { events ->
        try {
            events.collect { swipe.progress = it.progress.coerceIn(0f, 1f) }
            // The progress stays, so that the preview does until the screen has changed. But if
            // Back does something else by now, this screen may stay.
            if (!latestEnabled) swipe.progress = null
            latestOnBack()
        } catch (cancelled: CancellationException) {
            swipe.progress = null
            throw cancelled
        }
    }
}

/** Keeps touches from everything inside. */
private fun Modifier.ignoreTouches() =
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach {
                it.consume()
            }
        }
    }

/**
 * Shows the [current] screen. A new one fades in and slides a bit: from the end of the line if it
 * has a higher [depth], and from the start if it has a lower one. While [swipe] is in progress, the
 * [previous] screen appears behind the current one. Each screen needs a [BackSwipe] of its own.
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
    val isSwiping by remember(swipe) { derivedStateOf { swipe.progress != null } }
    LaunchedEffect(current, swipe, isSwiping) {
        if (isSwiping) {
            snapshotFlow { swipe.progress }.filterNotNull().collect { state.seekTo(it, previous) }
        } else {
            state.animateTo(current)
        }
    }

    val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val distance = with(LocalDensity.current) { 32.dp.roundToPx() } * forward
    val isBehind = LocalIsLeaving.current
    rememberTransition(state).AnimatedContent(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        transitionSpec = {
            if (swipe.progress != null) {
                ContentTransform(
                    EnterTransition.None,
                    scaleOut(tween(300), targetScale = 0.9f) + fadeOut(tween(150, 150)),
                    targetContentZIndex = -1f,
                    sizeTransform = null,
                )
            } else {
                val way = (depth(targetState) - depth(initialState)).sign * distance
                ContentTransform(
                    fadeIn(tween(240, 60)) + slideInHorizontally(tween(300)) { way },
                    fadeOut(tween(120)) + slideOutHorizontally(tween(300)) { -way },
                    sizeTransform = null,
                )
            }
        },
    ) { shown ->
        val isLeaving = shown != current
        CompositionLocalProvider(LocalIsLeaving provides (isBehind || isLeaving)) {
            // After a back swipe, the leaving screen is still on top.
            Box(if (isLeaving) Modifier.ignoreTouches() else Modifier) { screen(shown) }
        }
    }
}
