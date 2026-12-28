package drossel.camera

import drossel.camera.FakeRemote.Model
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.seconds

class CameraFinderTest : RemoteTestSetup() {
    private val camera = FakeCamera()
    private val remote = fake(Model.A5100)
    private val finder =
        CameraFinder(SonyCamera(address = camera.address, timeout = 1.seconds), remote(remote))

    @AfterTest fun stopCamera() = camera.close()

    @Test
    fun `finds photos picked on the a5100`() = run {
        remote.stopAnswering()
        camera.playA5100()

        assertEquals(CameraMode.PICK, finder.findMode())
    }

    @Test
    fun `finds the whole card of the a5100`() = run {
        remote.stopAnswering()
        camera.playA5100Card()

        assertEquals(CameraMode.BROWSE, finder.findMode())
    }

    @Test
    fun `finds the remote control of the a5100 at its other address`() = run {
        camera.stopAnswering()

        assertEquals(CameraMode.REMOTE, finder.findMode())
    }

    @Test
    fun `finds photos picked on the a6400`() = run {
        remote.stopAnswering()
        camera.playA6400Card()
        camera.folder(FakeCamera.PICKED, listOf(camera.photo("1", "DSC1.JPG")))

        assertEquals(CameraMode.PICK, finder.findMode())
    }

    @Test
    fun `finds the whole card of the a6400`() = run {
        remote.stopAnswering()
        camera.playA6400Card()

        assertEquals(CameraMode.BROWSE, finder.findMode())
    }

    @Test
    fun `finds the remote control of the a6400`() = run {
        remote.stopAnswering()
        camera.playA6400Remote()

        assertEquals(CameraMode.REMOTE, finder.findMode())
    }

    @Test
    fun `shows the whole card if nothing is picked`() = run {
        remote.stopAnswering()
        camera.playA5100Card()
        camera.folder(FakeCamera.PICKED, emptyList())

        assertEquals(CameraMode.BROWSE, finder.findMode())
    }

    @Test
    fun `picked videos count too, although they can't be saved`() = run {
        remote.stopAnswering()
        camera.playA5100Card()
        camera.folder(FakeCamera.PICKED, listOf(camera.photo("1", "C0001.MP4", type = "videoItem")))

        assertEquals(CameraMode.PICK, finder.findMode())
    }

    @Test
    fun `reports a camera that doesn't answer`() = run {
        camera.stopAnswering()
        remote.stopAnswering()

        assertFailsWith<CameraException.Unreachable> { finder.findMode() }
    }
}
