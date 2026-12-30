package drossel.camera

import java.io.IOException
import java.net.SocketTimeoutException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Only in the description of the remote control. */
internal const val REMOTE_ADDRESS_FIELD = "X_ScalarWebAPI_ActionList_URL"

/** The part of the remote control's address that takes the requests. */
private const val CAMERA_SERVICE = "camera"

/** Finds a camera's remote control at one of the [descriptions]. */
internal class RemoteFinder(
    private val calls: RemoteCalls,
    private val descriptions: List<HttpUrl>,
) {
    class FoundRemote(
        /** Takes the requests. */
        val address: HttpUrl,
        val model: String?,
    )

    /** Throws [CameraException.NotInRemoteMode] if the camera is in another mode. */
    suspend fun find(): FoundRemote {
        val errors = mutableListOf<IOException>()
        for (address in descriptions) {
            try {
                val description = fetchDescription(address) ?: continue
                return parseDescription(description, address) ?: continue
            } catch (e: IOException) {
                errors += e
            }
        }
        val hasAnswered = errors.size < descriptions.size
        // After a timeout, the remote control may be open, but slow.
        val hasTimedOut = errors.any { error -> error is SocketTimeoutException }
        if (hasAnswered && !hasTimedOut) throw CameraException.NotInRemoteMode()
        throw CameraException.Unreachable(errors.lastOrNull() ?: IOException("No address to try"))
    }

    /** Null for a link to anywhere but the camera, which must never be followed. */
    fun cameraUrl(text: String): HttpUrl? =
        text.toHttpUrlOrNull()?.takeIf { url ->
            descriptions.any { description -> description.host == url.host }
        }

    /** Null if the camera has nothing at [address]. */
    private suspend fun fetchDescription(address: HttpUrl): String? {
        return try {
            calls.fetchText(address)
        } catch (_: SocketTimeoutException) {
            calls.fetchText(address) // A single request can get lost.
        }
    }

    /** Null if it's not about the remote control. */
    private fun parseDescription(description: String, address: HttpUrl): FoundRemote? {
        val root =
            try {
                parseXml(description, address.encodedPath)
            } catch (_: CameraException.BadReply) {
                return null
            }
        val url = root.text(REMOTE_ADDRESS_FIELD)?.let(::cameraUrl) ?: return null
        val serviceUrl = url.newBuilder().addPathSegment(CAMERA_SERVICE).build()
        return FoundRemote(serviceUrl, findModel(root))
    }
}
