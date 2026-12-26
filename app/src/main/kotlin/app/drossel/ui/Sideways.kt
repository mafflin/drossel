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
import androidx.compose.ui.unit.dp

/** Whether there's little height, but enough width to put things next to each other. */
@Composable
fun isSideways(): Boolean {
    val window = LocalWindowInfo.current.containerSize
    val insets = ScreenInsets
    val direction = LocalLayoutDirection.current
    return with(LocalDensity.current) {
        val width =
            window.width - insets.getLeft(this, direction) - insets.getRight(this, direction)
        val enoughWidth = SIDEWAYS_MIN_WIDTH * fontScale.coerceAtLeast(1f)
        width.toDp() >= enoughWidth && window.height.toDp() < SIDEWAYS_MAX_HEIGHT
    }
}

/** With the usual text size. */
private val SIDEWAYS_MIN_WIDTH = 700.dp
private val SIDEWAYS_MAX_HEIGHT = 480.dp

/** Sideways, the camera cutout is on the left or right. */
val ScreenInsets: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

private val CENTERED_MAX_WIDTH = 600.dp

/** For screens with little on them. */
val Centered =
    Modifier.fillMaxWidth().wrapContentWidth().widthIn(max = CENTERED_MAX_WIDTH).fillMaxWidth()
