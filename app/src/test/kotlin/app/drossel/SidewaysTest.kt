package app.drossel

import android.content.pm.PackageManager
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.drossel.ui.DrosselRoot
import drossel.camera.FakeCamera.Reply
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

/** The remote control has its own tests. */
@RunWith(RobolectricTestRunner::class)
@Config(application = BrowseScreenTestSetup.App::class, qualifiers = "w740dp-h360dp-land")
class SidewaysTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val app
        get() = screen.activity.application as BrowseScreenTestSetup.App

    private val model by lazy { screen.newViewModel() }

    @Before
    fun start() {
        app.cameras.forgetAll()
        app.fake.folder(
            "PhotoRoot",
            (1..3).map { number -> app.fake.photo("$number", "DSC$number.JPG") },
        )
        for (number in 1..3) app.fake.photos["ORG_DSC$number.JPG"] = { Reply(200, ByteArray(1000)) }
        screen.runOnUiThread {
            app.cameras.setKnowsMoving()
            for (code in listOf("ILCE-5100", "ILCE-6400")) app.cameras.save(
                SavedCamera("DIRECT-xxE0:$code", "12345678")
            )
            screen.activity.setContent { DrosselRoot(model) }
        }
    }

    @After
    fun close() {
        screen.runOnUiThread { model.leaveCamera() }
        app.fake.close()
    }

    private fun waitFor(text: String) = screen.waitFor {
        screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun tap(text: String) = screen.onNodeWithText(text).performClick()

    private val SemanticsNodeInteraction.bounds: Rect
        get() = fetchSemanticsNode().boundsInRoot

    private fun getPicked() = screen.onAllNodesWithText("Get picked photos")[0]

    @Test
    fun `both cameras and the add button fit`() {
        for (name in listOf("Sony a5100", "Sony a6400")) screen
            .onNodeWithText(name)
            .assertIsDisplayed()
        screen.onNodeWithContentDescription("Add camera").assertIsDisplayed()
        val name = screen.onNodeWithText("Sony a5100").bounds
        assertTrue(getPicked().bounds.left >= name.right, "The button isn't next to the name")
    }

    @Test
    @Config(fontScale = 2f)
    fun `large text keeps the upright card`() {
        val name = screen.onNodeWithText("Sony a5100").bounds
        assertTrue(getPicked().bounds.top >= name.bottom, "The button isn't below the name")
    }

    @Test
    fun `cameras can be moved`() {
        val first = screen.onNodeWithText("Sony a5100")
        val slot = screen.onNodeWithText("Sony a6400").bounds.top - first.bounds.top
        first.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(CARD_HOLD_MS)
        repeat(10) {
            first.performTouchInput { moveBy(Offset(0f, slot / 10)) }
            screen.mainClock.advanceTimeByFrame()
        }
        first.performTouchInput { up() }
        screen.waitForIdle()
        assertEquals(
            listOf("Sony a6400", "Sony a5100"),
            app.cameras.cameras.value.map { camera -> camera.name },
        )
    }

    @Test
    fun `the whole form fits`() {
        shadowOf(screen.activity.packageManager)
            .setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, true)
        screen.onNodeWithContentDescription("Add camera").performClick()
        for (button in listOf("Choose camera", "Enter manually")) screen
            .onNodeWithText(button)
            .assertIsDisplayed()
        tap("Enter manually")
        val name = screen.onNodeWithText("Wi-Fi name (SSID)")
        val password = screen.onNodeWithText("Password")
        assertTrue(
            password.bounds.left >= name.bounds.right,
            "The fields aren't next to each other",
        )
        for (node in listOf(name, password, screen.onNodeWithText("Save"))) node.assertIsDisplayed()
    }

    @Test
    fun `filter in the top bar, also while selecting, and save`() {
        app.library.saved += "DSC1.JPG"
        screen.runOnUiThread { model.browseAll(app.cameras.cameras.value.first()) }
        waitFor("Save remaining 2")
        val filter = screen.onNodeWithText("Not saved")
        assertTrue(
            filter.bounds.bottom <=
                64 * screen.density.density + screen.onNodeWithText("Sony a5100").bounds.top
        )
        filter.performClick()
        screen.onNodeWithContentDescription("DSC1.JPG, saved").assertDoesNotExist()
        screen.onNodeWithContentDescription("DSC2.JPG").performClick()
        screen.onNodeWithText("1 selected").assertIsDisplayed()
        // Another filter clears the selection.
        tap("All")
        screen.onNodeWithText("0 selected").assertIsDisplayed()
        screen.onNodeWithContentDescription("DSC1.JPG, saved").assertExists()
        screen.onNodeWithContentDescription("DSC2.JPG").performClick()
        tap("Save 1")
        waitFor("1 photo saved")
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
        getPicked().performClick()
        waitFor("Check password")
        val step = screen.onNodeWithText("Find the camera").bounds
        for (button in listOf("Try again", "Check password")) {
            screen.onNodeWithText(button).assertIsDisplayed()
            assertTrue(
                screen.onNodeWithText(button).bounds.left >= step.right,
                "$button is below the steps",
            )
        }
    }
}
