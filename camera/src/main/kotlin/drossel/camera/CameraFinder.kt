package drossel.camera

/** What's open on the camera. */
public enum class CameraMode {
    /** Send to Smartphone, with Select on This Device. */
    PICK,
    /** Send to Smartphone, with Select on Smartphone. */
    BROWSE,
    REMOTE,
}

/** Finds out what's open on the camera. The phone must already be on its Wi-Fi. */
public class CameraFinder(private val camera: SonyCamera, private val remote: SonyRemote) {
    /** Throws [CameraException.Unreachable] if the camera isn't answering. */
    public suspend fun findMode(): CameraMode {
        if (isInRemoteMode()) return CameraMode.REMOTE
        return if (camera.hasPickedFiles()) CameraMode.PICK else CameraMode.BROWSE
    }

    private suspend fun isInRemoteMode(): Boolean {
        val answer =
            try {
                camera.hasRemoteControl()
            } catch (_: CameraException.Unreachable) {
                null // The a5100 closes the address for photos in remote control mode.
            }
        return answer ?: remote.isOpen()
    }
}
