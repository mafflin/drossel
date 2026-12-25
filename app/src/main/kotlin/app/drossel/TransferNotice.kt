package app.drossel

import android.content.Context
import androidx.annotation.StringRes
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

/** What a notification says about a transfer. */
data class TransferNotice(
    val title: String,
    val text: String,
    /** Null while it's not known yet, or no longer matters. */
    val percent: Int? = null,
    val canCancel: Boolean = false,
)

/** For a transfer that's running. Only one of [fetch] and [browse] can be saving. */
fun Context.progressNotice(fetch: Fetch?, browse: Browse?): TransferNotice {
    val camera = (fetch?.camera ?: browse?.camera)?.name.orEmpty()
    return when {
        fetch != null && fetch.step == Step.SAVE -> saving(fetch.progress, camera)
        fetch == null && browse?.transfer != null && !browse.isReconnecting ->
            saving(
                browse.progress,
                browse.transfer.timeLeft?.let { timeLeft(it) } ?: camera,
            )
        fetch == null && browse?.isReconnecting == true ->
            TransferNotice(getString(R.string.reconnecting), camera)
        else -> TransferNotice(getString(R.string.connecting), camera)
    }
}

private fun Context.saving(progress: SavingProgress, text: String) =
    TransferNotice(
        getString(R.string.saving, progress.current, progress.total),
        text,
        percent = progress.percent,
        canCancel = true,
    )

/** For a transfer that has ended, or null if there's nothing to say. */
fun Context.resultNotice(fetch: Fetch?, browse: Browse?): TransferNotice? {
    val camera = fetch?.camera ?: browse?.camera ?: return null
    val problem = if (fetch != null) fetch.problem else browse?.problem
    val saved =
        (if (fetch != null) fetch.count(PhotoStatus.SAVED) else browse?.count(PhotoStatus.SAVED))
            ?: 0
    val total = if (fetch != null) fetch.wanted else browse?.transfer?.ids?.size ?: 0
    return when {
        problem != null ->
            TransferNotice(
                getString(problem.title),
                if (total > 0) getString(R.string.saved_so_far, saved, total) else camera.name,
            )
        saved > 0 ->
            TransferNotice(
                resources.getQuantityString(R.plurals.photos_saved, saved, saved),
                camera.name,
            )
        fetch != null -> TransferNotice(getString(R.string.already_title), camera.name)
        else -> null
    }
}

fun Context.timeLeft(left: Duration): String {
    return if (left > LONGEST_IN_SECONDS) {
        getString(R.string.minutes_left, left.toDouble(DurationUnit.MINUTES).roundToInt())
    } else {
        getString(
            R.string.seconds_left,
            ceil(left.toDouble(DurationUnit.SECONDS)).toInt().coerceAtLeast(1),
        )
    }
}

/** Anything longer is given in minutes. */
private val LONGEST_IN_SECONDS = 90.seconds

@get:StringRes
val Problem.title: Int
    get() =
        when (this) {
            Problem.WIFI -> R.string.problem_wifi_title
            Problem.NO_ANSWER -> R.string.problem_no_answer_title
            Problem.BAD_REPLY -> R.string.problem_reply_title
            Problem.NOTHING_PICKED -> R.string.problem_nothing_title
            Problem.ONLY_RAW -> R.string.problem_raw_title
            Problem.SMALL_COPIES -> R.string.problem_small_title
            Problem.FOLDER -> R.string.problem_folder_title
            Problem.DISCONNECTED -> R.string.problem_lost_title
            Problem.STORAGE -> R.string.problem_storage_title
            Problem.SOME_FAILED -> R.string.problem_some_title
            Problem.WRONG_MODE -> R.string.problem_mode_title
        }
