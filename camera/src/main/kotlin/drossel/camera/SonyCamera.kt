package drossel.camera

import java.io.IOException
import java.io.InputStream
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
    /** For example `ILCE-5100`. Null if the camera doesn't say. */
    val model: String?
)

/**
 * A Sony camera in Send to Smartphone mode.
 *
 * The phone must already be on the camera's Wi-Fi. On Android, pass a [client] that uses that
 * network's socket factory, or requests may go over mobile data.
 */
public class SonyCamera(
    client: OkHttpClient = OkHttpClient(),
    private val address: HttpUrl = DEFAULT_ADDRESS,
    timeout: Duration = REQUEST_TIMEOUT,
    private val retryDelay: Duration = 1.seconds,
) {
    private val client = client.forCamera(timeout)

    /** The camera can only handle one listing or download at a time. */
    private val oneAtATime = Mutex()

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

    /** The photos picked on the camera with Select on This Device. */
    public suspend fun pickedPhotos(): List<Photo> =
        try {
            browse(PICKED, picked = true).toList().flatten().distinctBy(Photo::id)
        } catch (_: CameraException.Refused) {
            emptyList() // How cameras answer in Select on Smartphone mode.
        }

    /**
     * Emits page by page, without duplicates. The newest day usually comes first, but the order
     * within a day depends on the camera, so sort by [Photo.takenAt].
     */
    public fun allPhotos(): Flow<List<Photo>> = flow {
        val picked = pickedPhotos()
        if (picked.isNotEmpty()) emit(picked)
        val seenIds = picked.mapTo(HashSet(), Photo::id)
        browse(WHOLE_CARD, picked = false, isOptional = picked.isNotEmpty()).collect { page ->
            val newPhotos = page.filter { photo -> seenIds.add(photo.id) }
            if (newPhotos.isNotEmpty()) emit(newPhotos)
        }
    }

    /** Optional: shows "Transferring" on the camera. Returns false if it refuses. */
    public suspend fun startTransfer(): Boolean = push("X_TransferStart")

    /** Closes Send to Smartphone, which also ends the Wi-Fi. Returns false if refused. */
    public suspend fun finishTransfer(): Boolean = push("X_TransferEnd", "<ErrCode>0</ErrCode>")

    /**
     * Downloads [file] and returns its size in bytes.
     *
     * The camera can't resume, so every attempt starts over: [open] must return an empty
     * destination each time. The stream is always closed. After any exception, including
     * cancellation, the caller should delete the incomplete file.
     *
     * [onProgress] gets the bytes of this attempt and the total, if known, on a background thread.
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
        val total = response.body.contentLength().takeIf { length -> length >= 0 } ?: file.size
        val output = saving(open)
        var received: Long? = null
        try {
            received =
                copy(response.body.byteStream(), output) { bytes -> onProgress(bytes, total) }
        } finally {
            if (received == null) closeAfterProblem(output)
        }
        // Some storage only reports that it's full when closing.
        saving { output.close() }
        val expected = file.size ?: total ?: received
        if (received == 0L || received != expected) {
            throw IOException("Received $received of $expected bytes")
        }
        return received
    }

    /** Returns the number of bytes. */
    private fun copy(
        input: InputStream,
        output: OutputStream,
        onProgress: (received: Long) -> Unit,
    ): Long {
        val buffer = ByteArray(BUFFER_BYTES)
        var received = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return received
            saving { output.write(buffer, 0, count) }
            received += count
            onProgress(received)
        }
    }

    private fun closeAfterProblem(output: OutputStream) {
        try {
            output.close()
        } catch (_: IOException) {
            // The first problem is the one worth reporting.
        }
    }

    /** Tells storage problems from connection problems. */
    private inline fun <T> saving(block: () -> T): T =
        try {
            block()
        } catch (e: IOException) {
            throw CameraException.CannotSave(e)
        }

    /**
     * Includes subfolders, newest day first. If [isOptional], the camera may refuse [root], but not
     * its subfolders, because then photos would be missing.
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
            val subfolders = mutableListOf<Folder>()
            pages(folder, picked, isOptional && folder == root).collect { page ->
                if (page.photos.isNotEmpty()) emit(page.photos)
                subfolders += page.folders.filter { subfolder -> seen.add(subfolder.id) }
            }
            subfolders.sortByDescending { subfolder -> subfolder.day ?: LocalDate.MIN }
            folders += subfolders.map(Folder::id)
        }
    }

    /** Without subfolders. If [isOptional], the camera may refuse [folder]. */
    private fun pages(folder: String, picked: Boolean, isOptional: Boolean): Flow<BrowsePage> =
        flow {
            var start = 0
            do {
                val mayBeRefused = isOptional && start == 0
                val reply = fetchPage(folder, start, mayBeRefused) ?: return@flow
                val page = parse(reply, picked)
                emit(page)
                // The camera may send fewer than requested.
                start += page.returned
            } while (page.returned > 0 && start < page.total)
        }

    private suspend fun parse(reply: String, picked: Boolean): BrowsePage =
        withContext(Dispatchers.Default) { parseBrowsePage(reply, address.host, picked) }

    /** Null if the camera refuses and [mayBeRefused]. */
    private suspend fun fetchPage(folder: String, start: Int, mayBeRefused: Boolean): String? =
        try {
            fetchPage(folder, start)
        } catch (e: CameraException.Refused) {
            if (mayBeRefused) null else throw e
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

    private fun get(path: String): Request = Request.Builder().url(resolve(path)).build()

    private fun resolve(path: String): HttpUrl =
        checkNotNull(address.resolve(path)) { "Not a path: $path" }

    private fun soap(path: String, service: String, action: String, arguments: String): Request {
        val body =
            """<?xml version="1.0" encoding="utf-8"?>""" +
                """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" """ +
                """s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>""" +
                """<u:$action xmlns:u="$service">$arguments</u:$action></s:Body></s:Envelope>"""
        return Request.Builder()
            .url(resolve(path))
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
        public val DEFAULT_ADDRESS: HttpUrl = "http://$CAMERA_HOST:64321/".toHttpUrl()

        private const val PICKED = "PushRoot"
        private const val WHOLE_CARD = "PhotoRoot"
        private const val PAGE_SIZE = 50
        private const val BUFFER_BYTES = 64 * 1024

        private const val CONTENT_CONTROL = "/upnp/control/ContentDirectory"
        private const val CONTENT_SERVICE = "urn:schemas-upnp-org:service:ContentDirectory:1"
        private const val PUSH_CONTROL = "/upnp/control/XPushList"
        private const val PUSH_SERVICE = "urn:schemas-sony-com:service:XPushList:1"

        /** The a5100 has the first and third, the a6400 the second. */
        private val DESCRIPTIONS = listOf("/DmsDescPush.xml", "/dd.xml", "/DigitalImagingDesc.xml")
        private val XML = "text/xml; charset=utf-8".toMediaType()

        private fun escape(text: String): String =
            text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    }
}
