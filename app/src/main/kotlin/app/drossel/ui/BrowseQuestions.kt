package app.drossel.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.drossel.Browse

enum class Question {
    LEAVE,
    CANCEL,
}

class BrowseQuestions(
    stop: MutableState<Question?>,
    isAskingToDisconnect: MutableState<Boolean>,
) {
    /** Null while not asking whether to stop the transfer. */
    var stop by stop
    var isAskingToDisconnect by isAskingToDisconnect
}

/** Not saveable, because an old question must not turn up again. */
@Composable
fun rememberBrowseQuestions(isTransferring: Boolean) =
    BrowseQuestions(
        stop = remember(isTransferring) { mutableStateOf<Question?>(null) },
        isAskingToDisconnect = remember { mutableStateOf(false) },
    )

@Composable
fun BrowseDialogs(browse: Browse, questions: BrowseQuestions, actions: BrowseActions) {
    if (browse.isTransferring && questions.stop != null) {
        StopDialog(
            onStop = { stop(questions, actions) },
            onKeepGoing = { questions.stop = null },
        )
    }
    if (questions.isAskingToDisconnect) {
        DisconnectDialog(
            browse.isTransferring,
            onDisconnect = actions.disconnect,
            onDismiss = { questions.isAskingToDisconnect = false },
        )
    }
}

private fun stop(questions: BrowseQuestions, actions: BrowseActions) {
    val mustLeave = questions.stop == Question.LEAVE
    questions.stop = null
    if (mustLeave) actions.leave() else actions.cancelTransfer()
}
