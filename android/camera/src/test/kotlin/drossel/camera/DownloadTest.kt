package drossel.camera

import drossel.camera.FakeCamera.Reply
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection.HTTP_NOT_ACCEPTABLE
import java.net.HttpURLConnection.HTTP_OK
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl

private const val SIZE = 300_000L

/** Before the connection drops. */
private const val SENT_BYTES = 100_000

private const val PHOTO = "P.JPG"
private const val PHONE_FULL = "No space left on device"

/** Longer than a test may take, so that only cancelling can end a request. */
private val ENDLESS = 60.seconds
private const val STUCK_SECONDS = 20L
private const val LONGEST_ASKING_SECONDS = 5L
private val LONGEST_CANCELLING = 3.seconds
private val POLL_DELAY = 5.milliseconds

/** Long enough for other downloads to overlap. */
private const val SLOW_REPLY_MS = 50L

class DownloadTest {
    private val fake = FakeCamera()
    private val camera =
        SonyCamera(address = fake.address, timeout = 1.seconds, retryDelay = 1.milliseconds)
    private val bytes = ByteArray(SIZE.toInt()) { index -> index.toByte() }
    private val file = file(size = SIZE)

    /** Records what each attempt wrote, and whether its stream was closed. */
    private class Attempt : ByteArrayOutputStream() {
        @Volatile var closed = false

        override fun close() {
            closed = true
        }
    }

    /** In bytes. */
    private data class Progress(val received: Long, val total: Long?)

    private val attempts = mutableListOf<Attempt>()
    private val open = {
        val attempt = Attempt()
        attempts += attempt
        attempt
    }

    @AfterTest
    fun stop() {
        fake.close()
        assertTrue(attempts.all { attempt -> attempt.closed }, "Every stream must be closed")
    }

    @Test
    fun `downloads every byte and reports progress`() = runBlocking {
        fake.photos[PHOTO] = { Reply(HTTP_OK, bytes) }
        val steps = mutableListOf<Progress>()

        val size =
            camera.download(file, open) { received, total -> steps += Progress(received, total) }

        assertEquals(SIZE, size)
        assertContentEquals(bytes, attempts.single().toByteArray())
        assertEquals(Progress(received = SIZE, total = SIZE), steps.last())
        assertEquals(steps.sortedBy { step -> step.received }, steps)
    }

    @Test
    fun `dropped connection restarts from the beginning`() = runBlocking {
        fake.photos[PHOTO] = { attempt ->
            val sentBytes = if (attempt == 1) SENT_BYTES else bytes.size
            Reply(HTTP_OK, bytes, sentBytes)
        }
        camera.download(file, open)
        assertEquals(2, attempts.size)
        assertContentEquals(bytes, attempts.last().toByteArray())
    }

    @Test
    fun `gives up after three dropped connections`() {
        fake.photos[PHOTO] = { Reply(HTTP_OK, bytes, sendOnly = SENT_BYTES) }
        assertFailsWith<CameraException.IncompleteDownload> {
            runBlocking { camera.download(file, open) }
        }
        assertEquals(3, fake.photoRequests.size)
    }

    @Test
    fun `complete reply with the wrong size is not accepted`() {
        fake.photos[PHOTO] = { Reply(HTTP_OK, bytes) }
        assertFailsWith<CameraException.IncompleteDownload> {
            runBlocking { camera.download(file(size = SIZE + 1), open) }
        }
    }

    @Test
    fun `size is optional`() = runBlocking {
        fake.photos[PHOTO] = { Reply(HTTP_OK, bytes) }
        assertEquals(SIZE, camera.download(file(size = null), open))
    }

    @Test
    fun `refusal is reported without retrying`() {
        fake.photos[PHOTO] = { Reply(HTTP_NOT_ACCEPTABLE) }
        val error =
            assertFailsWith<CameraException.Refused> { runBlocking { camera.download(file, open) } }
        assertEquals(HTTP_NOT_ACCEPTABLE, error.httpStatus)
        assertEquals(1, fake.photoRequests.size)
        assertEquals(0, attempts.size)
    }

    @Test
    fun `full storage is reported without retrying`() {
        fake.photos[PHOTO] = { Reply(HTTP_OK, bytes) }
        val full =
            object : OutputStream() {
                override fun write(b: Int) = throw IOException(PHONE_FULL)
            }
        val error =
            assertFailsWith<CameraException.CannotSave> {
                runBlocking { camera.download(file, { full }) }
            }
        assertEquals(PHONE_FULL, error.cause.message)
        assertEquals(1, fake.photoRequests.size)
    }

    @Test
    fun `storage that turns out to be full on closing is reported`() {
        fake.photos[PHOTO] = { Reply(HTTP_OK, bytes) }
        val full =
            object : ByteArrayOutputStream() {
                override fun close() = throw IOException(PHONE_FULL)
            }
        assertFailsWith<CameraException.CannotSave> {
            runBlocking { camera.download(file, { full }) }
        }
    }

    @Test
    fun `cancelling stops a stuck download at once`() = runBlocking {
        val stuck = CountDownLatch(1)
        val patient = SonyCamera(address = fake.address, timeout = ENDLESS)
        fake.photos[PHOTO] = {
            stuck.await(STUCK_SECONDS, TimeUnit.SECONDS)
            Reply(HTTP_OK, bytes)
        }
        val download = async(Dispatchers.Default) { patient.download(file, open) }
        while (fake.photoRequests.isEmpty()) delay(POLL_DELAY)
        download.cancel()
        withTimeout(LONGEST_CANCELLING) {
            assertFailsWith<CancellationException> { download.await() }
        }
        stuck.countDown()
    }

    @Test
    fun `cancelling midway closes the file and isn't retried`() = runBlocking {
        fake.photos[PHOTO] = { Reply(HTTP_OK, bytes) }
        lateinit var download: Deferred<Long>
        download =
            async(Dispatchers.Default, CoroutineStart.LAZY) {
                camera.download(file, open) { _, _ -> download.cancel() }
            }
        assertFailsWith<CancellationException> { download.await() }
        download.join()
        assertEquals(1, fake.photoRequests.size)
        assertTrue(attempts.single().closed)
    }

    @Test
    fun `cancelling a listing isn't mistaken for an unreachable camera`() = runBlocking {
        val stuck = CountDownLatch(1)
        val asked = CountDownLatch(1)
        val patient = SonyCamera(address = fake.address, timeout = ENDLESS)
        fake.folders[FakeCamera.PICKED] = { _, _ ->
            asked.countDown()
            stuck.await(STUCK_SECONDS, TimeUnit.SECONDS)
            ""
        }
        var ending: Throwable? = null
        val listing = launch(Dispatchers.Default) { patient.fetchPickedPhotos() }
        listing.invokeOnCompletion { cause -> ending = cause }
        assertTrue(asked.await(LONGEST_ASKING_SECONDS, TimeUnit.SECONDS))
        withTimeout(LONGEST_CANCELLING) { listing.cancelAndJoin() }
        stuck.countDown()
        assertIs<CancellationException>(ending)
        Unit
    }

    @Test
    fun `photos are downloaded one at a time`() = runBlocking {
        val active = AtomicInteger()
        val most = AtomicInteger()
        fake.photos[PHOTO] = {
            most.accumulateAndGet(active.incrementAndGet(), ::maxOf)
            Thread.sleep(SLOW_REPLY_MS)
            active.decrementAndGet()
            Reply(HTTP_OK, bytes)
        }
        List(4) {
                async(Dispatchers.Default) { camera.download(file, { ByteArrayOutputStream() }) }
            }
            .forEach { download -> download.await() }
        assertEquals(1, most.get())
    }

    private fun file(size: Long?) =
        PhotoFile("${fake.mediaAddress}/$PHOTO".toHttpUrl(), PHOTO, PhotoFile.Kind.ORIGINAL, size)
}
