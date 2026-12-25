package app.drossel.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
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
import app.drossel.PhotoStatus
import app.drossel.R
import app.drossel.Step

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

    // Back and Cancel are easy to hit by accident, so they ask first while photos are being saved.
    val saving = fetch.isRunning && fetch.step == Step.SAVE
    var asking by rememberSaveable(saving) { mutableStateOf(false) }
    LaunchedEffect(isAskedToStop) {
        if (!isAskedToStop) return@LaunchedEffect
        if (saving) asking = true
        onStopQuestionShown()
    }
    val onBack = { if (saving) asking = true else onLeave() }
    val isLeaving = LocalIsLeaving.current
    BackHandler(!isLeaving, onBack)
    // Also check `saving`: a restored `asking` may be left over from an earlier transfer.
    if (saving && asking && !isLeaving)
        StopDialog(onStop = onLeave, onKeepGoing = { asking = false })

    val problemCard: @Composable () -> Unit = {
        fetch.problem?.let { problem ->
            ProblemCard(
                problem,
                fetch.camera,
                CameraMode.PICK,
                folderName,
                actions,
                saved =
                    if (fetch.step == Step.SAVE) {
                        stringResource(
                            R.string.saved_so_far,
                            fetch.count(PhotoStatus.SAVED),
                            fetch.wanted,
                        )
                    } else {
                        null
                    },
            )
        }
    }

    // Connecting again starts at the top again, where the card is.
    val grid = key(fetch.step < Step.SAVE) { rememberLazyGridState() }
    Scaffold(
        topBar = { TopBar(fetch.camera.name, onBack, isScrolled = grid.canScrollBackward) },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            if (fetch.step < Step.SAVE) {
                Connecting(fetch.step, R.string.step_list, fetch.problem, problemCard = problemCard)
            } else {
                // The card scrolls with the photos, so bring it back when there's news.
                LaunchedEffect(saving) { if (!saving) grid.animateScrollToItem(0) }
                PhotoGrid(state = grid) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).announced()) {
                            when {
                                fetch.problem != null -> problemCard()
                                fetch.step == Step.DONE -> DoneCard(fetch, folderName, onLeave)
                                else -> SavingCard(fetch, onCancel = onBack)
                            }
                        }
                    }
                    items(fetch.items, key = { it.photo.id }) { item ->
                        val image by
                            produceState<ImageBitmap?>(null, item.thumbnail) {
                                value = item.thumbnail?.let { decodePicture(it.jpeg) }
                            }
                        PhotoTile(item, image, faded = !item.isSaved)
                    }
                }
            }
        }
    }
}

@Composable
private fun SavingCard(fetch: Fetch, onCancel: () -> Unit) {
    val progress = fetch.progress
    val total = fetch.total?.takeIf { it > 0 }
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
                // Changes many times a second, so don't read it out.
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
    StatusCard(
        if (saved > 0) pluralStringResource(R.plurals.photos_saved, saved, saved)
        else stringResource(R.string.already_title),
        buttons = {
            Button({ openGallery(context) }) { Text(stringResource(R.string.open_gallery)) }
            TextButton(onLeave) { Text(stringResource(R.string.done)) }
        },
    ) {
        // Photos saved before may be in another folder.
        if (saved > 0) Text(stringResource(R.string.saved_where, folderName))
        if (saved > 0 && already > 0)
            Text(pluralStringResource(R.plurals.already_saved, already, already))
        if (fetch.skippedRaw > 0)
            Text(pluralStringResource(R.plurals.raw_skipped, fetch.skippedRaw, fetch.skippedRaw))
        if (fetch.skippedSmall > 0)
            Text(
                pluralStringResource(
                    R.plurals.small_skipped,
                    fetch.skippedSmall,
                    fetch.skippedSmall,
                )
            )
    }
}

private const val BYTES_PER_MB = 1e6
