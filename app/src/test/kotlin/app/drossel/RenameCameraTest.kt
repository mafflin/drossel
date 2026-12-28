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
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val ssid = A5100_SSID
    private val store
        get() = (screen.activity.application as DrosselApp).cameras

    private val camera
        get() = store.cameras.value.single()

    private val model by lazy { screen.newViewModel() }

    @Before
    fun start() = screen.runOnUiThread {
        store.forgetAll()
        store.save(SavedCamera(ssid, PASSWORD))
        screen.activity.setContent { DrosselRoot(model) }
    }

    @Test
    fun `shows the new name and keeps it`() {
        rename("  $CUSTOM_NAME ")
        screen.onNodeWithText(CUSTOM_NAME).assertIsDisplayed()
        assertEquals(CUSTOM_NAME, CameraStore(screen.activity).cameras.value.single().name)
        assertEquals("ILCE-5100", camera.model.code)
    }

    @Test
    fun `an empty name or the model's name brings back the default`() {
        for (name in listOf(" ", "Sony a5100")) {
            rename(CUSTOM_NAME)
            rename(name)
            screen.onNodeWithText("Sony a5100").assertIsDisplayed()
            assertNull(camera.customName)
        }
    }

    @Test
    fun `cancelling changes nothing`() {
        rename(CUSTOM_NAME, button = "Cancel")
        assertNull(camera.customName)
    }

    @Test
    fun `long names are cut off, but not within an emoji`() {
        rename("a".repeat(SavedCamera.MAX_NAME_LENGTH + 10))
        assertEquals("a".repeat(SavedCamera.MAX_NAME_LENGTH), camera.name)
        rename("a".repeat(SavedCamera.MAX_NAME_LENGTH - 1) + "\uD83D\uDCF7")
        assertEquals("a".repeat(SavedCamera.MAX_NAME_LENGTH - 1), camera.name)
    }

    @Test
    fun `new Wi-Fi details keep the name`() {
        // As after a problem, which still knows the camera by its old name.
        val old = camera
        rename(CUSTOM_NAME)
        screen.runOnUiThread { model.saveCamera(old, ssid, OTHER_PASSWORD) }
        assertEquals(CUSTOM_NAME, camera.name)
        screen.runOnUiThread { model.saveCamera(old, OTHER_A5100_SSID, OTHER_PASSWORD) }
        assertEquals(CUSTOM_NAME, camera.name)
    }

    @Test
    fun `cameras saved before names existed still load`() {
        screen.activity.getSharedPreferences(SAVED_CAMERAS, Context.MODE_PRIVATE).edit(
            commit = true
        ) {
            putString(SAVED_CAMERAS, """[{"ssid":"$ssid","password":"$PASSWORD","lastUsed":5}]""")
        }
        assertEquals(
            listOf(SavedCamera(ssid, PASSWORD, 5)),
            CameraStore(screen.activity).cameras.value,
        )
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

    private fun tap(text: String) = screen.onNodeWithText(text).performClick()

    private fun openMenu() =
        screen.onNodeWithContentDescription("More options for ${camera.name}").performClick()

    private fun rename(name: String, button: String = "Save") {
        openMenu()
        tap("Rename")
        screen.onNode(hasSetTextAction()).performTextReplacement(name)
        tap(button)
        screen.waitForIdle()
    }
}
