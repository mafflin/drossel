package app.drossel.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** With the usual text size. */
private val SIDEWAYS_MIN_WIDTH = 700.dp
private val SIDEWAYS_MAX_HEIGHT = 480.dp

/** Wider lines and buttons are hard to use. */
private val CENTERED_MAX_WIDTH = 600.dp
private val LIST_MARGIN = 16.dp

/** In the middle of a wide screen. Changes nothing on a phone held upright. */
val CENTERED =
    Modifier.fillMaxWidth().wrapContentWidth().widthIn(max = CENTERED_MAX_WIDTH).fillMaxWidth()

/** Whether there's little height, but enough width to put things next to each other. */
@Composable
fun isSideways(): Boolean {
    val enoughWidth = SIDEWAYS_MIN_WIDTH * LocalDensity.current.fontScale.coerceAtLeast(1f)
    return widthInsideInsets() >= enoughWidth && hasLittleHeight()
}

@Composable
private fun widthInsideInsets(): Dp {
    val window = LocalWindowInfo.current.containerSize
    val insets = ScreenInsets
    val direction = LocalLayoutDirection.current
    return with(LocalDensity.current) {
        val width =
            window.width - insets.getLeft(this, direction) - insets.getRight(this, direction)
        width.toDp()
    }
}

/** For example a phone on its side, but not a tablet. */
@Composable
fun hasLittleHeight(): Boolean {
    val height = LocalWindowInfo.current.containerSize.height
    return with(LocalDensity.current) { height.toDp() < SIDEWAYS_MAX_HEIGHT }
}

/** Sideways, the camera cutout is on the left or right. */
val ScreenInsets: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/** Like [CENTERED] for a list, which can be scrolled from the sides too. */
@Composable
fun listSideSpace(): Dp {
    if (isSideways()) return LIST_MARGIN
    return maxOf(LIST_MARGIN, (widthInsideInsets() - CENTERED_MAX_WIDTH) / 2)
}
