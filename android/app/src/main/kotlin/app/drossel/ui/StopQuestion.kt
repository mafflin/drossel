package app.drossel.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import app.drossel.R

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
