package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.drossel.ui.DrosselRoot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HelpTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val store
        get() = (screen.activity.application as DrosselApp).cameras

    private val model by lazy { screen.newViewModel() }

    private val a5100 = SavedCamera("DIRECT-xxE0:ILCE-5100", "12345678")
    private val a6400 = SavedCamera("DIRECT-xxE1:ILCE-6400", "12345678")

    private fun openHelp(vararg cameras: SavedCamera) {
        screen.runOnUiThread {
            for (camera in store.cameras.value) store.forget(camera.ssid)
            for (camera in cameras) store.save(camera)
            screen.activity.setContent { DrosselRoot(model) }
        }
        screen.onNodeWithContentDescription("Help").performClick()
        screen.waitForIdle()
    }

    /** The camera's card has the same name, but can't be selected. */
    private fun chip(name: String) = screen.onNode(hasText(name) and isSelectable())

    private fun assertPaths(menu: String, remote: String) {
        screen.onNodeWithText("$menu, Send to Smartphone, Select on This Device").assertExists()
        screen.onNodeWithText("$menu, Send to Smartphone, Select on Smartphone").assertExists()
        screen.onNodeWithText(remote).assertExists()
    }

    private fun assertA5100() =
        assertPaths("Wireless", "Application, Application List, Smart Remote Embedded")

    private fun assertA6400() =
        assertPaths("Network", "Network, Ctrl w/ Smartphone, On, Connection")

    private fun assertOther() =
        assertPaths(
            "Network or Wireless",
            "Network or Application, the camera's own remote control",
        )

    @Test
    fun `one camera needs no choice`() {
        openHelp(a5100)
        assertA5100()
        screen.onNode(isSelectable()).assertDoesNotExist()
    }

    @Test
    fun `two cameras of the same model need no choice`() {
        openHelp(a6400, a6400.copy(ssid = "DIRECT-xxE2:ILCE-6400"))
        assertA6400()
        screen.onNode(isSelectable()).assertDoesNotExist()
    }

    @Test
    fun `choosing a model shows its menus`() {
        openHelp(a5100.copy(customName = "Travel camera"), a6400)
        screen.onNode(hasText("Sony a5100") and isSelected()).assertExists()
        assertA5100()
        chip("Sony a6400").performClick()
        screen.onNode(hasText("Sony a6400") and isSelected()).assertExists()
        assertA6400()
    }

    @Test
    fun `starts with the camera used last`() {
        openHelp(a5100.copy(lastUsed = 1), a6400.copy(lastUsed = 2))
        screen.onNode(hasText("Sony a6400") and isSelected()).assertExists()
        assertA6400()
    }

    @Test
    fun `no camera yet`() {
        openHelp()
        assertOther()
    }

    @Test
    fun `a model with unknown menus`() {
        openHelp(SavedCamera("DIRECT-xxE3:DSC-RX100M7", "12345678"))
        assertOther()
    }
}
