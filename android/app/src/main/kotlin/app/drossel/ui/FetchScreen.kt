package app.drossel.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.PluralsRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.drossel.Fetch
import app.drossel.PhotoItem
import app.drossel.PhotoStatus
import app.drossel.R
import app.drossel.Step
import drossel.camera.CameraMode

private const val BYTES_PER_MB = 1e6

@Composable
fun FetchScreen(
    fetch: Fetch,
    folderName: String,
    actions: ProblemActions,
    onLeave: () -> Unit,
    isAskedToStop: Boolean = false,
    onStopQuestionShown: () -> Unit = {},
) {
    if (fetch.isRunning && fetch.step < Step.SAVE) KeepScreenOn()

    // Back and Cancel are easy to hit by accident, so they ask first.
    val isSaving = fetch.isRunning && fetch.step == Step.SAVE
    var isAsking by rememberSaveable(isSaving) { mutableStateOf(false) }
    AnswerStopRequest(isAskedToStop, onStopQuestionShown) { if (isSaving) isAsking = true }
    val onBack = { if (isSaving) isAsking = true else onLeave() }
    val isLeaving = LocalIsLeaving.current
    BackHandler(!isLeaving, onBack)
    // A restored `isAsking` may be from an earlier transfer.
    val showsQuestion = isSaving && isAsking && !isLeaving
    if (showsQuestion) StopDialog(onStop = onLeave, onKeepGoing = { isAsking = false })

    // Connecting again scrolls back to the card.
    val grid = key(fetch.step < Step.SAVE) { rememberLazyGridState() }
    Scaffold(
        topBar = { TopBar(fetch.camera.name, onBack, isScrolled = grid.canScrollBackward) },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            FetchSteps(fetch, folderName, grid, actions, onLeave, onCancel = onBack)
        }
    }
}

@Composable
private fun FetchSteps(
    fetch: Fetch,
    folderName: String,
    grid: LazyGridState,
    actions: ProblemActions,
    onLeave: () -> Unit,
    onCancel: () -> Unit,
) {
    if (fetch.step < Step.SAVE) {
        Connecting(fetch.step, R.string.step_list, fetch.problem) {
            FetchProblem(fetch, folderName, actions)
        }
    } else {
        FetchedPhotos(fetch, grid) { FetchCard(fetch, folderName, actions, onLeave, onCancel) }
    }
}

@Composable
private fun FetchCard(
    fetch: Fetch,
    folderName: String,
    actions: ProblemActions,
    onLeave: () -> Unit,
    onCancel: () -> Unit,
) {
    when {
        fetch.problem != null -> FetchProblem(fetch, folderName, actions)
        fetch.step == Step.DONE -> DoneCard(fetch, folderName, onLeave)
        else -> SavingCard(fetch, onCancel)
    }
}

@Composable
private fun FetchProblem(fetch: Fetch, folderName: String, actions: ProblemActions) {
    val problem = fetch.problem ?: return
    val saved = fetch.count(PhotoStatus.SAVED)
    val soFar = stringResource(R.string.saved_so_far, saved, fetch.wanted)
    ProblemCard(
        problem,
        fetch.camera,
        CameraMode.PICK,
        actions,
        folderName,
        saved = if (fetch.step == Step.SAVE) soFar else null,
    )
}

/** Below a [card] that says how it's going. */
@Composable
private fun FetchedPhotos(fetch: Fetch, grid: LazyGridState, card: @Composable () -> Unit) {
    val isSaving = fetch.isRunning && fetch.step == Step.SAVE
    // Brings the card back when there's news.
    LaunchedEffect(isSaving) { if (!isSaving) grid.animateScrollToItem(0) }
    PhotoGrid(state = grid) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).announced()) { card() }
        }
        items(fetch.items, key = { photoItem -> photoItem.photo.id }) { photoItem ->
            FetchedPhoto(photoItem)
        }
    }
}

@Composable
private fun FetchedPhoto(photoItem: PhotoItem) {
    val image by
        produceState<ImageBitmap?>(initialValue = null, photoItem.thumbnail) {
            value = photoItem.thumbnail?.let { thumbnail -> decodePicture(thumbnail.jpeg) }
        }
    PhotoTile(photoItem, image)
}

@Composable
private fun SavingCard(fetch: Fetch, onCancel: () -> Unit) {
    val progress = fetch.progress
    val total = fetch.total?.takeIf { bytes -> bytes > 0 }
    StatusCard(
        stringResource(R.string.saving, progress.current, progress.total),
        buttons = { TextButton(onCancel) { Text(stringResource(R.string.cancel)) } },
    ) {
        if (total != null) {
            Text(
                stringResource(
                    R.string.progress_mb,
                    fetch.received / BYTES_PER_MB,
                    total / BYTES_PER_MB,
                ),
                // Changes too often to read it out.
                Modifier.clearAndSetSemantics {},
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LinearProgressIndicator(progress = { progress.fraction }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun DoneCard(fetch: Fetch, folderName: String, onLeave: () -> Unit) {
    val context = LocalContext.current
    val saved = fetch.count(PhotoStatus.SAVED)
    val already = fetch.count(PhotoStatus.ALREADY_SAVED)
    val title =
        if (saved > 0) {
            pluralStringResource(R.plurals.photos_saved, saved, saved)
        } else {
            stringResource(R.string.already_title)
        }
    StatusCard(
        title,
        buttons = {
            Button({ openGallery(context) }) { Text(stringResource(R.string.open_gallery)) }
            TextButton(onLeave) { Text(stringResource(R.string.done)) }
        },
    ) {
        // Photos saved before may be in another folder.
        if (saved > 0) Text(stringResource(R.string.saved_where, folderName))
        if (saved > 0) CountText(R.plurals.already_saved, already)
        CountText(R.plurals.raw_skipped, fetch.skippedRaw)
        CountText(R.plurals.small_skipped, fetch.skippedSmall)
    }
}

/** Nothing if [count] is 0. */
@Composable
private fun CountText(@PluralsRes text: Int, count: Int) {
    if (count > 0) Text(pluralStringResource(text, count, count))
}
