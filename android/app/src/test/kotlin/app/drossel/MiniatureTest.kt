package app.drossel

import android.graphics.Bitmap
import android.media.ExifInterface
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.drossel.ui.MAX_PREVIEW_SIDE
import app.drossel.ui.Miniature
import app.drossel.ui.RemoteScreen
import app.drossel.ui.decodePreview
import app.drossel.ui.rememberMiniature
import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import java.io.ByteArrayOutputStream
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val JPEG_QUALITY = 80

class MiniatureTest : RemoteScreenTestSetup() {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun `counts as loading until its own image can be drawn`() {
        start(Model.A6400)
        val oldPreview = FakeRemote.picture
        var lastPhoto by mutableStateOf<LastPhoto>(LastPhoto.Loaded(oldPreview))
        val shown = mutableListOf<Miniature?>()
        show { shown += rememberMiniature(lastPhoto) }
        screen.waitFor { shown.lastOrNull()?.loadedImage != null }
        val oldImage = shown.last()?.loadedImage
        shown.clear()

        lastPhoto = LastPhoto.Loaded(jpeg(width = 30, height = 20))
        screen.waitForIdle() // Otherwise the screen may not notice the change.

        screen.waitFor { shown.lastOrNull()?.loadedImage != null }
        assertTrue(shown.none { miniature -> miniature?.loadedImage === oldImage })
        assertTrue(shown.first()?.isLoading == true)
    }

    @Test
    fun `an unreadable photo has no miniature`() {
        startLive(Model.A6400)
        fake.pictures.preview = { byteArrayOf(1) }

        shutter.performClick()

        screen.waitFor { model.remote.value?.lastPhoto is LastPhoto.Loaded }
        screen.waitFor {
            screen
                .onAllNodes(hasContentDescription("Loading the last photo"))
                .fetchSemanticsNodes()
                .isEmpty()
        }
        screen.onNodeWithContentDescription("Last photo").assertDoesNotExist()
    }

    @Test
    fun `an original photo is made smaller`() = runBlocking {
        start(Model.A6400)
        val image = checkNotNull(decodePreview(jpeg(width = 6000, height = 4000)))

        assertTrue(image.width in MAX_PREVIEW_SIDE / 2..MAX_PREVIEW_SIDE, "${image.width}")
    }

    @Test
    fun `a photo taken upright is turned the right way up`() = runBlocking {
        start(Model.A6400)
        val file = temporaryFolder.newFile()
        file.writeBytes(jpeg(width = 30, height = 20))
        val exif = ExifInterface(file)
        val turn = ExifInterface.ORIENTATION_ROTATE_90.toString()
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, turn)
        exif.saveAttributes()

        val image = checkNotNull(decodePreview(file.readBytes()))

        assertTrue(image.width < image.height, "${image.width} x ${image.height}")
    }

    @Test
    fun `an open photo doesn't open the next one when Android restores the screen`() {
        startLive(Model.A6400)
        val live = checkNotNull(model.remote.value)
        val withPhoto = live.copy(lastPhoto = LastPhoto.Loaded(FakeRemote.picture))
        var remote by mutableStateOf(withPhoto)
        var saved by mutableStateOf(SaveableStateRegistry(restoredValues = null) { true })
        var isShown by mutableStateOf(true)
        show { if (isShown) RestorableScreen(remote, saved) }
        waitFor(miniature)
        tapValue("Last photo")
        waitFor(PREVIEW_NOTE)

        // Like after Android has closed the app: the photo is gone.
        val values = saved.performSave()
        isShown = false
        screen.waitForIdle()
        saved = SaveableStateRegistry(values) { true }
        remote = live
        isShown = true
        screen.waitForIdle()
        remote = withPhoto

        waitFor(miniature)
        screen.onNodeWithText(PREVIEW_NOTE, substring = true).assertDoesNotExist()
    }

    private fun show(content: @Composable () -> Unit) = screen.runOnUiThread {
        screen.activity.setContent(content = content)
    }

    @Composable
    private fun RestorableScreen(remote: Remote, saved: SaveableStateRegistry) =
        CompositionLocalProvider(LocalSaveableStateRegistry provides saved) {
            RemoteScreen(remote, MutableStateFlow(null), noProblemActions, remoteActions())
        }

    private fun jpeg(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, bytes)
        return bytes.toByteArray()
    }
}
