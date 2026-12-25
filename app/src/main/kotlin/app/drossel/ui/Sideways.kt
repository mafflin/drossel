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

/**
 * Whether the phone is held sideways: there's little height, but enough width to put things next to
 * each other. Larger text needs more width.
 */
@Composable
fun isSideways(): Boolean {
    val window = LocalWindowInfo.current.containerSize
    val insets = ScreenInsets
    val direction = LocalLayoutDirection.current
    return with(LocalDensity.current) {
        val width =
            window.width - insets.getLeft(this, direction) - insets.getRight(this, direction)
        width.toDp() >= 700.dp * fontScale.coerceAtLeast(1f) && window.height.toDp() < 480.dp
    }
}

/** What to keep clear of. Sideways, the camera cutout is on the left or right. */
val ScreenInsets: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/** A column in the middle that's comfortable to read, for screens with little on them. */
val Centered = Modifier.fillMaxWidth().wrapContentWidth().widthIn(max = 600.dp).fillMaxWidth()
