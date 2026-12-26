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
        tapIcon("Browse all")
        waitFor("Save all 3")
        screen.onNodeWithText("Holiday").assertIsDisplayed()
        assertEquals(1, app.wifi.links.size, "Connected again")
    }

    @Test
    fun `going home stays connected`() {
        browseAll()
        screen.back()
        waitFor("Connected")
        browseAll()
        assertEquals(1, app.wifi.joins)
        screen.back()
        waitFor("Connected")
        app.wifi.lose()
        screen.waitForIdle()
        screen.onNodeWithText("Connected").assertDoesNotExist()
    }

    @Test
    fun `disconnect from the camera on its card`() {
        screen.runOnUiThread { app.cameras.save(SavedCamera("DIRECT-xxE1:ILCE-6400", "12345678")) }
        screen.onNodeWithContentDescription("Disconnect").assertDoesNotExist()
        screen.runOnUiThread {
            model.browseAll(app.cameras.cameras.value.first { camera -> "5100" in camera.ssid })
        }
        waitFor("Save all 3")
        screen.back()
        waitFor("Connected")

        // Fails if the other camera's card has one too.
        tapIcon("Disconnect")
        tap("Cancel")
        screen.onNodeWithText("Connected").assertIsDisplayed()
        assertTrue(app.fake.soapActions.none { action -> "X_TransferEnd" in action })

        tapIcon("Disconnect")
        confirmDisconnect()
        waitUntilDisconnected()
        screen.onNodeWithText("Connected").assertDoesNotExist()
        assertTrue(app.fake.soapActions.any { action -> "X_TransferEnd" in action })
        screen.onNodeWithContentDescription("Disconnect").assertDoesNotExist()
    }

    @Test
    fun `a camera that disconnects slowly doesn't get in the way`() {
        val mayEnd = CountDownLatch(1)
        app.fake.beforeEnd = { mayEnd.await() }
        browseAll()
        screen.back()
        waitFor("Connected")
        tapIcon("Disconnect")
        confirmDisconnect()
        waitFor("Disconnecting…")
        screen.onNodeWithText("Connected").assertDoesNotExist()
        screen.onNodeWithContentDescription("Disconnect").assertDoesNotExist()
        screen.onNodeWithText("Get picked photos").assertIsNotEnabled()
        screen.onNodeWithContentDescription("Browse all").assertIsNotEnabled()
        screen.onNodeWithContentDescription("Remote control").assertIsNotEnabled()

        tapIcon("Add camera")
        mayEnd.countDown()
        waitUntilDisconnected()
        screen.waitForIdle()
        assertEquals(Screen.Details(null), model.screen.value)

        screen.runOnUiThread { model.open(Screen.Home) }
        screen.onNodeWithText("Disconnecting…").assertDoesNotExist()
        screen.onNodeWithText("Get picked photos").assertIsEnabled()
    }

    @Test
    fun `losing the camera closes the question about disconnecting`() {
        browseAll()
        screen.back()
        waitFor("Connected")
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
        screen.onNodeWithText("Get picked photos").assertExists()
        assertEquals(Screen.Browse, model.screen.value)
        screen.back()
        waitFor("Connected")
        assertEquals(Screen.Home, model.screen.value)
    }
}
