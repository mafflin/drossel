package drossel.camera

import java.time.LocalDateTime
import okhttp3.HttpUrl

private const val RAW_EXTENSION = ".ARW"

public data class Photo(
    /** The camera assigns new IDs every session. */
    val id: String,
    /** For example `DSC00001.JPG`. */
    val name: String,
    /** Camera local time. */
    val takenAt: LocalDateTime?,
    /** Whether it was picked on the camera. */
    val isPicked: Boolean,
    /** Null if the camera only offers reduced copies. */
    val original: PhotoFile?,
    /** Reduced JPEG copies, smallest first. */
    val previews: List<PhotoFile>,
) {
    val isRaw: Boolean
        get() = isRawName(name)

    /** Happens if the camera's send size is 2M. RAW files are never offered over Wi-Fi. */
    val isOriginalWithheld: Boolean
        get() = original == null && !isRaw
}

public data class PhotoFile(
    val url: HttpUrl,
    /** The name on the card. Only save an original with it. */
    val saveName: String,
    val kind: Kind,
    /** In bytes. Usually only known for originals. */
    val size: Long?,
) {
    val isRaw: Boolean
        get() = isRawName(saveName)

    public enum class Kind {
        THUMBNAIL,
        SMALL,
        LARGE,
        ORIGINAL,
    }
}

internal fun isRawName(name: String): Boolean = name.endsWith(RAW_EXTENSION, ignoreCase = true)
