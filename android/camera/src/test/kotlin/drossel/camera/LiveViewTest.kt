package drossel.camera

import drossel.camera.FakeRemote.Model
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Until the test has seen enough pictures. */
private const val STREAM_STAYS_OPEN_MS = 5_000L

/** Longer than leaving may take. */
private const val STALL_MS = 8_000L
private val LONGEST_LEAVING = 3.seconds

private const val PICTURE_INTERVAL_MS = 10L

/** Long enough for more pictures to arrive meanwhile. */
private val SLOW_COLLECTOR_DELAY = 200.milliseconds
private const val LAST_PICTURE = 50

private const val PICTURE_PACKET = 1
private const val FOCUS_FRAME_PACKET = 2

class LiveViewTest : RemoteTestSetup() {
    @Test
    fun `live view shows only the pictures`() = run {
        val fake = fake(Model.A5100)
        fake.pictures.liveView = {
            packet(FOCUS_FRAME_PACKET, ByteArray(size = 16), padding = 3)
            packet(PICTURE_PACKET, FakeRemote.picture, padding = 5)
            sendPictures()
        }

        val pictures = connectedRemote(fake).liveView().take(3).toList()

        for (picture in pictures) assertContentEquals(FakeRemote.picture, picture)
    }

    @Test
    fun `live view stops when it's no longer needed`() = run {
        val fake = fake(Model.A5100)
        fake.pictures.liveView = { sendPictures() }

        connectedRemote(fake).liveView().first()

        assertEquals(SonyFunction.STOP_LIVE_VIEW, fake.calls.last())
    }

    @Test
    fun `live view skips to the newest picture`() = run {
        val fake = fake(Model.A5100)
        val sent = CompletableDeferred<Unit>()
        fake.pictures.liveView = {
            for (number in 1..LAST_PICTURE) picture(numbered(number))
            sent.complete(Unit)
            Thread.sleep(STREAM_STAYS_OPEN_MS)
        }
        val seen = mutableListOf<Int>()
        connectedRemote(fake, timeout = 5.seconds).liveView().first { picture ->
            sent.await()
            delay(SLOW_COLLECTOR_DELAY)
            val number = picture[0].toInt()
            seen += number
            number == LAST_PICTURE
        }
        assertTrue(seen.size <= 3, "Saw $seen")
    }

    @Test
    fun `live view goes on after a pause or a broken stream`() = run {
        val fake = fake(Model.A6400)
        var round = 0
        fake.pictures.liveView = {
            picture(numbered(++round))
            // The first time, the stream stalls for longer than the timeout. Then it breaks off.
            if (round == 1) Thread.sleep(LONGER_THAN_TIMEOUT_MS)
        }
        val seen =
            connectedRemote(fake).liveView().take(4).toList().map { picture -> picture[0].toInt() }
        assertEquals(listOf(1, 2, 3, 4), seen)
    }

    @Test
    fun `live view survives several failures in a row`() = run {
        val fake = fake(Model.A6400)
        var round = 0
        fake.pictures.liveView = { if (++round > 6) picture(numbered(round)) }
        val remote = connectedRemote(fake, repeatTime = 10.seconds)
        assertEquals(7, remote.liveView().first()[0].toInt())
    }

    @Test
    fun `live view waits for the end of an exposure`() = run {
        val fake = fake(Model.A6400)
        fake.pictures.liveView = { picture(numbered(1)) }
        val exposing = CompletableDeferred<Unit>()
        fake.answers[SonyFunction.TAKE_PHOTO] = {
            exposing.complete(Unit)
            Thread.sleep(LONGER_THAN_TIMEOUT_MS)
            FakeRemote.NO_PHOTO
        }
        val remote = connectedRemote(fake)
        runBlocking(Dispatchers.Default) {
            val photo = async { remote.takePhoto() }
            exposing.await()
            remote.liveView().first()
            assertTrue(SonyFunction.START_LIVE_VIEW in fake.calls)
            photo.await()
            assertTrue(log.any { line -> "actTakePicture took" in line }, "$log")
        }
        assertEquals(1, fake.count(SonyFunction.START_LIVE_VIEW))
    }

    @Test
    fun `live view ends when the camera is gone`() = run {
        val fake = fake(Model.A5100)
        val remote = connectedRemote(fake)
        fake.pictures.liveView = {
            picture(numbered(1))
            fake.stopAnswering()
        }

        assertFailsWith<CameraException.Unreachable> { remote.liveView().collect() }
    }

    @Test
    fun `live view ends when the camera sends nonsense`() = run {
        val fake = fake(Model.A5100)
        fake.pictures.liveView = { bytes(ByteArray(size = 200)) }
        val remote = connectedRemote(fake)

        assertFailsWith<CameraException.BadReply> { remote.liveView().collect() }
    }

    @Test
    fun `leaving during a stalled live view doesn't wait for it`() = run {
        val fake = fake(Model.A6400)
        val stalled = CompletableDeferred<Unit>()
        fake.pictures.liveView = {
            stalled.complete(Unit)
            Thread.sleep(STALL_MS)
        }
        val remote = connectedRemote(fake, timeout = 15.seconds)
        runBlocking(Dispatchers.Default) {
            val job = launch { remote.liveView().collect() }
            stalled.await()
            withTimeout(LONGEST_LEAVING) { job.cancelAndJoin() }
        }
        assertEquals(SonyFunction.STOP_LIVE_VIEW, fake.calls.last())
    }

    /** Until the app hangs up. */
    private fun FakeLiveView.sendPictures() {
        while (true) {
            picture(FakeRemote.picture)
            Thread.sleep(PICTURE_INTERVAL_MS)
        }
    }
}
