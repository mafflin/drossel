package drossel.camera

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.HttpURLConnection.HTTP_NOT_FOUND
import java.net.HttpURLConnection.HTTP_OK
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

private const val DESCRIPTION_PATH = "/description.xml"
private const val CALL_PATH = "/sony/camera"
private const val LIVE_VIEW_PATH = "/live"

/** In the recorded descriptions. */
private val RECORDED_ADDRESS = Regex("http://192\\.168\\.122\\.1:\\d+/sony")

/** Uses replies recorded from real cameras, with made-up pictures. */
class FakeRemote(private val model: Model) : AutoCloseable {
    enum class Model(val folder: String) {
        A5100("a5100-remote"),
        A6400("a6400-remote"),
    }

    private val threads = Executors.newCachedThreadPool()
    private val server =
        HttpServer.create(InetSocketAddress(InetAddress.getByName(LOCALHOST), 0), 0).apply {
            executor = threads
            createContext("/") { exchange ->
                try {
                    answer(exchange)
                } catch (_: IOException) {
                    // The app hung up.
                } finally {
                    exchange.close()
                }
            }
            start()
        }
    val address = "http://$LOCALHOST:${server.address.port}"
    val descriptions: List<HttpUrl> = listOf("$address$DESCRIPTION_PATH".toHttpUrl())

    /** Null for a camera in Send to Smartphone mode. */
    @Volatile
    var description: String? =
        resource("${model.folder}$DESCRIPTION_PATH").replace(RECORDED_ADDRESS, "$address/sony")

    val video = FakeVideo(this, model)

    /** Can make the camera slow. */
    @Volatile var beforeDescription: () -> Unit = {}

    /** Replaces the answer to a function's nth call, starting at 1. */
    val answers = mutableMapOf<String, (Int) -> String>()

    /** By default, sends pictures until the app hangs up. */
    @Volatile
    var liveView: FakeLiveView.() -> Unit = {
        while (true) {
            picture(picture)
            Thread.sleep(PICTURE_INTERVAL_MS)
        }
    }

    /** Names of the called functions. */
    val calls = CopyOnWriteArrayList<String>()

    /** Bodies of [calls]. */
    val requests = CopyOnWriteArrayList<String>()

    /** Settings that it accepts without applying them. */
    val ignored = CopyOnWriteArrayList<String>()

    /** Whether the reply to a function's nth call gets lost. */
    @Volatile var loses: (String, Int) -> Boolean = { _, _ -> false }

    /** Milliseconds before a burst takes its first photo. */
    @Volatile var focusTime = 0L

    /** The part of [focusTime] before it starts to focus. */
    @Volatile var idleTime = 0L
    @Volatile private var burstStart: Long? = null

    /** Whether the last burst took photos. */
    @Volatile var hasShot = false

    @Volatile private var asleep = false
    @Volatile private var isShooting = model == Model.A6400
    @Volatile private var isFocusHeld = false

    /** From now on, drops every connection without a reply. */
    fun stopAnswering() {
        asleep = true
    }

    private fun answer(exchange: HttpExchange) {
        if (asleep) return
        when (exchange.requestURI.path) {
            DESCRIPTION_PATH -> {
                beforeDescription()
                exchange.send(description?.toByteArray())
            }
            CALL_PATH -> answerCall(exchange)
            LIVE_VIEW_PATH -> {
                exchange.sendResponseHeaders(HTTP_OK, 0)
                FakeLiveView(exchange).liveView()
            }
            else -> exchange.send(null)
        }
    }

    private fun answerCall(exchange: HttpExchange) {
        val request = exchange.requestBody.readBytes().decodeToString()
        val method = Regex("\"method\":\"(\\w+)\"").find(request)!!.groupValues[1]
        requests += request
        calls += method
        val attempt = calls.count { call -> call == method }
        val reply = answers[method]?.invoke(attempt) ?: usualAnswer(method, request)
        if (reply == OK && method !in ignored) takeOver(method, request)
        val isLost = loses(method, calls.count { call -> call == method })
        if (!asleep && !isLost) exchange.send(reply.toByteArray())
    }

    private fun usualAnswer(method: String, request: String): String {
        video.answer(method, request)?.let { reply ->
            return reply
        }
        act(method, request)
        return when (method) {
            SonyFunction.GET_VERSIONS -> resource("${model.folder}/versions.json")
            SonyFunction.GET_AVAILABLE -> functions()
            SonyFunction.GET_STATUS -> event(request)
            SonyFunction.GET_WHITE_BALANCES -> resource("${Model.A6400.folder}/white-balances.json")
            SonyFunction.START_LIVE_VIEW -> """{"id":1,"result":["$address$LIVE_VIEW_PATH"]}"""
            SonyFunction.TAKE_PHOTO,
            SonyFunction.AWAIT_PHOTO -> """{"id":1,"result":[["$address/copy.jpg"]]}"""
            else -> OK
        }
    }

    private fun act(method: String, request: String) {
        when (method) {
            SonyFunction.START_SHOOTING_MODE -> isShooting = true
            SonyFunction.HOLD_FOCUS -> isFocusHeld = true
            SonyFunction.RELEASE_FOCUS -> isFocusHeld = false
            SonyFunction.SET_CONTINUOUS -> setShootingMode(request)
            SonyFunction.START_CONTINUOUS -> {
                hasShot = false
                burstStart = nowMs()
            }
            SonyFunction.STOP_CONTINUOUS -> {
                burstStart?.let { start -> hasShot = nowMs() - start >= focusTime }
                burstStart = null
            }
        }
    }

    private fun functions(): String {
        val name = if (isShooting) "functions" else "functions-before"
        return resource("${model.folder}/$name.json")
    }

    private fun event(request: String): String {
        val isTooNew = model == Model.A5100 && "\"version\":\"1.0\"" !in request
        if (isTooNew) return error(VERSION_TOO_NEW, "1.1")
        return if (isFocusHeld) statusWhileHeld() else statusNow()
    }

    private fun setShootingMode(request: String) =
        if ("Continuous" in request) useBursts() else useSinglePhotos()

    private fun useBursts() {
        status =
            status
                .withFunction(SonyFunction.TAKE_PHOTO, SonyFunction.START_CONTINUOUS)
                .withFunction(SonyFunction.SET_SELF_TIMER, NO_SELF_TIMER)
                .replace(SHOOTING_MODE, "\"contShootingMode\":\"Continuous\"")
    }

    private fun useSinglePhotos() {
        status =
            status
                .withFunction(SonyFunction.START_CONTINUOUS, SonyFunction.TAKE_PHOTO)
                .withFunction(NO_SELF_TIMER, SonyFunction.SET_SELF_TIMER)
                .replace(SHOOTING_MODE, "\"contShootingMode\":\"Single\"")
    }

    private fun takeOver(method: String, request: String) {
        val name =
            when (method) {
                SonyFunction.SET_EXPOSURE_COMPENSATION -> StatusField.EXPOSURE_COMPENSATION
                SonyFunction.SET_SELF_TIMER -> StatusField.SELF_TIMER
                SonyFunction.SET_APERTURE -> StatusField.APERTURE
                SonyFunction.SET_SHUTTER_SPEED -> StatusField.SHUTTER_SPEED
                SonyFunction.SET_ISO -> StatusField.ISO
                SonyFunction.SET_WHITE_BALANCE -> StatusField.WHITE_BALANCE
                else -> return
            }
        val value = Regex("""\[($STATUS_VALUE)""").find(request)!!.groupValues[1]
        status = status.withValue(name, value)
    }

    @Volatile var status: String = resource("${model.folder}/status.json")

    /** Leaves entries out of the status, like the a6400 in the first seconds. */
    fun leaveOut(vararg types: String) {
        for (type in types) status = status.without(type)
    }

    private fun statusNow(): String {
        val start = burstStart ?: return status
        val time = nowMs() - start
        val focus =
            when {
                time < idleTime -> StatusValue.NOT_FOCUSING
                time < focusTime -> StatusValue.FOCUSING
                else -> StatusValue.FOCUS_FAILED
            }
        return status.with(StatusField.CAMERA, StatusValue.SAVING).with(StatusField.FOCUS, focus)
    }

    /** The a6400 leaves out settings, the self-timer and the white balance. */
    private fun statusWhileHeld() =
        status
            .with(StatusField.WHITE_BALANCE, "")
            .replace(SETTING_FUNCTIONS, "")
            .withoutChoices()
            .without(StatusEntry.SELF_TIMER)

    private fun HttpExchange.send(body: ByteArray?) {
        sendResponseHeaders(
            if (body == null) HTTP_NOT_FOUND else HTTP_OK,
            body?.size?.toLong() ?: -1,
        )
        if (body != null) responseBody.write(body)
    }

    override fun close() {
        server.stop(0)
        threads.shutdownNow()
    }

    companion object {
        private val SETTING_FUNCTIONS = Regex(""""set\w+",\s*""")

        /** Takes the place of the function for the self-timer, which bursts don't have. */
        private const val NO_SELF_TIMER = "noSelfTimer"

        private val SHOOTING_MODE = Regex("\"contShootingMode\":\"(Single|Continuous)\"")

        const val OK = """{"id":1,"result":[0]}"""

        /** The answer to a call for a photo, before there is one. */
        const val NO_PHOTO = """{"id":1,"result":[[]]}"""

        const val SHOOTING_FAILED = 40400
        const val STILL_SHOOTING = 40403
        const val VERSION_TOO_NEW = 14

        /** The answer to something that the camera doesn't allow at the moment. */
        val DECLINED = error(1, "Not Available Now")

        private fun nowMs() = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())

        /** Between two pictures of the live view. */
        private const val PICTURE_INTERVAL_MS = 20L

        fun error(code: Int, text: String) = """{"id":1,"error":[$code,"$text"]}"""

        val picture: ByteArray by lazy { drawPicture() }
    }
}
