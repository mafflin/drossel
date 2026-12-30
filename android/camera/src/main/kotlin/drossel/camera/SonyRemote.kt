package drossel.camera

import java.io.IOException
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/**
 * A Sony camera in remote control mode: Smart Remote Embedded on the a5100, Ctrl w/ Smartphone on
 * the a6400.
 *
 * The phone must already be on the camera's Wi-Fi. On Android, pass a [client] that uses that
 * network's socket factory, or requests may go over mobile data.
 *
 * Call [connect] first. Functions that [fetchStatus] doesn't offer throw
 * [CameraException.Declined].
 */
public class SonyRemote(
    client: OkHttpClient = OkHttpClient(),
    descriptions: List<HttpUrl> = DESCRIPTIONS,
    private val timing: RemoteTiming = RemoteTiming(),
    log: (String) -> Unit = {},
) {
    private val calls = RemoteCalls(client, timing, log)
    private val finder = RemoteFinder(calls, descriptions)
    private val shutter = RemoteShutter(calls, timing)
    private val pictureStream = LiveView(calls, timing, finder::cameraUrl, log)

    @Volatile private var statusVersion = RemoteCalls.FIRST_VERSION

    /** Emits for each request without an answer, even if a retry works. */
    public val unanswered: SharedFlow<Unit> = calls.unanswered

    /** Whether the camera is in remote control mode. Needs no [connect]. */
    internal suspend fun isOpen(): Boolean {
        try {
            finder.find()
            return true
        } catch (_: CameraException.NotInRemoteMode) {
            return false
        }
    }

    /** Throws [CameraException.NotInRemoteMode] if the camera is in another mode. */
    public suspend fun connect(): CameraIdentity {
        val found = finder.find()
        calls.useAddress(found.address)
        // The a5100 only has the first version.
        val versions = calls.repeat(RemoteFunction.GET_VERSIONS).firstOrNull().texts()
        statusVersion =
            STATUS_VERSIONS.firstOrNull { version -> version in versions }
                ?: RemoteCalls.FIRST_VERSION
        waitUntilReady()
        return CameraIdentity(found.model)
    }

    public suspend fun fetchStatus(): RemoteStatus {
        val version = statusVersion
        // "false" means now, instead of at the next change.
        val now = JsonPrimitive(false)
        try {
            return parseStatus(calls.repeat(RemoteFunction.GET_STATUS, now, version = version))
        } catch (e: CameraException.Declined) {
            useOlderStatus(version, e)
            return fetchStatus()
        }
    }

    /**
     * JPEGs of what the camera sees. Skips pictures while the collector is busy. Restarts a broken
     * stream, and only fails after a while without pictures. Pauses of a few seconds are normal.
     *
     * Calls [awaitTurn] before each start, because starting blocks other requests.
     */
    public fun liveView(awaitTurn: suspend () -> Unit = {}): Flow<ByteArray> =
        pictureStream.pictures(awaitTurn)

    /** The result is in [RemoteStatus.focus]. Always call [releaseFocus] later. */
    public suspend fun holdFocus() {
        calls.callQuickly(RemoteFunction.HOLD_FOCUS)
    }

    public suspend fun releaseFocus() {
        calls.repeat(RemoteFunction.RELEASE_FOCUS)
    }

    /**
     * Returns once the photo is on the camera's card, including the self-timer. The camera may
     * still take it if this fails or is cancelled.
     *
     * The result is for [fetchPreview], or null if the camera has no preview.
     */
    public suspend fun takePhoto(): HttpUrl? = shutter.takePhoto()

    /** A JPEG of about 2 megapixels. Doesn't hold up other requests. */
    public suspend fun fetchPreview(url: HttpUrl): ByteArray {
        try {
            return calls.fetch(url) { response ->
                response.requireOk(PREVIEW)
                response.body.bytes()
            }
        } catch (e: IOException) {
            throw CameraException.Unreachable(e)
        }
    }

    public suspend fun setBurst(isBurst: Boolean) {
        val mode = JsonPrimitive(if (isBurst) BURST else SINGLE)
        calls.callQuickly(RemoteFunction.SET_CONTINUOUS, JsonObject(mapOf(CONTINUOUS_MODE to mode)))
    }

    /** Always call [stopBurst] later, even if this gets no answer. */
    public suspend fun startBurst() {
        calls.callQuickly(RemoteFunction.START_CONTINUOUS)
    }

    public suspend fun stopBurst() {
        calls.repeat(RemoteFunction.STOP_CONTINUOUS)
    }

    /** The status follows after a few seconds. */
    public suspend fun setVideoMode(isVideo: Boolean) {
        val kind = JsonPrimitive(if (isVideo) VIDEO else PHOTO)
        calls.callForVideo(RemoteFunction.SET_SHOOTING_KIND, kind)
    }

    /** The camera records until [stopVideo], even if it loses the connection. */
    public suspend fun startVideo() {
        calls.callForVideo(RemoteFunction.START_VIDEO)
    }

    /** The video is saved once [RemoteStatus.isIdle]. */
    public suspend fun stopVideo() {
        calls.repeat(RemoteFunction.STOP_VIDEO)
    }

    public suspend fun setSelfTimer(seconds: Int) {
        calls.callQuickly(RemoteFunction.SET_SELF_TIMER, JsonPrimitive(seconds))
    }

    public suspend fun setExposureCompensation(step: Int) {
        calls.callQuickly(RemoteFunction.SET_EXPOSURE_COMPENSATION, JsonPrimitive(step))
    }

    public suspend fun setAperture(value: String) {
        calls.callQuickly(RemoteFunction.SET_APERTURE, JsonPrimitive(value))
    }

    public suspend fun setShutterSpeed(value: String) {
        calls.callQuickly(RemoteFunction.SET_SHUTTER_SPEED, JsonPrimitive(value))
    }

    public suspend fun setIso(value: String) {
        calls.callQuickly(RemoteFunction.SET_ISO, JsonPrimitive(value))
    }

    /** The status only has the current one. */
    public suspend fun fetchWhiteBalances(): List<WhiteBalance> =
        parseWhiteBalances(calls.repeat(RemoteFunction.GET_WHITE_BALANCES))

    public suspend fun setWhiteBalance(value: WhiteBalance) {
        val hasColorTemperature = false
        calls.callQuickly(
            RemoteFunction.SET_WHITE_BALANCE,
            JsonPrimitive(value.sonyName),
            JsonPrimitive(hasColorTemperature),
            JsonPrimitive(NO_COLOR_TEMPERATURE),
        )
    }

    /** The camera adds functions during the first seconds. */
    private suspend fun waitUntilReady() {
        val start = TimeSource.Monotonic.markNow()
        var shootingMode = ShootingMode.OFF
        while (true) {
            val functions = calls.repeat(RemoteFunction.GET_AVAILABLE).firstOrNull().texts()
            if (RemoteFunction.START_LIVE_VIEW in functions) return
            // The a5100 needs this first.
            val canStart = RemoteFunction.START_SHOOTING_MODE in functions
            if (canStart) shootingMode = startShootingMode(shootingMode)
            // Not an error: the status says what works.
            if (start.elapsedNow() + timing.retryDelay > timing.patience) return
            delay(timing.retryDelay)
        }
    }

    /**
     * Not every function has every version that the camera lists. Throws the [refusal] if it's
     * about something else, or if there is no older version.
     */
    private fun useOlderStatus(refusedVersion: String, refusal: CameraException.Declined) {
        val isUnknown = refusal.code == NO_SUCH_FUNCTION || refusal.code == NO_SUCH_VERSION
        if (!isUnknown || refusedVersion == RemoteCalls.FIRST_VERSION) throw refusal
        val older = STATUS_VERSIONS.getOrNull(STATUS_VERSIONS.indexOf(refusedVersion) + 1)
        statusVersion = older ?: RemoteCalls.FIRST_VERSION
    }

    private enum class ShootingMode {
        OFF,
        /** The reply got lost. */
        UNSURE,
        STARTED,
    }

    private suspend fun startShootingMode(current: ShootingMode): ShootingMode {
        if (current == ShootingMode.STARTED) return current
        return try {
            calls.callQuickly(RemoteFunction.START_SHOOTING_MODE)
            ShootingMode.STARTED
        } catch (_: CameraException.Unreachable) {
            ShootingMode.UNSURE
        } catch (e: CameraException.Declined) {
            // After a lost reply, it may be starting already.
            if (current == ShootingMode.UNSURE) current else throw e
        }
    }

    public companion object {
        /** For the a6400 and the a5100. */
        public val DESCRIPTIONS: List<HttpUrl> =
            listOf(
                cameraAddress(USUAL_PORT, DescriptionPath.DEVICE),
                cameraAddress(A5100_REMOTE_PORT, DescriptionPath.A5100_REMOTE),
            )

        /** 1.1 added the focus, 1.2 bursts. */
        private val STATUS_VERSIONS = listOf("1.2", "1.1")

        /** For error messages. */
        private const val PREVIEW = "the preview"

        private const val NO_COLOR_TEMPERATURE = -1
        private const val NO_SUCH_FUNCTION = 12
        private const val NO_SUCH_VERSION = 14
    }
}
