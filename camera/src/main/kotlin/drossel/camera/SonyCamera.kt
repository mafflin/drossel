package drossel.camera

import java.io.IOException
import java.io.OutputStream
import java.time.LocalDate
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

public data class CameraInfo(
    /** Sony's model code, for example `ILCE-5100`, or null if the camera doesn't say. */
    val model: String?
)

/**
 * A Sony camera in Send to Smartphone mode.
 *
 * The phone must already be on the camera's Wi-Fi. On Android, pass a [client] that uses that
 * network's socket factory, or requests may go out over mobile data.
 *
 * Nothing here changes or deletes photos on the camera.
 */
public class SonyCamera(
    client: OkHttpClient = OkHttpClient(),
    private val address: HttpUrl = DEFAULT_ADDRESS,
    timeout: Duration = REQUEST_TIMEOUT,
    private val retryDelay: Duration = 1.seconds,
) {
    private val client = client.forCamera(timeout)

    /** The camera is slow and handles one thing at a time, so listings and downloads take turns. */
    private val oneAtATime = Mutex()

    /** Checks that the camera answers, and finds out its model. */
    public suspend fun connect(): CameraInfo {
        for (path in DESCRIPTIONS) {
            val model =
                try {
                    findModel(parseXml(fetch(get(path), path), path))
                } catch (_: CameraException.Refused) {
                    null // Not every model has every description.
                } catch (_: CameraException.BadReply) {
                    null
                }
            if (model != null) return CameraInfo(model)
        }
        return CameraInfo(model = null)
    }

    /**
     * The photos picked on the camera with Select on This Device. Empty if there are none. Never
     * falls back to the whole card.
     */
    public suspend fun pickedPhotos(): List<Photo> =
        try {
            browse(PICKED, picked = true).toList().flatten().distinctBy { it.id }
        } catch (_: CameraException.Refused) {
            emptyList() // How cameras answer in Select on Smartphone mode.
        }

    /**
     * Every photo the camera offers, page by page as they arrive, without duplicates. The newest
     * day comes first if the camera has a folder for each day. The order within a day depends on
     * the camera, so sort by [Photo.takenAt] to display them.
     */
    public fun allPhotos(): Flow<List<Photo>> = flow {
        val picked = pickedPhotos()
        if (picked.isNotEmpty()) emit(picked)
        val seen = picked.mapTo(HashSet()) { it.id }
        browse(WHOLE_CARD, picked = false, isOptional = picked.isNotEmpty()).collect { page ->
            val new = page.filter { seen.add(it.id) }
            if (new.isNotEmpty()) emit(new)
        }
    }

    /** Shows "Transferring" on the camera. Optional: returns false if the camera won't. */
    public suspend fun startTransfer(): Boolean = push("X_TransferStart")

    /**
     * Closes Send to Smartphone on the camera, which also ends its Wi-Fi. Only call this once
     * everything is saved. Returns false if the camera won't.
     */
    public suspend fun finishTransfer(): Boolean = push("X_TransferEnd", "<ErrCode>0</ErrCode>")

    /**
     * Downloads [file], returning its size in bytes.
     *
     * The camera can't resume, so if the connection drops, the download restarts from the
     * beginning. [open] is called for every attempt and must return an empty destination. The
     * stream is always closed. After any exception, including cancellation, the destination holds
     * an incomplete file that the caller should delete.
     *
     * [attempts] is how often to try before giving up on a connection that keeps dropping.
     *
     * [onProgress] gets the bytes received in this attempt and the total, if known. It runs on a
     * background thread.
     */
    public suspend fun download(
        file: PhotoFile,
        open: () -> OutputStream,
        attempts: Int = 3,
        onProgress: (received: Long, total: Long?) -> Unit = { _, _ -> },
    ): Long = oneAtATime.withLock {
        var lastError: IOException? = null
        repeat(attempts) { attempt ->
            if (attempt > 0) delay(retryDelay)
            try {
                return@withLock client.fetch(Request.Builder().url(file.url).build()) { response ->
                    response.requireOk(file.saveName)
                    receive(response, file, open, onProgress)
                }
            } catch (e: IOException) {
                lastError = e
            }
        }
        throw CameraException.IncompleteDownload(file.saveName, lastError)
    }

    private fun receive(
        response: Response,
        file: PhotoFile,
        open: () -> OutputStream,
        onProgress: (Long, Long?) -> Unit,
    ): Long {
        val total = response.body.contentLength().takeIf { it >= 0 } ?: file.size
        val input = response.body.byteStream()
        val output = saving(open)
        var received = 0L
        try {
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                saving { output.write(buffer, 0, count) }
                received += count
                onProgress(received, total)
            }
        } catch (e: Throwable) {
            try {
                output.close()
            } catch (_: IOException) {
                // The first problem is the one worth reporting.
            }
            throw e
        }
        // Closing can fail too: some storage only reports that it's full at this point.
        saving { output.close() }
        val expected = file.size ?: total
        if (received == 0L || (expected != null && received != expected)) {
            throw IOException("Received $received of $expected bytes")
        }
        return received
    }

    /** Separates problems with the phone's storage from problems with the connection. */
    private inline fun <T> saving(block: () -> T): T =
        try {
            block()
        } catch (e: IOException) {
            throw CameraException.CannotSave(e)
        }

    /**
     * Lists a folder and everything below it, starting with the newest day. If [isOptional], the
     * camera may refuse [root], but not what's below it, because then photos would be missing.
     */
    private fun browse(
        root: String,
        picked: Boolean,
        isOptional: Boolean = false,
    ): Flow<List<Photo>> = flow {
        val seen = hashSetOf(root)
        val folders = ArrayDeque(listOf(root))
        while (folders.isNotEmpty()) {
            val folder = folders.removeFirst()
            val found = mutableListOf<Folder>()
            var start = 0
            do {
                val reply =
                    try {
                        fetchPage(folder, start)
                    } catch (e: CameraException.Refused) {
                        if (isOptional && folder == root && start == 0) return@flow
                        throw e
                    }
                val page =
                    withContext(Dispatchers.Default) {
                        parseBrowsePage(reply, address.host, picked)
                    }
                if (page.photos.isNotEmpty()) emit(page.photos)
                found += page.folders.filter { seen.add(it.id) }
                // Step by what was returned: the camera may send fewer than requested.
                start += page.returned
            } while (page.returned > 0 && start < page.total)
            folders += found.sortedByDescending { it.day ?: LocalDate.MIN }.map { it.id }
        }
    }

    private suspend fun fetchPage(folder: String, start: Int): String {
        val request =
            soap(
                CONTENT_CONTROL,
                CONTENT_SERVICE,
                "Browse",
                "<ObjectID>${escape(folder)}</ObjectID>" +
                    "<BrowseFlag>BrowseDirectChildren</BrowseFlag>" +
                    "<Filter>*</Filter><StartingIndex>$start</StartingIndex>" +
                    "<RequestedCount>$PAGE_SIZE</RequestedCount><SortCriteria></SortCriteria>",
            )
        return oneAtATime.withLock { fetch(request, "folder listing") }
    }

    private suspend fun push(action: String, arguments: String = ""): Boolean =
        try {
            fetch(soap(PUSH_CONTROL, PUSH_SERVICE, action, arguments), action)
            true
        } catch (_: CameraException.Refused) {
            false
        }

    private fun get(path: String): Request = Request.Builder().url(address.resolve(path)!!).build()

    private fun soap(path: String, service: String, action: String, arguments: String): Request {
        val body =
            """<?xml version="1.0" encoding="utf-8"?>""" +
                """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" """ +
                """s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>""" +
                """<u:$action xmlns:u="$service">$arguments</u:$action></s:Body></s:Envelope>"""
        return Request.Builder()
            .url(address.resolve(path)!!)
            .header("SOAPACTION", "\"$service#$action\"")
            .post(body.toRequestBody(XML))
            .build()
    }

    private suspend fun fetch(request: Request, what: String): String =
        try {
            client.fetch(request) { response ->
                response.requireOk(what)
                response.body.string()
            }
        } catch (e: IOException) {
            throw CameraException.Unreachable(e)
        }

    public companion object {
        /** The WX350 is said to use 10.0.0.1 instead, which isn't supported. */
        public val DEFAULT_ADDRESS: HttpUrl = "http://$CAMERA_HOST:64321/".toHttpUrl()

        private const val PICKED = "PushRoot"
        private const val WHOLE_CARD = "PhotoRoot"
        private const val PAGE_SIZE = 50
        private const val BUFFER_BYTES = 64 * 1024

        private const val CONTENT_CONTROL = "/upnp/control/ContentDirectory"
        private const val CONTENT_SERVICE = "urn:schemas-upnp-org:service:ContentDirectory:1"
        private const val PUSH_CONTROL = "/upnp/control/XPushList"
        private const val PUSH_SERVICE = "urn:schemas-sony-com:service:XPushList:1"

        /** The a5100 has the first and third, the a6400 names its model in the second. */
        private val DESCRIPTIONS = listOf("/DmsDescPush.xml", "/dd.xml", "/DigitalImagingDesc.xml")
        private val XML = "text/xml; charset=utf-8".toMediaType()

        private fun escape(text: String): String =
            text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    }
}
