package drossel.camera

import drossel.camera.FakeRemote.Model
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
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

class RemoteTest {
    private val fakes = mutableListOf<FakeRemote>()

    private fun fake(model: Model) = FakeRemote(model).also { fakes += it }

    private val log = CopyOnWriteArrayList<String>()

    private fun remote(
        fake: FakeRemote,
        timeout: Duration = 1.seconds,
        repeatTime: Duration = 100.milliseconds,
    ) =
        SonyRemote(
            descriptions = fake.descriptions,
            timeout = timeout,
            shootingTimeout = 5.seconds,
            patience = 200.milliseconds,
            retryDelay = 10.milliseconds,
            repeatTime = repeatTime,
            log = { log += it },
        )

    private fun run(block: suspend () -> Unit) = runBlocking { withTimeout(20.seconds) { block() } }

    @AfterTest fun stop() = fakes.forEach { it.close() }

    @Test
    fun `a5100 needs its shooting mode started`() = run {
        val fake = fake(Model.A5100)
        val remote = remote(fake)
        assertEquals("ILCE-5100", remote.connect().model)
        assertEquals(1, fake.calls.count { it == "startRecMode" })
        val status = remote.status()
        assertTrue(
            status.canShoot &&
                status.isIdle &&
                status.canSetSelfTimer &&
                status.canSetExposureCompensation
        )
        assertFalse(status.canFocus)
        assertNull(status.focus)
        assertEquals(0, status.selfTimer)
        assertEquals(listOf(0, 2), status.selfTimerChoices)
        assertEquals(ExposureCompensation(0, -9..9, stepsPerStop = 3), status.exposureCompensation)
        assertEquals(
            listOf("Shutter", "2.0", "1/30", "AUTO"),
            status.run { listOf(exposureMode, aperture, shutterSpeed, iso) },
        )
        assertFalse(status.canSetAperture || status.canSetShutterSpeed || status.canSetIso)
    }

    @Test
    fun `knows the usual exposure modes, but not every one`() {
        assertEquals(ExposureMode.MANUAL, ExposureMode.of("Manual"))
        assertEquals(ExposureMode.SUPERIOR_AUTO, ExposureMode.of("Superior Auto"))
        assertNull(ExposureMode.of("Panorama"))
    }

    @Test
    fun `a6400 also reports its focus`() = run {
        val fake = fake(Model.A6400)
        val remote = remote(fake)
        assertEquals("ILCE-6400", remote.connect().model)
        assertFalse("startRecMode" in fake.calls)
        val status = remote.status()
        assertTrue(status.canShoot && status.canFocus)
        assertEquals(Focus.NONE, status.focus)
        assertEquals(listOf(0, 2, 5, 10), status.selfTimerChoices)
        assertEquals(3, status.exposureCompensation!!.stepsPerStop)
        assertEquals(
            listOf("Manual", "4.5", "1/80", "AUTO"),
            status.run { listOf(exposureMode, aperture, shutterSpeed, iso) },
        )
        assertTrue(status.canSetAperture && status.canSetShutterSpeed && status.canSetIso)
        assertEquals("4.5" to "22", status.apertureChoices.run { first() to last() })
        assertEquals(
            "30\"" to "1/4000",
            status.shutterSpeedChoices.run { first() to last() },
        ) // No BULB.
        assertEquals("AUTO" to "102400", status.isoChoices.run { first() to last() })
        fake.status =
            fake.status
                .replace("Not Focusing", "Focused")
                .replace("\"4.5\",\"fNumber", "\"--\",\"fNumber")
        assertEquals(Focus.FOCUSED, remote.status().focus)
        assertNull(remote.status().aperture)
    }

    @Test
    fun `lists the white balances that need nothing else`() = run {
        val fake = fake(Model.A6400)
        val remote = remote(fake).apply { connect() }
        assertTrue(remote.status().canSetWhiteBalance)
        assertEquals("Auto WB", remote.status().whiteBalance)
        // Without Underwater, Color Temperature and Custom, which the camera has too.
        assertEquals(WhiteBalance.entries, remote.whiteBalances())
        fake.status = fake.status.replace("\"Auto WB\"", "\"Custom 1\"")
        assertEquals("Custom 1", remote.status().whiteBalance)
        assertNull(WhiteBalance.of("Custom 1"))
        fake.answers["getAvailableWhiteBalance"] = { FakeRemote.OK }
        assertEquals(emptyList(), remote.whiteBalances())
    }

    @Test
    fun `the a5100 only reports its white balance`() = run {
        val status = remote(fake(Model.A5100)).apply { connect() }.status()
        assertEquals("Auto WB", status.whiteBalance)
        assertFalse(status.canSetWhiteBalance)
    }

    @Test
    fun `continuous shooting takes the place of single photos`() = run {
        val fake = fake(Model.A6400)
        fake.status = fake.status.replace("\"actTakePicture\"", "\"startContShooting\"")
        val remote = remote(fake).apply { connect() }
        assertTrue(remote.status().isContinuous)
        assertFalse(remote.status().canShoot)
    }

    @Test
    fun `waits for a camera that isn't ready yet`() = run {
        val fake = fake(Model.A6400)
        fake.answers["getAvailableApiList"] = { n ->
            if (n < 4) """{"id":1,"result":[["getEvent"]]}"""
            else resource("a6400-remote/functions.json")
        }
        remote(fake).connect()
        assertEquals(4, fake.calls.count { it == "getAvailableApiList" })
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
                retryDelay = 1.milliseconds,
            )
        assertEquals("ILCE-5100", remote().connect().model)
        fake.description = fake.description!!.replace("127.0.0.1", "example.com")
        assertFailsWith<CameraException.NotInRemoteMode> { remote().connect() }
    }

    @Test
    fun `takes one photo`() = run {
        val fake = fake(Model.A5100)
        val remote = remote(fake).apply { connect() }
        remote.takePhoto()
        assertEquals(1, fake.calls.count { it == "actTakePicture" })
    }

    @Test
    fun `a long exposure is waited for, without taking another photo`() = run {
        val fake = fake(Model.A6400)
        val still = """{"id":1,"error":[40403,"Still Capturing Not Finished"]}"""
        fake.answers["actTakePicture"] = {
            Thread.sleep(1_500) // Longer than other requests may take.
            still
        }
        fake.answers["awaitTakePicture"] = { n ->
            if (n < 3) still else """{"id":1,"result":[[]]}"""
        }
        val remote = remote(fake).apply { connect() }
        remote.takePhoto()
        assertEquals(1, fake.calls.count { it == "actTakePicture" })
        assertEquals(3, fake.calls.count { it == "awaitTakePicture" })
    }

    @Test
    fun `failed focus and other refusals`() = run {
        val fake = fake(Model.A6400)
        val remote = remote(fake).apply { connect() }
        fake.answers["actTakePicture"] = { """{"id":1,"error":[40400,"Shooting Fail"]}""" }
        assertFailsWith<CameraException.NoPhotoTaken> { remote.takePhoto() }
        fake.answers["actTakePicture"] = { """{"id":1,"error":[1,"Not Available Now"]}""" }
        assertEquals(1, assertFailsWith<CameraException.Declined> { remote.takePhoto() }.code)
        fake.answers["getEvent"] = { "<html>" }
        assertFailsWith<CameraException.BadReply> { remote.status() }
        fake.answers["getEvent"] = { "[]" }
        assertFailsWith<CameraException.BadReply> { remote.status() }
    }

    @Test
    fun `a connection lost while shooting never takes a second photo`() = run {
        val fake = fake(Model.A5100)
        val remote = remote(fake).apply { connect() }
        fake.answers["actTakePicture"] = {
            fake.stopAnswering()
            ""
        }
        assertFailsWith<CameraException.Unreachable> { remote.takePhoto() }
        assertEquals(1, fake.calls.count { it == "actTakePicture" })
    }

    @Test
    fun `sends settings and focus`() = run {
        val fake = fake(Model.A6400)
        val remote = remote(fake).apply { connect() }
        fake.requests.clear()
        remote.setSelfTimer(2)
        remote.setExposureCompensation(-4)
        remote.setAperture("5.6")
        remote.setShutterSpeed("2\"")
        remote.setIso("AUTO")
        remote.setWhiteBalance(WhiteBalance.SHADE)
        remote.holdFocus()
        remote.releaseFocus()
        remote.setBurst(true)
        remote.startBurst()
        remote.stopBurst()
        remote.setBurst(false)
        remote.status()
        assertEquals(
            listOf(
                """{"method":"setSelfTimer","params":[2],"id":1,"version":"1.0"}""",
                """{"method":"setExposureCompensation","params":[-4],"id":1,"version":"1.0"}""",
                """{"method":"setFNumber","params":["5.6"],"id":1,"version":"1.0"}""",
                """{"method":"setShutterSpeed","params":["2\""],"id":1,"version":"1.0"}""",
                """{"method":"setIsoSpeedRate","params":["AUTO"],"id":1,"version":"1.0"}""",
                """{"method":"setWhiteBalance","params":["Shade",false,-1],"id":1,"version":"1.0"}""",
                """{"method":"actHalfPressShutter","params":[],"id":1,"version":"1.0"}""",
                """{"method":"cancelHalfPressShutter","params":[],"id":1,"version":"1.0"}""",
                """{"method":"setContShootingMode","params":[{"contShootingMode":"Continuous"}],"id":1,"version":"1.0"}""",
                """{"method":"startContShooting","params":[],"id":1,"version":"1.0"}""",
                """{"method":"stopContShooting","params":[],"id":1,"version":"1.0"}""",
                """{"method":"setContShootingMode","params":[{"contShootingMode":"Single"}],"id":1,"version":"1.0"}""",
                """{"method":"getEvent","params":[false],"id":1,"version":"1.2"}""",
            ),
            fake.requests.toList(),
        )
    }

    @Test
    fun `knows whether the camera shoots bursts`() = run {
        val remote = remote(fake(Model.A6400)).apply { connect() }
        val single = remote.status()
        assertEquals(false, single.isBurst)
        assertTrue(single.canSetBurst)
        remote.setBurst(true)
        val burst = remote.status()
        assertEquals(true, burst.isBurst)
        assertFalse(burst.canShoot)
        assertFalse(burst.canSetSelfTimer)
        assertTrue(burst.isContinuous)
        val old = remote(fake(Model.A5100)).apply { connect() }.status()
        assertNull(old.isBurst)
        assertFalse(old.canSetBurst)
    }

    @Test
    fun `asks for an older status if the camera doesn't know the newest`() = run {
        val fake = fake(Model.A6400)
        fake.answers["getEvent"] = {
            if (it == 1) """{"id":1,"error":[14,"Unsupported Version"]}""" else fake.status
        }
        val remote = remote(fake).apply { connect() }
        fake.requests.clear()
        assertTrue(remote.status().canShoot)
        remote.status()
        val versions =
            fake.requests.map { it.substringAfter("\"version\":\"").substringBefore("\"") }
        assertEquals(listOf("1.2", "1.1", "1.1"), versions)
    }

    @Test
    fun `a busy camera is still asked for the newest status`() = run {
        val fake = fake(Model.A6400)
        fake.answers["getEvent"] = {
            if (it == 1) """{"id":1,"error":[1,"Any"]}""" else fake.status
        }
        val remote = remote(fake).apply { connect() }
        assertFailsWith<CameraException.Declined> { remote.status() }
        remote.status()
        assertTrue("\"version\":\"1.2\"" in fake.requests.last())
    }

    @Test
    fun `the a6400 offers no settings while the focus is held`() = run {
        val remote = remote(fake(Model.A6400)).apply { connect() }
        val before = remote.status()
        remote.holdFocus()
        val held = remote.status()
        assertFalse(
            held.canSetIso || held.canSetShutterSpeed || held.canSetAperture || held.canSetSelfTimer
        )
        assertTrue(held.isIdle && held.canShoot && held.isoChoices.isEmpty())
        assertNull(held.selfTimer)
        assertNull(held.whiteBalance)
        remote.releaseFocus()
        assertEquals(before, remote.status())
    }

    private fun numbered(n: Int) = byteArrayOf(n.toByte())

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
        remote.liveView().take(3).toList().forEach { assertContentEquals(FakeRemote.picture, it) }
        assertEquals("stopLiveview", fake.calls.last())
    }

    @Test
    fun `live view skips to the newest picture`() = run {
        val fake = fake(Model.A5100)
        val sent = CompletableDeferred<Unit>()
        fake.liveView = {
            for (n in 1..50) picture(numbered(n))
            sent.complete(Unit)
            Thread.sleep(5_000)
        }
        val seen = mutableListOf<Int>()
        remote(fake, timeout = 5.seconds)
            .apply { connect() }
            .liveView()
            .first {
                sent.await()
                delay(200.milliseconds)
                seen += it[0].toInt()
                it[0].toInt() == 50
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
            if (round == 1) Thread.sleep(1_500)
        }
        val seen =
            remote(fake).apply { connect() }.liveView().take(4).toList().map { it[0].toInt() }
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
    fun `asks again if a reply gets lost, and logs it`() = run {
        val fake = fake(Model.A6400)
        val remote = remote(fake, repeatTime = 10.seconds).apply { connect() }
        fake.loses = { method, time -> method == "getEvent" && time <= 5 }
        assertEquals("Manual", remote.status().exposureMode)
        assertEquals(6, fake.calls.count { it == "getEvent" })
        assertEquals(5, log.count { "getEvent failed after" in it && "Exception" in it }, "$log")
    }

    @Test
    fun `gives up early on settings, but not on photos, and logs slow requests`() = run {
        val fake = fake(Model.A6400)
        val remote =
            SonyRemote(
                descriptions = fake.descriptions,
                quickTimeout = 500.milliseconds,
                retryDelay = 10.milliseconds,
                log = { log += it },
            )
        remote.connect()
        for (method in listOf("setIsoSpeedRate", "actTakePicture")) {
            fake.answers[method] = {
                Thread.sleep(1_700)
                FakeRemote.OK
            }
        }
        assertFailsWith<CameraException.Unreachable> { remote.setIso("400") }
        remote.takePhoto()
        assertEquals(2, log.size, "$log")
        assertTrue("setIsoSpeedRate failed after" in log[0])
        assertTrue("actTakePicture took" in log[1])
        assertTrue(log.all { "0 pictures meanwhile" in it }, "$log")
    }

    @Test
    fun `never repeats what could take another photo`() = run {
        val fake = fake(Model.A6400)
        val remote = remote(fake, repeatTime = 10.seconds).apply { connect() }
        fake.loses = { _, _ -> true }
        assertFailsWith<CameraException.Unreachable> { remote.takePhoto() }
        assertFailsWith<CameraException.Unreachable> { remote.startBurst() }
        assertEquals(1, fake.calls.count { it == "actTakePicture" })
        assertEquals(1, fake.calls.count { it == "startContShooting" })
    }

    @Test
    fun `live view waits for the end of an exposure`() = run {
        val fake = fake(Model.A6400)
        fake.liveView = { picture(numbered(1)) }
        val exposing = CompletableDeferred<Unit>()
        fake.answers["actTakePicture"] = {
            exposing.complete(Unit)
            Thread.sleep(1_500)
            """{"id":1,"result":[[]]}"""
        }
        val remote = remote(fake).apply { connect() }
        runBlocking(Dispatchers.Default) {
            val photo = async { remote.takePhoto() }
            exposing.await()
            remote.liveView().first()
            assertTrue("startLiveview" in fake.calls)
            photo.await()
            assertTrue(log.any { "actTakePicture took" in it }, "$log")
        }
        assertEquals(1, fake.calls.count { it == "startLiveview" })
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
            Thread.sleep(8_000)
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
