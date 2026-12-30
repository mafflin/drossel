package app.drossel

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import java.util.concurrent.CountDownLatch
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class StayConnectedTest : BrowseScreenTestSetup() {
    @Test
    fun `renaming a connected camera also renames its open photos`() {
        browseAll()
        screen.runOnUiThread { model.open(Screen.Home) }
        tapIcon("More options for Sony a5100")
        tap("Rename")
        screen.onNode(hasSetTextAction()).performTextReplacement("Holiday")
        tap("Save")
        tap("Show photos")
        waitFor("Save all 3")
        screen.onNodeWithText("Holiday").assertIsDisplayed()
        assertEquals(1, app.wifi.links.size, "Connected again")
    }

    @Test
    fun `going home stays connected`() {
        browseAll()

        goHome()
        tap("Show photos")

        waitFor("Save all 3")
        assertEquals(1, app.wifi.joins)
    }

    @Test
    fun `a lost camera isn't shown as connected`() {
        browseAll()
        goHome()

        app.wifi.lose()

        screen.waitForIdle()
        screen.onNodeWithText("Connected").assertDoesNotExist()
    }

    @Test
    fun `only the card of a connected camera offers to disconnect`() {
        screen.runOnUiThread { app.cameras.save(SavedCamera(A6400_SSID, PASSWORD)) }
        screen.onNodeWithContentDescription("Disconnect").assertDoesNotExist()

        screen.runOnUiThread {
            model.browseAll(app.cameras.cameras.value.first { camera -> camera.ssid == A5100_SSID })
        }
        waitFor("Save all 3")
        goHome()

        // Fails if there's more than one.
        screen.onNodeWithContentDescription("Disconnect").assertIsDisplayed()
    }

    @Test
    fun `cancelling the question about disconnecting stays connected`() {
        browseAll()
        goHome()

        tapIcon("Disconnect")
        tap("Cancel")

        screen.onNodeWithText("Connected").assertIsDisplayed()
        assertFalse(app.fake.hasEndedTransfer)
    }

    @Test
    fun `disconnect from the camera on its card`() {
        browseAll()
        goHome()

        tapIcon("Disconnect")
        confirmDisconnect()

        waitUntilDisconnected()
        screen.onNodeWithText("Connected").assertDoesNotExist()
        assertTrue(app.fake.hasEndedTransfer)
        screen.onNodeWithContentDescription("Disconnect").assertDoesNotExist()
    }

    @Test
    fun `a camera that disconnects slowly doesn't get in the way`() {
        val mayEnd = CountDownLatch(1)
        app.fake.beforeEnd = { mayEnd.awaitShortly() }
        browseAll()
        goHome()
        tapIcon("Disconnect")
        confirmDisconnect()
        waitFor("Disconnecting…")
        screen.onNodeWithText("Connected").assertDoesNotExist()
        screen.onNodeWithContentDescription("Disconnect").assertDoesNotExist()
        screen.onNodeWithText("Connect").assertIsNotEnabled()

        tapIcon("Add camera")
        mayEnd.countDown()
        waitUntilDisconnected()
        screen.waitForIdle()
        assertEquals(Screen.Details(null), model.screen.value)

        screen.runOnUiThread { model.open(Screen.Home) }
        screen.onNodeWithText("Disconnecting…").assertDoesNotExist()
        screen.onNodeWithText("Connect").assertIsEnabled()
    }

    @Test
    fun `losing the camera closes the question about disconnecting`() {
        browseAll()
        goHome()
        tapIcon("Disconnect")
        screen
            .onNodeWithText("This closes Send to Smartphone", substring = true)
            .assertIsDisplayed()
        app.wifi.lose()
        screen.waitForIdle()
        screen
            .onNodeWithText("This closes Send to Smartphone", substring = true)
            .assertDoesNotExist()
    }

    @Test
    fun `swiping back goes home and stays connected`() {
        browseAll()
        screen.swipeBack()
        screen.onNodeWithText("Show photos").assertExists()
        assertEquals(Screen.Browse, model.screen.value)
        screen.back()
        waitFor("Connected")
        assertEquals(Screen.Home, model.screen.value)
    }

    private fun goHome() {
        screen.back()
        waitFor("Connected")
    }
}
