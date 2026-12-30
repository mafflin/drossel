package app.drossel

import drossel.camera.Photo

const val MAX_PERCENT = 100

enum class Step {
    JOIN,
    FIND,
    LIST,
    SAVE,
    DONE,
}

/** Without a [link], the camera's Wi-Fi comes first. */
fun firstStep(link: CameraLink?): Step = if (link == null) Step.JOIN else Step.FIND

enum class Problem(
    /** Whether trying again can continue right away. */
    val keepsConnection: Boolean = false
) {
    WIFI,
    NO_ANSWER,
    BAD_REPLY,
    NOTHING_PICKED,
    ONLY_RAW,
    SMALL_COPIES,
    FOLDER(keepsConnection = true),
    DISCONNECTED,
    STORAGE(keepsConnection = true),
    SOME_FAILED(keepsConnection = true),

    /** The camera's remote control isn't open. */
    WRONG_MODE,
}

enum class PhotoStatus {
    /** Not on the phone or in a transfer. */
    NEW,
    WAITING,
    SAVING,
    SAVED,
    ALREADY_SAVED,
    FAILED,
}

/** Only equal to itself, so that comparing photos stays quick. */
class Thumbnail(val jpeg: ByteArray)

data class PhotoItem(
    val photo: Photo,
    val status: PhotoStatus,
    /** Null until it has arrived. */
    val thumbnail: Thumbnail? = null,
) {
    /** In this transfer or an earlier one. */
    val isSaved: Boolean
        get() = status == PhotoStatus.SAVED || status == PhotoStatus.ALREADY_SAVED

    val canSave: Boolean
        get() = status == PhotoStatus.NEW || status == PhotoStatus.FAILED
}

/** For when saving stops. The current photo has to wait again. */
fun List<PhotoItem>.withoutSaving(): List<PhotoItem> {
    return map { photoItem ->
        val isSaving = photoItem.status == PhotoStatus.SAVING
        if (isSaving) photoItem.copy(status = PhotoStatus.WAITING) else photoItem
    }
}

class SavingProgress(
    /** Includes failed photos. */
    private val finished: Int,
    wanted: Int,
    /** Bytes of the current photo. */
    private val received: Long = 0,
    /** Null if it's unknown or there's no current photo. */
    private val size: Long? = null,
) {
    val total: Int = wanted.coerceAtLeast(1)

    /** Starts at 1. */
    val current: Int
        get() = (finished + 1).coerceAtMost(total)

    /** Counts only finished photos. */
    val percent: Int
        get() = MAX_PERCENT * finished / total

    /** From 0 to 1, including part of the current photo. */
    val fraction: Float
        get() {
            val part =
                if (size != null && size > 0) {
                    (received.toFloat() / size).coerceIn(0f, 1f)
                } else {
                    0f
                }
            return (finished + part) / total
        }
}

fun List<PhotoItem>.ids(): Set<String> = mapTo(HashSet()) { photoItem -> photoItem.photo.id }
