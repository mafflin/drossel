package app.drossel

import android.content.pm.PackageManager
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.drossel.ui.DrosselRoot
import drossel.camera.FakeCamera
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Material's height for it. */
private const val TOP_BAR_HEIGHT_DP = 64

/** The remote control has its own tests. */
@RunWith(RobolectricTestRunner::class)
@Config(application = BrowseScreenTestSetup.App::class, qualifiers = PHONE_SIDEWAYS)
class SidewaysTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val app
        get() = screen.activity.application as BrowseScreenTestSetup.App

    private val model by lazy { screen.newViewModel() }

    private val SemanticsNodeInteraction.bounds: Rect
        get() = fetchSemanticsNode().boundsInRoot

    @Before
    fun start() {
        app.cameras.forgetAll()
        app.fake.describeA5100()
        app.fake.fill(FakeCamera.WHOLE_CARD, isSameDay = true)
        screen.runOnUiThread {
            app.cameras.setKnowsMoving()
            for (code in listOf("ILCE-5100", "ILCE-6400")) app.cameras.save(
                SavedCamera(ssidOf(code), PASSWORD)
            )
            screen.activity.setContent { DrosselRoot(model) }
        }
    }

    @After
    fun close() {
        screen.runOnUiThread { model.leaveCamera() }
        app.fake.close()
    }

    @Test
    fun `both cameras and the add button fit`() {
        for (name in listOf("Sony a5100", "Sony a6400")) screen
            .onNodeWithText(name)
            .assertIsDisplayed()
        screen.onNodeWithContentDescription("Add camera").assertIsDisplayed()
        val name = screen.onNodeWithText("Sony a5100").bounds
        assertTrue(connectButton().bounds.left >= name.right, "The button isn't next to the name")
    }

    @Test
    @Config(fontScale = 2f)
    fun `large text keeps the upright card`() {
        val name = screen.onNodeWithText("Sony a5100").bounds
        assertTrue(connectButton().bounds.top >= name.bottom, "The button isn't below the name")
    }

    @Test
    fun `the whole form fits`() {
        shadowOf(screen.activity.packageManager)
            .setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, true)
        screen.onNodeWithContentDescription("Add camera").performClick()
        for (button in listOf("Choose camera", "Enter manually")) screen
            .onNodeWithText(button)
            .assertIsDisplayed()
        screen.tap("Enter manually")
        val name = screen.onNodeWithText("Wi-Fi name (SSID)")
        val password = screen.onNodeWithText("Password")
        assertTrue(
            password.bounds.left >= name.bounds.right,
            "The fields aren't next to each other",
        )
        for (node in listOf(name, password, screen.onNodeWithText("Save"))) node.assertIsDisplayed()
    }

    @Test
    fun `the filter is in the top bar`() {
        browseWithOneSaved()

        val topBarEnd =
            TOP_BAR_HEIGHT_DP * screen.density.density +
                screen.onNodeWithText("Sony a5100").bounds.top
        assertTrue(screen.onNodeWithText("Not saved").bounds.bottom <= topBarEnd)
    }

    @Test
    fun `the filter hides saved photos`() {
        browseWithOneSaved()

        screen.tap("Not saved")

        screen.onNodeWithContentDescription("DSC1.JPG, saved").assertDoesNotExist()
    }

    @Test
    fun `another filter clears the selection`() {
        browseWithOneSaved()
        screen.tap("Not saved")
        screen.tapIcon("DSC2.JPG")
        screen.onNodeWithText("1 selected").assertIsDisplayed()

        screen.tap("All")

        screen.onNodeWithText("0 selected").assertIsDisplayed()
        screen.onNodeWithContentDescription("DSC1.JPG, saved").assertExists()
    }

    @Test
    fun `save a selected photo`() {
        browseWithOneSaved()

        screen.tapIcon("DSC2.JPG")
        screen.tap("Save 1")

        screen.waitFor("1 photo saved")
        screen.onNodeWithText("Open gallery").assertIsDisplayed()
        screen.onNodeWithContentDescription("Close").assertIsDisplayed()
        assertEquals(setOf("DSC1.JPG", "DSC2.JPG"), app.library.saved.toSet())
    }

    @Test
    fun `the parts of the help are next to each other`() {
        screen.onNodeWithContentDescription("Help").performClick()
        screen.waitForIdle()
        val paths =
            listOf(
                    "Wireless, Send to Smartphone, Select on This Device",
                    "Wireless, Send to Smartphone, Select on Smartphone",
                    "Application, Application List, Smart Remote Embedded",
                )
                .map { path -> screen.onNodeWithText(path).assertIsDisplayed().bounds }
        for ([left, right] in paths.zipWithNext()) {
            assertTrue(right.left >= left.right, "The parts aren't next to each other")
        }
    }

    @Test
    fun `a problem is next to the steps`() {
        app.wifi.works = false
        connectButton().performClick()
        screen.waitFor("Check password")
        val step = screen.onNodeWithText("Find the camera").bounds
        for (button in listOf("Try again", "Check password")) {
            screen.onNodeWithText(button).assertIsDisplayed()
            assertTrue(
                screen.onNodeWithText(button).bounds.left >= step.right,
                "$button is below the steps",
            )
        }
    }

    private fun browseWithOneSaved() {
        app.library.saved += "DSC1.JPG"
        screen.runOnUiThread { model.browseAll(app.cameras.cameras.value.first()) }
        screen.waitFor("Save remaining 2")
    }

    private fun connectButton() = screen.onAllNodesWithText("Connect")[0]
}
