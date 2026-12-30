package app.drossel.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import app.drossel.LastPhoto
import app.drossel.R

private val PHOTO_SHAPE = RoundedCornerShape(16.dp)

/** Next to the text, the photo gets twice its width. */
private const val PHOTO_WEIGHT = 2f

/** The last photo, larger. */
@Composable
fun LastPhotoSheet(live: LiveState) {
    // A recording can also be started on the camera while the photo is open.
    val canStayOpen = live.remote.lastPhoto is LastPhoto.Loaded && !live.remote.isRecording
    // Android may restore it as open. Then the next photo would open by itself.
    LaunchedEffect(canStayOpen) { if (!canStayOpen) live.closeLastPhoto() }

    val image = live.miniature?.loadedImage
    if (live.isLastPhotoOpen && image != null) PhotoSheet(image, live::closeLastPhoto)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoSheet(image: ImageBitmap, onDismiss: () -> Unit) {
    val label = stringResource(R.string.last_photo)
    val isTextBesidePhoto = isTextBesidePhoto()
    ModalBottomSheet(
        onDismiss,
        Modifier.windowInsetsPadding(ScreenInsets.only(WindowInsetsSides.Horizontal)).semantics {
            paneTitle = label
        },
        // Half open, it would hide a part of the photo.
        rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        containerColor = RemoteColors.sheet,
        contentColor = RemoteColors.onSheet,
    ) {
        if (isTextBesidePhoto) SidewaysPhoto(image) else UprightPhoto(image)
    }
}

/** Unlike [isSideways], also with large text: below the photo, it would need even more height. */
@Composable
private fun isTextBesidePhoto(): Boolean {
    val window = LocalWindowInfo.current.containerSize
    return window.width > window.height && hasLittleHeight()
}

@Composable
private fun UprightPhoto(image: ImageBitmap) =
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LargePhoto(image, Modifier.weight(1f, fill = false))
        PreviewNote(Modifier.fillMaxWidth())
    }

@Composable
private fun SidewaysPhoto(image: ImageBitmap) =
    Row(
        Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // With little height, the photo is narrower than its share.
        Box(Modifier.weight(PHOTO_WEIGHT), contentAlignment = Alignment.Center) {
            LargePhoto(image)
        }
        PreviewNote(Modifier.weight(1f))
    }

/** As large as fits. */
@Composable
private fun LargePhoto(image: ImageBitmap, modifier: Modifier = Modifier) =
    Image(
        image,
        stringResource(R.string.last_photo),
        modifier.aspectRatio(image.width.toFloat() / image.height).clip(PHOTO_SHAPE),
    )

/** Scrolls if large text doesn't fit. */
@Composable
private fun PreviewNote(modifier: Modifier) =
    Text(
        stringResource(R.string.preview_note),
        modifier.verticalScroll(rememberScrollState()),
        style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
    )
