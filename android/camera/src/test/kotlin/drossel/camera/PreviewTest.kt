package drossel.camera

import drossel.camera.FakeRemote.Model
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val NOT_FOUND = 404

class PreviewTest : RemoteTestSetup() {
    @Test
    fun `fetches the preview of a new photo from the a5100`() = run {
        checkPreview(Model.A5100)
    }

    @Test
    fun `fetches the preview of a new photo from the a6400`() = run {
        checkPreview(Model.A6400)
    }

    @Test
    fun `finds the preview after a long exposure too`() = run {
        val fake = fake(Model.A6400)
        val notFinished =
            FakeRemote.error(FakeRemote.STILL_SHOOTING, "Still Capturing Not Finished")
        fake.answers[SonyFunction.TAKE_PHOTO] = { notFinished }
        val remote = remote(fake).apply { connect() }

        val url = assertNotNull(remote.takePhoto())

        assertContentEquals(FakeRemote.picture, remote.fetchPreview(url))
    }

    @Test
    fun `takes a photo without a preview`() = run {
        val fake = fake(Model.A6400)
        fake.answers[SonyFunction.TAKE_PHOTO] = { FakeRemote.NO_PHOTO }
        val remote = remote(fake).apply { connect() }

        val url = remote.takePhoto()

        assertNull(url)
    }

    @Test
    fun `fails if the camera doesn't have the preview any more`() = run {
        val fake = fake(Model.A6400)
        fake.pictures.preview = { null }
        val remote = remote(fake).apply { connect() }
        val url = assertNotNull(remote.takePhoto())

        val problem = assertFailsWith<CameraException.Refused> { remote.fetchPreview(url) }

        assertEquals(NOT_FOUND, problem.httpStatus)
    }

    @Test
    fun `fails if the camera is gone`() = run {
        val fake = fake(Model.A6400)
        val remote = remote(fake).apply { connect() }
        val url = assertNotNull(remote.takePhoto())
        fake.stopAnswering()

        assertFailsWith<CameraException.Unreachable> { remote.fetchPreview(url) }
    }

    private suspend fun checkPreview(model: Model) {
        val remote = remote(fake(model)).apply { connect() }

        val url = assertNotNull(remote.takePhoto())

        assertContentEquals(FakeRemote.picture, remote.fetchPreview(url))
    }
}
