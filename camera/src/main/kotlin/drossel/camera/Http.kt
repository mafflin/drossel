package drossel.camera

import java.io.IOException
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
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** For connecting, and between two parts of a reply. */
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

internal fun Response.requireOk(what: String) {
    if (!isOk) throw CameraException.Refused(code, what)
}

/**
 * Cancelling closes the connection right away. This only returns once [read] has stopped, so
 * nothing is still writing to a file.
 */
internal suspend fun <T> OkHttpClient.fetch(request: Request, read: (Response) -> T): T {
    val call = newCall(request)
    try {
        return executeCancellably(call, read)
    } catch (e: IOException) {
        // A cancelled request fails with an IOException, so report the cancellation instead.
        currentCoroutineContext().ensureActive()
        throw e
    } catch (e: CameraException) {
        // The same, if [read] has wrapped it.
        currentCoroutineContext().ensureActive()
        throw e
    }
}

private suspend fun <T> executeCancellably(call: Call, read: (Response) -> T): T = coroutineScope {
    val canceller =
        launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) { cancelWithCoroutine(call) }
    try {
        withContext(Dispatchers.IO) { call.execute().use(read) }
    } finally {
        canceller.cancel()
    }
}

private suspend fun cancelWithCoroutine(call: Call) {
    try {
        awaitCancellation()
    } finally {
        call.cancel()
    }
}
