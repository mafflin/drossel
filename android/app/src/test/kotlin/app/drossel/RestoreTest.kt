package app.drossel

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

private const val TYPED_SSID = "DIRECT-x:ILCE-7"
private const val TYPED_PASSWORD = "half"

/** Android ends the app in the background, and the user comes back to it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = LOW_SCREEN)
class RestoreTest {
    @get:Rule val screen = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<DrosselApp>()
    private var activity: ActivityController<MainActivity> = newActivity()

    @Before
    fun start() {
        app.cameras.forgetAll()
        // Without Android's list, the form comes first.
        shadowOf(app.packageManager)
            .setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, false)
    }

    @After
    fun close() {
        activity.close()
        app.cameras.forgetAll()
    }

    @Test
    fun `a half-typed camera is still there`() {
        activity.setup()
        screen.onNodeWithText("Add camera").performClick()
        type("Wi-Fi name (SSID)", TYPED_SSID)
        type("Password", TYPED_PASSWORD)

        endAndReopen()

        screen.onNodeWithText(TYPED_SSID).assertExists()
        screen.onNodeWithText(TYPED_PASSWORD).assertExists()
    }

    @Test
    fun `a stored camera is still being edited`() {
        app.cameras.save(SavedCamera(A5100_SSID, PASSWORD))
        activity.setup()
        openStoredCamera()

        endAndReopen()

        screen.onNodeWithText("Wi-Fi details").assertIsDisplayed()
        screen.onNodeWithText(A5100_SSID).assertExists()
    }

    @Test
    fun `a camera that is gone leads home`() {
        app.cameras.save(SavedCamera(A5100_SSID, PASSWORD))
        activity.setup()
        openStoredCamera()

        endAndReopen { app.cameras.forget(A5100_SSID) }

        screen.onNodeWithText("Add camera").assertIsDisplayed()
        screen.onNodeWithText("Wi-Fi details").assertDoesNotExist()
    }

    @Test
    fun `the settings are still open`() {
        activity.setup()
        screen.onNodeWithContentDescription("Settings").performClick()

        endAndReopen()

        screen.onNodeWithText("Save photos to").assertIsDisplayed()
    }

    private fun type(label: String, text: String) {
        screen.onNodeWithText(label).performScrollTo().performTextInput(text)
    }

    private fun openStoredCamera() {
        val camera = app.cameras.cameras.value.single()
        screen.runOnUiThread { app.opener.show(Screen.Details(camera)) }
        screen.waitForIdle()
    }

    /** [meanwhile] runs while the app is closed. */
    private fun endAndReopen(meanwhile: () -> Unit = {}) {
        screen.waitForIdle()
        val savedState = Bundle()
        activity.pause().stop().saveInstanceState(savedState).destroy()
        meanwhile()
        activity = newActivity()
        activity.setup(savedState)
        screen.waitForIdle()
    }

    private fun newActivity() = Robolectric.buildActivity(MainActivity::class.java)
}
