package drossel.camera

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.HttpURLConnection.HTTP_INTERNAL_ERROR
import java.net.HttpURLConnection.HTTP_NOT_FOUND
import java.net.HttpURLConnection.HTTP_OK
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

const val LOCALHOST = "127.0.0.1"

/** Where the recorded cameras keep their photos. */
private const val RECORDED_MEDIA = "http://192.168.122.1:60151"

const val PUSH_DESCRIPTION = "DmsDescPush.xml"
private const val IMAGING_DESCRIPTION = "DigitalImagingDesc.xml"
const val DEVICE_DESCRIPTION = "dd.xml"

/** Folders with the recorded replies. */
private const val A5100 = "a5100"
private const val A5100_CARD = "a5100-card"
const val A6400_CARD = "a6400-card"

/** Serves photos from a second port, like a real camera. Refuses what a test hasn't set up. */
class FakeCamera : AutoCloseable {
    class Reply(val status: Int, val body: ByteArray = ByteArray(0), val sendOnly: Int = body.size)

    private val threads = Executors.newCachedThreadPool()
    private val control = server(::answerControl)
    private val media = server(::answerMedia)

    val address: HttpUrl = "http://$LOCALHOST:${control.address.port}/".toHttpUrl()
    val mediaAddress = "http://$LOCALHOST:${media.address.port}"

    /** Description files by path. */
    val files = mutableMapOf<String, String>()

    /** Answers a Browse call, given the start index and count. */
    val folders = mutableMapOf<String, (Int, Int) -> String>()

    /** Answers the nth request for a photo, starting at 1. */
    val photos = mutableMapOf<String, (Int) -> Reply>()

    var acceptsPush = true

    /** Can make the camera slow to end a transfer. */
    @Volatile var beforeEnd: () -> Unit = {}

    val soapActions = CopyOnWriteArrayList<String>()
    val soapBodies = CopyOnWriteArrayList<String>()
    val photoRequests = CopyOnWriteArrayList<String>()

    @Volatile private var asleep = false
    @Volatile private var losesNextListing = false

    val hasEndedTransfer
        get() = soapActions.any { action -> END_TRANSFER in action }

    /** From now on, drops every connection without a reply. */
    fun stopAnswering() {
        asleep = true
    }

    fun answerAgain() {
        asleep = false
    }

    /** Drops the connection of the next Browse call without a reply. */
    fun loseNextListing() {
        losesNextListing = true
    }

    /** Recorded from a real a5100, by default in Send to Smartphone mode. */
    fun describeA5100(recordings: String = A5100) {
        files["/$PUSH_DESCRIPTION"] = resource("$recordings/$PUSH_DESCRIPTION")
        files["/$IMAGING_DESCRIPTION"] = resource("$recordings/$IMAGING_DESCRIPTION")
    }

    /** Recorded from a real a5100 with one photo. */
    fun playA5100() {
        describeA5100()
        for ([folder, file] in
            mapOf(
                PICKED to "browse-PushRoot",
                WHOLE_CARD to "browse-PhotoRoot",
                "02_00_0000000001_000000_000000_000000" to "browse-dates",
                "03_01_0000000001_000006_000000_000000" to "browse-day",
            )) {
            val reply = resource("$A5100/$file.xml").replace(RECORDED_MEDIA, mediaAddress)
            folders[folder] = { _, _ -> reply }
        }
    }

    /** Recorded in Select on Smartphone mode: 29 photos and 2 videos from 6 days. */
    fun playA5100Card() {
        describeA5100(A5100_CARD)
        playCard(A5100_CARD, session = "0000000002", days = 1..6)
    }

    /** The a6400 describes its remote control at the address for photos. */
    fun playA6400Remote() {
        files["/$PUSH_DESCRIPTION"] = resource("$A6400_CARD/$PUSH_DESCRIPTION")
        files["/$DEVICE_DESCRIPTION"] = resource("${FakeRemote.Model.A6400.folder}/description.xml")
    }

    /** Recorded in Select on Smartphone mode, but only 3 of 17 days. */
    fun playA6400Card() {
        for (file in listOf(PUSH_DESCRIPTION, DEVICE_DESCRIPTION)) files["/$file"] =
            resource("$A6400_CARD/$file")
        playCard(A6400_CARD, session = "0000000003", days = 15..17)
    }

    /** Fills a folder with made-up entries, sending at most [cap] per reply. */
    fun folder(id: String, entries: List<String>, cap: Int = Int.MAX_VALUE) {
        folders[id] = { start, count ->
            val page = entries.drop(start).take(minOf(count, cap))
            val listing =
                """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" """ +
                    """xmlns:dc="http://purl.org/dc/elements/1.1/" """ +
                    """xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">""" +
                    "${page.joinToString("")}</DIDL-Lite>"
            """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><Result>""" +
                listing.replace("&", "&amp;").replace("<", "&lt;") +
                "</Result><NumberReturned>${page.size}</NumberReturned>" +
                "<TotalMatches>${entries.size}</TotalMatches></s:Body></s:Envelope>"
        }
    }

    fun photo(
        id: String,
        name: String,
        original: String? = """protocolInfo="http-get:*:image/jpeg:*" size="1000"""",
        type: String = "imageItem.photo",
        host: String = mediaAddress,
        date: String = "2025-01-10T10:00:00",
    ): String {
        val previews =
            listOf("LRG", "SM", "TN").joinToString("") { size ->
                """<res protocolInfo="http-get:*:image/jpeg:""" +
                    """DLNA.ORG_PN=JPEG_$size;DLNA.ORG_CI=1">""" +
                    "$host/${size}_$name</res>"
            }
        return """<item id="$id"><dc:title>$name</dc:title>""" +
            "<upnp:class>object.item.$type</upnp:class>" +
            """<dc:date>$date</dc:date>$previews""" +
            (original?.let { attributes -> "<res $attributes>$host/ORG_$name</res>" } ?: "") +
            "</item>"
    }

    override fun close() {
        control.stop(0)
        media.stop(0)
        threads.shutdownNow()
    }

    private fun server(handler: (HttpExchange) -> Unit): HttpServer =
        HttpServer.create(InetSocketAddress(InetAddress.getByName(LOCALHOST), 0), 0).apply {
            executor = threads
            createContext("/") { exchange -> exchange.use(handler) }
            start()
        }

    private fun <T> HttpExchange.use(block: (HttpExchange) -> T) =
        try {
            block(this)
        } finally {
            close()
        }

    private fun HttpExchange.send(reply: Reply) {
        sendResponseHeaders(
            reply.status,
            if (reply.body.isEmpty()) -1 else reply.body.size.toLong(),
        )
        if (reply.body.isNotEmpty()) {
            responseBody.write(reply.body, 0, reply.sendOnly)
            responseBody.flush()
        }
    }

    private fun HttpExchange.send(text: String?) =
        send(if (text == null) Reply(HTTP_NOT_FOUND) else Reply(HTTP_OK, text.toByteArray()))

    private fun answerControl(exchange: HttpExchange) {
        if (asleep) return
        if (exchange.requestMethod == "GET") return exchange.send(files[exchange.requestURI.path])

        val body = exchange.requestBody.readBytes().decodeToString()
        val action = exchange.requestHeaders.getFirst("SOAPACTION").orEmpty()
        soapActions += action
        soapBodies += body
        val isListing = action.endsWith("#Browse\"")
        if (isListing && losesNextListing) {
            losesNextListing = false
            return
        }
        when {
            isListing -> {
                fun argument(name: String) =
                    body.substringAfter("<$name>").substringBefore("</$name>")
                val listing =
                    folders[argument("ObjectID")]
                        ?: return exchange.send(
                            Reply(HTTP_INTERNAL_ERROR, resource("fault-701.xml").toByteArray())
                        )
                exchange.send(
                    listing(argument("StartingIndex").toInt(), argument("RequestedCount").toInt())
                )
            }
            acceptsPush -> {
                if (END_TRANSFER in action) beforeEnd()
                exchange.send(resource("$A5100/TransferStart.xml"))
            }
            else -> exchange.send(Reply(HTTP_NOT_FOUND))
        }
    }

    private fun answerMedia(exchange: HttpExchange) {
        if (asleep) return
        val name = exchange.requestURI.path.removePrefix("/")
        photoRequests += name
        val attempt = photoRequests.count { request -> request == name }
        exchange.send(photos[name]?.invoke(attempt) ?: Reply(HTTP_NOT_FOUND))
    }

    private fun playCard(name: String, session: String, days: IntRange) {
        val listings =
            mapOf(WHOLE_CARD to "root", "02_00_${session}_000000_000000_000000" to "dates") +
                days.associate { day ->
                    "03_01_${session}_0000${"%02d".format(day)}_000000_000000" to "day$day"
                }
        for ([folder, file] in listings) {
            val reply = resource("$name/$file.xml").replace(RECORDED_MEDIA, mediaAddress)
            folders[folder] = { _, _ -> reply }
        }
    }

    companion object {
        /** The folder with the photos picked on the camera. */
        const val PICKED = "PushRoot"
        const val WHOLE_CARD = "PhotoRoot"

        private const val END_TRANSFER = "X_TransferEnd"
    }
}

fun resource(name: String): String =
    checkNotNull(FakeCamera::class.java.getResource("/$name")) { "Missing test file $name" }
        .readText()
