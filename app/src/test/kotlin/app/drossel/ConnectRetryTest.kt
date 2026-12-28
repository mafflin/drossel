package app.drossel

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import drossel.camera.FakeCamera.Reply
import java.net.HttpURLConnection.HTTP_OK
import kotlin.test.assertEquals
import org.junit.Test

/** Trying again looks for the camera's mode, unless there's something to continue. */
class ConnectRetryTest : ConnectTestSetup() {
    /** Saves DSC1, then loses the camera during DSC2. */
    private fun interruptTransfer() {
        pickOnCamera("DSC1.JPG", "DSC2.JPG")
        val fake = app.photos // The activity is out of reach when the camera answers.
        fake.photos["ORG_DSC2.JPG"] = {
            Reply(HTTP_OK, ByteArray(PHOTO_BYTES), sendOnly = BYTES_BEFORE_LOSS).also {
                fake.stopAnswering()
            }
        }
        tap("Connect")
        waitFor("Camera disconnected")
    }

    @Test
    fun `opens the remote control after the Wi-Fi couldn't be joined`() {
        app.wifi.works = false
        tap("Connect")
        waitFor("Couldn't join the camera's Wi-Fi")

        app.wifi.works = true
        openRemoteOnCamera()
        tap("Try again")

        waitForLiveView()
    }

    @Test
    fun `shows the whole card after losing the live view`() {
        openRemoteOnCamera()
        tap("Connect")
        waitForLiveView()
        screen.runOnUiThread { app.wifi.lose() }
        waitFor("Connect again")

        app.photos.answerAgain()
        app.remote.stopAnswering()
        tap("Connect again")

        waitFor("Save all 1")
    }

    @Test
    fun `opens the remote control after losing the whole card`() {
        tap("Connect")
        waitFor("Save all 1")
        screen.runOnUiThread { app.wifi.lose() }

        openRemoteOnCamera()
        screen.runOnUiThread { model.retryBrowse() }

        waitForLiveView()
    }

    @Test
    fun `a missing folder doesn't need another connection`() {
        app.library.available = false
        tap("Connect")
        waitFor("Can't save to your folder")

        app.library.available = true
        tap("Try again")
        waitFor("Save all 1")

        assertEquals(1, app.wifi.joins)
    }

    @Test
    fun `an interrupted transfer continues, and counts what's already saved`() {
        interruptTransfer()

        app.photos.answerAgain()
        pickOnCamera("DSC1.JPG", "DSC2.JPG")
        tap("Try again")

        waitFor("2 photos saved")
    }

    @Test
    fun `shows the whole card if nothing is picked any more`() {
        interruptTransfer()
        app.photos.answerAgain()
        pickOnCamera()
        tap("Try again")
        waitFor("No photos picked on the camera")

        screen.onNodeWithText("Try again").performScrollTo().performClick()

        screen.waitFor { model.browse.value?.step == Step.DONE }
    }
}
