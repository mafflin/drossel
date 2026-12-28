package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher.Companion.expectValue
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

    private val a5100 = SavedCamera(A5100_SSID, PASSWORD)
    private val a6400 = SavedCamera("DIRECT-xxE1:ILCE-6400", PASSWORD)

    @Test
    fun `screen readers announce the sheet as Help`() {
        openHelp(a5100)
        screen.onNode(expectValue(SemanticsProperties.PaneTitle, "Help")).assertExists()
    }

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
        openHelp(a5100.copy(customName = CUSTOM_NAME), a6400)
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
        openHelp(camera("ILCE-7M4"))
        assertOther()
    }

    @Test
    fun `a variant of a model with the menus of the a5100`() {
        openHelp(camera("DSC-HX90V"))
        assertA5100()
    }

    @Test
    fun `a variant of a model with the menus of the a6400`() {
        openHelp(camera("ILCE-7RM4A"))
        assertA6400()
    }

    @Test
    fun `a model with the remote control under Wireless`() {
        openHelp(camera("ILCA-77M2"))
        assertPaths("Wireless, Send to Smartphone", "Wireless, Ctrl w/ Smartphone")
    }

    @Test
    fun `the a99 II shows its connection info`() {
        openHelp(camera("ILCA-99M2"))
        assertPaths(
            "Wireless, Send to Smartphone",
            "Wireless, Ctrl w/ Smartphone, On, Connection Info.",
        )
    }

    @Test
    fun `the a9 has Send to Smartphone right under Network`() {
        openHelp(camera("ILCE-9"))
        assertPaths(
            "Network, Send to Smartphone",
            "Network, Ctrl w/ Smartphone, On, Connection Info.",
        )
    }

    @Test
    fun `the RX0 needs a single connection`() {
        openHelp(camera("DSC-RX0"))
        assertPaths(
            "Network, Send to Smartphone",
            "Network, Ctrl w/ Smartphone, On, Connection Type: Single, Connection Info.",
        )
    }

    private fun camera(code: String) = SavedCamera("DIRECT-xxE3:$code", PASSWORD)

    private fun openHelp(vararg cameras: SavedCamera) {
        screen.runOnUiThread {
            store.forgetAll()
            for (camera in cameras) store.save(camera)
            screen.activity.setContent { DrosselRoot(model) }
        }
        screen.onNodeWithContentDescription("Help").performClick()
        screen.waitForIdle()
    }

    /** The camera's card has the same name, but can't be selected. */
    private fun chip(name: String) = screen.onNode(hasText(name) and isSelectable())

    private fun assertPaths(send: String, remote: String) {
        screen.onNodeWithText("$send, Select on This Device").assertExists()
        screen.onNodeWithText("$send, Select on Smartphone").assertExists()
        screen.onNodeWithText(remote).assertExists()
    }

    private fun assertA5100() =
        assertPaths(
            "Wireless, Send to Smartphone",
            "Application, Application List, Smart Remote Embedded",
        )

    private fun assertA6400() =
        assertPaths(
            "Network, Send to Smartphone Func., Send to Smartphone",
            "Network, Ctrl w/ Smartphone, On, Connection",
        )

    private fun assertOther() =
        assertPaths(
            "Network or Wireless, Send to Smartphone",
            "Network, Wireless or Application, the camera's own remote control",
        )
}
