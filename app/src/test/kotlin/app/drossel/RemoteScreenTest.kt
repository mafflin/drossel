package app.drossel

import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.drossel.ui.text
import drossel.camera.ExposureCompensation
import drossel.camera.FakeRemote.Model
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

class RemoteScreenTest : RemoteScreenTestSetup() {
    @Test
    fun `connect again after losing the camera`() {
        startLive(Model.A6400)
        screen.runOnUiThread { app.wifi.lose() }
        waitFor("Camera disconnected")
        screen.onNodeWithText("Connect again").performClick()
        screen.waitFor { model.remote.value?.canShoot == true }
        waitFor(hasContentDescription("Take a photo"))
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun `suggests turning off Bluetooth if the connection is slow`() {
        startLive(Model.A6400)
        Settings.Global.putInt(app.contentResolver, Settings.Global.BLUETOOTH_ON, 1)
        val lost = AtomicInteger()
        fake.loses = { method, _ -> method == "getEvent" && lost.getAndIncrement() < 2 }
        waitFor("Slow? Try turning Bluetooth off")
        val tip = place(hasText("Slow? Try turning Bluetooth off"))
        shutter.assertIsEnabled().performClick()
        waitFor("Photo taken")
        assertEquals(place(hasText("Photo taken")).height, tip.height, "It should fit on one line")
    }

    @Test
    fun `reopening the app before the old screen has closed shows the live view`() {
        startLive(Model.A6400)
        screen.runOnUiThread { assertEquals(Screen.Remote, AppViewModel(app).screen.value) }
    }

    @Test
    fun `names the menu to open if the camera is in another mode`() {
        start(Model.A5100)
        fake.description = null
        screen.onNodeWithContentDescription("Remote control").performClick()
        waitFor("The camera is in another mode")
        waitFor("Smart Remote Embedded")
    }

    @Test
    fun `the help says how to open the remote control on this camera`() {
        start(Model.A5100)
        screen.onNodeWithContentDescription("Help").performClick()
        waitFor("Close Send to Smartphone first.")
        waitFor("Smart Remote Embedded")
        assertTrue(
            screen
                .onAllNodes(hasText("Ctrl w/ Smartphone", substring = true))
                .fetchSemanticsNodes()
                .isEmpty()
        )
    }

    @Test
    fun `exposure is written like on the camera`() {
        start(Model.A6400)
        val thirds = listOf(-4 to "−1⅓", -3 to "−1", -1 to "−⅓", 0 to "0", 2 to "+⅔", 15 to "+5")
        for ([step, text] in thirds) assertEquals(
            text,
            ExposureCompensation(step, -15..15, 3).text(),
        )
        assertEquals("+1½", ExposureCompensation(3, -6..6, 2).text())
    }
}
