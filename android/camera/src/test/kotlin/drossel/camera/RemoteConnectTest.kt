package drossel.camera

import drossel.camera.FakeRemote.Model
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import okhttp3.HttpUrl

private const val SLOW_DESCRIPTION_MS = 1_000L

/** Less than a request that hangs takes. */
private val LONGEST_CONNECTING = 2.seconds

class RemoteConnectTest : RemoteTestSetup() {
    @Test
    fun `waits for a camera that isn't ready yet`() = run {
        val fake = fake(Model.A6400)
        fake.answers[SonyFunction.GET_AVAILABLE] = { attempt ->
            if (attempt < 4) {
                """{"id":1,"result":[["${SonyFunction.GET_STATUS}"]]}"""
            } else {
                resource("${Model.A6400.folder}/functions.json")
            }
        }
        remote(fake).connect()
        assertEquals(4, fake.count(SonyFunction.GET_AVAILABLE))
    }

    @Test
    fun `a camera without a description is in another mode`() = run {
        val fake = fake(Model.A5100)
        fake.description = null

        assertFailsWith<CameraException.NotInRemoteMode> { remote(fake).connect() }
    }

    @Test
    fun `a camera with Send to Smartphone open is in another mode`() = run {
        val fake = fake(Model.A5100)
        fake.description = resource("$A6400_CARD/$DEVICE_DESCRIPTION")

        assertFailsWith<CameraException.NotInRemoteMode> { remote(fake).connect() }
    }

    @Test
    fun `a camera that's gone is unreachable`() = run {
        val fake = fake(Model.A5100)
        fake.stopAnswering()

        assertFailsWith<CameraException.Unreachable> { remote(fake).connect() }
    }

    @Test
    fun `finds the camera at the second address`() = run {
        val other = fake(Model.A6400).apply { description = null }
        val fake = fake(Model.A5100)

        val identity = remoteAt(other.descriptions + fake.descriptions).connect()

        assertEquals("ILCE-5100", identity.model)
    }

    @Test
    fun `never follows a description to another host`() = run {
        val other = fake(Model.A6400).apply { description = null }
        val fake = fake(Model.A5100)
        fake.description = fake.description!!.replace(LOCALHOST, "example.com")
        val remote = remoteAt(other.descriptions + fake.descriptions)

        assertFailsWith<CameraException.NotInRemoteMode> { remote.connect() }
    }

    @Test
    fun `connects soon even if a request is never answered`() = run {
        val other = fake(Model.A5100).apply { description = null }
        for (silent in
            listOf("description", SonyFunction.GET_VERSIONS, SonyFunction.GET_AVAILABLE)) {
            val fake = fake(Model.A6400)
            hangOnce(fake, silent)
            val remote = impatientRemote(other.descriptions + fake.descriptions)
            val time = measureTime { assertEquals("ILCE-6400", remote.connect().model) }
            assertTrue(time < LONGEST_CONNECTING, "$silent: $time")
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
            assertTrue(time < LONGEST_CONNECTING, "$time")
            assertEquals(neededStarts, fake.count(SonyFunction.START_SHOOTING_MODE))
        }
    }

    @Test
    fun `goes on connecting if the camera declines to start twice`() = run {
        val fake = fake(Model.A5100)
        fake.loses = { method, attempt ->
            method == SonyFunction.START_SHOOTING_MODE && attempt == 1
        }
        fake.answers[SonyFunction.START_SHOOTING_MODE] = { attempt ->
            if (attempt == 1) FakeRemote.OK else FakeRemote.DECLINED
        }
        fake.answers[SonyFunction.GET_AVAILABLE] = { attempt ->
            resource(
                "${Model.A5100.folder}/${if (attempt < 4) "functions-before" else "functions"}.json"
            )
        }
        remote(fake).connect()
        assertTrue(fake.count(SonyFunction.START_SHOOTING_MODE) > 1)
    }

    @Test
    fun `fails if the camera declines to start without a lost reply`() = run {
        val fake = fake(Model.A5100)
        fake.answers[SonyFunction.START_SHOOTING_MODE] = { FakeRemote.DECLINED }

        assertFailsWith<CameraException.Declined> { remote(fake).connect() }
    }

    private fun remoteAt(descriptions: List<HttpUrl>) =
        SonyRemote(
            descriptions = descriptions,
            timing = RemoteTiming(retryDelay = 1.milliseconds),
        )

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

    private fun startAfter(fake: FakeRemote, neededStarts: Int) {
        fake.answers[SonyFunction.START_SHOOTING_MODE] = { attempt ->
            if (attempt == 1) Thread.sleep(HANG_MS)
            FakeRemote.OK
        }
        fake.answers[SonyFunction.GET_AVAILABLE] = {
            val isStarted = fake.count(SonyFunction.START_SHOOTING_MODE) >= neededStarts
            val name = if (isStarted) "functions" else "functions-before"
            resource("${Model.A5100.folder}/$name.json")
        }
    }
}
