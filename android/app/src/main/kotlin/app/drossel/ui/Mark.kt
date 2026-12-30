package app.drossel.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp

private const val MARK_ICON_SCALE = 0.75f

@Composable
fun Mark(
    @DrawableRes icon: Int,
    background: Color,
    tint: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) =
    Box(
        modifier.size(size).background(background, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            Modifier.size(size * MARK_ICON_SCALE),
            tint,
        )
    }
