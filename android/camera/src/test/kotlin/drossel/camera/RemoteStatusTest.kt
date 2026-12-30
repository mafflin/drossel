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
        assertEquals(1, fake.count(SonyFunction.START_SHOOTING_MODE))
    }

    @Test
    fun `reads the a5100's status`() = run {
        val status = connectedRemote(fake(Model.A5100)).fetchStatus()

        assertTrue(status.canShoot && status.isIdle)
        assertTrue(status.canSetSelfTimer && status.canSetExposureCompensation)
        assertFalse(status.canFocus)
        assertNull(status.focus)
        assertEquals(0, status.selfTimer)
        assertEquals(listOf(0, 2), status.selfTimerChoices)
        assertEquals(ExposureCompensation(0, -9..9, stepsPerStop = 3), status.exposureCompensation)
        assertEquals(
            listOf("Shutter", "2.0", "1/30", "AUTO"),
            status.run { listOf(exposureMode, aperture, shutterSpeed, iso) },
        )
        val canSetExposure = status.canSetAperture || status.canSetShutterSpeed || status.canSetIso
        assertFalse(canSetExposure)
    }

    @Test
    fun `a6400 is ready without starting its shooting mode`() = run {
        val fake = fake(Model.A6400)

        assertEquals("ILCE-6400", remote(fake).connect().model)

        assertFalse(SonyFunction.START_SHOOTING_MODE in fake.calls)
    }

    @Test
    fun `reads the a6400's status`() = run {
        val status = connectedRemote(fake(Model.A6400)).fetchStatus()

        assertTrue(status.canShoot && status.canFocus)
        assertEquals(Focus.NONE, status.focus)
        assertEquals(3, status.exposureCompensation!!.stepsPerStop)
        assertEquals(
            listOf("Manual", "4.5", "1/80", "AUTO"),
            status.run { listOf(exposureMode, aperture, shutterSpeed, iso) },
        )
    }

    @Test
    fun `lists what the a6400's settings can be`() = run {
        val status = connectedRemote(fake(Model.A6400)).fetchStatus()

        assertEquals(listOf(0, 2, 5, 10), status.selfTimerChoices)
        assertTrue(status.canSetAperture)
        checkEnds(status.apertureChoices, first = "4.5", last = "22")
        assertTrue(status.canSetShutterSpeed)
        checkEnds(status.shutterSpeedChoices, first = "30\"", last = "1/4000") // No BULB.
        assertTrue(status.canSetIso)
        checkEnds(status.isoChoices, first = "AUTO", last = "102400")
    }

    @Test
    fun `notices when the camera has focused`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake)

        fake.show(StatusField.FOCUS, StatusValue.FOCUSED)

        assertEquals(Focus.FOCUSED, remote.fetchStatus().focus)
    }

    @Test
    fun `reads where the previews of a burst are`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake)
        val previews = listOf("${fake.address}/1.JPG", "${fake.address}/2.JPG")

        fake.showBurst(previews)

        assertEquals(previews, remote.fetchStatus().burstPreviews.map { url -> url.toString() })
    }

    @Test
    fun `lists the white balances that need nothing else`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake)
        assertTrue(remote.fetchStatus().canSetWhiteBalance)
        assertEquals("Auto WB", remote.fetchStatus().whiteBalance)
        // Without Underwater, Color Temperature and Custom, which the camera has too.
        assertEquals(WhiteBalance.entries, remote.fetchWhiteBalances())
    }

    @Test
    fun `reads a white balance that can only be chosen on the camera`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake)

        fake.show(StatusField.WHITE_BALANCE, "Custom 1")

        assertEquals("Custom 1", remote.fetchStatus().whiteBalance)
        assertNull(WhiteBalance.of("Custom 1"))
    }

    @Test
    fun `lists no white balances if the camera names none`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake)
        fake.answers[SonyFunction.GET_WHITE_BALANCES] = { FakeRemote.OK }

        assertEquals(emptyList(), remote.fetchWhiteBalances())
    }

    @Test
    fun `the a5100 only reports its white balance`() = run {
        val status = connectedRemote(fake(Model.A5100)).fetchStatus()
        assertEquals("Auto WB", status.whiteBalance)
        assertFalse(status.canSetWhiteBalance)
    }

    @Test
    fun `says which values the camera hasn't sent yet`() = run {
        for (model in Model.entries) checkMissing(model)
    }

    @Test
    fun `doesn't wait for the aperture of a lens that never reports it`() = run {
        val fake = fake(Model.A6400)
        fake.show(StatusField.APERTURE, NO_APERTURE)
        val status = connectedRemote(fake).fetchStatus()
        assertNull(status.aperture)
        assertEquals(emptyList(), status.missing)
    }

    @Test
    fun `sends settings and focus`() = run {
        val fake = fake(Model.A6400)
        val remote = connectedRemote(fake)
        fake.requests.clear()
        remote.setSelfTimer(2)
        remote.setExposureCompensation(-4)
        remote.setAperture("5.6")
        remote.setShutterSpeed("2\"")
        remote.setIso("AUTO")
        remote.setWhiteBalance(WhiteBalance.SHADE)
        remote.holdFocus()
        remote.releaseFocus()
        remote.setBurst(isBurst = true)
        remote.startBurst()
        remote.stopBurst()
        remote.setBurst(isBurst = false)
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
        val remote = connectedRemote(fake(Model.A6400))
        val single = remote.fetchStatus()
        assertEquals(false, single.isBurst)
        assertTrue(single.canSetBurst)
        remote.setBurst(isBurst = true)
        val burst = remote.fetchStatus()
        assertEquals(true, burst.isBurst)
        assertFalse(burst.canShoot)
        assertFalse(burst.canSetSelfTimer)
        assertTrue(burst.isContinuous)
    }

    @Test
    fun `the a5100 has no bursts`() = run {
        val status = connectedRemote(fake(Model.A5100)).fetchStatus()

        assertNull(status.isBurst)
        assertFalse(status.canSetBurst)
    }

    @Test
    fun `asks for an older status if the camera doesn't know the newest`() = run {
        val fake = fake(Model.A6400)
        val tooNew = FakeRemote.error(FakeRemote.VERSION_TOO_NEW, "Unsupported Version")
        fake.answers[SonyFunction.GET_STATUS] = { attempt ->
            if (attempt == 1) tooNew else fake.state.status
        }
        val remote = connectedRemote(fake)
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
        val remote = connectedRemote(fake)
        assertFailsWith<CameraException.Declined> { remote.fetchStatus() }
        remote.fetchStatus()
        assertTrue("\"version\":\"1.2\"" in fake.requests.last())
    }

    private fun checkEnds(choices: List<String>, first: String, last: String) {
        assertEquals(first, choices.first())
        assertEquals(last, choices.last())
    }

    private suspend fun checkMissing(model: Model) {
        val fake = fake(model)
        val remote = connectedRemote(fake)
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
