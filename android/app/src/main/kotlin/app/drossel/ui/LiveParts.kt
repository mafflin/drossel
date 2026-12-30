package app.drossel.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import app.drossel.R

/** For a dark background, whatever the phone's theme is. */
@Composable
fun LightStatusBarIcons() {
    // The next screen needs its own colors while this one fades out.
    if (LocalIsLeaving.current) return
    val view = LocalView.current
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, view) {
        val bars = WindowCompat.getInsetsController(window, view)
        val wasStatusLight = bars.isAppearanceLightStatusBars
        val wasNavigationLight = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = wasStatusLight
            bars.isAppearanceLightNavigationBars = wasNavigationLight
        }
    }
}

@Composable
fun LeaveButton(onLeave: () -> Unit) =
    IconButton(onLeave) {
        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.leave))
    }

/** Lies over the picture, so that the picture doesn't move. */
@Composable
fun BoxScope.Panel(color: Color, content: @Composable () -> Unit) =
    Surface(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp).announced(),
        shape = CARD_SHAPE,
        color = color,
        contentColor = Color.White,
    ) {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) { content() }
    }

/** Replaces the controls. */
@Composable
fun LostCard(mayHaveBeenRecording: Boolean, onRetry: () -> Unit) =
    Surface(
        Modifier.fillMaxWidth().announced(),
        shape = CARD_SHAPE,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = Color.White,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                stringResource(R.string.problem_lost_title),
                style = MaterialTheme.typography.titleMedium,
            )
            val text = if (mayHaveBeenRecording) R.string.lost_recording else R.string.lost_remote
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Button(onRetry) { Text(stringResource(R.string.connect_again)) }
        }
    }
