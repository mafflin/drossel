package drossel.camera

import java.io.IOException

public sealed class CameraException(message: String, cause: Throwable? = null) :
    Exception(message, cause) {

    /** For a log: what went wrong, and what caused it. */
    public val reason: String
        get() = listOfNotNull(message, cause?.toString()).joinToString(": ")

    /** No answer: the camera is asleep, out of range, or not in the right mode. */
    public class Unreachable(cause: IOException) :
        CameraException("The camera isn't answering", cause)

    /** The camera answered, but refused the request. */
    public class Refused(public val httpStatus: Int, what: String) :
        CameraException("The camera refused: $what (HTTP $httpStatus)")

    /**
     * The camera answers, but its remote control isn't open. It may be in Send to Smartphone mode.
     */
    public class NotInRemoteMode : CameraException("The camera's remote control isn't open")

    /** The remote control refused the request, usually because of the camera's current settings. */
    public class Declined(public val code: Int, what: String) :
        CameraException("The camera declined: $what (error $code)")

    /** The camera tried but didn't take the photo, most likely because it couldn't focus. */
    public class NoPhotoTaken : CameraException("The camera didn't take the photo")

    /** The camera sent something this module can't read. */
    public class BadReply(what: String, cause: Throwable? = null) :
        CameraException("Unreadable reply from the camera: $what", cause)

    /** The photo didn't arrive completely, even after retrying. */
    public class IncompleteDownload(name: String, cause: Throwable? = null) :
        CameraException("The camera didn't send all of $name", cause)

    /** The photo arrived but couldn't be written, for example because the phone is full. */
    public class CannotSave(override val cause: IOException) :
        CameraException("Couldn't save the photo", cause)
}
