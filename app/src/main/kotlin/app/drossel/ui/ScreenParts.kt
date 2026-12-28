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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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

private val CARD_CORNER = 20.dp
val CardShape = RoundedCornerShape(CARD_CORNER)

private val MAIN_BUTTON_HEIGHT = 56.dp

/** For spinners of any size. */
val SPINNER_STROKE = 3.dp

/** Next to a text. */
val SMALL_SPINNER_SIZE = 20.dp

private val TILE_MIN_SIZE = 110.dp
private val TILE_GAP = 3.dp

@Composable
fun TopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    isScrolled: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) = TopBar({ Text(title) }, onBack, isScrolled = isScrolled, actions = actions)

/** [isScrolled] tints the bar slightly. */
@Composable
fun TopBar(
    title: @Composable () -> Unit,
    onBack: (() -> Unit)? = null,
    @DrawableRes backIcon: Int = R.drawable.ic_back,
    @StringRes backLabel: Int = R.string.back,
    isTinted: Boolean = false,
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
            if (isTinted) {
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

/** For the top bar and what belongs to it. */
@Composable
fun barColor(isScrolled: Boolean) =
    with(MaterialTheme.colorScheme) { if (isScrolled) surfaceContainer else surface }

fun Modifier.mainButtonHeight() = heightIn(min = MAIN_BUTTON_HEIGHT)

/** Goes before the text of a button that has to wait. */
@Composable
fun ButtonSpinner() =
    CircularProgressIndicator(
        Modifier.padding(end = 12.dp).size(SMALL_SPINNER_SIZE),
        strokeWidth = SPINNER_STROKE,
    )

/** Screen readers read this out when it changes. */
fun Modifier.announced() = semantics { liveRegion = LiveRegionMode.Polite }

@Composable
fun PhotoGrid(
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(),
    content: LazyGridScope.() -> Unit,
) =
    LazyVerticalGrid(
        GridCells.Adaptive(minSize = TILE_MIN_SIZE),
        modifier,
        state,
        contentPadding,
        horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
        verticalArrangement = Arrangement.spacedBy(TILE_GAP),
        content = content,
    )

/** Runs in the background, to not block drawing. */
suspend fun decodePicture(jpeg: ByteArray): ImageBitmap? =
    withContext(Dispatchers.Default) {
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.asImageBitmap()
    }
