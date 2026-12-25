package drossel.camera

import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSource

/**
 * The remote control of a Sony camera: Smart Remote Embedded on the a5100, Ctrl w/ Smartphone on
 * the a6400. Photos stay on the camera's card.
 *
 * The phone must already be on the camera's Wi-Fi. On Android, pass a [client] that uses that
 * network's socket factory, or requests may go out over mobile data.
 *
 * Call [connect] first. What works depends on the camera and its current settings, so look at
 * [status] before offering anything. Other functions throw [CameraException.Declined].
 */
public class SonyRemote(
    client: OkHttpClient = OkHttpClient(),
    /** Where the camera may describe its remote control. */
    private val descriptions: List<HttpUrl> = DESCRIPTIONS,
    timeout: Duration = REQUEST_TIMEOUT,
    /**
     * How long a setting, the status or a step of [connect] may take, usually up to 1.3 seconds.
     * Sometimes the camera never answers, and everything else has to wait for that.
     */
    quickTimeout: Duration = 3.seconds,
    /** How long the camera may take to answer while it's exposing. */
    private val shootingTimeout: Duration = 90.seconds,
    /** How long to wait until the camera is ready to shoot after connecting. */
    private val patience: Duration = 10.seconds,
    private val retryDelay: Duration = 500.milliseconds,
    /** How long to repeat a failed request, if that can't take another photo. */
    private val repeatTime: Duration = 10.seconds,
    /** Is told about each request that failed or was slow. */
    private val log: (String) -> Unit = {},
) {
    // OkHttp must not repeat requests by itself, because some could take a second photo.
    private val client =
        client.forCamera(timeout).newBuilder().retryOnConnectionFailure(false).build()
    private val quickClient = this.client.forCamera(quickTimeout)
    private val patientClient =
        this.client
            .newBuilder()
            .readTimeout(shootingTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .build()

    private class Api(val url: HttpUrl, val statusVersion: String)

    @Volatile private var api: Api? = null

    /** Counts those of the live view, to log whether they kept coming during a slow request. */
    private val pictures = AtomicInteger()

    private val _unanswered = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    /** Emits each time a request got no answer, also if it's repeated and nothing else fails. */
    public val unanswered: SharedFlow<Unit> = _unanswered.asSharedFlow()

    /** Requests take turns, because it's not known what the cameras do otherwise. */
    private val oneAtATime = Mutex()

    /**
     * Finds the remote control and gets it ready to shoot. Throws [CameraException.NotInRemoteMode]
     * if the camera answers but its remote control isn't open.
     */
    public suspend fun connect(): CameraInfo {
        val [url, model] = find()
        api = Api(url, statusVersion = FIRST_VERSION)
        // The a5100 only has the first version.
        val versions = repeat(RemoteFunction.GET_VERSIONS).firstOrNull().texts()
        api =
            Api(
                url,
                statusVersion = STATUS_VERSIONS.firstOrNull { it in versions } ?: FIRST_VERSION,
            )
        waitUntilReady()
        return CameraInfo(model)
    }

    private suspend fun find(): Pair<HttpUrl, String?> {
        var answered = false
        var timedOut = false
        var lastError: IOException? = null
        for (address in descriptions) {
            val description =
                try {
                    try {
                        describe(address)
                    } catch (_: SocketTimeoutException) {
                        describe(address) // A single request can get lost.
                    }
                } catch (e: IOException) {
                    lastError = e
                    if (e is SocketTimeoutException) timedOut = true
                    continue
                }
            answered = true
            val root =
                try {
                    parseXml(description ?: continue, address.encodedPath)
                } catch (_: CameraException.BadReply) {
                    continue
                }
            val url = root.text("X_ScalarWebAPI_ActionList_URL")?.let(::cameraUrl) ?: continue
            return url.newBuilder().addPathSegment("camera").build() to findModel(root)
        }
        // After a timeout, the remote control may be open, but slow.
        if (answered && !timedOut) throw CameraException.NotInRemoteMode()
        throw CameraException.Unreachable(lastError ?: IOException("No address to try"))
    }

    /** Null if the camera has nothing at [address]. */
    private suspend fun describe(address: HttpUrl): String? =
        quickClient.fetch(request(address).build()) { if (it.isOk) it.body.string() else null }

    /** The camera offers more and more functions in the first seconds. */
    private suspend fun waitUntilReady() {
        val start = TimeSource.Monotonic.markNow()
        var started = false
        var isUnsure = false
        while (true) {
            val functions = repeat(RemoteFunction.GET_AVAILABLE).firstOrNull().texts()
            if (RemoteFunction.START_LIVE_VIEW in functions) return
            // The a5100 needs this first.
            if (!started && RemoteFunction.START_SHOOTING_MODE in functions) {
                try {
                    callQuickly(RemoteFunction.START_SHOOTING_MODE)
                    started = true
                } catch (_: CameraException.Unreachable) {
                    // It may have started anyway. The functions tell.
                    isUnsure = true
                } catch (e: CameraException.Declined) {
                    if (!isUnsure) throw e // Otherwise it may be starting already.
                }
            }
            // Not a problem by itself: the status says what works.
            if (start.elapsedNow() + retryDelay > patience) return
            delay(retryDelay)
        }
    }

    public suspend fun status(): RemoteStatus {
        val api = checkConnected()
        try {
            // "false" asks for the status right now, instead of waiting for the next change.
            return parseStatus(
                repeat(RemoteFunction.GET_STATUS, JsonPrimitive(false), version = api.statusVersion)
            )
        } catch (e: CameraException.Declined) {
            // The list of versions is about all functions, so this one may not have the newest.
            val isUnknown = e.code == NO_SUCH_FUNCTION || e.code == NO_SUCH_VERSION
            if (!isUnknown || api.statusVersion == FIRST_VERSION) throw e
            val older = STATUS_VERSIONS.getOrNull(STATUS_VERSIONS.indexOf(api.statusVersion) + 1)
            this.api = Api(api.url, statusVersion = older ?: FIRST_VERSION)
            return status()
        }
    }

    /**
     * What the camera sees, as JPEGs, until the collector stops. Pictures that arrive while the
     * collector is busy are skipped, so it always gets the newest one.
     *
     * There may be pauses of a few seconds, and longer ones during a long exposure. If the stream
     * breaks off, this starts it again. It only fails if there's no picture for a while.
     *
     * Before each start it calls [awaitTurn], because other requests have to wait until the camera
     * has answered.
     */
    public fun liveView(awaitTurn: suspend () -> Unit = {}): Flow<ByteArray> = channelFlow {
        var failures = 0
        var failingSince: TimeMark? = null
        try {
            while (true) {
                awaitTurn()
                val problem =
                    try {
                        // During an exposure, this waits for its end.
                        val result = call(RemoteFunction.START_LIVE_VIEW)
                        val url =
                            (result.firstOrNull() as? JsonPrimitive)
                                ?.contentOrNull
                                ?.let(::cameraUrl)
                                ?: throw CameraException.BadReply("live view address")
                        client.fetch(request(url).build()) { response ->
                            response.requireOk("live view")
                            readPictures(response.body.source()) {
                                failures = 0
                                failingSince = null
                                pictures.incrementAndGet()
                                trySend(it)
                            }
                        }
                    } catch (e: IOException) {
                        CameraException.Unreachable(e)
                    } catch (e: CameraException) {
                        e
                    }
                log("The live view broke off: ${problem.reason}")
                val since = failingSince ?: TimeSource.Monotonic.markNow()
                failingSince = since
                if (++failures >= LIVE_VIEW_ATTEMPTS && since.elapsedNow() >= repeatTime)
                    throw problem
                delay(retryDelay)
            }
        } finally {
            // Best effort: the camera may be gone, or busy with a long exposure.
            withContext(NonCancellable) {
                withTimeoutOrNull(STOP_TIMEOUT) {
                    try {
                        call(RemoteFunction.STOP_LIVE_VIEW)
                    } catch (_: CameraException) {}
                }
            }
        }
    }
        .conflate()

    /**
     * Holds the shutter button halfway. The result is in [RemoteStatus.focus]. Always call
     * [releaseFocus] later.
     */
    public suspend fun holdFocus() {
        callQuickly(RemoteFunction.HOLD_FOCUS)
    }

    public suspend fun releaseFocus() {
        repeat(RemoteFunction.RELEASE_FOCUS)
    }

    /**
     * Takes a photo and waits until it's done, including the self-timer. The photo stays on the
     * camera's card. The camera also offers a small copy, but not the original.
     *
     * If this is cancelled or the connection is lost, the camera may still take the photo.
     */
    public suspend fun takePhoto() {
        try {
            oneAtATime.withLock { shoot() }
        } catch (e: CameraException.Declined) {
            if (e.code == SHOOTING_FAILED) throw CameraException.NoPhotoTaken()
            throw e
        }
    }

    private suspend fun shoot() {
        try {
            send(RemoteFunction.TAKE_PHOTO, client = patientClient)
            return
        } catch (e: CameraException.Declined) {
            if (e.code != STILL_SHOOTING) throw e
        }
        awaitPhoto()
    }

    /**
     * Asking to take the picture again would take another, but this can be repeated. If a reply got
     * lost, the photo may be done, so a refusal after that doesn't mean that there's none.
     */
    private suspend fun awaitPhoto() {
        // When the first lost request was sent, and when it failed.
        var lost: TimeMark? = null
        var failed: TimeMark? = null
        while (true) {
            delay(retryDelay)
            val sent = TimeSource.Monotonic.markNow()
            val left = shootingTimeout - (lost?.elapsedNow() ?: Duration.ZERO)
            val problem =
                try {
                    withTimeoutOrNull(left) {
                            send(RemoteFunction.AWAIT_PHOTO, client = patientClient)
                        }
                        ?.let {
                            return
                        }
                    CameraException.Unreachable(SocketTimeoutException("No photo in time"))
                } catch (e: CameraException.Declined) {
                    if (e.code == STILL_SHOOTING) {
                        lost = null
                        failed = null
                        continue
                    }
                    if (lost == null) throw e
                    throw CameraException.Unreachable(IOException("Lost the reply", e))
                } catch (e: CameraException) {
                    e
                }
            val since = lost ?: sent
            val failing = failed ?: TimeSource.Monotonic.markNow()
            if (since.elapsedNow() >= shootingTimeout || failing.elapsedNow() >= repeatTime)
                throw problem
            lost = since
            failed = failing
        }
    }

    /** Switches between bursts and single photos. */
    public suspend fun setBurst(isBurst: Boolean) {
        val mode = JsonPrimitive(if (isBurst) BURST else SINGLE)
        callQuickly(RemoteFunction.SET_CONTINUOUS, JsonObject(mapOf("contShootingMode" to mode)))
    }

    /**
     * Takes photos until [stopBurst], which always has to follow, also if this fails without an
     * answer.
     */
    public suspend fun startBurst() {
        callQuickly(RemoteFunction.START_CONTINUOUS)
    }

    public suspend fun stopBurst() {
        repeat(RemoteFunction.STOP_CONTINUOUS)
    }

    /** One of [RemoteStatus.selfTimerChoices]. */
    public suspend fun setSelfTimer(seconds: Int) {
        callQuickly(RemoteFunction.SET_SELF_TIMER, JsonPrimitive(seconds))
    }

    /** One of [ExposureCompensation.steps]. */
    public suspend fun setExposureCompensation(step: Int) {
        callQuickly(RemoteFunction.SET_EXPOSURE_COMPENSATION, JsonPrimitive(step))
    }

    /** One of [RemoteStatus.apertureChoices]. */
    public suspend fun setAperture(value: String) {
        callQuickly(RemoteFunction.SET_APERTURE, JsonPrimitive(value))
    }

    /** One of [RemoteStatus.shutterSpeedChoices]. */
    public suspend fun setShutterSpeed(value: String) {
        callQuickly(RemoteFunction.SET_SHUTTER_SPEED, JsonPrimitive(value))
    }

    /** One of [RemoteStatus.isoChoices]. */
    public suspend fun setIso(value: String) {
        callQuickly(RemoteFunction.SET_ISO, JsonPrimitive(value))
    }

    /** The status only has the current one, so these have to be asked for. */
    public suspend fun whiteBalances(): List<WhiteBalance> =
        parseWhiteBalances(repeat(RemoteFunction.GET_WHITE_BALANCES))

    /** One of [whiteBalances]. */
    public suspend fun setWhiteBalance(value: WhiteBalance) {
        // The other two are for a color temperature, which isn't used.
        callQuickly(
            RemoteFunction.SET_WHITE_BALANCE,
            JsonPrimitive(value.sonyName),
            JsonPrimitive(false),
            JsonPrimitive(-1),
        )
    }

    private fun checkConnected(): Api = checkNotNull(api) { "Call connect() first" }

    /**
     * For requests that may arrive twice. A single one can get lost although the camera is still
     * there. In between, others get their turn.
     */
    private suspend fun repeat(
        method: String,
        vararg params: JsonElement,
        version: String = FIRST_VERSION,
    ): JsonArray {
        var failingSince: TimeMark? = null
        while (true) {
            try {
                return callQuickly(method, *params, version = version)
            } catch (e: CameraException.Declined) {
                throw e
            } catch (e: CameraException) {
                // Even if the first one took long to fail, there's always a second one.
                val since = failingSince
                if (since != null && since.elapsedNow() >= repeatTime) throw e
                failingSince = since ?: TimeSource.Monotonic.markNow()
            }
            delay(retryDelay)
        }
    }

    private suspend fun callQuickly(
        method: String,
        vararg params: JsonElement,
        version: String = FIRST_VERSION,
    ): JsonArray = oneAtATime.withLock {
        send(method, *params, version = version, client = quickClient)
    }

    private suspend fun call(
        method: String,
        vararg params: JsonElement,
        version: String = FIRST_VERSION,
    ): JsonArray = oneAtATime.withLock { send(method, *params, version = version) }

    private suspend fun send(
        method: String,
        vararg params: JsonElement,
        version: String = FIRST_VERSION,
        client: OkHttpClient = this.client,
    ): JsonArray {
        val start = TimeSource.Monotonic.markNow()
        val before = pictures.get()
        val details = {
            "${start.elapsedNow().inWholeMilliseconds} ms, ${pictures.get() - before} pictures meanwhile"
        }
        try {
            val result = post(method, params.toList(), version, client)
            if (start.elapsedNow() >= SLOW) log("$method took ${details()}")
            return result
        } catch (e: CameraException) {
            log("$method failed after ${details()}: ${e.reason}")
            if (e is CameraException.Unreachable) _unanswered.tryEmit(Unit)
            throw e
        }
    }

    private suspend fun post(
        method: String,
        params: List<JsonElement>,
        version: String,
        client: OkHttpClient,
    ): JsonArray {
        val body = buildJsonObject {
            put("method", method)
            put("params", JsonArray(params))
            put("id", 1)
            put("version", version)
        }
        val request =
            request(checkConnected().url).post(body.toString().toRequestBody(JSON)).build()
        val reply = answer {
            client.fetch(request) { response ->
                response.requireOk(method)
                response.body.string()
            }
        }
        val json =
            try {
                Json.parseToJsonElement(reply) as? JsonObject
            } catch (e: SerializationException) {
                throw CameraException.BadReply(method, e)
            }
        (json?.get("error") as? JsonArray)?.let { error ->
            throw CameraException.Declined(
                (error.firstOrNull() as? JsonPrimitive)?.intOrNull ?: 0,
                method,
            )
        }
        return json?.get("result") as? JsonArray ?: throw CameraException.BadReply(method)
    }

    private inline fun <T> answer(block: () -> T): T =
        try {
            block()
        } catch (e: IOException) {
            throw CameraException.Unreachable(e)
        }

    // A connection the camera has meanwhile closed would make the next request fail.
    private fun request(url: HttpUrl) = Request.Builder().url(url).header("Connection", "close")

    /** Never follow a link to anywhere but the camera. */
    private fun cameraUrl(text: String): HttpUrl? =
        text.toHttpUrlOrNull()?.takeIf { url -> descriptions.any { it.host == url.host } }

    public companion object {
        /** The a6400's comes first, then the a5100's. */
        public val DESCRIPTIONS: List<HttpUrl> =
            listOf(
                "http://$CAMERA_HOST:64321/dd.xml".toHttpUrl(),
                "http://$CAMERA_HOST:61000/scalarwebapi_dd.xml".toHttpUrl(),
            )

        private const val FIRST_VERSION = "1.0"

        /** Since 1.1 the status includes the focus, since 1.2 also bursts. */
        private val STATUS_VERSIONS = listOf("1.2", "1.1")

        private const val NO_SUCH_FUNCTION = 12
        private const val NO_SUCH_VERSION = 14
        private const val SHOOTING_FAILED = 40400
        private const val STILL_SHOOTING = 40403
        private const val LIVE_VIEW_ATTEMPTS = 3
        private val SLOW = 1.5.seconds
        private val STOP_TIMEOUT = 500.milliseconds
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}

private const val PACKET_START = 0xFF.toByte()
private const val PICTURE_PACKET = 1

/** Number and time, after the start and the kind. */
private const val PACKET_DETAILS_BYTES = 6L
private const val SIZES_START = 0x24356879

/** What's left of the 128 bytes with the sizes, after their start and the sizes themselves. */
private const val SIZES_REST_BYTES = 120L

/**
 * Reads a live view stream until it ends, which always throws. It's a series of packets: 8 bytes
 * that name the kind, 128 that give the sizes, the content, and padding.
 */
internal fun readPictures(source: BufferedSource, onPicture: (ByteArray) -> Unit): Nothing {
    while (true) {
        if (source.readByte() != PACKET_START) throw CameraException.BadReply("live view packet")
        val kind = source.readByte().toInt()
        source.skip(PACKET_DETAILS_BYTES)
        if (source.readInt() != SIZES_START) throw CameraException.BadReply("live view packet")
        val sizes = source.readInt() // Three bytes for the content, one for the padding.
        source.skip(SIZES_REST_BYTES)
        val content = source.readByteArray((sizes ushr 8).toLong())
        source.skip((sizes and 0xFF).toLong())
        if (kind == PICTURE_PACKET && content.isNotEmpty())
            onPicture(content) // Others describe the picture, like focus frames.
    }
}
