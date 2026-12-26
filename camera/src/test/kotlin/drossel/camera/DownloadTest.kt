package drossel.camera

import drossel.camera.FakeCamera.Reply
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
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

    private val attempts = mutableListOf<Attempt>()
    private val open = {
        val attempt = Attempt()
        attempts += attempt
        attempt
    }

    private fun file(size: Long?) =
        PhotoFile("${fake.mediaAddress}/P.JPG".toHttpUrl(), "P.JPG", PhotoFile.Kind.ORIGINAL, size)

    @AfterTest
    fun stop() {
        fake.close()
        assertTrue(attempts.all { attempt -> attempt.closed }, "Every stream must be closed")
    }

    @Test
    fun `downloads every byte and reports progress`() = runBlocking {
        fake.photos["P.JPG"] = { Reply(200, bytes) }
        val progress = mutableListOf<Pair<Long, Long?>>()
        assertEquals(
            SIZE,
            camera.download(file, open) { received, total -> progress += received to total },
        )
        assertContentEquals(bytes, attempts.single().toByteArray())
        assertEquals(SIZE to SIZE, progress.last())
        assertEquals(progress.sortedBy { [received, _] -> received }, progress)
    }

    @Test
    fun `dropped connection restarts from the beginning`() = runBlocking {
        fake.photos["P.JPG"] = { attempt ->
            if (attempt == 1) Reply(200, bytes, sendOnly = SENT_BYTES) else Reply(200, bytes)
        }
        camera.download(file, open)
        assertEquals(2, attempts.size)
        assertContentEquals(bytes, attempts.last().toByteArray())
    }

    @Test
    fun `gives up after three dropped connections`() {
        fake.photos["P.JPG"] = { Reply(200, bytes, sendOnly = SENT_BYTES) }
        assertFailsWith<CameraException.IncompleteDownload> {
            runBlocking { camera.download(file, open) }
        }
        assertEquals(3, fake.photoRequests.size)
    }

    @Test
    fun `complete reply with the wrong size is not accepted`() {
        fake.photos["P.JPG"] = { Reply(200, bytes) }
        assertFailsWith<CameraException.IncompleteDownload> {
            runBlocking { camera.download(file(size = SIZE + 1), open) }
        }
    }

    @Test
    fun `size is optional`() = runBlocking {
        fake.photos["P.JPG"] = { Reply(200, bytes) }
        assertEquals(SIZE, camera.download(file(size = null), open))
    }

    @Test
    fun `refusal is reported without retrying`() {
        fake.photos["P.JPG"] = { Reply(406) }
        val error =
            assertFailsWith<CameraException.Refused> { runBlocking { camera.download(file, open) } }
        assertEquals(406, error.httpStatus)
        assertEquals(1, fake.photoRequests.size)
        assertEquals(0, attempts.size)
    }

    @Test
    fun `full phone is reported without retrying`() {
        fake.photos["P.JPG"] = { Reply(200, bytes) }
        val full =
            object : OutputStream() {
                override fun write(b: Int) = throw IOException("No space left on device")
            }
        val error =
            assertFailsWith<CameraException.CannotSave> {
                runBlocking { camera.download(file, { full }) }
            }
        assertEquals("No space left on device", error.cause.message)
        assertEquals(1, fake.photoRequests.size)
    }

    @Test
    fun `phone that turns out to be full on closing is reported`() {
        fake.photos["P.JPG"] = { Reply(200, bytes) }
        val full =
            object : ByteArrayOutputStream() {
                override fun close() = throw IOException("No space left on device")
            }
        assertFailsWith<CameraException.CannotSave> {
            runBlocking { camera.download(file, { full }) }
        }
    }

    @Test
    fun `cancelling stops a stuck download at once and closes the file`() = runBlocking {
        val stuck = CountDownLatch(1)
        // Longer timeout than the test allows, so only cancelling can end this.
        val patient = SonyCamera(address = fake.address, timeout = 60.seconds)
        fake.photos["P.JPG"] = {
            stuck.await(20, TimeUnit.SECONDS)
            Reply(200, bytes)
        }
        val download = async(Dispatchers.Default) { patient.download(file, open) }
        while (fake.photoRequests.isEmpty()) delay(5.milliseconds)
        download.cancel()
        withTimeout(3.seconds) { assertFailsWith<CancellationException> { download.await() } }
        stuck.countDown()
    }

    @Test
    fun `cancelling midway is not retried or reported as an error`() = runBlocking {
        fake.photos["P.JPG"] = { Reply(200, bytes) }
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
        val patient = SonyCamera(address = fake.address, timeout = 60.seconds)
        fake.folders["PushRoot"] = { _, _ ->
            asked.countDown()
            stuck.await(20, TimeUnit.SECONDS)
            ""
        }
        var ending: Throwable? = null
        val listing = launch(Dispatchers.Default) { patient.pickedPhotos() }
        listing.invokeOnCompletion { cause -> ending = cause }
        assertTrue(asked.await(5, TimeUnit.SECONDS))
        withTimeout(3.seconds) { listing.cancelAndJoin() }
        stuck.countDown()
        assertIs<CancellationException>(ending)
        Unit
    }

    @Test
    fun `photos are downloaded one at a time`() = runBlocking {
        val active = AtomicInteger()
        val most = AtomicInteger()
        fake.photos["P.JPG"] = {
            most.accumulateAndGet(active.incrementAndGet(), ::maxOf)
            Thread.sleep(50)
            active.decrementAndGet()
            Reply(200, bytes)
        }
        List(4) {
                async(Dispatchers.Default) { camera.download(file, { ByteArrayOutputStream() }) }
            }
            .forEach { download -> download.await() }
        assertEquals(1, most.get())
    }
}
