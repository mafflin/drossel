package app.drossel.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.drossel.R
import app.drossel.title

/**
 * Calls [ask] and then [onShown] each time something else, like the notification, wants to stop.
 */
@Composable
fun AnswerStopRequest(isAskedToStop: Boolean, onShown: () -> Unit, ask: () -> Unit) {
    LaunchedEffect(isAskedToStop) {
        if (!isAskedToStop) return@LaunchedEffect
        ask()
        onShown()
    }
}

@Composable
fun StopDialog(onStop: () -> Unit, onKeepGoing: () -> Unit) =
    AlertDialog(
        onDismissRequest = onKeepGoing,
        title = { Text(stringResource(R.string.stop_title)) },
        text = { Text(stringResource(R.string.stop_text)) },
        confirmButton = { TextButton(onStop) { Text(stringResource(R.string.stop)) } },
        dismissButton = { TextButton(onKeepGoing) { Text(stringResource(R.string.keep_going)) } },
    )

val TILE_MARK_SIZE = 24.dp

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

private const val MARK_ICON_SCALE = 0.75f

/**
 * With the screen off, Android could put the app and the Wi-Fi to sleep. Not needed while saving,
 * because [app.drossel.TransferService] keeps them going.
 */
@Composable
fun KeepScreenOn() {
    // Otherwise it would switch this off again for the next screen.
    if (LocalIsLeaving.current) return
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

fun openGallery(context: Context) {
    val gallery = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
    val images = Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
    for (intent in listOf(gallery, images)) {
        try {
            return context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            // Try the next one.
        }
    }
}
