package app.drossel.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.drossel.R
import app.drossel.Remote

/** Asks whether to stop a recording before leaving. */
class LeaveQuestion(isAsking: MutableState<Boolean>) {
    var isAsking by isAsking
}

/** A lost connection ends the question, because then there's nothing to stop. */
@Composable
fun rememberLeaveQuestion(remote: Remote): LeaveQuestion {
    val isConnected = remote.problem == null
    return LeaveQuestion(rememberSaveable(isConnected) { mutableStateOf(false) })
}

@Composable
fun LeaveDialog(question: LeaveQuestion, onStop: () -> Unit) {
    if (!question.isAsking) return
    val keepRecording = { question.isAsking = false }
    val stop = {
        question.isAsking = false
        onStop()
    }
    AlertDialog(
        onDismissRequest = keepRecording,
        title = { Text(stringResource(R.string.stop_recording_title)) },
        text = { Text(stringResource(R.string.stop_recording_text)) },
        confirmButton = { TextButton(stop) { Text(stringResource(R.string.stop)) } },
        dismissButton = {
            TextButton(keepRecording) { Text(stringResource(R.string.keep_recording)) }
        },
    )
}
