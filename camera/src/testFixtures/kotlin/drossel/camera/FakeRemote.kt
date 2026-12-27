package drossel.camera

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Uses replies recorded from real cameras, with made-up pictures. */
class FakeRemote(private val model: Model) : AutoCloseable {
    enum class Model(val folder: String) {
        A5100("a5100-remote"),
        A6400("a6400-remote"),
    }

    private val threads = Executors.newCachedThreadPool()
    private val server =
        HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0).apply {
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
    val address = "http://127.0.0.1:${server.address.port}"
    val descriptions: List<HttpUrl> = listOf("$address/description.xml".toHttpUrl())

    /** Null for a camera in Send to Smartphone mode. */
    @Volatile
    var description: String? =
        resource("${model.folder}/description.xml")
            .replace(Regex("http://192\\.168\\.122\\.1:\\d+/sony"), "$address/sony")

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
            "/description.xml" -> {
                beforeDescription()
                exchange.send(description?.toByteArray())
            }
            "/sony/camera" -> answerCall(exchange)
            "/live" -> {
                exchange.sendResponseHeaders(200, 0)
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
            "getVersions" -> resource("${model.folder}/versions.json")
            "getAvailableApiList" -> functions()
            "getEvent" -> event(request)
            "getAvailableWhiteBalance" -> resource("${Model.A6400.folder}/white-balances.json")
            "startLiveview" -> """{"id":1,"result":["$address/live"]}"""
            "actTakePicture",
            "awaitTakePicture" -> """{"id":1,"result":[["$address/copy.jpg"]]}"""
            else -> OK
        }
    }

    private fun act(method: String, request: String) {
        when (method) {
            "startRecMode" -> isShooting = true
            "actHalfPressShutter" -> isFocusHeld = true
            "cancelHalfPressShutter" -> isFocusHeld = false
            "setContShootingMode" -> setShootingMode(request)
            "startContShooting" -> {
                hasShot = false
                burstStart = nowMs()
            }
            "stopContShooting" -> {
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
        if (isTooNew) return error(14, "1.1")
        return if (isFocusHeld) statusWhileHeld() else statusNow()
    }

    private fun setShootingMode(request: String) =
        if ("Continuous" in request) useBursts() else useSinglePhotos()

    private fun useBursts() {
        status =
            status
                .replace("\"actTakePicture\"", "\"startContShooting\"")
                .replace("\"setSelfTimer\",", "\"noSelfTimer\",")
                .replace(SHOOTING_MODE, "\"contShootingMode\":\"Continuous\"")
    }

    private fun useSinglePhotos() {
        status =
            status
                .replace("\"startContShooting\"", "\"actTakePicture\"")
                .replace("\"noSelfTimer\",", "\"setSelfTimer\",")
                .replace(SHOOTING_MODE, "\"contShootingMode\":\"Single\"")
    }

    private fun takeOver(method: String, request: String) {
        val name =
            when (method) {
                "setExposureCompensation" -> "currentExposureCompensation"
                "setSelfTimer" -> "currentSelfTimer"
                "setFNumber" -> "currentFNumber"
                "setShutterSpeed" -> "currentShutterSpeed"
                "setIsoSpeedRate" -> "currentIsoSpeedRate"
                "setWhiteBalance" -> "currentWhiteBalanceMode"
                else -> return
            }
        val value = Regex("""\[($TEXT|-?\d+)""").find(request)!!.groupValues[1]
        status =
            status.replace(Regex("""("$name":\s*)($TEXT|-?\d+)""")) { match ->
                match.groupValues[1] + value
            }
    }

    @Volatile var status: String = resource("${model.folder}/status.json")

    /** Leaves entries out of the status, like the a6400 in the first seconds. */
    fun leaveOut(vararg types: String) {
        for (type in types) status =
            status.replace(Regex("""\{[^{}]*"type":\s*"$type"[^{}]*}"""), "null")
    }

    private fun statusNow(): String {
        val start = burstStart ?: return status
        val time = nowMs() - start
        val focus =
            when {
                time < idleTime -> "Not Focusing"
                time < focusTime -> "Focusing"
                else -> "Failed"
            }
        return status
            .replace(Regex("(\"cameraStatus\":\\s*)\"IDLE\""), "$1\"StillCapturing\"")
            .replace(
                Regex("(\"focusStatus\":\\s*)\"[\\w ]+\""),
                "$1\"$focus\"",
            )
    }

    /** The a6400 leaves out settings, the self-timer and the white balance. */
    private fun statusWhileHeld() =
        status
            .replace(Regex("""("currentWhiteBalanceMode":\s*)"[^"]*"""")) { match ->
                match.groupValues[1] + "\"\""
            }
            .replace(Regex(""""set\w+",\s*"""), "")
            .replace(Regex("""("\w+Candidates":\s*)\[[^]]*]""")) { match ->
                match.groupValues[1] + "[]"
            }
            .replace(Regex("""\{[^{}]*"type":\s*"selfTimer"[^{}]*}"""), "null")

    private fun HttpExchange.send(body: ByteArray?) {
        sendResponseHeaders(if (body == null) 404 else 200, body?.size?.toLong() ?: -1)
        if (body != null) responseBody.write(body)
    }

    override fun close() {
        server.stop(0)
        threads.shutdownNow()
    }

    companion object {
        /** May contain quotes, as in `"2\""`. */
        private const val TEXT = """"(?:[^"\\]|\\.)*""""

        private val SHOOTING_MODE = Regex("\"contShootingMode\":\"(Single|Continuous)\"")

        const val OK = """{"id":1,"result":[0]}"""

        const val SHOOTING_FAILED = 40400
        const val STILL_SHOOTING = 40403

        private fun nowMs() = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())

        /** Between two pictures of the live view. */
        private const val PICTURE_INTERVAL_MS = 20L

        fun error(code: Int, text: String) = """{"id":1,"error":[$code,"$text"]}"""

        /** Has the real size. */
        val picture: ByteArray by lazy {
            val image = BufferedImage(640, 424, BufferedImage.TYPE_INT_RGB)
            image.createGraphics().apply {
                color = Color(0x4FA3D9)
                fillRect(0, 0, 640, 424)
                dispose()
            }
            val jpeg = ByteArrayOutputStream()
            ImageIO.write(image, "jpg", jpeg)
            jpeg.toByteArray()
        }
    }
}
