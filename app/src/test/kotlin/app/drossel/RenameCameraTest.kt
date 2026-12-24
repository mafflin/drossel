package app.drossel

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.core.content.edit
import androidx.lifecycle.ViewModelProvider
import app.drossel.ui.DrosselRoot
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RenameCameraTest {
    @get:Rule
    val screen = createAndroidComposeRule<MainActivity>()

    private val ssid = "DIRECT-xxE0:ILCE-5100"
    private val store get() = (screen.activity.application as DrosselApp).cameras
    private val camera get() = store.cameras.value.single()

    // Android's default factory keeps the app of the first test that used it.
    private val model by lazy {
        val factory = ViewModelProvider.AndroidViewModelFactory(screen.activity.application)
        ViewModelProvider(screen.activity, factory)["test", AppViewModel::class.java]
    }

    @Before
    fun start() = screen.runOnUiThread {
        for (camera in store.cameras.value) store.forget(camera.ssid)
        store.save(SavedCamera(ssid, "12345678"))
        screen.activity.setContent { DrosselRoot(model) }
    }

    private fun tap(text: String) = screen.onNodeWithText(text).performClick()

    private fun openMenu() = screen.onNodeWithContentDescription("More options for ${camera.name}").performClick()

    private fun rename(name: String, button: String = "Save") {
        openMenu()
        tap("Rename")
        screen.onNode(hasSetTextAction()).performTextReplacement(name)
        tap(button)
        screen.waitForIdle()
    }

    @Test
    fun `shows the new name and keeps it`() {
        rename("  Travel camera ")
        screen.onNodeWithText("Travel camera").assertIsDisplayed()
        assertEquals("Travel camera", CameraStore(screen.activity).cameras.value.single().name)
        assertEquals("ILCE-5100", camera.model.code)
    }

    @Test
    fun `an empty name or the model's name brings back the default`() {
        for (name in listOf(" ", "Sony a5100")) {
            rename("Travel camera")
            rename(name)
            screen.onNodeWithText("Sony a5100").assertIsDisplayed()
            assertNull(camera.customName)
        }
    }

    @Test
    fun `cancelling changes nothing`() {
        rename("Travel camera", button = "Cancel")
        assertNull(camera.customName)
    }

    @Test
    fun `long names are cut off, but not within an emoji`() {
        rename("a".repeat(40))
        assertEquals("a".repeat(30), camera.name)
        rename("a".repeat(29) + "\uD83D\uDCF7")
        assertEquals("a".repeat(29), camera.name)
    }

    @Test
    fun `new Wi-Fi details keep the name`() {
        // As after a problem, which still knows the camera by its old name.
        val old = camera
        rename("Travel camera")
        screen.runOnUiThread { model.saveCamera(old, ssid, "87654321") }
        assertEquals("Travel camera", camera.name)
        screen.runOnUiThread { model.saveCamera(old, "DIRECT-yyE0:ILCE-5100", "87654321") }
        assertEquals("Travel camera", camera.name)
    }

    @Test
    fun `cameras saved before names existed still load`() {
        screen.activity.getSharedPreferences("cameras", Context.MODE_PRIVATE).edit(commit = true) {
            putString("cameras", """[{"ssid":"$ssid","password":"12345678","lastUsed":5}]""")
        }
        assertEquals(listOf(SavedCamera(ssid, "12345678", 5)), CameraStore(screen.activity).cameras.value)
    }

    @Test
    fun `forget is in the menu`() {
        openMenu()
        tap("Forget")
        screen.onNodeWithText("Forget Sony a5100?").assertIsDisplayed()
        tap("Forget")
        screen.waitForIdle()
        assertEquals(emptyList(), store.cameras.value)
    }
}
