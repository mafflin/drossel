package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import app.drossel.ui.RemoteScreen
import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.SonyFunction
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class RemoteVideoScreenTest : RemoteScreenTestSetup() {
    private val photoButton = value("Shooting") and hasStateDescription("Photo")
    private val videoButton = value("Shooting") and hasStateDescription("Video")

    @Test
    fun `says that it's switching`() {
        startLive(Model.A5100)
        waitFor(photoButton)
        fake.video.isSlow = true // Otherwise it may be done before the test looks.

        tapValue("Shooting")

        waitFor("Switching to video…")
    }

    @Test
    fun `the a5100 switches between photos and videos`() {
        startVideoMode()
        screen.onNodeWithContentDescription("Record a video").assertIsEnabled()
        screen.onNodeWithContentDescription("Self-timer").assertDoesNotExist()
        tapValue("Shooting")
        waitFor(photoButton)
        waitFor(value("Self-timer"))
        shutter.assertExists()
    }

    @Test
    fun `tap to record and tap to stop`() {
        startVideoMode()
        startRecording()
        waitFor(hasContentDescription("Recording") and hasStateDescription("0:01"))
        assertTrue(fake.video.isRecording)
        screen.onNodeWithContentDescription("Stop recording").performClick()
        waitFor("Video saved")
        waitFor(hasContentDescription("Record a video"))
        assertFalse(fake.video.isRecording)
        assertFalse(SonyFunction.TAKE_PHOTO in fake.calls)
    }

    @Test
    fun `can't switch to photos while recording`() {
        startVideoMode()
        screen.onNode(videoButton).assertIsEnabled()
        startRecording()
        screen.onNode(videoButton).assertIsNotEnabled()
        screen.onNode(value("Exposure compensation")).assertIsEnabled()
    }

    @Test
    fun `the a6400 shows video instead of bursts while its dial is on it`() {
        startLive(Model.A6400)
        waitFor(value("Shooting") and hasStateDescription("Single"))
        fake.video.turnDial(toVideo = true)
        waitFor(hasContentDescription("Shooting") and hasStateDescription("Video"))
        // Only the camera can change it.
        screen.waitFor { screen.onAllNodes(videoButton).fetchSemanticsNodes().isEmpty() }
        screen.onNodeWithContentDescription("Shooting").assertIsDisplayed()
        screen.onNodeWithContentDescription("Self-timer").assertDoesNotExist()
        fake.video.turnDial(toVideo = false)
        waitFor(value("Shooting") and hasStateDescription("Single"))
    }

    @Test
    fun `holding the shutter doesn't focus for videos`() {
        startWithDialOnVideo()
        val record = screen.onNodeWithContentDescription("Record a video")
        record.performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(HOLD_MS)
        record.performTouchInput { up() }
        waitForCall(SonyFunction.START_VIDEO)
        assertFalse(SonyFunction.HOLD_FOCUS in fake.calls)
    }

    @Test
    fun `offers the settings that the camera offers while recording`() {
        startWithDialOnVideo()
        waitFor(value("White balance"))
        startRecording()
        screen.waitFor {
            screen.onAllNodes(value("White balance")).fetchSemanticsNodes().isEmpty()
        }
        screen.onNodeWithContentDescription("White balance").assertIsDisplayed()
        screen.onNode(value("ISO")).assertIsEnabled()
        screen.onNode(value("Exposure compensation")).assertIsEnabled()
    }

    @Test
    fun `says if the recording doesn't start`() {
        startVideoMode()
        fake.answers[SonyFunction.START_VIDEO] = { FakeRemote.DECLINED }
        screen.onNodeWithContentDescription("Record a video").performClick()
        waitFor("The camera didn't start recording")
        screen.onNodeWithContentDescription("Record a video").assertExists()
    }

    @Test
    fun `asks before leaving and goes on recording`() {
        startVideoMode()
        startRecording()
        askToLeave()
        screen.onNodeWithText("Keep recording").performClick()
        screen.onNodeWithText("Stop recording?").assertDoesNotExist()
        assertFalse(SonyFunction.STOP_VIDEO in fake.calls)
        assertTrue(fake.video.isRecording)
    }

    @Test
    fun `stops the recording before leaving`() {
        startVideoMode()
        startRecording()
        askToLeave()
        screen.onNodeWithText("Stop").performClick()
        waitFor("Connect")
        assertFalse(fake.video.isRecording)
        assertNull(model.remote.value)
    }

    @Test
    fun `the button for leaving asks too`() {
        startVideoMode()
        startRecording()
        screen.onNodeWithContentDescription("Leave").performClick()
        waitFor("The video so far is saved on the camera's card.")
    }

    @Test
    fun `leaves without a question if nothing is recorded`() {
        startVideoMode()
        screen.back()
        waitFor("Connect")
    }

    @Test
    fun `finds the recording again after a lost connection`() {
        startVideoMode()
        startRecording()
        screen.runOnUiThread { app.wifi.lose() }
        waitFor("It may still be recording.")
        screen.onNodeWithText("Connect again").performClick()
        waitFor(hasContentDescription("Stop recording"))
        waitFor(hasContentDescription("Recording"))
        // The a5100 doesn't say for how long.
        assertNull(model.remote.value?.recordingSince)
        screen.onNodeWithText("Recording", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `a screen reader can record too`() {
        startVideoMode()
        screen
            .onNodeWithContentDescription("Record a video")
            .performSemanticsAction(SemanticsActions.OnClick)
        waitFor(hasContentDescription("Stop recording"))
        assertEquals(1, fake.calls.count { call -> call == SonyFunction.START_VIDEO })
    }

    @Test
    fun `an unanswered question doesn't come back after a lost connection`() {
        startWithDialOnVideo()
        startRecording()
        askToLeave()
        screen.runOnUiThread { app.wifi.lose() }
        waitFor("Camera disconnected")
        screen.onNodeWithText("Connect again").performClick()
        waitFor(hasContentDescription("Stop recording"))
        screen.onNodeWithText("Stop recording?").assertDoesNotExist()
    }

    @Test
    fun `the question survives turning the phone`() {
        startVideoMode()
        startRecording()
        val remote = checkNotNull(model.remote.value)
        var saved by mutableStateOf(SaveableStateRegistry(null) { true })
        var isShown by mutableStateOf(true)
        screen.runOnUiThread {
            screen.activity.setContent {
                CompositionLocalProvider(LocalSaveableStateRegistry provides saved) {
                    if (isShown) {
                        RemoteScreen(remote, model.livePicture, noProblemActions, remoteActions())
                    }
                }
            }
        }
        waitFor(hasContentDescription("Leave"))
        screen.onNodeWithContentDescription("Leave").performClick()
        waitFor("Stop recording?")
        val values = saved.performSave()
        isShown = false
        screen.waitForIdle()
        screen.onNodeWithText("Stop recording?").assertDoesNotExist()
        saved = SaveableStateRegistry(values) { true }
        isShown = true
        waitFor("Stop recording?")
    }

    @Test
    fun `asks before leaving a recording camera while still connecting`() {
        start(Model.A6400)
        fake.video.turnDial(toVideo = true)
        fake.video.startOnCamera()
        fake.liveView = { Thread.sleep(HANG_MS) }
        screen.onNodeWithText("Connect").performClick()
        screen.waitFor { model.remote.value?.isRecording == true }
        assertEquals(false, model.remote.value?.isLive)
        screen.onNodeWithContentDescription("Back").performClick()
        waitFor("Stop recording?")
    }

    @Test
    fun `stops a recording instead of taking a photo while set to photos`() {
        startLive(Model.A6400)
        waitFor(hasContentDescription("Take a photo"))
        fake.video.startOnCamera()
        waitFor(hasContentDescription("Stop recording"))
        screen.onNodeWithContentDescription("Stop recording").performClick()
        waitForCall(SonyFunction.STOP_VIDEO)
        assertFalse(SonyFunction.TAKE_PHOTO in fake.calls)
    }

    @Test
    fun `still shows the recording while the live view pauses`() {
        start(Model.A6400)
        val pauseLiveView = sendPicturesUntilPaused()
        connect()
        turnDialToVideo()

        startRecording()
        pauseLiveView()
        // By then, the app would say that it's waiting.
        waitFor(hasContentDescription("Recording") and hasStateDescription("0:02"))

        screen.onNodeWithText("Waiting for picture…").assertDoesNotExist()
    }

    private fun startVideoMode() {
        startLive(Model.A5100)
        waitFor(photoButton)
        tapValue("Shooting")
        waitFor(videoButton)
        waitUntilReady()
    }

    /** Like [startVideoMode], but with the dial on the camera. */
    private fun startWithDialOnVideo() {
        startLive(Model.A6400)
        turnDialToVideo()
    }

    private fun turnDialToVideo() {
        fake.video.turnDial(toVideo = true)
        waitFor(hasContentDescription("Record a video"))
    }

    private fun startRecording() {
        screen.onNodeWithContentDescription("Record a video").performClick()
        waitFor(hasContentDescription("Stop recording"))
        waitUntilReady()
    }

    private fun waitUntilReady() = screen.waitFor { model.remote.value?.canShoot == true }

    private fun askToLeave() {
        screen.back()
        waitFor("Stop recording?")
        assertNotNull(model.remote.value)
    }
}
