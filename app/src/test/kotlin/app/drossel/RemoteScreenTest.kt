package app.drossel

import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.drossel.ui.RemoteScreen
import drossel.camera.FakeRemote.Model
import drossel.camera.SonyFunction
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
    @Config(qualifiers = SMALL_PHONE)
    fun `suggests turning off Bluetooth if the connection is slow`() {
        startLive(Model.A6400)
        Settings.Global.putInt(app.contentResolver, Settings.Global.BLUETOOTH_ON, 1)
        val lost = AtomicInteger()
        fake.loses = { method, _ ->
            method == SonyFunction.GET_STATUS && lost.getAndIncrement() < 2
        }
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
        val camera = SavedCamera(A5100_SSID, PASSWORD)
        val remote = Remote(camera, problem = Problem.WRONG_MODE)
        screen.runOnUiThread {
            screen.activity.setContent {
                RemoteScreen(remote, model.livePicture, noProblemActions, remoteActions())
            }
        }
        waitFor("The camera is in another mode")
        waitFor("1. Press MENU, then open Application")
        waitFor("2. Open Application List")
        waitFor("3. Start Smart Remote Embedded")
    }

    @Test
    fun `the help says how to open the remote control on this camera`() {
        start(Model.A5100)
        screen.onNodeWithContentDescription("Help").performClick()
        waitFor("close Send to Smartphone first")
        waitFor("Smart Remote Embedded")
        assertTrue(
            screen
                .onAllNodes(hasText("Ctrl w/ Smartphone", substring = true))
                .fetchSemanticsNodes()
                .isEmpty()
        )
    }
}
