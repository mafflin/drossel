package app.drossel.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.drossel.LastPhoto
import app.drossel.R

private val BORDER = BorderStroke(2.dp, RemoteColors.control)
private val BURST_ICON_SIZE = 24.dp

/** For the photo before, while the new one loads. */
private const val OLD_PHOTO_ALPHA = 0.35f

/** Opens the last photo in [LastPhotoSheet]. Empty until there is one. */
@Composable
fun LastPhotoTile(live: LiveState) {
    val miniature = live.miniature
    when {
        live.remote.lastPhoto is LastPhoto.Burst -> BurstTile(live)
        miniature != null -> MiniatureTile(live, miniature)
    }
}

/** Stands for the photos of a burst, which have no preview. A tap says so. */
@Composable
private fun BurstTile(live: LiveState) =
    TileButton(
        stringResource(R.string.last_burst),
        isEnabled = live.canTapLastPhoto,
        onClick = live.actions.shooting.burst.explainMissingPreview,
    ) {
        Icon(
            painterResource(R.drawable.ic_burst),
            contentDescription = null,
            Modifier.size(BURST_ICON_SIZE),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

@Composable
private fun MiniatureTile(live: LiveState, miniature: Miniature) {
    val isLoading = miniature.isLoading
    val label = stringResource(if (isLoading) R.string.loading_last_photo else R.string.last_photo)
    val isEnabled = live.canTapLastPhoto
    TileButton(
        label,
        isEnabled = isEnabled,
        onClick = live::openLastPhoto,
        isBright = isEnabled || isLoading,
    ) {
        MiniatureImage(miniature)
        if (isLoading) LoadingSpinner()
    }
}

@Composable
private fun TileButton(
    label: String,
    isEnabled: Boolean,
    onClick: () -> Unit,
    isBright: Boolean = isEnabled,
    content: @Composable () -> Unit,
) =
    Surface(
        onClick = onClick,
        modifier =
            Modifier.tile(tileSize(), isBright).semantics {
                role = Role.Button
                contentDescription = label
            },
        enabled = isEnabled,
        shape = TILE_SHAPE,
        color = RemoteColors.backdrop,
        border = BORDER,
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }

/** The old photo stays dimmed while it fades out. */
@Composable
private fun MiniatureImage(newest: Miniature) =
    Crossfade(newest) { miniature ->
        if (miniature.image != null) {
            Image(
                miniature.image,
                contentDescription = null,
                Modifier.fillMaxSize().alpha(if (miniature.isLoading) OLD_PHOTO_ALPHA else 1f),
                contentScale = ContentScale.Crop,
            )
        }
    }

@Composable
private fun LoadingSpinner() =
    CircularProgressIndicator(
        Modifier.size(SMALL_SPINNER_SIZE),
        color = Color.White,
        strokeWidth = SPINNER_STROKE,
        trackColor = RemoteColors.track,
    )
