package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.drossel.ui.CameraSteps
import drossel.camera.CameraMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CameraStepsTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    @Test
    fun `picking photos under Wireless`() =
        assertSteps(
            "ILCE-5100",
            CameraMode.PICK,
            "Press MENU, then open Wireless",
            "Choose Send to Smartphone",
            "Choose Select on This Device and pick your photos",
        )

    @Test
    fun `picking photos in a submenu of Network`() =
        assertSteps(
            "ILCE-6400",
            CameraMode.PICK,
            "Press MENU, then open Network",
            "Open Send to Smartphone Func.",
            "Choose Send to Smartphone",
            "Choose Select on This Device and pick your photos",
        )

    @Test
    fun `browsing right under Network`() =
        assertSteps(
            "ILCE-9",
            CameraMode.BROWSE,
            "Press MENU, then open Network",
            "Choose Send to Smartphone",
            "Choose Select on Smartphone",
        )

    @Test
    fun `browsing on a model with unknown menus`() =
        assertSteps(
            "ILCE-7M4",
            CameraMode.BROWSE,
            "Press MENU, then open Network or Wireless",
            "Choose Send to Smartphone",
            "Choose Select on Smartphone",
        )

    @Test
    fun `remote control under Application`() =
        assertSteps(
            "ILCE-5100",
            CameraMode.REMOTE,
            "Press MENU, then open Application",
            "Open Application List",
            "Start Smart Remote Embedded",
        )

    @Test
    fun `remote control under Wireless`() =
        assertSteps(
            "ILCA-77M2",
            CameraMode.REMOTE,
            "Press MENU, then open Wireless",
            "Choose Ctrl w/ Smartphone",
        )

    @Test
    fun `remote control of the a99 II`() =
        assertSteps(
            "ILCA-99M2",
            CameraMode.REMOTE,
            "Press MENU, then open Wireless",
            "Set Ctrl w/ Smartphone to On",
            "Open Connection Info.",
        )

    @Test
    fun `remote control under Network`() =
        assertSteps(
            "ILCE-6400",
            CameraMode.REMOTE,
            "Press MENU, then open Network",
            "Set Ctrl w/ Smartphone to On",
            "Open Connection",
        )

    @Test
    fun `remote control of the a9`() =
        assertSteps(
            "ILCE-9",
            CameraMode.REMOTE,
            "Press MENU, then open Network",
            "Set Ctrl w/ Smartphone to On",
            "Open Connection Info.",
        )

    @Test
    fun `remote control of the RX0`() =
        assertSteps(
            "DSC-RX0",
            CameraMode.REMOTE,
            "Press MENU, then open Network",
            "Set Ctrl w/ Smartphone to On",
            "Set Connection Type to Single",
            "Open Connection Info.",
        )

    @Test
    fun `remote control on a model with unknown menus`() =
        assertSteps(
            "ILCE-7M4",
            CameraMode.REMOTE,
            "Press MENU, then open Network, Wireless or Application",
            "Open the camera's own remote control",
        )

    private fun assertSteps(code: String, mode: CameraMode, vararg steps: String) {
        screen.runOnUiThread {
            screen.activity.setContent { CameraSteps(CameraModel(code), mode) }
        }
        screen.waitForIdle()
        steps.forEachIndexed { index, step ->
            screen.onNodeWithText("${index + 1}. $step").assertExists()
        }
        val numberAfterLast = "${steps.size + 1}. "
        screen.onNode(hasText(numberAfterLast, substring = true)).assertDoesNotExist()
    }
}
