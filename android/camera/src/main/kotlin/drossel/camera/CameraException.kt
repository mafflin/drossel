package drossel.camera

import java.io.IOException

public sealed class CameraException(message: String, cause: Throwable? = null) :
    Exception(message, cause) {

    /** For the log. */
    public val reason: String
        get() = listOfNotNull(message, cause?.toString()).joinToString(": ")

    /** The camera is asleep, out of range, or not in the right mode. */
    public class Unreachable(cause: IOException) :
        CameraException("The camera isn't answering", cause)

    public class Refused(public val httpStatus: Int, what: String) :
        CameraException("The camera refused: $what (HTTP $httpStatus)")

    /** The camera may be in Send to Smartphone mode. */
    public class NotInRemoteMode : CameraException("The camera's remote control isn't open")

    /** Usually because of the camera's current settings. Only thrown by the remote control. */
    public class Declined(public val code: Int, what: String) :
        CameraException("The camera declined: $what (error $code)")

    /** Most likely the camera couldn't focus. */
    public class NoPhotoTaken : CameraException("The camera didn't take the photo")

    public class BadReply(what: String, cause: Throwable? = null) :
        CameraException("Unreadable reply from the camera: $what", cause)

    public class IncompleteDownload(name: String, cause: Throwable? = null) :
        CameraException("The camera didn't send all of $name", cause)

    /** For example because the phone is full. */
    public class CannotSave(override val cause: IOException) :
        CameraException("Couldn't save the photo", cause)
}
