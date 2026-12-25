package drossel.camera

import java.net.HttpURLConnection
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** Every camera has this address on its own Wi-Fi. */
internal const val CAMERA_HOST = "192.168.122.1"

/** How long the camera may take to accept a connection, and between two parts of a reply. */
internal val REQUEST_TIMEOUT = 15.seconds

internal fun OkHttpClient.forCamera(timeout: Duration): OkHttpClient =
    newBuilder()
        .proxy(Proxy.NO_PROXY)
        .followRedirects(false)
        .connectTimeout(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        .readTimeout(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        .build()

internal val Response.isOk: Boolean
    get() = code == HttpURLConnection.HTTP_OK

/** [what] says what was asked for, for the error message. */
internal fun Response.requireOk(what: String) {
    if (!isOk) throw CameraException.Refused(code, what)
}

/**
 * Runs a request on a background thread. Cancelling closes the connection right away, and this only
 * returns once [read] has stopped, so nothing is still writing to a file.
 */
internal suspend fun <T> OkHttpClient.fetch(request: Request, read: (Response) -> T): T {
    val call = newCall(request)
    try {
        return coroutineScope {
            val canceller =
                launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        call.cancel()
                    }
                }
            try {
                withContext(Dispatchers.IO) { call.execute().use(read) }
            } finally {
                canceller.cancel()
            }
        }
    } catch (e: Exception) {
        // A cancelled request fails with an IOException. Report it as the cancellation it is.
        currentCoroutineContext().ensureActive()
        throw e
    }
}
