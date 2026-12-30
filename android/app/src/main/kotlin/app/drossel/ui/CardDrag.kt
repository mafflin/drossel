package app.drossel.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Per second. */
private val MAX_SPEED = 600.dp

private const val NANOS_PER_SECOND = 1e9f

/**
 * [keys] are the movable cards. [onMove] gets a dropped card's key and its new place among them.
 */
@Composable
fun rememberCardDrag(
    list: LazyListState,
    keys: List<String>,
    onMove: (key: String, index: Int) -> Unit,
): CardDrag {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val slop = LocalViewConfiguration.current.touchSlop
    val currentKeys by rememberUpdatedState(keys)
    val currentOnMove by rememberUpdatedState(onMove)
    val drag =
        remember(list, haptics, density, slop) {
            val limits = DragLimits(slop, maxSpeed = with(density) { MAX_SPEED.toPx() })
            val move = { key: String, index: Int -> currentOnMove(key, index) }
            CardDrag(list, scope, haptics, limits, { currentKeys }, move)
        }
    LaunchedEffect(drag) {
        snapshotFlow { sign(drag.overhang) }
            .collectLatest { direction -> if (direction != 0f) drag.scroll() }
    }
    return drag
}

class DragLimits(
    /** Smaller movements don't count. In pixels. */
    val slop: Float,
    /** In pixels per second. */
    val maxSpeed: Float,
)

class CardDrag(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    private val limits: DragLimits,
    private val keys: () -> List<String>,
    private val onMove: (key: String, index: Int) -> Unit,
) {
    /** Set until the card has settled in its place. */
    var dragged by mutableStateOf<String?>(null)
        private set

    /** The order to show while dragging. */
    var order by mutableStateOf<List<String>?>(null)
        private set

    private var isHeld by mutableStateOf(false)

    /** The dragged card's top edge, in the coordinates of the list's items. */
    private var top by mutableFloatStateOf(0f)

    /** [top] at the start of the drag. */
    private var start = 0f

    /** The dragged card's distance from its place in the list. */
    val offset: Float
        get() = findCard(dragged)?.let { card -> top - card.offset } ?: 0f

    /**
     * How far the card is over the edge: negative at the top, positive at the bottom. A card that
     * was already cut off only counts once it's dragged further.
     */
    val overhang: Float
        get() {
            val card = findCard(dragged)?.takeIf { isHeld } ?: return 0f
            val layout = list.layoutInfo
            val moved = top - start
            return if (moved < 0) {
                val overTop = top - layout.viewportStartOffset
                maxOf(overTop, moved + limits.slop).coerceAtMost(0f)
            } else {
                val overBottom = top + card.size - layout.viewportEndOffset
                minOf(overBottom, moved - limits.slop).coerceAtLeast(0f)
            }
        }

    /** For the list. Buttons on the cards keep working. */
    val gestures = Modifier.pointerInput(this) { awaitEachGesture { dragAfterLongPress() } }

    /** Scrolls while the card is over the edge, faster the further out it is. */
    suspend fun scroll() {
        var last = withFrameNanos { time -> time }
        while (true) {
            val now = withFrameNanos { time -> time }
            val speed = (overhang * SPEED_UP).coerceIn(-limits.maxSpeed, limits.maxSpeed)
            if (list.scrollBy(speed * (now - last) / NANOS_PER_SECOND) == 0f) return
            last = now
            reorder()
        }
    }

    private fun findCard(key: String?) =
        list.layoutInfo.visibleItemsInfo.firstOrNull { card -> card.key == key }

    private suspend fun AwaitPointerEventScope.dragAfterLongPress() {
        val down = awaitFirstDown()
        val held = awaitLongPressOrCancellation(down.id) ?: return
        if (!lift(held.position.y)) return
        var isDropped = false
        try {
            isDropped = drag(held.id, ::follow)
        } finally {
            drop(isDropped)
        }
    }

    private fun follow(change: PointerInputChange) {
        top += change.positionChange().y
        change.consume()
        reorder()
    }

    private fun lift(y: Float): Boolean {
        val currentKeys = keys()
        val place = y + list.layoutInfo.viewportStartOffset
        val card =
            list.layoutInfo.visibleItemsInfo.firstOrNull { card ->
                place >= card.offset && place < card.offset + card.size
            }
        if (dragged != null || currentKeys.size < 2) return false
        if (card == null || card.key !in currentKeys) return false
        dragged = card.key as String
        order = currentKeys
        top = card.offset.toFloat()
        start = top
        isHeld = true
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        return true
    }

    /** Swaps places once the dragged card passes another's middle. */
    private fun reorder() {
        val key = dragged ?: return
        val currentOrder = order ?: return
        val middle = top + (findCard(key)?.size ?: return) / 2f
        val from = currentOrder.indexOf(key)
        val higher =
            currentOrder.indices.firstOrNull { index ->
                index < from && middle < middleOf(currentOrder[index], Float.NEGATIVE_INFINITY)
            }
        val lower =
            currentOrder.indices.lastOrNull { index ->
                index > from && middle > middleOf(currentOrder[index], Float.POSITIVE_INFINITY)
            }
        val to = higher ?: lower ?: return
        // Otherwise the list jumps when its first card moves.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        order = currentOrder.toMutableList().apply { add(to, removeAt(from)) }
    }

    private fun middleOf(key: String, ifHidden: Float) =
        findCard(key)?.let { card -> card.offset + card.size / 2f } ?: ifHidden

    private fun drop(isDropped: Boolean) {
        val key = dragged ?: return
        isHeld = false
        val index = order.orEmpty().indexOf(key)
        if (isDropped && index != keys().indexOf(key)) onMove(key, index)
        if (!isDropped) order = null
        scope.launch {
            animate(offset, 0f) { rest, _ -> top = (findCard(key)?.offset ?: 0) + rest }
            dragged = null
            order = null
        }
    }

    private companion object {
        /** Pixels per second for each pixel over the edge. */
        const val SPEED_UP = 15f
    }
}
