package drossel.camera

import java.io.IOException

public sealed class CameraException(message: String, cause: Throwable? = null) : Exception(message, cause) {

    /** No answer: the camera is asleep, out of range, or not in Send to Smartphone mode. */
    public class Unreachable(cause: IOException) : CameraException("The camera isn't answering", cause)

    /** The camera answered, but refused the request. */
    public class Refused(public val httpStatus: Int, what: String) :
        CameraException("The camera refused: $what (HTTP $httpStatus)")

    /** The camera sent something this module can't read. */
    public class BadReply(what: String, cause: Throwable? = null) :
        CameraException("Unreadable reply from the camera: $what", cause)

    /** The photo didn't arrive completely, even after retrying. */
    public class IncompleteDownload(name: String, cause: Throwable? = null) :
        CameraException("The camera didn't send all of $name", cause)

    /** The photo arrived but couldn't be written, for example because the phone is full. */
    public class CannotSave(override val cause: IOException) : CameraException("Couldn't save the photo", cause)
}
