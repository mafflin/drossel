package app.drossel.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.drossel.PhotoItem
import app.drossel.PhotoStatus
import app.drossel.Problem
import app.drossel.R
import app.drossel.SavedCamera
import app.drossel.Step
import app.drossel.title
import kotlin.math.abs

/** What the user can do about a problem. */
class ProblemActions(
    val retry: () -> Unit,
    val checkPassword: () -> Unit,
    val openSettings: () -> Unit,
    /** Null where Browse all makes no sense. */
    val browseAll: (() -> Unit)? = null,
)

@Composable
fun StopDialog(onStop: () -> Unit, onKeepGoing: () -> Unit) =
    AlertDialog(
        onDismissRequest = onKeepGoing,
        title = { Text(stringResource(R.string.stop_title)) },
        text = { Text(stringResource(R.string.stop_text)) },
        confirmButton = { TextButton(onStop) { Text(stringResource(R.string.stop)) } },
        dismissButton = { TextButton(onKeepGoing) { Text(stringResource(R.string.keep_going)) } },
    )

/** The steps until there is something to show, and [problem] if one of them failed. */
@Composable
fun Connecting(
    step: Step,
    @StringRes listLabel: Int,
    problem: Problem?,
    @StringRes keepOpen: Int = R.string.keep_open,
    problemCard: @Composable () -> Unit,
) {
    // A missing folder is noticed before the first step, so no step has failed.
    val steps =
        if (problem == Problem.FOLDER) {
            emptyList()
        } else {
            listOf(
                Step.JOIN to R.string.step_join,
                Step.FIND to R.string.step_find,
                Step.LIST to listLabel,
            )
        }
    val stepList =
        @Composable {
            for ([each, label] in steps) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    StepMark(done = each < step, active = each == step, failed = problem != null)
                    Text(
                        stringResource(label),
                        color =
                            if (each <= step) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    val scrolling =
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)
    if (isSideways() && problem != null && steps.isNotEmpty()) {
        Row(scrolling, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                stepList()
            }
            Box(Modifier.weight(1f)) {
                CompositionLocalProvider(LocalHasWideCards provides false, content = problemCard)
            }
        }
        return
    }
    Column(
        scrolling.then(if (isSideways()) Centered else Modifier),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        stepList()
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
private fun StepMark(done: Boolean, active: Boolean, failed: Boolean) {
    val colors = MaterialTheme.colorScheme
    when {
        done -> Mark(R.drawable.ic_check, colors.tertiary, colors.onTertiary, 32)
        active && failed -> Mark(R.drawable.ic_error, colors.error, colors.onError, 32)
        active -> CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
        else -> Box(Modifier.size(32.dp).border(2.dp, colors.outlineVariant, CircleShape))
    }
}

@Composable
fun Mark(
    @DrawableRes icon: Int,
    background: Color,
    tint: Color,
    size: Int,
    modifier: Modifier = Modifier,
) =
    Box(
        modifier.size(size.dp).background(background, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            Modifier.size((size * 0.75f).dp),
            tint,
        )
    }

/** Whether a [StatusCard] has the whole width of the screen, or most of it. */
private val LocalHasWideCards = staticCompositionLocalOf { true }

/**
 * Sideways, the buttons are next to the text to save height. [onClose] adds a button in the corner
 * that only closes the card.
 */
@Composable
fun StatusCard(
    title: String,
    isProblem: Boolean = false,
    onClose: (() -> Unit)? = null,
    buttons: @Composable () -> Unit,
    content: @Composable () -> Unit,
) =
    Card(
        Modifier.fillMaxWidth(),
        shape = CardShape,
        colors =
            with(MaterialTheme.colorScheme) {
                if (isProblem) CardDefaults.cardColors(errorContainer, onErrorContainer)
                else CardDefaults.cardColors(surfaceContainer, onSurface)
            },
    ) {
        if (isSideways() && LocalHasWideCards.current) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    content()
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
                if (onClose != null) CloseButton(onClose)
            }
        } else {
            Box(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        title,
                        Modifier.padding(end = if (onClose != null) 36.dp else 0.dp),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    content()
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
                }
                if (onClose != null)
                    CloseButton(onClose, Modifier.align(Alignment.TopEnd).padding(4.dp))
            }
        }
    }

@Composable
private fun CloseButton(onClose: () -> Unit, modifier: Modifier = Modifier) =
    IconButton(onClose, modifier) {
        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close))
    }

/**
 * [saved] says how far it got, if saving had started. [moreButtons] come after the ones for
 * [problem].
 */
@Composable
fun ProblemCard(
    problem: Problem,
    camera: SavedCamera,
    mode: CameraMode,
    folderName: String,
    actions: ProblemActions,
    saved: String? = null,
    onClose: (() -> Unit)? = null,
    moreButtons: @Composable () -> Unit = {},
) {
    val isRemote = mode == CameraMode.REMOTE
    val text =
        when (problem) {
            Problem.WIFI -> if (isRemote) R.string.problem_wifi_remote else R.string.problem_wifi
            Problem.NO_ANSWER ->
                if (isRemote) R.string.problem_no_answer_remote else R.string.problem_no_answer
            Problem.WRONG_MODE -> R.string.problem_mode
            Problem.BAD_REPLY -> if (isRemote) R.string.problem_live else R.string.problem_reply
            Problem.NOTHING_PICKED -> R.string.problem_nothing
            Problem.ONLY_RAW -> R.string.problem_raw
            Problem.SMALL_COPIES -> R.string.problem_small
            Problem.FOLDER -> R.string.problem_folder
            Problem.DISCONNECTED ->
                if (mode == CameraMode.PICK) R.string.problem_lost else R.string.problem_lost_browse
            Problem.STORAGE -> R.string.problem_storage
            Problem.SOME_FAILED -> R.string.problem_some
        }
    StatusCard(
        stringResource(
            if (isRemote && problem == Problem.BAD_REPLY) R.string.problem_live_title
            else problem.title
        ),
        isProblem = true,
        onClose = onClose,
        buttons = {
            if (problem == Problem.FOLDER) {
                Button(actions.openSettings) { Text(stringResource(R.string.open_settings)) }
                TextButton(actions.retry) { Text(stringResource(R.string.try_again)) }
            } else {
                Button(actions.retry) { Text(stringResource(R.string.try_again)) }
            }
            if (problem == Problem.WIFI)
                TextButton(actions.checkPassword) { Text(stringResource(R.string.check_password)) }
            if (
                (problem == Problem.NOTHING_PICKED || problem == Problem.ONLY_RAW) &&
                    actions.browseAll != null
            ) {
                TextButton(actions.browseAll) { Text(stringResource(R.string.browse_all)) }
            }
            moreButtons()
        },
    ) {
        if (saved != null) Text(saved)
        Text(
            if (problem == Problem.FOLDER) stringResource(text, folderName)
            else stringResource(text)
        )
        val needsSteps =
            when (problem) {
                Problem.NOTHING_PICKED,
                Problem.ONLY_RAW,
                Problem.NO_ANSWER,
                Problem.WRONG_MODE -> true
                Problem.WIFI -> isRemote
                else -> false
            }
        if (needsSteps) CameraSteps(camera.model, mode)
    }
}

/** One photo in a grid. [faded] photos stand back behind the others. */
@Composable
fun PhotoTile(item: PhotoItem, image: ImageBitmap?, faded: Boolean, selected: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val name = item.photo.name
    val label =
        when (item.status) {
            PhotoStatus.NEW -> name
            PhotoStatus.WAITING -> stringResource(R.string.photo_waiting, name)
            PhotoStatus.SAVING -> stringResource(R.string.photo_saving, name)
            PhotoStatus.SAVED,
            PhotoStatus.ALREADY_SAVED -> stringResource(R.string.photo_saved, name)
            PhotoStatus.FAILED -> stringResource(R.string.photo_failed, name)
        }
    val shrink by animateFloatAsState(if (selected) 1f else 0f)
    val background by
        animateColorAsState(if (selected) colors.primaryContainer else colors.surfaceVariant)
    Box(
        Modifier.aspectRatio(1f).background(background).clearAndSetSemantics {
            contentDescription = label
        }
    ) {
        if (image != null) {
            Image(
                image,
                contentDescription = null,
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = 1f - 0.2f * shrink
                    scaleY = scaleX
                    shape = RoundedCornerShape(14.dp * shrink)
                    clip = shrink > 0f
                },
                contentScale = if (image.hasBars()) CropBars else ContentScale.Crop,
                alpha = if (faded) 0.45f else 1f,
            )
        }
        val corner = Modifier.align(Alignment.BottomEnd).padding(6.dp)
        when {
            item.isSaved ->
                Mark(R.drawable.ic_check, colors.tertiary, colors.onTertiary, 24, corner)
            item.status == PhotoStatus.FAILED ->
                Mark(R.drawable.ic_error, colors.error, colors.onError, 24, corner)
            item.status == PhotoStatus.SAVING ->
                CircularProgressIndicator(corner.size(24.dp), strokeWidth = 3.dp)
        }
    }
}

/** The camera's thumbnails are 4:3, with black bars around the usual 3:2 photo. */
private fun ImageBitmap.hasBars() =
    abs(maxOf(width, height) / minOf(width, height).toFloat() - 4f / 3) < 0.02f

/** The bars take 1/9 of the height. A bit more hides their blurry edges. */
private val CropBars =
    object : ContentScale {
        override fun computeScaleFactor(srcSize: Size, dstSize: Size) =
            ContentScale.Crop.computeScaleFactor(srcSize, dstSize) * 1.14f
    }

/**
 * If the screen turned off, Android could put the app and the Wi-Fi to sleep. While saving, that's
 * not needed, because [app.drossel.TransferService] keeps them going.
 */
@Composable
fun KeepScreenOn() {
    // Otherwise it would switch this off again for the next screen.
    if (LocalIsLeaving.current) return
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

fun openGallery(context: Context) {
    val gallery = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
    val images = Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
    for (intent in listOf(gallery, images)) {
        try {
            return context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            // Try the next one.
        }
    }
}
