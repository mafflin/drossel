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
import javax.imageio.ImageIO
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * A stand-in for a camera's remote control. Its description and status were recorded from the real
 * cameras, the pictures are made up.
 */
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

    /** Replaces the answer to a function, given how often it was called, starting at 1. */
    val answers = mutableMapOf<String, (Int) -> String>()

    /** Sends the live view. The default sends pictures until the app hangs up. */
    @Volatile
    var liveView: LiveView.() -> Unit = {
        while (true) {
            picture(picture)
            Thread.sleep(20)
        }
    }

    /** The functions that were called, in order. */
    val calls = CopyOnWriteArrayList<String>()

    /** The same with everything that was sent. */
    val requests = CopyOnWriteArrayList<String>()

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
            "/description.xml" -> exchange.send(description?.toByteArray())
            "/sony/camera" -> {
                val request = exchange.requestBody.readBytes().decodeToString()
                val method = Regex("\"method\":\"(\\w+)\"").find(request)!!.groupValues[1]
                requests += request
                calls += method
                val reply =
                    answers[method]?.invoke(calls.count { it == method })
                        ?: usualAnswer(method, request)
                if (!asleep) exchange.send(reply.toByteArray())
            }
            "/live" -> {
                exchange.sendResponseHeaders(200, 0)
                LiveView(exchange).liveView()
            }
            else -> exchange.send(null)
        }
    }

    private fun usualAnswer(method: String, request: String): String =
        when (method) {
            "getVersions" -> resource("${model.folder}/versions.json")
            "getAvailableApiList" ->
                resource(
                    "${model.folder}/${if (isShooting) "functions" else "functions-before"}.json"
                )
            "getEvent" ->
                if (model == Model.A5100 && "\"version\":\"1.0\"" !in request) {
                    """{"id":1,"error":[14,"1.1"]}"""
                } else {
                    if (isFocusHeld) statusWhileHeld() else status
                }
            "actHalfPressShutter" -> {
                isFocusHeld = true
                OK
            }
            "cancelHalfPressShutter" -> {
                isFocusHeld = false
                OK
            }
            "startRecMode" -> {
                isShooting = true
                OK
            }
            "startLiveview" -> """{"id":1,"result":["$address/live"]}"""
            "actTakePicture",
            "awaitTakePicture" -> """{"id":1,"result":[["$address/copy.jpg"]]}"""
            else -> OK
        }

    @Volatile var status: String = resource("${model.folder}/status.json")

    /** The a6400 then offers no settings, and doesn't report the self-timer. */
    private fun statusWhileHeld() =
        status
            .replace(Regex(""""set\w+",\s*"""), "")
            .replace(Regex("""("\w+Candidates":\s*)\[[^]]*]""")) { it.groupValues[1] + "[]" }
            .replace(Regex("""\{[^{}]*"type":\s*"selfTimer"[^{}]*}"""), "null")

    private fun HttpExchange.send(body: ByteArray?) {
        sendResponseHeaders(if (body == null) 404 else 200, body?.size?.toLong() ?: -1)
        if (body != null) responseBody.write(body)
    }

    class LiveView(private val exchange: HttpExchange) {
        fun picture(jpeg: ByteArray) = packet(1, jpeg)

        fun packet(kind: Int, content: ByteArray, padding: Int = 0) =
            bytes(
                byteArrayOf(-1, kind.toByte(), 0, 0, 0, 0, 0, 0, 0x24, 0x35, 0x68, 0x79) +
                    byteArrayOf(
                        (content.size shr 16).toByte(),
                        (content.size shr 8).toByte(),
                        content.size.toByte(),
                    ) +
                    padding.toByte() +
                    ByteArray(120) +
                    content +
                    ByteArray(padding)
            )

        fun bytes(bytes: ByteArray) {
            exchange.responseBody.write(bytes)
            exchange.responseBody.flush()
        }
    }

    override fun close() {
        server.stop(0)
        threads.shutdownNow()
    }

    companion object {
        const val OK = """{"id":1,"result":[0]}"""

        /** As large as the ones from both cameras. */
        val picture: ByteArray by lazy {
            val image = BufferedImage(640, 424, BufferedImage.TYPE_INT_RGB)
            image.createGraphics().apply {
                color = Color(0x4FA3D9)
                fillRect(0, 0, 640, 424)
                dispose()
            }
            ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
        }
    }
}
