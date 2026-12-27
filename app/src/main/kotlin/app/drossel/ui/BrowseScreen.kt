package app.drossel.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.selected
import app.drossel.Browse
import app.drossel.PhotoChoice
import app.drossel.PhotoItem
import app.drossel.R
import app.drossel.Step
import app.drossel.Thumbnails
import app.drossel.ids
import drossel.camera.CameraMode

class BrowseActions(
    val problem: ProblemActions,
    val save: (ids: Set<String>) -> Unit,
    val cancelTransfer: () -> Unit,
    val disconnect: () -> Unit,
    /** Stays connected. */
    val goHome: () -> Unit,
    /** Stops everything and disconnects. */
    val leave: () -> Unit,
)

@Composable
fun BrowseScreen(
    browse: Browse,
    folderName: String,
    choice: PhotoChoice,
    thumbnails: Thumbnails,
    actions: BrowseActions,
    swipe: BackSwipe,
    isAskedToStop: Boolean,
    onStopQuestionShown: () -> Unit,
) {
    val questions = rememberBrowseQuestions(browse.isTransferring)
    if (browse.isLoading) KeepScreenOn()

    // After connecting again, the camera has new IDs.
    val selected =
        remember(choice.ids, browse.items) {
            browse.items.filter { item -> item.photo.id in choice.ids }
        }

    AnswerStopRequest(isAskedToStop, onStopQuestionShown) {
        if (browse.isTransferring) questions.stop = Question.CANCEL
    }
    val onlyGoesHome = onlyGoesHome(browse, choice)
    val onBack = {
        when {
            choice.isSelecting -> choice.stop()
            browse.isTransferring -> questions.stop = Question.LEAVE
            onlyGoesHome -> actions.goHome()
            else -> actions.leave()
        }
    }
    BackHandler(!onlyGoesHome && !LocalIsLeaving.current, onBack)
    // Not just `goHome`, because the camera may be lost during the swipe.
    SwipeBackHandler(swipe, onlyGoesHome, onBack)
    if (!LocalIsLeaving.current) BrowseDialogs(browse, questions, actions)

    if (browse.items.isEmpty() && browse.step != Step.DONE) {
        ConnectingToBrowse(browse, folderName, actions, onBack)
    } else {
        ListedPhotos(browse, folderName, choice, selected, thumbnails, actions, questions, onBack)
    }
}

val Browse.isTransferring
    get() = isSaving || isReconnecting

/** Whether Back leaves the camera connected and stops nothing. */
private fun onlyGoesHome(browse: Browse, choice: PhotoChoice): Boolean {
    val isIdle = browse.step == Step.DONE && !browse.isTransferring && browse.problem == null
    return isIdle && !choice.isSelecting
}

@Composable
private fun ConnectingToBrowse(
    browse: Browse,
    folderName: String,
    actions: BrowseActions,
    onBack: () -> Unit,
) =
    Scaffold(
        topBar = { TopBar(browse.camera.name, onBack) },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            Connecting(browse.step, R.string.step_browse, browse.problem) {
                browse.problem?.let { problem ->
                    ProblemCard(
                        problem,
                        browse.camera,
                        CameraMode.BROWSE,
                        folderName,
                        actions.problem,
                    )
                }
            }
        }
    }

@Composable
private fun ListedPhotos(
    browse: Browse,
    folderName: String,
    choice: PhotoChoice,
    selected: List<PhotoItem>,
    thumbnails: Thumbnails,
    actions: BrowseActions,
    questions: BrowseQuestions,
    onBack: () -> Unit,
) {
    val shown = rememberFiltered(browse.items, choice.onlyNew)
    val grid = rememberLazyGridState()
    val isScrolled = shown.isNotEmpty() && grid.canScrollBackward
    Scaffold(
        topBar = {
            if (choice.isSelecting) {
                SelectingTopBar(browse, choice, shown, selected.size)
            } else {
                BrowseTopBar(browse, choice, isScrolled, canSelect = shown.isNotEmpty(), onBack) {
                    questions.isAskingToDisconnect = true
                }
            }
        },
        bottomBar = {
            BottomBars(
                browse,
                transferBar = { BrowseTransferBar(browse, folderName, actions, questions) },
                saveBar = { BrowseSaveBar(browse, choice, shown, selected, actions.save) },
            )
        },
        contentWindowInsets = ScreenInsets,
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(top = insets.calculateTopPadding())) {
            val covered = PaddingValues(bottom = insets.calculateBottomPadding())
            PhotosHeader(browse, choice, isScrolled, Modifier.sidesOf(insets))
            Box(Modifier.sidesOf(insets)) {
                if (shown.isEmpty()) {
                    NoPhotos(browse, covered)
                } else {
                    Photos(shown, choice, thumbnails, grid, covered)
                }
            }
        }
    }
}

@Composable
private fun rememberFiltered(photos: List<PhotoItem>, onlyNew: Boolean) =
    remember(photos, onlyNew) {
        if (onlyNew) photos.filterNot { item -> item.isSaved } else photos
    }

@Composable
private fun BrowseSaveBar(
    browse: Browse,
    choice: PhotoChoice,
    shown: List<PhotoItem>,
    selected: List<PhotoItem>,
    onSave: (ids: Set<String>) -> Unit,
) =
    SaveBar(browse, shown, selected.takeIf { choice.isSelecting }) { ids ->
        choice.stop()
        onSave(ids)
    }

@Composable
private fun Modifier.sidesOf(insets: PaddingValues): Modifier {
    val direction = LocalLayoutDirection.current
    return padding(
        start = insets.calculateStartPadding(direction),
        end = insets.calculateEndPadding(direction),
    )
}

@Composable
private fun BrowseTransferBar(
    browse: Browse,
    folderName: String,
    actions: BrowseActions,
    questions: BrowseQuestions,
) =
    TransferBar(
        browse,
        folderName,
        actions,
        onCancel = {
            if (browse.isTransferring) {
                questions.stop = Question.CANCEL
            } else {
                actions.cancelTransfer()
            }
        },
    )

@Composable
private fun BottomBars(
    browse: Browse,
    transferBar: @Composable () -> Unit,
    saveBar: @Composable () -> Unit,
) {
    val latestTransferBar by rememberUpdatedState(transferBar)
    // Movable, because a new one wouldn't be read out when saving ends.
    val movableTransferBar = remember { movableContentOf { latestTransferBar() } }
    val sides = WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
    val modifier = Modifier.fillMaxWidth().windowInsetsPadding(ScreenInsets.only(sides))
    // The result has too many buttons to share the width.
    if (isSideways() && browse.isSaving) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { movableTransferBar() }
            saveBar()
        }
    } else {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            movableTransferBar()
            saveBar()
        }
    }
}
