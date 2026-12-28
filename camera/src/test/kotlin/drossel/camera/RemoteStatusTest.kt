package drossel.camera

import drossel.camera.FakeRemote.Model
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList

/** From a lens that doesn't report it. */
private const val NO_APERTURE = "--"

class RemoteStatusTest : RemoteTestSetup() {
    @Test
    fun `a5100 needs its shooting mode started`() = run {
        val fake = fake(Model.A5100)
        val remote = remote(fake)
        assertEquals("ILCE-5100", remote.connect().model)
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.START_SHOOTING_MODE })
        val status = remote.fetchStatus()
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
        assertFalse(SonyFunction.START_SHOOTING_MODE in fake.calls)
        val status = remote.fetchStatus()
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
        fake.show(StatusField.FOCUS, StatusValue.FOCUSED)
        fake.show(StatusField.APERTURE, NO_APERTURE)
        assertEquals(Focus.FOCUSED, remote.fetchStatus().focus)
        assertNull(remote.fetchStatus().aperture)
    }

    @Test
    fun `lists the white balances that need nothing else`() = run {
        val fake = fake(Model.A6400)
        val remote = remote(fake).apply { connect() }
        assertTrue(remote.fetchStatus().canSetWhiteBalance)
        assertEquals("Auto WB", remote.fetchStatus().whiteBalance)
        // Without Underwater, Color Temperature and Custom, which the camera has too.
        assertEquals(WhiteBalance.entries, remote.fetchWhiteBalances())
        fake.show(StatusField.WHITE_BALANCE, "Custom 1")
        assertEquals("Custom 1", remote.fetchStatus().whiteBalance)
        assertNull(WhiteBalance.of("Custom 1"))
        fake.answers[SonyFunction.GET_WHITE_BALANCES] = { FakeRemote.OK }
        assertEquals(emptyList(), remote.fetchWhiteBalances())
    }

    @Test
    fun `the a5100 only reports its white balance`() = run {
        val status = remote(fake(Model.A5100)).apply { connect() }.fetchStatus()
        assertEquals("Auto WB", status.whiteBalance)
        assertFalse(status.canSetWhiteBalance)
    }

    @Test
    fun `continuous shooting takes the place of single photos`() = run {
        val fake = fake(Model.A6400)
        fake.offerOnlyBursts()
        val remote = remote(fake).apply { connect() }
        assertTrue(remote.fetchStatus().isContinuous)
        assertFalse(remote.fetchStatus().canShoot)
    }

    @Test
    fun `says which values the camera hasn't sent yet`() = run {
        for (model in Model.entries) checkMissing(model)
    }

    @Test
    fun `doesn't wait for the aperture of a lens that never reports it`() = run {
        val fake = fake(Model.A6400)
        fake.show(StatusField.APERTURE, NO_APERTURE)
        val status = remote(fake).apply { connect() }.fetchStatus()
        assertEquals(null to emptyList(), status.aperture to status.missing)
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
        remote.fetchStatus()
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
        val single = remote.fetchStatus()
        assertEquals(false, single.isBurst)
        assertTrue(single.canSetBurst)
        remote.setBurst(true)
        val burst = remote.fetchStatus()
        assertEquals(true, burst.isBurst)
        assertFalse(burst.canShoot)
        assertFalse(burst.canSetSelfTimer)
        assertTrue(burst.isContinuous)
        val old = remote(fake(Model.A5100)).apply { connect() }.fetchStatus()
        assertNull(old.isBurst)
        assertFalse(old.canSetBurst)
    }

    @Test
    fun `asks for an older status if the camera doesn't know the newest`() = run {
        val fake = fake(Model.A6400)
        val tooNew = FakeRemote.error(FakeRemote.VERSION_TOO_NEW, "Unsupported Version")
        fake.answers[SonyFunction.GET_STATUS] = { attempt ->
            if (attempt == 1) tooNew else fake.state.status
        }
        val remote = remote(fake).apply { connect() }
        fake.requests.clear()
        assertTrue(remote.fetchStatus().canShoot)
        remote.fetchStatus()
        val versions =
            fake.requests.map { request ->
                request.substringAfter("\"version\":\"").substringBefore("\"")
            }
        assertEquals(listOf("1.2", "1.1", "1.1"), versions)
    }

    @Test
    fun `a busy camera is still asked for the newest status`() = run {
        val fake = fake(Model.A6400)
        fake.answers[SonyFunction.GET_STATUS] = { attempt ->
            if (attempt == 1) FakeRemote.DECLINED else fake.state.status
        }
        val remote = remote(fake).apply { connect() }
        assertFailsWith<CameraException.Declined> { remote.fetchStatus() }
        remote.fetchStatus()
        assertTrue("\"version\":\"1.2\"" in fake.requests.last())
    }

    @Test
    fun `the a6400 offers no settings while the focus is held`() = run {
        val remote = remote(fake(Model.A6400)).apply { connect() }
        val before = remote.fetchStatus()
        remote.holdFocus()
        val held = remote.fetchStatus()
        assertFalse(
            held.canSetIso || held.canSetShutterSpeed || held.canSetAperture || held.canSetSelfTimer
        )
        assertTrue(held.isIdle && held.canShoot && held.isoChoices.isEmpty())
        assertNull(held.selfTimer)
        assertNull(held.whiteBalance)
        remote.releaseFocus()
        assertEquals(before, remote.fetchStatus())
    }

    private suspend fun checkMissing(model: Model) {
        val fake = fake(model)
        val remote = remote(fake).apply { connect() }
        assertEquals(emptyList(), remote.fetchStatus().missing)
        fake.state.leaveOut(
            StatusEntry.ISO,
            StatusEntry.WHITE_BALANCE,
            StatusEntry.EXPOSURE_COMPENSATION,
        )
        assertEquals(
            listOf(StatusEntry.ISO, StatusEntry.WHITE_BALANCE),
            remote.fetchStatus().missing,
        )
    }
}
