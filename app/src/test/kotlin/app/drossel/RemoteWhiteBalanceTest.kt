package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.drossel.ui.ProblemActions
import app.drossel.ui.RemoteActions
import app.drossel.ui.RemoteScreen
import app.drossel.ui.ShootingActions
import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class RemoteWhiteBalanceTest : RemoteScreenTestSetup() {
    @Test
    fun `white balance, aperture, shutter speed and ISO are only text if the camera can't change them`() {
        startLive(Model.A5100)
        val shown =
            listOf(
                "White balance" to "Auto",
                "Shutter" to "1/30",
                "Aperture" to "F2",
                "ISO" to "Auto",
            )
        for ([name, reading] in shown) {
            waitFor(hasContentDescription(name) and hasStateDescription(reading))
            screen.onNode(value(name)).assertDoesNotExist()
        }
    }

    @Test
    fun `change the white balance`() {
        startLive(Model.A6400)
        tapValue("White balance")
        waitFor(isDial)
        turnTo(5)
        waitForSetting("setWhiteBalance", "\"Fluorescent: Warm White (-1)\",false,-1")
        waitFor(isDial and hasStateDescription("Fluorescent: Warm White"))
        waitFor("Fluor −1")
        tapValue("White balance")
        waitUntilClosed()
    }

    @Test
    fun `the white balances load each time the dial opens`() {
        startLive(Model.A6400)
        for (times in 1..2) {
            tapValue("White balance")
            waitFor(isDial)
            screen.waitFor {
                fake.calls.count { call -> call == "getAvailableWhiteBalance" } == times
            }
            tapValue("White balance")
            waitUntilClosed()
        }
    }

    @Test
    fun `the white balance closes when the camera no longer offers it`() {
        startLive(Model.A6400)
        tapValue("White balance")
        waitFor(isDial)
        fake.status = fake.status.replace("\"setWhiteBalance\",", "")
        waitUntilClosed()
        waitFor(hasContentDescription("White balance") and hasStateDescription("Auto"))
        screen.onNode(value("White balance")).assertDoesNotExist()
    }

    @Test
    fun `the white balance closes when the camera is gone`() {
        startLive(Model.A6400)
        tapValue("White balance")
        waitFor(isDial)
        screen.runOnUiThread { app.wifi.lose() }
        waitFor("Camera disconnected")
        waitUntilClosed()
        screen.onNodeWithText("Connect again").performClick()
        screen.waitFor { model.remote.value?.canShoot == true }
        tapValue("White balance")
        waitFor(isDial)
    }

    @Test
    fun `an open white balance loads again when Android restores the screen`() {
        startLive(Model.A6400)
        // Like after Android has closed the app: the dial is remembered, its values aren't.
        val remote = checkNotNull(model.remote.value).copy(whiteBalances = null)
        var loads = 0
        val actions =
            RemoteActions(
                setWatched = {},
                shooting = ShootingActions({}, {}, {}, {}, {}),
                change = {},
                loadWhiteBalances = { loads++ },
                leave = {},
            )
        val problems = ProblemActions({}, {}, {}, {})
        var saved by mutableStateOf(SaveableStateRegistry(null) { true })
        var isShown by mutableStateOf(true)
        screen.runOnUiThread {
            screen.activity.setContent {
                CompositionLocalProvider(LocalSaveableStateRegistry provides saved) {
                    if (isShown) RemoteScreen(remote, MutableStateFlow(null), problems, actions)
                }
            }
        }
        tapValue("White balance")
        screen.waitForIdle()
        assertEquals(1, loads)
        val values = saved.performSave()
        isShown = false
        screen.waitForIdle()
        saved = SaveableStateRegistry(values) { true }
        isShown = true
        screen.waitForIdle()
        assertEquals(2, loads)
    }

    @Test
    fun `shows a white balance that can only be chosen on the camera`() {
        startLive(Model.A6400)
        fake.status = fake.status.replace("\"Auto WB\"", "\"Custom 1\"")
        waitFor(value("White balance") and hasStateDescription("Custom 1"))
        waitFor("Cust. 1")
        tapValue("White balance")
        waitFor(isDial and hasStateDescription("Custom 1"))
        turnTo(1)
        waitForSetting("setWhiteBalance", "\"Daylight\",false,-1")
    }

    @Test
    fun `the white balance closes if the camera won't say what there is, and can be tried again`() {
        startLive(Model.A6400)
        fake.answers["getAvailableWhiteBalance"] = {
            FakeRemote.error(1, "Not Available Now")
        }
        tapValue("White balance")
        screen.waitFor { model.remote.value?.whiteBalances?.isEmpty() == true }
        screen.waitForIdle()
        fake.answers -= "getAvailableWhiteBalance"
        tapValue("White balance") // It would only close, if it was still open.
        waitFor(isDial)
    }
}
