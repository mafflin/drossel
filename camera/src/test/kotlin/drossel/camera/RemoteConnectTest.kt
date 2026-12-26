package drossel.camera

import drossel.camera.FakeRemote.Model
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

private const val SLOW_DESCRIPTION_MS = 1_000L

class RemoteConnectTest : RemoteTestSetup() {
    @Test
    fun `waits for a camera that isn't ready yet`() = run {
        val fake = fake(Model.A6400)
        fake.answers["getAvailableApiList"] = { attempt ->
            if (attempt < 4) {
                """{"id":1,"result":[["getEvent"]]}"""
            } else {
                resource("a6400-remote/functions.json")
            }
        }
        remote(fake).connect()
        assertEquals(4, fake.calls.count { call -> call == "getAvailableApiList" })
    }

    @Test
    fun `tells a camera in another mode from one that's gone`() = run {
        val fake = fake(Model.A5100)
        fake.description = null
        assertFailsWith<CameraException.NotInRemoteMode> { remote(fake).connect() }
        fake.description = resource("a6400-card/dd.xml") // Send to Smartphone.
        assertFailsWith<CameraException.NotInRemoteMode> { remote(fake).connect() }
        fake.stopAnswering()
        assertFailsWith<CameraException.Unreachable> { remote(fake).connect() }
    }

    @Test
    fun `finds the camera at the second address, and never leaves it`() = run {
        val other = fake(Model.A6400).apply { description = null }
        val fake = fake(Model.A5100)
        fun remote() =
            SonyRemote(
                descriptions = other.descriptions + fake.descriptions,
                timing = RemoteTiming(retryDelay = 1.milliseconds),
            )
        assertEquals("ILCE-5100", remote().connect().model)
        fake.description = fake.description!!.replace("127.0.0.1", "example.com")
        assertFailsWith<CameraException.NotInRemoteMode> { remote().connect() }
    }

    @Test
    fun `connects soon even if a request is never answered`() = run {
        val other = fake(Model.A5100).apply { description = null }
        for (silent in listOf("description", "getVersions", "getAvailableApiList")) {
            val fake = fake(Model.A6400)
            hangOnce(fake, silent)
            val remote = impatientRemote(other.descriptions + fake.descriptions)
            val time = measureTime { assertEquals("ILCE-6400", remote.connect().model) }
            assertTrue(time < 2.seconds, "$silent: $time")
        }
    }

    private fun hangOnce(fake: FakeRemote, silent: String) {
        var isFirst = true
        val hang = {
            if (isFirst) {
                isFirst = false
                Thread.sleep(HANG_MS)
            }
        }
        if (silent == "description") fake.beforeDescription = hang
        fake.loses = { method, _ ->
            if (method == silent) hang()
            false
        }
    }

    @Test
    fun `a camera that's slow to describe itself isn't in the wrong mode`() = run {
        val other = fake(Model.A6400).apply { description = null }
        val fake =
            fake(Model.A5100).apply { beforeDescription = { Thread.sleep(SLOW_DESCRIPTION_MS) } }
        val remote =
            SonyRemote(
                descriptions = other.descriptions + fake.descriptions,
                timing = RemoteTiming(quickTimeout = 200.milliseconds),
            )
        assertFailsWith<CameraException.Unreachable> { remote.connect() }
    }

    @Test
    fun `starts the shooting mode again only if the request got lost`() = run {
        val requestLost = 2
        val onlyReplyLost = 1
        for (neededStarts in listOf(requestLost, onlyReplyLost)) {
            val fake = fake(Model.A5100)
            startAfter(fake, neededStarts)
            val remote = impatientRemote(fake.descriptions)
            val time = measureTime { remote.connect() }
            assertTrue(time < 2.seconds, "$time")
            assertEquals(neededStarts, fake.starts())
        }
    }

    private fun startAfter(fake: FakeRemote, neededStarts: Int) {
        fake.answers["startRecMode"] = { attempt ->
            if (attempt == 1) Thread.sleep(HANG_MS)
            FakeRemote.OK
        }
        fake.answers["getAvailableApiList"] = {
            val name = if (fake.starts() >= neededStarts) "functions" else "functions-before"
            resource("a5100-remote/$name.json")
        }
    }

    private fun FakeRemote.starts() = calls.count { call -> call == "startRecMode" }

    @Test
    fun `goes on connecting if the camera declines to start twice`() = run {
        val fake = fake(Model.A5100)
        fake.loses = { method, attempt -> method == "startRecMode" && attempt == 1 }
        fake.answers["startRecMode"] = { attempt ->
            if (attempt == 1) FakeRemote.OK else FakeRemote.error(1, "Not Available Now")
        }
        fake.answers["getAvailableApiList"] = { attempt ->
            resource("a5100-remote/${if (attempt < 4) "functions-before" else "functions"}.json")
        }
        remote(fake).connect()
        assertTrue(fake.calls.count { call -> call == "startRecMode" } > 1)
        // Without a lost reply, it's a real refusal.
        val other = fake(Model.A5100)
        other.answers["startRecMode"] = { FakeRemote.error(1, "Not Available Now") }
        assertFailsWith<CameraException.Declined> { remote(other).connect() }
    }
}
