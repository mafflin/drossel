package app.drossel.ui

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.drossel.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun TopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    isScrolled: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) = TopBar({ Text(title) }, onBack, isScrolled = isScrolled, actions = actions)

/** [isScrolled] is whether there is something behind the bar, which then gets a slight tint. */
@Composable
fun TopBar(
    title: @Composable () -> Unit,
    onBack: (() -> Unit)? = null,
    @DrawableRes backIcon: Int = R.drawable.ic_back,
    @StringRes backLabel: Int = R.string.back,
    tinted: Boolean = false,
    isScrolled: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) =
    TopAppBar(
        title = title,
        navigationIcon = {
            if (onBack != null) {
                IconButton(onBack) { Icon(painterResource(backIcon), stringResource(backLabel)) }
            }
        },
        actions = actions,
        windowInsets = ScreenInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        colors =
            if (tinted) {
                val colors = MaterialTheme.colorScheme
                TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.primaryContainer,
                    navigationIconContentColor = colors.onPrimaryContainer,
                    titleContentColor = colors.onPrimaryContainer,
                    actionIconContentColor = colors.onPrimaryContainer,
                )
            } else {
                TopAppBarDefaults.topAppBarColors(containerColor = barColor(isScrolled))
            },
    )

/** For the top bar, and for what belongs to it. */
@Composable
fun barColor(isScrolled: Boolean) =
    with(MaterialTheme.colorScheme) { if (isScrolled) surfaceContainer else surface }

/** For cards, and for what looks like one. */
val CardShape = RoundedCornerShape(20.dp)

/** For the main button of a screen. */
fun Modifier.mainButtonHeight() = heightIn(min = 56.dp)

/** Screen readers read this out when it changes. */
fun Modifier.announced() = semantics { liveRegion = LiveRegionMode.Polite }

/** The photos of a transfer or a card. */
@Composable
fun PhotoGrid(
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(),
    content: LazyGridScope.() -> Unit,
) =
    LazyVerticalGrid(
        GridCells.Adaptive(minSize = 110.dp),
        modifier,
        state,
        contentPadding,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        content = content,
    )

/** Decodes [jpeg] in the background, because the screen can't be drawn meanwhile. */
suspend fun decodePicture(jpeg: ByteArray): ImageBitmap? =
    withContext(Dispatchers.Default) {
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.asImageBitmap()
    }
