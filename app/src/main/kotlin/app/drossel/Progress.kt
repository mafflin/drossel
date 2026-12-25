package app.drossel

import drossel.camera.Photo

/** How far the work with a camera is, both for transfers and the remote control. */
enum class Step {
    JOIN,
    FIND,
    LIST,
    SAVE,
    DONE,
}

enum class Problem(
    /** Whether the camera is still there, so that trying again can continue right away. */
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
    /** Not on the phone, and nobody asked for it. */
    NEW,
    WAITING,
    SAVING,
    SAVED,
    ALREADY_SAVED,
    FAILED,
}

/** A small JPEG from the camera. Only equal to itself, so comparing photos stays quick. */
class Thumbnail(val jpeg: ByteArray)

data class PhotoItem(
    val photo: Photo,
    val status: PhotoStatus,
    /** Null until it has arrived. */
    val thumbnail: Thumbnail? = null,
) {
    /** On the phone, whether from this transfer or an earlier one. */
    val isSaved: Boolean
        get() = status == PhotoStatus.SAVED || status == PhotoStatus.ALREADY_SAVED

    /** Not on the phone, and not in a transfer that's going to save it. */
    val canSave: Boolean
        get() = status == PhotoStatus.NEW || status == PhotoStatus.FAILED
}

/** For when saving stops: the photo that was being saved has to wait for another try. */
fun List<PhotoItem>.withoutSaving(): List<PhotoItem> = map {
    if (it.status == PhotoStatus.SAVING) it.copy(status = PhotoStatus.WAITING) else it
}

/** How far saving several photos is. */
class SavingProgress(
    /** Photos that are done, including the failed ones. */
    private val finished: Int,
    wanted: Int,
    /** Bytes of the current photo. */
    private val received: Long = 0,
    /** Size of the current photo, or null if it's unknown or there is none. */
    private val size: Long? = null,
) {
    val total: Int = wanted.coerceAtLeast(1)

    /** The number of the current photo, starting at 1. */
    val current: Int
        get() = (finished + 1).coerceAtMost(total)

    /** Counts only finished photos. */
    val percent: Int
        get() = 100 * finished / total

    /** From 0 to 1, including the part of the current photo that has arrived. */
    val fraction: Float
        get() {
            val part =
                if (size != null && size > 0) (received.toFloat() / size).coerceIn(0f, 1f) else 0f
            return (finished + part) / total
        }
}
