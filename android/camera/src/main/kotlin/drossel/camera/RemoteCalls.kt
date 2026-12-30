package drossel.camera

import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Sends the requests of [SonyRemote]. */
internal class RemoteCalls(
    client: OkHttpClient,
    private val timing: RemoteTiming,
    private val log: (String) -> Unit,
) {
    // An automatic retry could take a second photo.
    private val client =
        client.forCamera(timing.timeout).newBuilder().retryOnConnectionFailure(false).build()
    private val quickClient = this.client.forCamera(timing.quickTimeout)
    private val videoClient = this.client.forCamera(timing.videoTimeout)
    private val patientClient =
        this.client
            .newBuilder()
            .readTimeout(timing.shootingTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .build()

    /** Where the camera takes requests. Null until that's known. */
    @Volatile private var address: HttpUrl? = null

    /** Live view pictures so far, for the log. */
    private val pictures = AtomicInteger()

    private val _unanswered = MutableSharedFlow<Unit>(extraBufferCapacity = MOST_WAITING)

    /** Emits for each request without an answer, even if a retry works. */
    val unanswered: SharedFlow<Unit> = _unanswered.asSharedFlow()

    /** It's not known whether cameras can handle parallel requests. */
    private val oneAtATime = Mutex()

    fun useAddress(found: HttpUrl) {
        address = found
    }

    fun countPicture() {
        pictures.incrementAndGet()
    }

    /** Only for requests that may arrive twice. Others get their turn between tries. */
    suspend fun repeat(
        method: String,
        vararg arguments: JsonElement,
        version: String = FIRST_VERSION,
    ): JsonArray {
        val failures = Failures()
        while (true) {
            val problem =
                try {
                    return callQuickly(method, *arguments, version = version)
                } catch (e: CameraException) {
                    e
                }
            // There's always a second try, even if the first took long to fail.
            val isFinal = problem is CameraException.Declined
            if (isFinal || failures.haveLasted(timing.repeatTime)) throw problem
            failures.add()
            delay(timing.retryDelay)
        }
    }

    suspend fun callQuickly(
        method: String,
        vararg arguments: JsonElement,
        version: String = FIRST_VERSION,
    ): JsonArray = oneAtATime.withLock { send(method, arguments.toList(), version, quickClient) }

    suspend fun call(method: String): JsonArray {
        return oneAtATime.withLock {
            send(method, arguments = emptyList(), FIRST_VERSION, client)
        }
    }

    /** For starting videos and switching to them, which takes longer than other settings. */
    suspend fun callForVideo(method: String, vararg arguments: JsonElement): JsonArray {
        return oneAtATime.withLock {
            send(method, arguments.toList(), FIRST_VERSION, videoClient)
        }
    }

    /** Holds up all other requests during [shoot], which may only use [callPatiently]. */
    suspend fun <T> withoutOthers(shoot: suspend () -> T): T = oneAtATime.withLock { shoot() }

    /** Waits as long as an exposure may take. Only within [withoutOthers]. */
    suspend fun callPatiently(method: String): JsonArray =
        send(method, arguments = emptyList(), FIRST_VERSION, patientClient)

    /** Null if the camera has nothing at [url]. */
    suspend fun fetchText(url: HttpUrl): String? =
        quickClient.fetch(request(url).build()) { response ->
            if (response.isOk) response.body.string() else null
        }

    suspend fun <T> fetch(url: HttpUrl, read: (Response) -> T): T =
        client.fetch(request(url).build(), read)

    private suspend fun send(
        method: String,
        arguments: List<JsonElement>,
        version: String,
        client: OkHttpClient,
    ): JsonArray {
        val wait = Wait()
        try {
            val result = post(method, arguments, version, client)
            logIfSlow(method, wait)
            return result
        } catch (e: CameraException) {
            log("$method failed after ${wait.describe()}: ${e.reason}")
            reportIfUnanswered(e)
            throw e
        }
    }

    private fun logIfSlow(method: String, wait: Wait) {
        if (wait.isSlow()) log("$method took ${wait.describe()}")
    }

    private fun reportIfUnanswered(problem: CameraException) {
        if (problem is CameraException.Unreachable) _unanswered.tryEmit(Unit)
    }

    /** For a request that starts now. */
    private inner class Wait {
        private val start = TimeSource.Monotonic.markNow()
        private val picturesBefore = pictures.get()

        fun isSlow(): Boolean = start.elapsedNow() >= SLOW

        fun describe(): String {
            val milliseconds = start.elapsedNow().inWholeMilliseconds
            return "$milliseconds ms, ${pictures.get() - picturesBefore} pictures meanwhile"
        }
    }

    private suspend fun post(
        method: String,
        arguments: List<JsonElement>,
        version: String,
        client: OkHttpClient,
    ): JsonArray {
        val body = buildJsonObject {
            put(METHOD_FIELD, method)
            put(PARAMETERS_FIELD, JsonArray(arguments))
            put(ID_FIELD, REQUEST_ID)
            put(VERSION_FIELD, version)
        }
        val url = checkNotNull(address) { "Call connect() first" }
        val request = request(url).post(body.toString().toRequestBody(JSON)).build()
        val reply =
            try {
                client.fetch(request) { response ->
                    response.requireOk(method)
                    response.body.string()
                }
            } catch (e: IOException) {
                throw CameraException.Unreachable(e)
            }
        return readResult(reply, method)
    }

    private fun readResult(reply: String, method: String): JsonArray {
        val json =
            try {
                Json.parseToJsonElement(reply) as? JsonObject
            } catch (e: SerializationException) {
                throw CameraException.BadReply(method, e)
            }
        val error = json?.get(ERROR_FIELD) as? JsonArray
        if (error != null) {
            val code = (error.firstOrNull() as? JsonPrimitive)?.intOrNull
            throw CameraException.Declined(code ?: UNKNOWN_ERROR, method)
        }
        return json?.get(RESULT_FIELD) as? JsonArray ?: throw CameraException.BadReply(method)
    }

    // Reusing a connection that the camera has closed would fail.
    private fun request(url: HttpUrl) =
        Request.Builder().url(url).header(CONNECTION_HEADER, CLOSE_AFTER_REPLY)

    companion object {
        const val FIRST_VERSION = "1.0"

        private const val CONNECTION_HEADER = "Connection"
        private const val CLOSE_AFTER_REPLY = "close"

        private const val METHOD_FIELD = "method"
        private const val PARAMETERS_FIELD = "params"
        private const val ID_FIELD = "id"
        private const val VERSION_FIELD = "version"
        private const val ERROR_FIELD = "error"
        private const val RESULT_FIELD = "result"

        /** Unanswered requests that nobody has collected yet. Any more are dropped. */
        private const val MOST_WAITING = 8
        private const val REQUEST_ID = 1
        private const val UNKNOWN_ERROR = 0
        private val SLOW = 1.5.seconds
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
