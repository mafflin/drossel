package drossel.camera

import java.time.LocalDateTime
import okhttp3.HttpUrl

/** A photo the camera currently offers. */
public data class Photo(
    /** Valid for this connection only: the camera assigns new IDs every session. */
    val id: String,
    /** Name on the memory card, for example `DSC00001.JPG`. */
    val name: String,
    /** Camera local time. */
    val takenAt: LocalDateTime?,
    /** True if the user picked this photo on the camera. */
    val picked: Boolean,
    /** The untouched file from the card, or null if the camera only offers reduced copies. */
    val original: PhotoFile?,
    /** Reduced JPEG copies, smallest first. */
    val previews: List<PhotoFile>,
) {
    val isRaw: Boolean
        get() = isRawName(name)

    /**
     * True if the camera holds back the original of a normal photo. This happens when its send size
     * is set to 2M. RAW files are different: they are never offered over Wi-Fi.
     */
    val isOriginalWithheld: Boolean
        get() = original == null && !isRaw
}

/** One downloadable version of a photo. */
public data class PhotoFile(
    val url: HttpUrl,
    /** The name on the memory card. Only an original should be saved with it. */
    val saveName: String,
    val kind: Kind,
    /** Size announced by the camera. Usually only known for originals. */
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

internal fun isRawName(name: String): Boolean = name.endsWith(".ARW", ignoreCase = true)
