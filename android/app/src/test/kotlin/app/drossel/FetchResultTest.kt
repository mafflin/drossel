package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import app.drossel.ui.FetchScreen
import app.drossel.ui.ProblemActions
import drossel.camera.Photo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val FOLDER_NAME = "Pictures/Sony"

@RunWith(RobolectricTestRunner::class)
class FetchResultTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    @Test
    fun `says if a photo was skipped because there's only a small copy`() {
        show(PhotoStatus.SAVED, skippedSmall = 1)
        screen
            .onNodeWithText("1 photo skipped, because the camera only offers a small copy.")
            .assertIsDisplayed()
        screen.onNodeWithText("RAW", substring = true).assertDoesNotExist()
    }

    @Test
    fun `new photos are in the chosen folder`() {
        show(PhotoStatus.SAVED, PhotoStatus.ALREADY_SAVED)
        screen.onNodeWithText("In Pictures/Sony.").assertIsDisplayed()
    }

    @Test
    fun `skipped photos may be in an earlier folder, so none is named`() {
        show(PhotoStatus.ALREADY_SAVED)
        screen.onNodeWithText("Already on your phone").assertIsDisplayed()
        screen.onNodeWithText(FOLDER_NAME, substring = true).assertDoesNotExist()
    }

    @Test
    fun `says how many RAW photos were skipped`() {
        show(PhotoStatus.SAVED, skippedRaw = 2)
        screen
            .onNodeWithText("2 RAW photos skipped, because the camera can't send RAW.")
            .assertIsDisplayed()
    }

    @Test
    fun `trying again starts at the top, where Cancel is`() {
        val items =
            List(40) { index ->
                PhotoItem(
                    pickedPhoto(index),
                    PhotoStatus.WAITING,
                )
            }
        val camera = SavedCamera(A5100_SSID, PASSWORD)
        var fetch by mutableStateOf(Fetch(camera, Step.SAVE, Problem.DISCONNECTED, items))
        screen.runOnUiThread {
            screen.activity.setContent {
                FetchScreen(fetch, FOLDER_NAME, ProblemActions({}, {}, {}), onLeave = {})
            }
        }
        screen.onRoot().performTouchInput { swipeUp() }
        fetch = Fetch(camera)
        screen.waitForIdle()
        fetch = Fetch(camera, Step.SAVE, items = items)
        screen.onNodeWithText("Cancel").assertIsDisplayed()
    }

    private fun pickedPhoto(index: Int) =
        Photo(
            id = "$index",
            name = "DSC$index.JPG",
            takenAt = null,
            isPicked = true,
            original = null,
            previews = emptyList(),
        )

    private fun show(vararg statuses: PhotoStatus, skippedRaw: Int = 0, skippedSmall: Int = 0) {
        val items = statuses.mapIndexed { index, status ->
            PhotoItem(pickedPhoto(index), status)
        }
        val fetch =
            Fetch(
                SavedCamera(A5100_SSID, PASSWORD),
                Step.DONE,
                items = items,
                skippedRaw = skippedRaw,
                skippedSmall = skippedSmall,
            )
        screen.runOnUiThread {
            screen.activity.setContent {
                FetchScreen(fetch, FOLDER_NAME, ProblemActions({}, {}, {}), onLeave = {})
            }
        }
    }
}
