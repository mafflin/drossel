package drossel.camera

import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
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
    /** How long the camera may take to answer while it's exposing. */
    shootingTimeout: Duration = 90.seconds,
    /** How long to wait until the camera is ready to shoot after connecting. */
    private val patience: Duration = 10.seconds,
    private val retryDelay: Duration = 500.milliseconds,
) {
    // Never repeats a request by itself, because that could take a second photo.
    private val client =
        client.forCamera(timeout).newBuilder().retryOnConnectionFailure(false).build()
    private val patientClient = this.client.forCamera(shootingTimeout)

    private class Api(val url: HttpUrl, val statusVersion: String)

    @Volatile private var api: Api? = null

    /** Requests take turns, because it's not known what the cameras do otherwise. */
    private val oneAtATime = Mutex()

    /**
     * Finds the remote control and gets it ready to shoot. Throws [CameraException.NotInRemoteMode]
     * if the camera answers but its remote control isn't open.
     */
    public suspend fun connect(): CameraInfo {
        val [url, model] = find()
        api = Api(url, statusVersion = FIRST_VERSION)
        // The a5100 only has the first version. Later ones add the focus.
        val versions = call(RemoteFunction.GET_VERSIONS).firstOrNull().texts()
        api =
            Api(
                url,
                statusVersion = if (FOCUS_VERSION in versions) FOCUS_VERSION else FIRST_VERSION,
            )
        waitUntilReady()
        return CameraInfo(model)
    }

    private suspend fun find(): Pair<HttpUrl, String?> {
        var answered = false
        var lastError: IOException? = null
        for (address in descriptions) {
            val description =
                try {
                    client.fetch(request(address).build()) {
                        if (it.isOk) it.body.string() else null
                    }
                } catch (e: IOException) {
                    lastError = e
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
        if (answered) throw CameraException.NotInRemoteMode()
        throw CameraException.Unreachable(lastError ?: IOException("No address to try"))
    }

    /** The camera offers more and more functions in the first seconds. */
    private suspend fun waitUntilReady() {
        val start = TimeSource.Monotonic.markNow()
        var started = false
        while (true) {
            val functions = call(RemoteFunction.GET_AVAILABLE).firstOrNull().texts()
            if (RemoteFunction.START_LIVE_VIEW in functions) return
            if (!started && RemoteFunction.START_SHOOTING_MODE in functions) {
                call(RemoteFunction.START_SHOOTING_MODE)
                started = true
            }
            // Not a problem by itself: the status says what works.
            if (start.elapsedNow() + retryDelay > patience) return
            delay(retryDelay)
        }
    }

    public suspend fun status(): RemoteStatus {
        // "false" asks for the status right now, instead of waiting for the next change.
        return parseStatus(
            call(
                RemoteFunction.GET_STATUS,
                JsonPrimitive(false),
                version = checkConnected().statusVersion,
            )
        )
    }

    /**
     * What the camera sees, as JPEGs, until the collector stops. Pictures that arrive while the
     * collector is busy are skipped, so it always gets the newest one.
     *
     * There may be pauses of a few seconds, and longer ones during a long exposure. If the stream
     * breaks off, this starts it again. It only fails if that doesn't work either.
     */
    public fun liveView(): Flow<ByteArray> = channelFlow {
        var failures = 0
        try {
            while (true) {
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
                                trySend(it)
                            }
                        }
                    } catch (e: IOException) {
                        CameraException.Unreachable(e)
                    } catch (e: CameraException.Declined) {
                        e
                    } catch (e: CameraException.Refused) {
                        e
                    }
                if (++failures >= LIVE_VIEW_ATTEMPTS) throw problem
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
        call(RemoteFunction.HOLD_FOCUS)
    }

    public suspend fun releaseFocus() {
        call(RemoteFunction.RELEASE_FOCUS)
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
        var method = RemoteFunction.TAKE_PHOTO
        while (true) {
            try {
                send(method, client = patientClient)
                return
            } catch (e: CameraException.Declined) {
                if (e.code != STILL_SHOOTING) throw e
                method =
                    RemoteFunction
                        .AWAIT_PHOTO // Asking to take the picture again would take another.
                delay(retryDelay)
            }
        }
    }

    /** One of [RemoteStatus.selfTimerChoices]. */
    public suspend fun setSelfTimer(seconds: Int) {
        call(RemoteFunction.SET_SELF_TIMER, JsonPrimitive(seconds))
    }

    /** One of [ExposureCompensation.steps]. */
    public suspend fun setExposureCompensation(step: Int) {
        call(RemoteFunction.SET_EXPOSURE_COMPENSATION, JsonPrimitive(step))
    }

    /** One of [RemoteStatus.apertureChoices]. */
    public suspend fun setAperture(value: String) {
        call(RemoteFunction.SET_APERTURE, JsonPrimitive(value))
    }

    /** One of [RemoteStatus.shutterSpeedChoices]. */
    public suspend fun setShutterSpeed(value: String) {
        call(RemoteFunction.SET_SHUTTER_SPEED, JsonPrimitive(value))
    }

    /** One of [RemoteStatus.isoChoices]. */
    public suspend fun setIso(value: String) {
        call(RemoteFunction.SET_ISO, JsonPrimitive(value))
    }

    private fun checkConnected(): Api = checkNotNull(api) { "Call connect() first" }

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
        val body = buildJsonObject {
            put("method", method)
            put("params", JsonArray(params.toList()))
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

        /** The first version whose status includes the focus. */
        private const val FOCUS_VERSION = "1.1"

        private const val SHOOTING_FAILED = 40400
        private const val STILL_SHOOTING = 40403
        private const val LIVE_VIEW_ATTEMPTS = 3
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
