package app.drossel.ui

import androidx.annotation.StringRes
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import app.drossel.Problem
import app.drossel.R
import app.drossel.SavedCamera
import app.drossel.title
import drossel.camera.CameraMode

class ProblemActions(
    val retry: () -> Unit,
    val checkPassword: () -> Unit,
    val openSettings: () -> Unit,
    /** Null where Browse all makes no sense. */
    val browseAll: (() -> Unit)? = null,
)

/**
 * [mode] is null if it isn't known. [saved] says how far it got. [moreButtons] come after the ones
 * for [problem].
 */
@Composable
fun ProblemCard(
    problem: Problem,
    camera: SavedCamera,
    mode: CameraMode?,
    folderName: String,
    actions: ProblemActions,
    saved: String? = null,
    onClose: (() -> Unit)? = null,
    moreButtons: @Composable () -> Unit = {},
) {
    StatusCard(
        stringResource(problemTitle(problem, mode)),
        isProblem = true,
        onClose = onClose,
        buttons = {
            ProblemButtons(problem, actions)
            moreButtons()
        },
    ) {
        if (saved != null) Text(saved)
        // Only one of the texts has a place for the folder.
        Text(stringResource(problemText(problem, mode), folderName))
        if (mode != null && needsSteps(problem)) CameraSteps(camera.model, mode)
    }
}

@StringRes
private fun problemTitle(problem: Problem, mode: CameraMode?): Int {
    val isLiveView = mode == CameraMode.REMOTE && problem == Problem.BAD_REPLY
    return if (isLiveView) R.string.problem_live_title else problem.title
}

@StringRes
private fun problemText(problem: Problem, mode: CameraMode?): Int {
    val specialText =
        when (mode) {
            null -> connectProblemText(problem)
            CameraMode.PICK -> null
            CameraMode.BROWSE -> browseProblemText(problem)
            CameraMode.REMOTE -> remoteProblemText(problem)
        }
    return specialText ?: usualProblemText(problem)
}

@StringRes
private fun connectProblemText(problem: Problem): Int? =
    when (problem) {
        Problem.WIFI -> R.string.problem_wifi_any
        Problem.NO_ANSWER -> R.string.problem_no_answer_any
        else -> null
    }

@StringRes
private fun browseProblemText(problem: Problem): Int? =
    if (problem == Problem.DISCONNECTED) R.string.problem_lost_browse else null

@StringRes
private fun remoteProblemText(problem: Problem): Int? =
    when (problem) {
        Problem.NO_ANSWER -> R.string.problem_no_answer_remote
        Problem.BAD_REPLY -> R.string.problem_live
        Problem.DISCONNECTED -> R.string.problem_lost_browse
        else -> null
    }

@StringRes
private fun usualProblemText(problem: Problem): Int =
    when (problem) {
        Problem.WIFI -> R.string.problem_wifi
        Problem.NO_ANSWER -> R.string.problem_no_answer
        Problem.WRONG_MODE -> R.string.problem_mode
        Problem.BAD_REPLY -> R.string.problem_reply
        Problem.NOTHING_PICKED -> R.string.problem_nothing
        Problem.ONLY_RAW -> R.string.problem_raw
        Problem.SMALL_COPIES -> R.string.problem_small
        Problem.FOLDER -> R.string.problem_folder
        Problem.DISCONNECTED -> R.string.problem_lost
        Problem.STORAGE -> R.string.problem_storage
        Problem.SOME_FAILED -> R.string.problem_some
    }

private fun needsSteps(problem: Problem) =
    when (problem) {
        Problem.NOTHING_PICKED,
        Problem.ONLY_RAW,
        Problem.NO_ANSWER,
        Problem.WRONG_MODE -> true
        else -> false
    }

@Composable
private fun ProblemButtons(problem: Problem, actions: ProblemActions) {
    if (problem == Problem.FOLDER) {
        Button(actions.openSettings) { Text(stringResource(R.string.open_settings)) }
        TextButton(actions.retry) { Text(stringResource(R.string.try_again)) }
    } else {
        Button(actions.retry) { Text(stringResource(R.string.try_again)) }
    }
    if (problem == Problem.WIFI) {
        TextButton(actions.checkPassword) { Text(stringResource(R.string.check_password)) }
    }
    val hasNoPicked = problem == Problem.NOTHING_PICKED || problem == Problem.ONLY_RAW
    if (hasNoPicked && actions.browseAll != null) {
        TextButton(actions.browseAll) { Text(stringResource(R.string.browse_all)) }
    }
}
