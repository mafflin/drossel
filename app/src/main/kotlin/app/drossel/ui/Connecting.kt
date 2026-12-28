package app.drossel.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.drossel.Problem
import app.drossel.R
import app.drossel.Step

private val STEP_MARK_SIZE = 32.dp
private val STEP_MARK_BORDER = 2.dp

/** [listLabel] names the last step. It's null while that isn't known yet. */
@Composable
fun Connecting(
    step: Step,
    @StringRes listLabel: Int?,
    problem: Problem?,
    @StringRes keepOpen: Int = R.string.keep_open,
    problemCard: @Composable () -> Unit,
) {
    // A missing folder is the phone's problem, so no step has failed.
    val hasSteps = problem != Problem.FOLDER
    val hasFailedStep = problem != null && hasSteps
    val scrollModifier =
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)
    if (isSideways() && hasFailedStep) {
        FailedStepBesideProblem(step, listLabel, problemCard, scrollModifier)
        return
    }
    Column(
        scrollModifier.then(if (isSideways()) Centered else Modifier),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (hasSteps) StepList(step, listLabel, hasFailedStep)
        if (problem != null) {
            problemCard()
        } else {
            Text(
                stringResource(keepOpen),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FailedStepBesideProblem(
    step: Step,
    @StringRes listLabel: Int?,
    problemCard: @Composable () -> Unit,
    modifier: Modifier,
) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            StepList(step, listLabel, hasFailed = true)
        }
        Box(Modifier.weight(1f)) {
            CompositionLocalProvider(LocalHasWideCards provides false, content = problemCard)
        }
    }

@Composable
private fun StepList(current: Step, @StringRes listLabel: Int?, hasFailed: Boolean) {
    StepRow(Step.JOIN, R.string.step_join, current, hasFailed)
    StepRow(Step.FIND, R.string.step_find, current, hasFailed)
    if (listLabel != null) StepRow(Step.LIST, listLabel, current, hasFailed)
}

@Composable
private fun StepRow(step: Step, @StringRes label: Int, current: Step, hasFailed: Boolean) =
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val colors = MaterialTheme.colorScheme
        StepMark(isDone = step < current, isActive = step == current, hasFailed = hasFailed)
        Text(
            stringResource(label),
            color = if (step <= current) colors.onSurface else colors.onSurfaceVariant,
        )
    }

@Composable
private fun StepMark(isDone: Boolean, isActive: Boolean, hasFailed: Boolean) {
    val colors = MaterialTheme.colorScheme
    when {
        isDone ->
            Mark(
                R.drawable.ic_check,
                background = colors.tertiary,
                tint = colors.onTertiary,
                STEP_MARK_SIZE,
            )
        isActive && hasFailed ->
            Mark(
                R.drawable.ic_error,
                background = colors.error,
                tint = colors.onError,
                STEP_MARK_SIZE,
            )
        isActive ->
            CircularProgressIndicator(
                Modifier.size(STEP_MARK_SIZE),
                strokeWidth = SPINNER_STROKE,
            )
        else ->
            Box(
                Modifier.size(STEP_MARK_SIZE)
                    .border(STEP_MARK_BORDER, colors.outlineVariant, CircleShape)
            )
    }
}
