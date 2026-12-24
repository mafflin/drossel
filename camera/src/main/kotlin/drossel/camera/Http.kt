package drossel.camera

import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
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

internal fun OkHttpClient.forCamera(timeout: Duration): OkHttpClient = newBuilder()
    .proxy(Proxy.NO_PROXY)
    .followRedirects(false)
    .connectTimeout(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
    .readTimeout(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
    .build()

/**
 * Runs a request on a background thread. Cancelling closes the connection right away, and
 * this only returns once [read] has stopped, so nothing is still writing to a file.
 */
internal suspend fun <T> OkHttpClient.fetch(request: Request, read: (Response) -> T): T {
    val call = newCall(request)
    try {
        return coroutineScope {
            val canceller = launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) {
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
