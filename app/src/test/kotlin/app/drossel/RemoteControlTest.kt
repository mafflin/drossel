package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.Focus
import drossel.camera.SonyRemote
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class RemoteControlTest {
    private var fake = FakeRemote(Model.A6400)
    private val camera = SavedCamera("DIRECT-xxE0:ILCE-6400", "12345678")
    private val wifi =
        FakeWifi(
            remote = {
                SonyRemote(
                    descriptions = fake.descriptions,
                    timeout = 2.seconds,
                    patience = 1.seconds,
                    retryDelay = 10.milliseconds,
                )
            }
        )
    private val control =
        RemoteControl(
            wifi,
            patience = 300.milliseconds,
            retryDelay = 10.milliseconds,
            statusDelay = 20.milliseconds,
            focusStatusDelay = 20.milliseconds,
            takenTime = 200.milliseconds,
            messageTime = 200.milliseconds,
            confirmTime = 300.milliseconds,
            hiddenDelay = 50.milliseconds,
        )
    private val now
        get() = control.state.value!!

    @AfterTest fun stop() = fake.close()

    private suspend fun until(condition: (Remote) -> Boolean): Remote =
        withTimeout(5.seconds) { control.state.first { it != null && condition(it) }!! }

    private suspend fun untilCalled(method: String, times: Int = 1) =
        withTimeout(5.seconds) {
            while (fake.calls.count { it == method } < times) delay(5.milliseconds)
        }

    /** Runs [block] in the live view, and leaves afterwards. */
    private fun live(block: suspend () -> Unit) = runBlocking {
        control.setWatched(true)
        val job = launch { control.open(camera) }
        until { it.isLive }
        block()
        job.cancelAndJoin()
        control.close()
        assertEquals(0, wifi.open)
    }

    private fun failToOpen(): Remote = runBlocking {
        control.setWatched(true)
        withTimeout(5.seconds) { control.open(camera) }
        assertEquals(0, wifi.open)
        now
    }

    private fun focusIs(focus: String) {
        fake.status =
            fake.status.replace(
                Regex("\"focusStatus\":\\s*\"[\\w ]+\""),
                "\"focusStatus\":\"$focus\"",
            )
    }

    @Test
    fun `connects and shows what the camera sees`() {
        var used = 0
        runBlocking {
            control.setWatched(true)
            val job = launch { control.open(camera) { used++ } }
            until { it.isLive }
            assertNotNull(now.status)
            assertContentEquals(FakeRemote.picture, control.picture.value)
            job.cancelAndJoin()
        }
        assertEquals(1, used)
        assertTrue("stopLiveview" in fake.calls)
    }

    @Test
    fun `says when the Wi-Fi can't be joined`() {
        wifi.works = false
        val remote = failToOpen()
        assertEquals(Problem.WIFI to Step.JOIN, remote.problem to remote.step)
    }

    @Test
    fun `says when the camera is in another mode`() {
        fake.description = null
        val remote = failToOpen()
        assertEquals(Problem.WRONG_MODE to Step.FIND, remote.problem to remote.step)
    }

    @Test
    fun `gives up on a camera that doesn't answer`() {
        fake.stopAnswering()
        assertEquals(Problem.NO_ANSWER, failToOpen().problem)
    }

    @Test
    fun `can try again after a problem`() {
        val description = fake.description
        fake.description = null
        failToOpen()
        fake.description = description
        live { assertNull(now.problem) }
    }

    @Test
    fun `takes a photo and says so for a moment`() = live {
        control.takePhoto()
        assertTrue(now.isShooting)
        until { !it.isShooting }
        assertEquals(PhotoResult.TAKEN, now.result)
        until { it.result == null }
        assertEquals(1, fake.calls.count { it == "actTakePicture" })
        assertFalse("actHalfPressShutter" in fake.calls)
    }

    @Test
    fun `a second press doesn't take a second photo`() = live {
        fake.answers["actTakePicture"] = {
            Thread.sleep(200)
            FakeRemote.OK
        }
        control.takePhoto()
        control.takePhoto()
        control.holdFocus()
        until { !it.isShooting }
        assertEquals(1, fake.calls.count { it == "actTakePicture" })
        assertFalse("actHalfPressShutter" in fake.calls)
    }

    @Test
    fun `holds the focus, shoots and lets go`() = live {
        focusIs("Focused")
        control.holdFocus()
        until { it.status?.focus == Focus.FOCUSED }
        assertTrue(now.isFocusHeld)
        control.takePhoto()
        untilCalled("cancelHalfPressShutter")
        until { !it.isShooting }
        val steps =
            fake.calls.filter {
                it in setOf("actHalfPressShutter", "actTakePicture", "cancelHalfPressShutter")
            }
        assertEquals(
            listOf("actHalfPressShutter", "actTakePicture", "cancelHalfPressShutter"),
            steps,
        )
        assertFalse(now.isFocusHeld)
    }

    @Test
    fun `lets go of the focus without a photo`() = live {
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        control.releaseFocus()
        untilCalled("cancelHalfPressShutter")
        assertFalse(now.isFocusHeld)
        assertFalse("actTakePicture" in fake.calls)
    }

    @Test
    fun `lets go of the focus when leaving`() {
        live {
            control.holdFocus()
            untilCalled("actHalfPressShutter")
        }
        assertTrue("cancelHalfPressShutter" in fake.calls)
    }

    @Test
    fun `says for a moment that it couldn't focus`() = live {
        fake.answers["actTakePicture"] = { """{"id":1,"error":[40400,"Shooting Fail"]}""" }
        control.takePhoto()
        until { it.result == PhotoResult.NO_FOCUS }
        until { it.result == null }
        assertTrue(now.canShoot)
        assertNull(now.problem)
    }

    @Test
    fun `says when the camera declines`() = live {
        fake.answers["actTakePicture"] = { """{"id":1,"error":[1,"Any"]}""" }
        control.takePhoto()
        until { it.result == PhotoResult.DECLINED }
    }

    @Test
    fun `counts down with the self-timer`() = live {
        fake.answers["actTakePicture"] = {
            Thread.sleep(1_300)
            FakeRemote.OK
        }
        fake.status =
            fake.status.replace(Regex("\"currentSelfTimer\":\\s*0"), "\"currentSelfTimer\":2")
        until { it.status?.selfTimer == 2 }
        control.takePhoto()
        until { it.countdown == 2 }
        until { it.countdown == 1 }
        until { !it.isShooting }
        assertNull(now.countdown)
    }

    @Test
    fun `sends settings to the camera`() = live {
        control.set(SettingChange.Exposure(-4))
        control.set(SettingChange.Timer(5))
        assertEquals(-4 to 5, now.status?.exposureCompensation?.step to now.status?.selfTimer)
        untilCalled("setSelfTimer")
        assertTrue(fake.requests.any { "setExposureCompensation" in it && "[-4]" in it })
        assertTrue(fake.requests.any { "setSelfTimer" in it && "[5]" in it })
    }

    @Test
    fun `sends aperture, shutter speed and ISO to the camera`() = live {
        control.set(SettingChange.Aperture("8.0"))
        control.set(SettingChange.ShutterSpeed("1/250"))
        control.set(SettingChange.Iso("400"))
        assertEquals(
            listOf("8.0", "1/250", "400"),
            now.status?.run { listOf(aperture, shutterSpeed, iso) },
        )
        untilCalled("setIsoSpeedRate")
        assertTrue(fake.requests.any { "setFNumber" in it && "[\"8.0\"]" in it })
        assertTrue(fake.requests.any { "setShutterSpeed" in it && "[\"1/250\"]" in it })
        assertTrue(fake.requests.any { "setIsoSpeedRate" in it && "[\"400\"]" in it })
    }

    private fun sent(method: String) =
        fake.requests
            .filter { "\"$method\"" in it }
            .map { it.substringAfter("\"params\":[").substringBefore("]") }

    @Test
    fun `quick changes skip the values in between, and a photo waits for the last one`() = live {
        fake.answers["setShutterSpeed"] = {
            Thread.sleep(200)
            FakeRemote.OK
        }
        control.set(SettingChange.ShutterSpeed("1/100"))
        untilCalled("setShutterSpeed")
        for (value in listOf("1/125", "1/160", "1/200")) control.set(
            SettingChange.ShutterSpeed(value)
        )
        control.takePhoto()
        until { !it.isShooting }
        assertEquals(listOf("\"1/100\"", "\"1/200\""), sent("setShutterSpeed"))
        assertTrue(fake.calls.lastIndexOf("setShutterSpeed") < fake.calls.indexOf("actTakePicture"))
    }

    @Test
    fun `holding the focus changes nothing else`() = live {
        val before = now.status!!
        focusIs("Focused")
        control.holdFocus()
        until { it.status?.focus == Focus.FOCUSED }
        assertEquals(before.copy(focus = Focus.FOCUSED), now.status)
        control.takePhoto()
        until { !it.isShooting }
        assertEquals(before.copy(focus = Focus.FOCUSED), now.status)
        untilCalled("cancelHalfPressShutter")
        delay(100.milliseconds)
        assertEquals(before.copy(focus = Focus.FOCUSED), now.status)
    }

    @Test
    fun `counts down after holding the focus too`() = live {
        fake.answers["actTakePicture"] = {
            Thread.sleep(300)
            FakeRemote.OK
        }
        fake.status =
            fake.status.replace(Regex("\"currentSelfTimer\":\\s*0"), "\"currentSelfTimer\":2")
        until { it.status?.selfTimer == 2 }
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        delay(100.milliseconds)
        control.takePhoto()
        until { it.countdown == 2 }
        until { !it.isShooting }
    }

    @Test
    fun `holding the focus waits for the settings`() = live {
        fake.answers["setShutterSpeed"] = {
            Thread.sleep(200)
            FakeRemote.OK
        }
        control.set(SettingChange.ShutterSpeed("1/100"))
        untilCalled("setShutterSpeed")
        control.set(SettingChange.ShutterSpeed("1/200"))
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        assertEquals(listOf("\"1/100\"", "\"1/200\""), sent("setShutterSpeed"))
        assertTrue(
            fake.calls.lastIndexOf("setShutterSpeed") < fake.calls.indexOf("actHalfPressShutter")
        )
    }

    @Test
    fun `doesn't focus if it's let go before the settings are sent`() = live {
        fake.answers["setShutterSpeed"] = {
            Thread.sleep(200)
            FakeRemote.OK
        }
        control.set(SettingChange.ShutterSpeed("1/100"))
        untilCalled("setShutterSpeed")
        control.holdFocus()
        control.releaseFocus()
        untilCalled("cancelHalfPressShutter")
        assertFalse("actHalfPressShutter" in fake.calls)
    }

    @Test
    fun `changing a setting back is sent too, even if the camera hasn't taken over the change`() =
        live {
            fake.answers["setExposureCompensation"] = {
                Thread.sleep(200)
                FakeRemote.OK
            }
            control.set(SettingChange.Exposure(3))
            untilCalled("setExposureCompensation")
            control.set(SettingChange.Exposure(0))
            untilCalled("setExposureCompensation", times = 2)
            assertEquals(listOf("3", "0"), sent("setExposureCompensation"))
        }

    @Test
    fun `goes back to the camera's value if it declines a setting`() = live {
        val before = now.status!!.selfTimer
        fake.answers["setSelfTimer"] = { """{"id":1,"error":[40000,"Not available"]}""" }
        control.set(SettingChange.Timer(10))
        assertEquals(10, now.status?.selfTimer)
        until { it.status?.selfTimer == before }
        assertNull(now.problem)
    }

    /** The values of the exposure compensation that were shown while running [block]. */
    private suspend fun exposuresDuring(block: suspend () -> Unit): List<Int?> = coroutineScope {
        val shown = mutableListOf<Int?>()
        val watching = launch {
            control.state.collect { remote ->
                val step = remote?.status?.exposureCompensation?.step
                if (shown.isEmpty() || shown.last() != step) shown += step
            }
        }
        delay(50.milliseconds)
        block()
        watching.cancel()
        shown
    }

    @Test
    fun `a setting doesn't jump back if the camera reports it late`() = live {
        val shown = exposuresDuring {
            control.set(SettingChange.Exposure(6))
            untilCalled("setExposureCompensation")
            delay(150.milliseconds)
            fake.status =
                fake.status.replace(
                    Regex("\"currentExposureCompensation\":\\s*0"),
                    "\"currentExposureCompensation\":6",
                )
            delay(400.milliseconds)
        }
        assertEquals(listOf<Int?>(0, 6), shown)
    }

    @Test
    fun `shows the camera's value if it never takes over a setting`() = live {
        val shown = exposuresDuring {
            control.set(SettingChange.Exposure(6))
            delay(700.milliseconds)
        }
        assertEquals(listOf<Int?>(0, 6, 0), shown)
    }

    @Test
    fun `lets go of the focus if the camera can't shoot any more`() = live {
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        fake.status = fake.status.replace("\"actTakePicture\"", "\"startContShooting\"")
        until { it.status?.isContinuous == true }
        control.takePhoto()
        untilCalled("cancelHalfPressShutter")
        assertFalse(now.isFocusHeld)
        assertFalse("actTakePicture" in fake.calls)
    }

    @Test
    fun `can still shoot if the camera won't focus separately`() = live {
        fake.answers["actHalfPressShutter"] = { """{"id":1,"error":[1,"Any"]}""" }
        control.holdFocus()
        until { !it.isFocusHeld }
        control.takePhoto()
        until { it.result == PhotoResult.TAKEN }
    }

    @Test
    fun `leaving doesn't wait long for a camera that hangs`() {
        val hang: (Int) -> String = {
            Thread.sleep(4_000)
            FakeRemote.OK
        }
        fake.answers["stopLiveview"] = hang
        fake.answers["cancelHalfPressShutter"] = hang
        runBlocking {
            control.setWatched(true)
            val job = launch { control.open(camera) }
            until { it.isLive }
            control.holdFocus()
            untilCalled("actHalfPressShutter")
            val time = measureTime { job.cancelAndJoin() }
            assertTrue(time < 2.seconds, "took $time")
        }
    }

    @Test
    fun `an old screen that closes late doesn't stop the live view`() = live {
        control.setWatched(true) // The new one,
        control.setWatched(false) // and then the old one.
        delay(200.milliseconds)
        assertFalse("stopLiveview" in fake.calls)
    }

    @Test
    fun `says when the Wi-Fi is lost`() = runBlocking {
        control.setWatched(true)
        val job = launch { control.open(camera) }
        until { it.isLive }
        wifi.lose()
        withTimeout(5.seconds) { job.join() }
        assertEquals(Problem.DISCONNECTED, now.problem)
        assertNotNull(control.picture.value)
        control.takePhoto() // Does nothing.
        assertFalse(now.isShooting)
    }

    @Test
    fun `says when the camera stops answering while taking a photo`() = runBlocking {
        control.setWatched(true)
        val job = launch { control.open(camera) }
        until { it.isLive }
        fake.stopAnswering()
        control.takePhoto()
        withTimeout(10.seconds) { job.join() }
        assertEquals(Problem.DISCONNECTED, now.problem)
        assertFalse(now.isShooting)
        assertEquals(0, wifi.open)
    }

    @Test
    fun `stops the live view while nobody is watching`() = live {
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        control.setWatched(false)
        untilCalled("stopLiveview")
        assertTrue("cancelHalfPressShutter" in fake.calls)
        control.setWatched(true)
        untilCalled("startLiveview", times = 2)
        assertNull(now.problem)
    }

    @Test
    fun `rotating the phone doesn't interrupt the live view`() = live {
        control.setWatched(false)
        delay(10.milliseconds)
        control.setWatched(true)
        delay(150.milliseconds)
        assertEquals(1, fake.calls.count { it == "startLiveview" })
        assertFalse("stopLiveview" in fake.calls)
    }

    @Test
    fun `works with a camera that can't focus separately`() {
        fake.close()
        fake = FakeRemote(Model.A5100)
        live {
            assertEquals(false, now.status?.canFocus)
            assertNull(now.status?.focus)
            control.takePhoto()
            until { !it.isShooting }
            assertEquals(PhotoResult.TAKEN, now.result)
        }
    }
}
