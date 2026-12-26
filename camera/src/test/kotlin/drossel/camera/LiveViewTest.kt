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

class LiveViewTest : RemoteTestSetup() {
    @Test
    fun `live view shows pictures and stops with the collector`() = run {
        val fake = fake(Model.A5100)
        fake.liveView = {
            packet(2, ByteArray(16), padding = 3) // Focus frames, for example.
            packet(1, FakeRemote.picture, padding = 5)
            while (true) {
                picture(FakeRemote.picture)
                Thread.sleep(10)
            }
        }
        val remote = remote(fake).apply { connect() }
        for (picture in remote.liveView().take(3).toList()) {
            assertContentEquals(FakeRemote.picture, picture)
        }
        assertEquals("stopLiveview", fake.calls.last())
    }

    @Test
    fun `live view skips to the newest picture`() = run {
        val fake = fake(Model.A5100)
        val sent = CompletableDeferred<Unit>()
        fake.liveView = {
            for (number in 1..50) picture(numbered(number))
            sent.complete(Unit)
            Thread.sleep(STREAM_STAYS_OPEN_MS)
        }
        val seen = mutableListOf<Int>()
        remote(fake, timeout = 5.seconds)
            .apply { connect() }
            .liveView()
            .first { picture ->
                sent.await()
                delay(200.milliseconds)
                val number = picture[0].toInt()
                seen += number
                number == 50
            }
        assertTrue(seen.size <= 3, "Saw $seen")
    }

    @Test
    fun `live view goes on after a pause or a broken stream`() = run {
        val fake = fake(Model.A6400)
        var round = 0
        fake.liveView = {
            picture(numbered(++round))
            // The first time, the stream stalls for longer than the timeout. Then it breaks off.
            if (round == 1) Thread.sleep(LONGER_THAN_TIMEOUT_MS)
        }
        val seen =
            remote(fake)
                .apply { connect() }
                .liveView()
                .take(4)
                .toList()
                .map { picture -> picture[0].toInt() }
        assertEquals(listOf(1, 2, 3, 4), seen)
    }

    @Test
    fun `live view survives several failures in a row`() = run {
        val fake = fake(Model.A6400)
        var round = 0
        fake.liveView = { if (++round > 6) picture(numbered(round)) }
        val remote = remote(fake, repeatTime = 10.seconds).apply { connect() }
        assertEquals(7, remote.liveView().first()[0].toInt())
    }

    @Test
    fun `live view waits for the end of an exposure`() = run {
        val fake = fake(Model.A6400)
        fake.liveView = { picture(numbered(1)) }
        val exposing = CompletableDeferred<Unit>()
        fake.answers["actTakePicture"] = {
            exposing.complete(Unit)
            Thread.sleep(LONGER_THAN_TIMEOUT_MS)
            """{"id":1,"result":[[]]}"""
        }
        val remote = remote(fake).apply { connect() }
        runBlocking(Dispatchers.Default) {
            val photo = async { remote.takePhoto() }
            exposing.await()
            remote.liveView().first()
            assertTrue("startLiveview" in fake.calls)
            photo.await()
            assertTrue(log.any { line -> "actTakePicture took" in line }, "$log")
        }
        assertEquals(1, fake.calls.count { call -> call == "startLiveview" })
    }

    @Test
    fun `live view ends when the camera is gone or sends nonsense`() = run {
        val fake = fake(Model.A5100)
        val remote = remote(fake).apply { connect() }
        fake.liveView = {
            picture(numbered(1))
            fake.stopAnswering()
        }
        assertFailsWith<CameraException.Unreachable> { remote.liveView().collect() }

        val confused = fake(Model.A5100)
        confused.liveView = { bytes(ByteArray(200)) }
        assertFailsWith<CameraException.BadReply> {
            remote(confused).apply { connect() }.liveView().collect()
        }
    }

    @Test
    fun `leaving during a stalled live view doesn't wait for it`() = run {
        val fake = fake(Model.A6400)
        val stalled = CompletableDeferred<Unit>()
        fake.liveView = {
            stalled.complete(Unit)
            Thread.sleep(STALL_MS)
        }
        val remote = remote(fake, timeout = 15.seconds).apply { connect() }
        runBlocking(Dispatchers.Default) {
            val job = launch { remote.liveView().collect() }
            stalled.await()
            withTimeout(3.seconds) { job.cancelAndJoin() }
        }
        assertEquals("stopLiveview", fake.calls.last())
    }
}
