package app.drossel

import android.app.Activity
import android.app.PendingIntent
import android.companion.CompanionDeviceManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.wifi.ScanResult
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import androidx.core.view.drawToBitmap
import app.drossel.ui.CAMERA_WIFI_NAME
import app.drossel.ui.DetailsScreen
import app.drossel.ui.LocalIsLeaving
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Left of a button's text, and still inside after the button has shrunk during a swipe. */
private val FROM_BUTTON_CORNER = Offset(x = 60f, y = 8f)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp")
class ChooseCameraTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val manager
        get() = shadowOf(screen.activity.getSystemService(CompanionDeviceManager::class.java))

    private val saved = mutableListOf<Pair<String, String>>()
    private var timesLeft = 0
    private var isLeaving by mutableStateOf(false)

    /** Stands in for Android's list, and answers right away. */
    private inner class FakeList(val code: Int, val data: Intent?) :
        ActivityResultRegistry(), ActivityResultRegistryOwner {
        override val activityResultRegistry
            get() = this

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            dispatchResult(requestCode, code, data)
        }
    }

    private fun show(
        code: Int = Activity.RESULT_CANCELED,
        data: Intent? = null,
        hasList: Boolean = true,
    ) {
        shadowOf(screen.activity.packageManager)
            .setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, hasList)
        val list = FakeList(code, data)
        screen.runOnUiThread {
            screen.activity.setContent {
                CompositionLocalProvider(
                    LocalActivityResultRegistryOwner provides list,
                    LocalIsLeaving provides isLeaving,
                ) {
                    DetailsScreen(
                        null,
                        onSave = { ssid, password -> saved += ssid to password },
                        onBack = { timesLeft++ },
                    )
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun choose(ssid: String) =
        Intent().putExtra(CompanionDeviceManager.EXTRA_DEVICE, ScanResult().apply { SSID = ssid })

    @Suppress("DEPRECATION")
    private fun androidOpensList() = screen.runOnUiThread {
        val list =
            PendingIntent.getActivity(
                screen.activity,
                0,
                Intent("list"),
                PendingIntent.FLAG_IMMUTABLE,
            )
        manager.lastAssociationCallback.onDeviceFound(list.intentSender)
    }

    private val button
        get() = screen.onNodeWithText("Choose camera")

    private val notFound
        get() = screen.onNodeWithText("No camera found", substring = true)

    private val name
        get() = screen.onNodeWithText("Wi-Fi name (SSID)")

    private fun enterManually() = screen.onNodeWithText("Enter manually").performClick()

    private fun tapArrow() = screen.onNodeWithContentDescription("Back").performClick()

    @Test
    fun `chosen camera only needs its password`() {
        show(Activity.RESULT_OK, choose("DIRECT-xxE0:ILCE-5100"))
        button.performClick()
        screen.onNodeWithText("Looking for cameras…").assertIsNotEnabled()
        androidOpensList()
        screen.onNodeWithText("Sony a5100").assertIsDisplayed()
        name.assertDoesNotExist()
        screen.onNodeWithText("Password").assertIsFocused().performTextInput("12345678")
        screen.onNodeWithText("Save").performScrollTo().performClick()
        assertEquals(listOf("DIRECT-xxE0:ILCE-5100" to "12345678"), saved)
    }

    @Test
    fun `nothing found leaves typing the name`() {
        show()
        button.performClick()
        screen.runOnUiThread { manager.lastAssociationCallback.onFailure("timeout") }
        notFound.assertIsDisplayed()
        button.assertIsEnabled()
        enterManually()
        name.performScrollTo().performTextInput("DIRECT-x:ILCE-6400")
        screen.onNodeWithText("Password").performScrollTo().performTextInput("12345678")
        screen.onNodeWithText("Save").performScrollTo().performClick()
        assertEquals("DIRECT-x:ILCE-6400", saved.single().first)
    }

    @Test
    fun `a typed camera is only shown once it's recognized`() {
        show()
        enterManually()
        name.performTextInput("DIRECT-x:ILCE-")
        screen.onNodeWithText("Sony", substring = true).assertDoesNotExist()
        screen.onNodeWithText("DIRECT-x:ILCE-").performTextInput("6400")
        screen.onNodeWithText("Sony a6400").assertIsDisplayed()
    }

    @Test
    fun `going back from typing leads to the first step and keeps the text`() {
        show()
        enterManually()
        name.performTextInput("DIRECT-x:ILCE-6400")
        tapArrow()
        button.assertIsDisplayed()
        name.assertDoesNotExist()
        assertEquals(0, timesLeft)
        enterManually()
        screen.onNodeWithText("DIRECT-x:ILCE-6400").assertIsDisplayed()
        screen.back()
        button.assertIsDisplayed()
        tapArrow()
        screen.waitForIdle()
        assertEquals(1, timesLeft)
    }

    @Test
    fun `swiping back from typing leads to the first step`() {
        show()
        enterManually()
        name.performTextInput("DIRECT-x:ILCE-6400")
        screen.swipeBack()
        button.assertExists()
        name.assertExists()
        screen.back()
        button.assertIsDisplayed()
        name.assertDoesNotExist()
        assertEquals(0, timesLeft)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `swiping back never shows both steps at once`() {
        show()
        val firstStepSpot = insideTopOf(button)
        enterManually()
        val formSpot = insideTopOf(screen.onNodeWithText("Save"))
        val formOnly = Visible(form = true, firstStep = false)
        val firstStepOnly = Visible(form = false, firstStep = true)
        assertEquals(formOnly, visibleAt(formSpot, firstStepSpot))

        screen.swipeBack(progress = 0.05f)
        assertEquals(formOnly, visibleAt(formSpot, firstStepSpot))
        for (progress in listOf(0.2f, 0.4f, 0.55f, 0.65f, 0.7f, 0.75f, 0.8f, 0.9f)) {
            screen.swipeFurther(progress)
            val visible = visibleAt(formSpot, firstStepSpot)
            assertFalse(visible.form && visible.firstStep, "both at $progress")
        }
        assertEquals(firstStepOnly, visibleAt(formSpot, firstStepSpot))
    }

    private data class Visible(val form: Boolean, val firstStep: Boolean)

    private fun insideTopOf(button: SemanticsNodeInteraction): Offset =
        button.fetchSemanticsNode().boundsInRoot.topLeft + FROM_BUTTON_CORNER

    /** Each spot has the color of the background unless its step is visible. */
    private fun visibleAt(formSpot: Offset, firstStepSpot: Offset): Visible = screen.runOnIdle {
        val picture = screen.activity.window.decorView.drawToBitmap()
        val background = picture.getPixel(0, picture.height - 1)
        fun isDrawn(spot: Offset) = picture.getPixel(spot.x.toInt(), spot.y.toInt()) != background
        Visible(form = isDrawn(formSpot), firstStep = isDrawn(firstStepSpot))
    }

    @Test
    fun `leaving stops the search, even while the screen fades out`() {
        show(Activity.RESULT_OK, choose("DIRECT-xxE0:ILCE-5100"))
        button.performClick()
        isLeaving = true
        screen.waitForIdle()
        androidOpensList()
        screen.onNodeWithText("Sony a5100").assertDoesNotExist()
        button.assertIsDisplayed()
    }

    @Test
    fun `going back from a chosen camera forgets it`() {
        show(Activity.RESULT_OK, choose("DIRECT-xxE0:ILCE-5100"))
        button.performClick()
        androidOpensList()
        screen.onNodeWithText("Sony a5100").assertIsDisplayed()
        tapArrow()
        enterManually()
        name.assertIsDisplayed()
        screen.onNodeWithText("Sony a5100").assertDoesNotExist()
    }

    @Test
    fun `entering it manually stops the search`() {
        show(Activity.RESULT_OK, choose("DIRECT-xxE0:ILCE-5100"))
        button.performClick()
        enterManually()
        androidOpensList()
        name.assertIsDisplayed()
        screen.onNodeWithText("Sony a5100").assertDoesNotExist()
    }

    @Test
    fun `Android's list finds nothing`() {
        show(CompanionDeviceManager.RESULT_DISCOVERY_TIMEOUT)
        button.performClick()
        androidOpensList()
        notFound.assertIsDisplayed()
    }

    @Test
    fun `closing the list isn't an error`() {
        show()
        button.performClick()
        androidOpensList()
        screen.runOnUiThread { manager.lastAssociationCallback.onFailure("canceled") }
        notFound.assertDoesNotExist()
        button.assertIsEnabled()
    }

    @Test
    fun `Android never answers`() {
        show()
        button.performClick()
        val longerThanTimeout = 31.seconds
        screen.mainClock.advanceTimeBy(longerThanTimeout.inWholeMilliseconds)
        notFound.assertIsDisplayed()
    }

    @Test
    fun `phone without such a list`() {
        show(hasList = false)
        button.assertDoesNotExist()
        name.assertIsDisplayed()
        tapArrow()
        screen.waitForIdle()
        assertEquals(1, timesLeft)
    }

    @Test
    fun `lists only names that cameras use`() {
        assertTrue(CAMERA_WIFI_NAME.matcher("DIRECT-xxE0:ILCE-5100").matches())
        assertFalse(CAMERA_WIFI_NAME.matcher("Home Wi-Fi").matches())
    }
}
