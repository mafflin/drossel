package app.drossel

import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.Focus
import drossel.camera.SonyRemote
import drossel.camera.WhiteBalance
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.time.measureTime
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
                    quickTimeout = 1.seconds,
                    patience = 1.seconds,
                    retryDelay = 10.milliseconds,
                    repeatTime = 1.seconds,
                )
            }
        )
    private val log = CopyOnWriteArrayList<String>()

    /** How often the phone's Wi-Fi was sped up and not slowed down again. */
    private var fast = 0
    private var hasBluetooth = true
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
            resendTime = 100.milliseconds,
            checkDelay = 10.milliseconds,
            shortestBurst = 400.milliseconds,
            focusStartTime = 200.milliseconds,
            hiddenDelay = 50.milliseconds,
            slowTime = 500.milliseconds,
            tipTime = 200.milliseconds,
            speedUp = {
                fast++
                AutoCloseable { fast-- }
            },
            isBluetoothOn = { hasBluetooth },
            log = { log += it },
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
    fun `waits until the camera has sent all settings`() {
        val whole = fake.status
        fake.leaveOut("whiteBalance", "fNumber", "isoSpeedRate")
        val partial = fake.status
        fake.answers["getEvent"] = { if (it < 3) partial else whole }
        live {
            assertTrue(now.isLoadingSettings)
            assertTrue(now.canShoot)
            until { !it.isLoadingSettings }
            assertEquals("AUTO", now.status?.iso)
            assertEquals(3, fake.calls.count { it == "getEvent" })
            val line = log.single()
            assertTrue("3 replies. Late: [fNumber, isoSpeedRate, whiteBalance]" in line, line)
        }
    }

    @Test
    fun `doesn't wait for settings that never come`() {
        fake.leaveOut("whiteBalance")
        live {
            assertTrue(now.isLoadingSettings)
            until { !it.isLoadingSettings }
            assertEquals(10, fake.calls.count { it == "getEvent" })
            assertTrue("missing: [whiteBalance]" in log.single(), "$log")
        }
    }

    @Test
    fun `settings that are there at once don't need loading`() = live {
        assertFalse(now.isLoadingSettings)
        assertEquals(emptyList(), log.toList())
    }

    @Test
    fun `takes a photo while the settings load`() {
        fake.leaveOut("whiteBalance")
        live {
            control.takePhoto()
            until { it.result == Outcome.TAKEN }
            assertTrue(now.isLoadingSettings)
        }
    }

    /** Loses the next replies to status requests, and waits until the camera answers again. */
    private suspend fun loseReplies(count: Int) {
        val lost = AtomicInteger()
        val before = fake.calls.count { it == "getEvent" }
        fake.loses = { method, _ -> method == "getEvent" && lost.getAndIncrement() < count }
        untilCalled("getEvent", times = before + count + 3)
    }

    @Test
    fun `suggests turning off Bluetooth once if the connection is slow`() = live {
        val tips = CopyOnWriteArrayList<Boolean>()
        coroutineScope {
            val watching = launch {
                control.state
                    .map { it?.showsBluetoothTip == true }
                    .distinctUntilChanged()
                    .collect { tips += it }
            }
            loseReplies(2)
            until { it.showsBluetoothTip }
            assertTrue(now.canShoot)
            until { !it.showsBluetoothTip }
            loseReplies(2)
            delay(100.milliseconds)
            watching.cancelAndJoin()
        }
        assertEquals(listOf(false, true, false), tips.toList())
    }

    @Test
    fun `one lost reply doesn't mean that the connection is slow`() = live {
        loseReplies(1)
        delay(700.milliseconds) // Longer than the time in which two count.
        loseReplies(1)
        delay(100.milliseconds)
        assertFalse(now.showsBluetoothTip)
        assertEquals(emptyList(), log.toList())
    }

    @Test
    fun `doesn't suggest turning off Bluetooth if it's off`() = live {
        hasBluetooth = false
        loseReplies(2)
        delay(100.milliseconds)
        assertFalse(now.showsBluetoothTip)
        assertEquals("The connection is slow, Bluetooth is off", log.first())
    }

    @Test
    fun `doesn't blame Bluetooth if the camera is gone`() = live {
        fake.stopAnswering()
        until { it.problem != null }
        assertTrue("The connection is slow, Bluetooth is on" in log)
        assertFalse(now.showsBluetoothTip)
    }

    @Test
    fun `takes a photo and says so for a moment`() = live {
        control.takePhoto()
        assertTrue(now.isShooting)
        until { !it.isShooting }
        assertEquals(Outcome.TAKEN, now.result)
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
        fake.answers["actTakePicture"] = { FakeRemote.error(40400, "Shooting Fail") }
        control.takePhoto()
        until { it.result == Outcome.NO_FOCUS }
        until { it.result == null }
        assertTrue(now.canShoot)
        assertNull(now.problem)
    }

    @Test
    fun `says when the camera declines`() = live {
        fake.answers["actTakePicture"] = { FakeRemote.error(1, "Any") }
        control.takePhoto()
        until { it.result == Outcome.DECLINED }
    }

    @Test
    fun `stays connected if only the reply to the shutter got lost`() = live {
        fake.loses = { method, _ -> method == "actTakePicture" }
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        control.takePhoto()
        until { it.result == Outcome.UNSURE }
        untilCalled("cancelHalfPressShutter")
        until { it.result == null }
        assertTrue(now.canShoot)
        assertNull(now.problem)
        assertEquals(1, fake.calls.count { it == "actTakePicture" })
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

    @Test
    fun `loads the white balances and sends the chosen one`() = live {
        assertNull(now.whiteBalances)
        control.loadWhiteBalances()
        until { it.whiteBalances == WhiteBalance.entries }
        control.set(SettingChange.Balance(WhiteBalance.CLOUDY))
        assertEquals("Cloudy", now.status?.whiteBalance)
        untilCalled("setWhiteBalance")
        assertEquals(listOf("\"Cloudy\",false,-1"), sent("setWhiteBalance"))
    }

    @Test
    fun `has no white balances if the camera declines`() = live {
        fake.answers["getAvailableWhiteBalance"] = {
            FakeRemote.error(1, "Not Available Now")
        }
        control.loadWhiteBalances()
        until { it.whiteBalances?.isEmpty() == true }
        assertNull(now.problem)
        fake.answers -= "getAvailableWhiteBalance"
        control.loadWhiteBalances()
        assertNull(now.whiteBalances)
        until { it.whiteBalances?.isNotEmpty() == true }
    }

    @Test
    fun `keeps the white balance while the camera leaves it blank`() = live {
        fake.status =
            fake.status.replace("\"Auto WB\"", "\"\"").replace("\"1/80\",\"sh", "\"1/60\",\"sh")
        until { it.status?.shutterSpeed == "1/60" }
        assertEquals("Auto WB", now.status?.whiteBalance)
    }

    private val declined = FakeRemote.error(1, "Not Available Now")

    private val step
        get() = now.status?.exposureCompensation?.step

    /** Waits until the camera has taken it over, and the app has noticed. */
    private suspend fun untilTakenOver(step: Int) {
        withTimeout(5.seconds) {
            val value = Regex("\"currentExposureCompensation\":\\s*$step\\b")
            while (value !in fake.status) delay(5.milliseconds)
        }
        delay(150.milliseconds)
        assertEquals(step, this.step)
        assertNull(now.result)
    }

    @Test
    fun `sends a setting again if the camera declines it at first`() = live {
        fake.answers["setExposureCompensation"] = { if (it < 3) declined else FakeRemote.OK }
        val shown = exposuresDuring {
            control.set(SettingChange.Exposure(-15))
            untilTakenOver(-15)
        }
        assertEquals(listOf<Int?>(0, -15), shown)
        assertEquals(3, sent("setExposureCompensation").size)
    }

    @Test
    fun `sends a setting again if the camera accepts it without taking it over`() = live {
        control.set(SettingChange.Exposure(-15))
        untilTakenOver(-15)
        fake.ignored += "setExposureCompensation"
        control.set(SettingChange.Exposure(0))
        untilCalled("setExposureCompensation", times = 2)
        fake.ignored.clear()
        untilTakenOver(0)
        assertEquals(listOf("-15", "0", "0"), sent("setExposureCompensation"))
    }

    private fun isoIs(value: String) {
        fake.status =
            fake.status.replace(
                Regex("\"currentIsoSpeedRate\":\"\\w+\""),
                "\"currentIsoSpeedRate\":\"$value\"",
            )
    }

    private val sentIsos
        get() =
            fake.requests
                .filter { "setIsoSpeedRate" in it }
                .map { it.substringAfter("[\"").substringBefore("\"") }

    @Test
    fun `going from ISO 102400 to Auto survives a lost request`() {
        isoIs("102400")
        live {
            // Neither the request for 640 nor some of the replies arrive.
            fake.ignored += "setIsoSpeedRate"
            fake.loses = { method, time ->
                method == "setIsoSpeedRate" && time == 1 || method == "getEvent" && time % 2 == 0
            }
            control.set(SettingChange.Iso("640"))
            untilCalled("setIsoSpeedRate")
            fake.ignored.clear()
            control.set(SettingChange.Iso("AUTO"))
            untilCalled("setIsoSpeedRate", times = 2)
            until { "\"currentIsoSpeedRate\":\"AUTO\"" in fake.status }
            delay(200.milliseconds)
            assertEquals("AUTO", now.status?.iso)
            assertNull(now.problem)
            assertNull(now.result)
            assertEquals(listOf("640", "AUTO"), sentIsos)
        }
    }

    @Test
    fun `a change isn't sent again if only its reply got lost`() = live {
        fake.loses = { method, _ -> method == "setIsoSpeedRate" }
        control.set(SettingChange.Iso("400"))
        untilCalled("setIsoSpeedRate")
        delay(300.milliseconds)
        assertEquals("400", now.status?.iso)
        assertNull(now.problem)
        assertEquals(listOf("400"), sentIsos)
    }

    @Test
    fun `sends a change again if the request got lost`() = live {
        fake.ignored += "setIsoSpeedRate"
        fake.loses = { method, time ->
            if (method == "setIsoSpeedRate" && time == 2) fake.ignored.clear()
            method == "setIsoSpeedRate" && time == 1
        }
        control.set(SettingChange.Iso("400"))
        untilCalled("setIsoSpeedRate", times = 2)
        delay(300.milliseconds)
        assertEquals("400", now.status?.iso)
        assertNull(now.problem)
    }

    @Test
    fun `a change that's never answered doesn't hold up the next one and the shutter for long`() =
        live {
            fake.answers["setFNumber"] = {
                Thread.sleep(8_000)
                "too late"
            }
            val start = TimeSource.Monotonic.markNow()
            control.set(SettingChange.Aperture("8.0"))
            untilCalled("setFNumber")
            control.set(SettingChange.Iso("400"))
            control.takePhoto()
            untilCalled("actTakePicture")
            assertTrue(start.elapsedNow() < 4.seconds, "${start.elapsedNow()}")
            assertTrue(fake.calls.indexOf("setIsoSpeedRate") < fake.calls.indexOf("actTakePicture"))
            assertNull(now.problem)
        }

    @Test
    fun `an unanswered change is sent again, and logged`() = live {
        fake.answers["setFNumber"] = { time ->
            if (time == 1) Thread.sleep(3_000)
            if (time == 1) "too late" else FakeRemote.OK
        }
        control.set(SettingChange.Aperture("8.0"))
        untilCalled("setFNumber", times = 2)
        until { "\"currentFNumber\":\"8.0\"" in fake.status }
        assertEquals("8.0", now.status?.aperture)
        assertNull(now.problem)
        assertEquals(listOf("Sending again: Aperture(value=8.0)"), log.toList())
    }

    @Test
    fun `keeps the choices while a busy camera sends none`() = live {
        val before = now.status!!
        val full = fake.status
        fake.status =
            full.replace(Regex("(\"(iso|shutter|fNumber)\\w*Candidates\":)\\[[^]]*]")) {
                it.groupValues[1] + "[]"
            }
        assertNotEquals(full, fake.status)
        isoIs("400") // To see when it has arrived.
        until { it.status?.iso == "400" }
        assertEquals(before.isoChoices, now.status?.isoChoices)
        assertEquals(before.shutterSpeedChoices, now.status?.shutterSpeedChoices)
        assertEquals(before.apertureChoices, now.status?.apertureChoices)

        // In another mode, the old ones may be wrong.
        fake.status = fake.status.replace("\"Manual\"", "\"Intelligent Auto\"")
        until { it.status?.isoChoices?.isEmpty() == true }
    }

    @Test
    fun `still lets go of the focus if the reply to holding it got lost`() = live {
        fake.loses = { method, _ -> method == "actHalfPressShutter" }
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        delay(100.milliseconds)
        control.releaseFocus()
        untilCalled("cancelHalfPressShutter")
        assertNull(now.problem)
        until { it.canShoot }
    }

    @Test
    fun `gives up on a camera that stays away, and logs why`() = runBlocking {
        control.setWatched(true)
        val job = launch { control.open(camera) }
        until { it.isLive }
        fake.stopAnswering()
        withTimeout(10.seconds) { job.join() }
        assertEquals(Problem.DISCONNECTED, now.problem)
        assertTrue(log.last().startsWith("Disconnected: The camera isn't answering"), "$log")
    }

    @Test
    fun `sends a setting only once if all goes well`() = live {
        control.set(SettingChange.Exposure(-15))
        untilTakenOver(-15)
        control.set(SettingChange.Exposure(0))
        untilTakenOver(0)
        delay(300.milliseconds)
        assertEquals(listOf("-15", "0"), sent("setExposureCompensation"))
    }

    private val everySetting =
        listOf(
            SettingChange.Balance(WhiteBalance.SHADE),
            SettingChange.ShutterSpeed("1/250"),
            SettingChange.Aperture("8.0"),
            SettingChange.Exposure(6),
            SettingChange.Iso("400"),
        )
    private val everyFunction =
        listOf(
            "setWhiteBalance",
            "setShutterSpeed",
            "setFNumber",
            "setExposureCompensation",
            "setIsoSpeedRate",
        )

    @Test
    fun `a photo waits only once for settings that the camera doesn't take over`() = live {
        val before = now.status
        fake.ignored += everyFunction
        everySetting.forEach(control::set)
        control.takePhoto()
        untilCalled("actTakePicture")
        // Without the common limit, each one would be sent at least twice.
        assertTrue(everyFunction.sumOf { sent(it).size } <= everyFunction.size + 2)
        until { !it.isShooting }
        assertEquals(before, now.status)
        assertEquals(Outcome.NOT_CHANGED, now.result) // Rather than that the photo was taken.
    }

    @Test
    fun `a photo doesn't wait longer for a setting changed while holding the shutter`() = live {
        fake.ignored += everyFunction
        control.set(SettingChange.Exposure(6))
        control.holdFocus()
        control.set(SettingChange.Iso("400"))
        control.takePhoto()
        untilCalled("actTakePicture")
        assertEquals(listOf("400"), sentIsos)
    }

    @Test
    fun `sliding off the shutter doesn't make it wait longer for a setting`() = live {
        fake.ignored += "setExposureCompensation"
        control.set(SettingChange.Exposure(6))
        control.holdFocus()
        control.releaseFocus()
        untilCalled("cancelHalfPressShutter")
        assertTrue(sent("setExposureCompensation").size <= 2)
        delay(50.milliseconds)
        control.holdFocus()
        untilCalled("actHalfPressShutter")
    }

    @Test
    fun `shows the camera's value again while the focus is still held`() = live {
        fake.ignored += "setExposureCompensation"
        control.set(SettingChange.Exposure(6))
        control.holdFocus()
        untilCalled("actHalfPressShutter")
        assertEquals(0, step)
        assertTrue(now.isFocusHeld)
    }

    private val exposureEntry = Regex("""\{[^{}]*"type":\s*"exposureCompensation"[^{}]*}""")

    @Test
    fun `goes back to the camera's value even if the camera leaves it out by then`() = live {
        fake.ignored += "setExposureCompensation"
        control.set(SettingChange.Exposure(-15))
        fake.status = fake.status.replace(exposureEntry, "null")
        until { it.result == Outcome.NOT_CHANGED }
        assertEquals(0, step)
        delay(100.milliseconds)
        assertEquals(0, step)
    }

    @Test
    fun `counts down with the self-timer that the camera really has`() = live {
        fake.ignored += "setSelfTimer"
        fake.answers["actTakePicture"] = {
            Thread.sleep(200)
            FakeRemote.OK
        }
        control.set(SettingChange.Timer(10))
        control.takePhoto()
        untilCalled("actTakePicture")
        delay(50.milliseconds)
        assertNull(now.countdown)
    }

    @Test
    fun `sends the newest value as soon as the camera has answered`() = live {
        // It would never report this one, so waiting for that would take long.
        fake.ignored += "setExposureCompensation"
        control.set(SettingChange.Exposure(-15))
        untilCalled("setExposureCompensation")
        for (step in listOf(-9, -3, 0, 3)) control.set(SettingChange.Exposure(step))
        fake.ignored.clear()
        untilTakenOver(3)
        assertEquals(listOf("-15", "3"), sent("setExposureCompensation"))
    }

    @Test
    fun `changes the exposure compensation of a camera without the newer status`() {
        fake.close()
        fake = FakeRemote(Model.A5100)
        live {
            control.set(SettingChange.Exposure(-9))
            untilTakenOver(-9)
            control.set(SettingChange.Exposure(0))
            untilTakenOver(0)
        }
    }

    private suspend fun switchToBurst() {
        control.set(SettingChange.Burst(true))
        assertTrue(now.isBurst)
        untilCalled("setContShootingMode")
        delay(100.milliseconds)
        assertTrue(now.isBurst && now.canShoot)
        assertNull(now.result)
    }

    @Test
    fun `shoots a burst until the shutter is let go`() = live {
        switchToBurst()
        control.startBurst()
        untilCalled("startContShooting")
        delay(200.milliseconds)
        assertTrue(now.isShooting && now.isBursting)
        assertFalse("stopContShooting" in fake.calls)
        control.stopBurst()
        assertFalse(now.isBursting)
        until { it.result == Outcome.BURST_TAKEN }
        assertTrue(fake.hasShot)
        assertEquals(1, fake.calls.count { it == "stopContShooting" })
        assertFalse("actTakePicture" in fake.calls)
        until { it.canShoot }
        control.set(SettingChange.Burst(false))
        untilCalled("setContShootingMode", times = 2)
        until { it.result == null }
        control.takePhoto()
        untilCalled("actTakePicture")
    }

    @Test
    fun `a photo waits for only one status after a setting`() = live {
        fake.answers["setExposureCompensation"] = {
            Thread.sleep(200) // Long enough for the regular status to be due.
            FakeRemote.OK
        }
        control.set(SettingChange.Exposure(6))
        control.takePhoto()
        untilCalled("actTakePicture")
        val calls = fake.calls.dropWhile { it != "setExposureCompensation" }
        assertEquals(
            listOf("setExposureCompensation", "getEvent", "actTakePicture"),
            calls.take(3),
        )
    }

    @Test
    fun `asks for the status one at a time while a burst is saved, and shows it`() = live {
        switchToBurst()
        val idle = fake.status
        control.startBurst()
        delay(100.milliseconds)
        control.stopBurst()
        val pauses = CopyOnWriteArrayList<Long>()
        var end: Long? = null
        fake.answers["stopContShooting"] = {
            fake.answers["getEvent"] = {
                end?.let { pauses += System.nanoTime() / 1_000_000 - it }
                Thread.sleep(50)
                end = System.nanoTime() / 1_000_000
                idle.replace("\"IDLE\"", "\"StillCapturing\"")
            }
            FakeRemote.OK
        }
        until { it.status?.isIdle == false }
        delay(400.milliseconds)
        assertTrue(pauses.size > 2 && pauses.all { it >= 15 }, "$pauses")
        fake.answers["getEvent"] = { idle }
        until { it.result == Outcome.BURST_TAKEN }
        assertEquals(true, now.status?.isIdle)
    }

    @Test
    fun `a short tap still takes a photo in a burst`() = live {
        fake.focusTime = 200
        switchToBurst()
        control.startBurst()
        control.stopBurst()
        until { it.result != null }
        assertEquals(Outcome.BURST_TAKEN, now.result)
        assertTrue(fake.hasShot)
    }

    @Test
    fun `a short tap waits for a camera that's slow to start focusing`() = live {
        fake.idleTime = 100
        fake.focusTime = 300
        switchToBurst()
        control.startBurst()
        control.stopBurst()
        until { it.result != null }
        assertEquals(Outcome.BURST_TAKEN, now.result)
        assertTrue(fake.hasShot)
    }

    @Test
    fun `says if a burst took no photo`() = live {
        switchToBurst()
        // It focuses all the time, and also winds down for a while after the stop.
        val idle = fake.status
        val focusing =
            idle
                .replace("\"IDLE\"", "\"StillCapturing\"")
                .replace(Regex("\"focusStatus\":\\s*\"[\\w ]+\""), "\"focusStatus\":\"Focusing\"")
        fake.answers["getEvent"] = { focusing }
        control.startBurst()
        control.stopBurst()
        untilCalled("stopContShooting")
        delay(100.milliseconds)
        assertTrue(now.isShooting)
        fake.answers["getEvent"] = { idle }
        until { it.result != null }
        assertEquals(Outcome.DECLINED, now.result)
    }

    @Test
    fun `a camera that's still idle after the start is told to stop more than once`() = live {
        // It says that there's nothing to stop, because the start is still to come.
        fake.answers["stopContShooting"] = { if (it < 4) declined else FakeRemote.OK }
        fake.answers["getEvent"] = { fake.status }
        switchToBurst()
        control.startBurst()
        control.stopBurst()
        untilCalled("stopContShooting", times = 4)
    }

    @Test
    fun `an old self-timer doesn't show in a burst`() = live {
        control.set(SettingChange.Timer(10))
        untilCalled("setSelfTimer")
        delay(100.milliseconds)
        assertEquals(10, now.status?.selfTimer)
        control.set(SettingChange.Burst(true))
        assertEquals(0, now.status?.selfTimer)
        delay(200.milliseconds)
        assertTrue(now.isBurst)
        assertEquals(0, now.status?.selfTimer)
    }

    /** Starts a burst, lets go at once, and checks that the stop doesn't wait for a lost reply. */
    private suspend fun checkStopsSoon() {
        switchToBurst()
        control.startBurst()
        untilCalled("startContShooting")
        control.stopBurst()
        val time = measureTime { untilCalled("stopContShooting") }
        assertTrue(time < 800.milliseconds, "$time") // Requests time out after 1 or 2 seconds.
        assertNull(now.problem)
    }

    @Test
    fun `a burst stops soon even if the reply to its start never comes`() = live {
        fake.loses = { method, _ ->
            if (method == "startContShooting") Thread.sleep(3_000)
            false
        }
        checkStopsSoon()
        until { it.canShoot }
        assertEquals(1, fake.calls.count { it == "startContShooting" })
    }

    @Test
    fun `a burst stops soon even if the status never comes`() = live {
        fake.loses = { method, _ ->
            if (method == "getEvent" && fake.calls.last { it != "getEvent" } == "startContShooting")
                Thread.sleep(3_000)
            false
        }
        checkStopsSoon()
    }

    @Test
    fun `a live view that breaks off starts again only after the burst`() = live {
        val calls = fake.calls
        fake.loses = { method, time ->
            if (method == "startLiveview" && time > 2 && "stopContShooting" !in calls)
                Thread.sleep(3_000)
            false
        }
        fake.liveView = {
            while ("startContShooting" !in calls || "stopContShooting" in calls) {
                picture(FakeRemote.picture)
                Thread.sleep(10)
            }
        }
        control.setWatched(false) // So that it uses this live view.
        untilCalled("stopLiveview")
        control.setWatched(true)
        untilCalled("startLiveview", times = 2)
        switchToBurst()
        control.startBurst()
        untilCalled("startContShooting")
        delay(200.milliseconds) // It breaks off here.
        control.stopBurst()
        val time = measureTime { untilCalled("stopContShooting") }
        assertTrue(time < 800.milliseconds, "$time")
        untilCalled("startLiveview", times = 3)
        assertTrue(calls.lastIndexOf("startLiveview") > calls.indexOf("stopContShooting"))
    }

    @Test
    fun `a burst goes on if only the reply to its start got lost`() = live {
        fake.loses = { method, _ -> method == "startContShooting" }
        switchToBurst()
        control.startBurst()
        untilCalled("startContShooting")
        delay(300.milliseconds)
        assertTrue(now.isBursting)
        assertNull(now.problem)
        control.stopBurst()
        until { it.result == Outcome.BURST_TAKEN }
        assertEquals(1, fake.calls.count { it == "startContShooting" })
    }

    @Test
    fun `asks a busy camera for the white balances again`() = live {
        fake.answers["getAvailableWhiteBalance"] = {
            if (it == 1) declined else """{"id":1,"result":[{},[]]}"""
        }
        control.loadWhiteBalances()
        untilCalled("getAvailableWhiteBalance", times = 3)
        fake.answers -= "getAvailableWhiteBalance"
        until { it.whiteBalances == WhiteBalance.entries }
        // And keeps the known ones if that doesn't help.
        fake.answers["getAvailableWhiteBalance"] = { declined }
        control.loadWhiteBalances()
        delay(500.milliseconds)
        assertEquals(WhiteBalance.entries, now.whiteBalances)
    }

    @Test
    fun `a burst ends even if the camera never gets to shoot`() = live {
        fake.focusTime = 60_000
        switchToBurst()
        control.startBurst()
        control.stopBurst()
        untilCalled("stopContShooting")
    }

    @Test
    fun `asks the camera to stop a burst until it accepts that`() = live {
        fake.answers["stopContShooting"] = { if (it < 4) declined else FakeRemote.OK }
        fake.focusTime = 60_000 // Only so that it isn't idle.
        switchToBurst()
        control.startBurst()
        control.stopBurst()
        untilCalled("stopContShooting", times = 4)
    }

    @Test
    fun `leaving stops a burst`() {
        live {
            switchToBurst()
            control.startBurst()
            untilCalled("startContShooting")
        }
        assertTrue("stopContShooting" in fake.calls)
    }

    @Test
    fun `hiding the app stops a burst`() = live {
        switchToBurst()
        control.startBurst()
        untilCalled("startContShooting")
        control.setWatched(false)
        untilCalled("stopContShooting")
        control.setWatched(true)
    }

    @Test
    fun `keeps the exposure compensation while the camera leaves it out`() = live {
        control.set(SettingChange.Exposure(6))
        untilTakenOver(6)
        val whole = fake.status
        fake.status =
            whole.replace(
                Regex("""\{[^{}]*"type":\s*"exposureCompensation"[^{}]*}"""),
                "null",
            )
        until { it.status?.exposureCompensation?.canChange == false }
        assertEquals(6, step)
        fake.status = whole
        until { it.status?.exposureCompensation?.canChange == true }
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
        fake.answers["setSelfTimer"] = { FakeRemote.error(40000, "Not available") }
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
            fake.ignored += "setExposureCompensation"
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
            fake.ignored += "setExposureCompensation"
            control.set(SettingChange.Exposure(6))
            until { it.result == Outcome.NOT_CHANGED }
            delay(200.milliseconds)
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
        fake.answers["actHalfPressShutter"] = { FakeRemote.error(1, "Any") }
        control.holdFocus()
        until { !it.isFocusHeld }
        control.takePhoto()
        until { it.result == Outcome.TAKEN }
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
    fun `speeds up the Wi-Fi only while connected`() {
        live { assertEquals(1, fast) }
        assertEquals(0, fast)
        fake.stopAnswering()
        failToOpen()
        assertEquals(0, fast)
        wifi.works = false
        failToOpen()
        assertEquals(0, fast)
    }

    @Test
    fun `says when the Wi-Fi is lost`() = runBlocking {
        control.setWatched(true)
        val job = launch { control.open(camera) }
        until { it.isLive }
        assertEquals(1, fast)
        wifi.lose()
        withTimeout(5.seconds) { job.join() }
        assertEquals(Problem.DISCONNECTED, now.problem)
        assertEquals(0, fast)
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
            assertEquals(Outcome.TAKEN, now.result)
        }
    }
}
