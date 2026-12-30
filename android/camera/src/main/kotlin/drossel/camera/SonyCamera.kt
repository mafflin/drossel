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
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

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
    private val calls = PhotoCalls(this.client, address)

    /** The camera can only handle one listing or download at a time. */
    private val oneAtATime = Mutex()

    public suspend fun connect(): CameraIdentity {
        val model = DESCRIPTIONS.firstNotNullOfOrNull { path ->
            calls.fetchDescription(path)?.let(::findModel)
        }
        return CameraIdentity(model)
    }

    /** Null if the camera doesn't describe itself at this address. */
    internal suspend fun hasRemoteControl(): Boolean? {
        val description = MODE_DESCRIPTIONS.firstNotNullOfOrNull { path ->
            calls.fetchDescription(path)
        }
        return description?.let { root -> root.text(REMOTE_ADDRESS_FIELD) != null }
    }

    /** The photos picked on the camera with Select on This Device. */
    public suspend fun fetchPickedPhotos(): List<Photo> {
        return try {
            browse(PICKED, isPicked = true).toList().flatten().distinctBy(Photo::id)
        } catch (_: CameraException.Refused) {
            emptyList() // How cameras answer in Select on Smartphone mode.
        }
    }

    /** Also true if only videos are picked, which [fetchPickedPhotos] leaves out. */
    internal suspend fun hasPickedFiles(): Boolean {
        return try {
            pages(PICKED, isPicked = true, isOptional = false).first().total > 0
        } catch (_: CameraException.Refused) {
            false // The same as in [fetchPickedPhotos].
        }
    }

    /**
     * Emits page by page, without duplicates. The newest day usually comes first, but the order
     * within a day depends on the camera, so sort by [Photo.takenAt].
     */
    public fun allPhotos(): Flow<List<Photo>> {
        return flow {
            val picked = fetchPickedPhotos()
            if (picked.isNotEmpty()) emit(picked)
            val seenIds = picked.mapTo(HashSet(), Photo::id)
            browse(WHOLE_CARD, isPicked = false, isOptional = picked.isNotEmpty())
                .map { page -> page.filter { photo -> seenIds.add(photo.id) } }
                .filter { newPhotos -> newPhotos.isNotEmpty() }
                .collect(::emit)
        }
    }

    /** Optional: shows "Transferring" on the camera. Returns false if it refuses. */
    public suspend fun startTransfer(): Boolean = calls.push(START_TRANSFER)

    /** Closes Send to Smartphone, which also ends the Wi-Fi. Returns false if refused. */
    public suspend fun finishTransfer(): Boolean = calls.push(END_TRANSFER, WITHOUT_ERROR)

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
        attempts: Int = DOWNLOAD_ATTEMPTS,
        onProgress: (received: Long, total: Long?) -> Unit = { _, _ -> },
    ): Long {
        return oneAtATime.withLock {
            var lastError: IOException? = null
            for (attempt in 1..attempts) {
                if (attempt > 1) delay(retryDelay)
                try {
                    return@withLock downloadOnce(file, open, onProgress)
                } catch (e: IOException) {
                    lastError = e
                }
            }
            throw CameraException.IncompleteDownload(file.saveName, lastError)
        }
    }

    private suspend fun downloadOnce(
        file: PhotoFile,
        open: () -> OutputStream,
        onProgress: (Long, Long?) -> Unit,
    ): Long {
        return client.fetch(Request.Builder().url(file.url).build()) { response ->
            response.requireOk(file.saveName)
            receive(response, file, open, onProgress)
        }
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
    private inline fun <T> saving(block: () -> T): T {
        try {
            return block()
        } catch (e: IOException) {
            throw CameraException.CannotSave(e)
        }
    }

    /**
     * Includes subfolders, newest day first. If [isOptional], the camera may refuse [root], but not
     * its subfolders, because then photos would be missing.
     */
    private fun browse(
        root: String,
        isPicked: Boolean,
        isOptional: Boolean = false,
    ): Flow<List<Photo>> {
        return flow {
            val seen = hashSetOf(root)
            val folders = ArrayDeque(listOf(root))
            while (folders.isNotEmpty()) {
                val folder = folders.removeFirst()
                val subfolders = emitPhotos(pages(folder, isPicked, isOptional && folder == root))
                folders +=
                    subfolders
                        .filter { subfolder -> seen.add(subfolder.id) }
                        .sortedByDescending { subfolder -> subfolder.day ?: LocalDate.MIN }
                        .map(Folder::id)
            }
        }
    }

    /** Returns the subfolders. */
    private suspend fun FlowCollector<List<Photo>>.emitPhotos(
        pages: Flow<BrowsePage>
    ): List<Folder> {
        val subfolders = mutableListOf<Folder>()
        pages.collect { page ->
            if (page.photos.isNotEmpty()) emit(page.photos)
            subfolders += page.folders
        }
        return subfolders
    }

    /** Without subfolders. If [isOptional], the camera may refuse [folder]. */
    private fun pages(folder: String, isPicked: Boolean, isOptional: Boolean): Flow<BrowsePage> {
        return flow {
            var start = 0
            do {
                val mayBeRefused = isOptional && start == 0
                val reply = fetchPage(folder, start, mayBeRefused) ?: return@flow
                val page = parse(reply, isPicked)
                emit(page)
                // The camera may send fewer than requested.
                start += page.returned
            } while (page.returned > 0 && start < page.total)
        }
    }

    private suspend fun parse(reply: String, isPicked: Boolean): BrowsePage =
        withContext(Dispatchers.Default) { parseBrowsePage(reply, address.host, isPicked) }

    /** Null if the camera refuses and [mayBeRefused]. */
    private suspend fun fetchPage(folder: String, start: Int, mayBeRefused: Boolean): String? {
        return try {
            oneAtATime.withLock { fetchListing(folder, start) }
        } catch (e: CameraException.Refused) {
            if (mayBeRefused) null else throw e
        }
    }

    /** Tries twice, because one lost reply would throw away the list so far. */
    private suspend fun fetchListing(folder: String, start: Int): String {
        try {
            return calls.fetchPage(folder, start)
        } catch (_: CameraException.Unreachable) {
            delay(retryDelay)
        }
        return calls.fetchPage(folder, start)
    }

    public companion object {
        public val DEFAULT_ADDRESS: HttpUrl = cameraAddress(USUAL_PORT)

        private const val PICKED = "PushRoot"
        private const val WHOLE_CARD = "PhotoRoot"

        private const val START_TRANSFER = "X_TransferStart"
        private const val END_TRANSFER = "X_TransferEnd"
        private const val WITHOUT_ERROR = "<ErrCode>0</ErrCode>"

        private const val DOWNLOAD_ATTEMPTS = 3
        private const val BUFFER_BYTES = 64 * 1024

        /** The a5100 has the first and third, the a6400 the second. */
        private val DESCRIPTIONS =
            listOf(DescriptionPath.PUSH, DescriptionPath.DEVICE, DescriptionPath.IMAGING)

        /**
         * The device comes first, because the a6400's push description is the same in both modes.
         */
        private val MODE_DESCRIPTIONS =
            listOf(DescriptionPath.DEVICE, DescriptionPath.PUSH, DescriptionPath.IMAGING)
    }
}
