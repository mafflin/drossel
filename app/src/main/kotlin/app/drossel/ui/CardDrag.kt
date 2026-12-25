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

/**
 * Lets the user hold a card in [list] and drag it to another place. [keys] are the list keys of the
 * cards that can move. [onMove] gets the key of a dropped card and its new place among them.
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
            val maxSpeed = with(density) { MAX_SPEED.toPx() }
            CardDrag(list, scope, haptics, slop, maxSpeed, { currentKeys }) { key, index ->
                currentOnMove(key, index)
            }
        }
    LaunchedEffect(drag) {
        snapshotFlow { sign(drag.overhang) }.collectLatest { if (it != 0f) drag.scroll() }
    }
    return drag
}

class CardDrag(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    /** Fingers always move a bit. Up to this many pixels, it doesn't count. */
    private val slop: Float,
    /** In pixels per second. */
    private val maxSpeed: Float,
    private val keys: () -> List<String>,
    private val onMove: (key: String, index: Int) -> Unit,
) {
    /** The dragged card, until it has settled in its place. */
    var dragged by mutableStateOf<String?>(null)
        private set

    /** The order to show meanwhile. */
    var order by mutableStateOf<List<String>?>(null)
        private set

    private var isHeld by mutableStateOf(false)

    /** Where the top edge of the dragged card is, in the coordinates of the list's items. */
    private var top by mutableFloatStateOf(0f)

    /** Where [top] was when the user lifted the card. */
    private var start = 0f

    private fun item(key: String?) = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    /** How far the dragged card is from its place in the list. */
    val offset: Float
        get() = item(dragged)?.let { top - it.offset } ?: 0f

    /**
     * How far the user has dragged the card over the edge: negative at the top, positive at the
     * bottom. A card that was already cut off there doesn't count until it's dragged further.
     */
    val overhang: Float
        get() {
            val card = item(dragged)?.takeIf { isHeld } ?: return 0f
            val info = list.layoutInfo
            val moved = top - start
            return if (moved < 0) {
                maxOf(top - info.viewportStartOffset, moved + slop).coerceAtMost(0f)
            } else {
                minOf(top + card.size - info.viewportEndOffset, moved - slop).coerceAtLeast(0f)
            }
        }

    /** For the list itself. Buttons on the cards keep their touches. */
    val gestures =
        Modifier.pointerInput(this) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                if (!lift(held.position.y)) return@awaitEachGesture
                var isDropped = false
                try {
                    isDropped =
                        drag(held.id) {
                            top += it.positionChange().y
                            it.consume()
                            reorder()
                        }
                } finally {
                    drop(keep = isDropped)
                }
            }
        }

    private fun lift(y: Float): Boolean {
        val all = keys()
        val place = y + list.layoutInfo.viewportStartOffset
        val card =
            list.layoutInfo.visibleItemsInfo.firstOrNull {
                place >= it.offset && place < it.offset + it.size
            }
        if (dragged != null || all.size < 2 || card == null || card.key !in all) return false
        dragged = card.key as String
        order = all
        top = card.offset.toFloat()
        start = top
        isHeld = true
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        return true
    }

    /** Swaps places with cards whose middle the dragged card has passed. */
    private fun reorder() {
        val key = dragged ?: return
        val old = order ?: return
        val middle = top + (item(key)?.size ?: return) / 2f
        val from = old.indexOf(key)
        val to =
            old.indices.firstOrNull {
                it < from && middle < middleOf(old[it], Float.NEGATIVE_INFINITY)
            }
                ?: old.indices.lastOrNull {
                    it > from && middle > middleOf(old[it], Float.POSITIVE_INFINITY)
                }
                ?: return
        // Otherwise the list keeps its first card in sight, and jumps when that one moves.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        order = old.toMutableList().apply { add(to, removeAt(from)) }
    }

    private fun middleOf(key: String, ifHidden: Float) =
        item(key)?.let { it.offset + it.size / 2f } ?: ifHidden

    /** Scrolls while the dragged card is held over the edge, faster the further out it is. */
    suspend fun scroll() {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val speed = (overhang * SPEED_UP).coerceIn(-maxSpeed, maxSpeed)
            if (list.scrollBy(speed * (now - last) / NANOS_PER_SECOND) == 0f) return
            last = now
            reorder()
        }
    }

    private fun drop(keep: Boolean) {
        val key = dragged ?: return
        isHeld = false
        val index = order.orEmpty().indexOf(key)
        if (keep && index != keys().indexOf(key)) onMove(key, index)
        if (!keep) order = null
        scope.launch {
            animate(offset, 0f) { rest, _ -> top = (item(key)?.offset ?: 0) + rest }
            dragged = null
            order = null
        }
    }

    private companion object {
        /** Pixels per second for each pixel over the edge. */
        const val SPEED_UP = 15f
    }
}

/** How fast the list scrolls at most, per second. */
private val MAX_SPEED = 600.dp

private const val NANOS_PER_SECOND = 1e9f
