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
    stopQuestion: MutableState<Question?>,
    isAskingToDisconnect: MutableState<Boolean>,
) {
    /** Null while not asking whether to stop the transfer. */
    var stopQuestion by stopQuestion
    var isAskingToDisconnect by isAskingToDisconnect
}

/** Not saveable, because an old question must not turn up again. */
@Composable
fun rememberBrowseQuestions(isTransferring: Boolean) =
    BrowseQuestions(
        stopQuestion = remember(isTransferring) { mutableStateOf<Question?>(null) },
        isAskingToDisconnect = remember { mutableStateOf(false) },
    )

@Composable
fun BrowseDialogs(browse: Browse, questions: BrowseQuestions, actions: BrowseActions) {
    if (browse.isTransferring && questions.stopQuestion != null) {
        StopDialog(
            onStop = { stopTransfer(questions, actions) },
            onKeepGoing = { questions.stopQuestion = null },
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

private fun stopTransfer(questions: BrowseQuestions, actions: BrowseActions) {
    val mustLeave = questions.stopQuestion == Question.LEAVE
    questions.stopQuestion = null
    if (mustLeave) actions.leave() else actions.cancelTransfer()
}
