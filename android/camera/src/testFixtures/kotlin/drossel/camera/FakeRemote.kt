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
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

private const val DESCRIPTION_PATH = "/description.xml"
private const val CALL_PATH = "/sony/camera"
private const val LIVE_VIEW_PATH = "/live"

/** In the recorded descriptions. */
private val RECORDED_ADDRESS = Regex("http://192\\.168\\.122\\.1:\\d+/sony")

/** Uses replies recorded from real cameras, with made-up pictures. */
class FakeRemote(private val model: Model) : AutoCloseable {
    enum class Model(val folder: String, val previewPath: String) {
        A5100(folder = "a5100-remote", previewPath = "/postview/pict20261224_200309_0.JPG"),
        A6400(
            folder = "a6400-remote",
            previewPath =
                "/pict261224_2005440000.JPG?%211234%21%2a%3a%2a%3aimage%2fjpeg%3a%2a%21%21%21%21%21",
        ),
    }

    private val threads = Executors.newCachedThreadPool()
    private val server =
        HttpServer.create(InetSocketAddress(InetAddress.getByName(LOCALHOST), 0), 0).apply {
            executor = threads
            createContext("/", ::answerAndClose)
            start()
        }
    val address = "http://$LOCALHOST:${server.address.port}"
    val descriptions: List<HttpUrl> = listOf("$address$DESCRIPTION_PATH".toHttpUrl())

    /** Where the preview in [pictures] is. */
    private val previewAddress = "$address${model.previewPath}"

    /** Null for a camera in Send to Smartphone mode. */
    @Volatile
    var description: String? =
        resource("${model.folder}$DESCRIPTION_PATH").replace(RECORDED_ADDRESS, "$address/sony")

    val state = FakeRemoteState(model)
    val video = FakeVideo(state, model)
    val pictures = FakePictures()

    /** Can make the camera slow. */
    @Volatile var beforeDescription: () -> Unit = {}

    /** Replaces the answer to a function's nth call, starting at 1. */
    val answers = mutableMapOf<String, (Int) -> String>()

    /** Names of the called functions. */
    val calls = CopyOnWriteArrayList<String>()

    /** Bodies of [calls]. */
    val requests = CopyOnWriteArrayList<String>()

    /** Settings that it accepts without applying them. */
    val ignored = CopyOnWriteArrayList<String>()

    /** Whether the reply to a function's nth call gets lost. */
    @Volatile var loses: (String, Int) -> Boolean = { _, _ -> false }

    @Volatile private var asleep = false

    /** How often the app has called the function named [method]. */
    fun count(method: String): Int = calls.count { call -> call == method }

    /** From now on, drops every connection without a reply. */
    fun stopAnswering() {
        asleep = true
    }

    override fun close() {
        server.stop(0)
        threads.shutdownNow()
    }

    private fun answerAndClose(exchange: HttpExchange) {
        try {
            answer(exchange)
        } catch (_: IOException) {
            // The app hung up.
        } finally {
            exchange.close()
        }
    }

    private fun answer(exchange: HttpExchange) {
        if (asleep) return
        // Not only the path, because the a6400 needs the rest too.
        val isPreview = exchange.requestURI.toString() == model.previewPath
        if (isPreview) return exchange.send(pictures.preview())
        when (exchange.requestURI.path) {
            DESCRIPTION_PATH -> {
                beforeDescription()
                exchange.send(description?.toByteArray())
            }
            CALL_PATH -> answerCall(exchange)
            LIVE_VIEW_PATH -> {
                exchange.sendResponseHeaders(HTTP_OK, 0)
                pictures.liveView(FakeLiveView(exchange))
            }
            else -> exchange.send(null)
        }
    }

    private fun answerCall(exchange: HttpExchange) {
        val request = exchange.requestBody.readBytes().decodeToString()
        val method = Regex("\"method\":\"(\\w+)\"").find(request)!!.groupValues[1]
        requests += request
        calls += method
        val attempt = count(method)
        val reply = answers[method]?.invoke(attempt) ?: act(method, request)
        if (reply == OK && method !in ignored) state.takeOver(method, request)
        val isLost = loses(method, count(method))
        if (!asleep && !isLost) exchange.send(reply.toByteArray())
    }

    /** Does what a real camera would do, and returns its reply. */
    private fun act(method: String, request: String): String {
        val videoReply = video.act(method, request)
        if (videoReply != null) return videoReply
        state.act(method, request)
        return usualReply(method, request)
    }

    private fun usualReply(method: String, request: String): String =
        when (method) {
            SonyFunction.GET_VERSIONS -> resource("${model.folder}/versions.json")
            SonyFunction.GET_AVAILABLE -> state.listFunctions()
            SonyFunction.GET_STATUS -> state.report(request)
            SonyFunction.GET_WHITE_BALANCES -> resource("${Model.A6400.folder}/white-balances.json")
            SonyFunction.START_LIVE_VIEW -> """{"id":1,"result":["$address$LIVE_VIEW_PATH"]}"""
            SonyFunction.TAKE_PHOTO,
            SonyFunction.AWAIT_PHOTO -> """{"id":1,"result":[["$previewAddress"]]}"""
            else -> OK
        }

    private fun HttpExchange.send(body: ByteArray?) {
        sendResponseHeaders(
            if (body == null) HTTP_NOT_FOUND else HTTP_OK,
            body?.size?.toLong() ?: -1,
        )
        if (body != null) responseBody.write(body)
    }

    companion object {
        const val OK = """{"id":1,"result":[0]}"""

        /** The answer to a call for a photo, before there is one. */
        const val NO_PHOTO = """{"id":1,"result":[[]]}"""

        const val SHOOTING_FAILED = 40400
        const val STILL_SHOOTING = 40403
        const val VERSION_TOO_NEW = 14

        /** The answer to something that the camera doesn't allow at the moment. */
        val DECLINED = error(1, "Not Available Now")

        fun error(code: Int, text: String) = """{"id":1,"error":[$code,"$text"]}"""

        val picture: ByteArray by lazy { drawPicture() }
    }
}
