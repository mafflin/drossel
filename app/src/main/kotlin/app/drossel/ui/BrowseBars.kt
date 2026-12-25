package app.drossel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.drossel.Browse
import app.drossel.PhotoItem
import app.drossel.PhotoStatus
import app.drossel.Problem
import app.drossel.R
import app.drossel.Transfer
import app.drossel.timeLeft

/** How the transfer is going, or what stopped it. */
@Composable
fun TransferBar(
    browse: Browse,
    folderName: String,
    actions: BrowseActions,
    onCancel: () -> Unit,
) {
    val transfer = browse.transfer
    if (transfer == null && browse.problem == null) return
    val context = LocalContext.current
    val saved = browse.count(PhotoStatus.SAVED)
    // Nothing is left to stop then.
    val canClose = browse.problem == Problem.SOME_FAILED
    val soFar = transfer?.let { stringResource(R.string.saved_so_far, saved, it.ids.size) }
    val cancelButton =
        @Composable { TextButton(onCancel) { Text(stringResource(R.string.cancel_transfer)) } }
    Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).shadow(6.dp, CardShape).announced()) {
        when {
            browse.problem != null ->
                ProblemCard(
                    browse.problem,
                    browse.camera,
                    CameraMode.BROWSE,
                    folderName,
                    actions.problem,
                    soFar,
                    onClose = actions.cancelTransfer.takeIf { canClose },
                    moreButtons = { if (transfer != null && !canClose) cancelButton() },
                )
            transfer == null -> Unit
            browse.isReconnecting ->
                StatusCard(stringResource(R.string.reconnecting), buttons = cancelButton) {
                    if (soFar != null) Text(soFar)
                }
            transfer.isRunning -> Saving(browse, transfer, cancelButton)
            else ->
                StatusCard(
                    pluralStringResource(R.plurals.photos_saved, saved, saved),
                    onClose = actions.cancelTransfer,
                    buttons = {
                        Button({ openGallery(context) }) {
                            Text(stringResource(R.string.open_gallery))
                        }
                    },
                ) {
                    Text(stringResource(R.string.saved_where, folderName))
                }
        }
    }
}

@Composable
private fun Saving(browse: Browse, transfer: Transfer, cancelButton: @Composable () -> Unit) {
    val progress = browse.progress
    StatusCard(
        stringResource(R.string.saving, progress.current, progress.total),
        buttons = cancelButton,
    ) {
        // Keeps its line while there's no guess yet, so that nothing jumps.
        Text(
            transfer.timeLeft?.let { LocalContext.current.timeLeft(it) }.orEmpty(),
            // Changes all the time, so don't read it out.
            Modifier.clearAndSetSemantics {},
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(progress = { progress.fraction }, Modifier.fillMaxWidth())
    }
}

/** The button that saves, floating over the photos. [selected] is null while not selecting. */
@Composable
fun SaveBar(
    browse: Browse,
    shown: List<PhotoItem>,
    selected: List<PhotoItem>?,
    onSave: (Set<String>) -> Unit,
) {
    if (browse.items.isEmpty() || browse.problem != null || browse.isReconnecting) return
    // The result of a finished transfer has buttons of its own.
    if (selected == null && browse.transfer != null && !browse.isSaving) return
    val open = (selected ?: shown).filter { it.canSave }
    if (selected == null && open.isEmpty() && !browse.isLoading) return
    val label =
        when {
            selected == null && browse.isLoading -> stringResource(R.string.save_all)
            selected == null && browse.isSaving -> stringResource(R.string.add_remaining, open.size)
            selected == null && open.size == shown.size ->
                stringResource(R.string.save_all_count, open.size)
            selected == null -> stringResource(R.string.save_remaining, open.size)
            selected.isEmpty() -> stringResource(R.string.select_to_save)
            open.isEmpty() -> stringResource(R.string.nothing_to_save)
            browse.isSaving -> stringResource(R.string.add_count, open.size)
            else -> stringResource(R.string.save_count, open.size)
        }
    // Adding to a transfer isn't as important as the transfer itself.
    val isExtra = selected == null && browse.isSaving
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val already = if (selected == null) 0 else selected.size - open.size
        if (already > 0) {
            Text(
                stringResource(R.string.already_count, already),
                Modifier.padding(bottom = 8.dp)
                    .shadow(3.dp, CircleShape)
                    .background(scheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        Button(
            { onSave(open.ids()) },
            Modifier.shadow(6.dp, CircleShape).mainButtonHeight(),
            enabled = open.isNotEmpty() && !browse.isLoading,
            shape = CircleShape,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = if (isExtra) scheme.secondaryContainer else scheme.primary,
                    contentColor = if (isExtra) scheme.onSecondaryContainer else scheme.onPrimary,
                    // The usual ones let the photos shine through.
                    disabledContainerColor = scheme.secondaryContainer,
                    disabledContentColor = scheme.onSurfaceVariant,
                ),
            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp),
        ) {
            Text(label)
        }
    }
}
