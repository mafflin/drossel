package app.drossel

import android.Manifest
import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.ViewModelProvider
import app.drossel.ui.DrosselRoot
import drossel.camera.CameraException
import drossel.camera.FakeCamera
import java.io.IOException
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

class TransferNotificationTest : BackgroundTestSetup() {
    @Test
    fun `the notification shows progress and offers Cancel`() {
        startSaving("1", "2")
        startService()
        val shown = assertNotNull(shown(TransferService.PROGRESS))
        assertEquals("Saving 1 of 2", shown.title)
        assertEquals("Cancel", shown.actions.single().title)
        val opened = shadowOf(shown.actions.single().actionIntent).savedIntent
        assertTrue(TransferService.asksToStop(opened))
        assertFalse(TransferService.asksToStop(shadowOf(shown.contentIntent).savedIntent))
    }

    @Test
    fun `no result is shown while the app is open`() {
        startSaving("1")
        startService()
        assertTrue(app.isVisible)
        app.mayGoOn.complete(Unit)
        screen.waitFor { shadowOf(service.get()).isStoppedBySelf }
        assertNull(shown(TransferService.RESULT))
    }

    @Test
    fun `losing the camera says what happened`() {
        startSaving("1", "2")
        startService()
        leaveApp()
        app.mayGoOn.completeExceptionally(CameraException.Unreachable(IOException()))
        screen.waitFor { shown(TransferService.RESULT) != null }
        assertEquals(
            app.getString(R.string.problem_lost_title),
            shown(TransferService.RESULT)?.title,
        )
        assertEquals("Saved: 0 of 2", shown(TransferService.RESULT)?.text)
    }

    @Test
    fun `picked photos go on too`() {
        val model = newModel()
        screen.runOnUiThread { model.connect(camera) }
        startService()
        screen.waitFor { model.fetch.value?.step == Step.SAVE }
        leaveApp()
        app.mayGoOn.complete(Unit)
        screen.waitFor { shown(TransferService.RESULT) != null }
        assertEquals("3 photos saved", shown(TransferService.RESULT)?.title)
        assertEquals(Step.DONE, app.pickedPhotos.state.value?.step)
    }

    @Test
    fun `the notification goes away if nothing is picked`() {
        app.fake.folder(FakeCamera.PICKED, emptyList())
        val model = newModel()

        screen.runOnUiThread { model.connect(camera) }
        startService()
        screen.waitFor { shadowOf(service.get()).isStoppedBySelf }

        assertTrue(shadowOf(service.get()).isForegroundStopped)
        assertNull(shown(TransferService.RESULT))
    }

    @Test
    fun `the result says why connecting failed`() {
        val failed = Connection(camera, problem = Problem.NO_ANSWER)

        val notice = app.buildResultNotice(failed, fetch = null, browse = null)

        assertEquals(app.getString(R.string.problem_no_answer_title), notice?.title)
    }

    @Test
    fun `Cancel in the notification asks first`() {
        val model = startSaving("1", "2")
        screen.runOnUiThread { screen.activity.setContent { DrosselRoot(model) } }
        screen.runOnUiThread { model.askToStop() }
        screen.onNodeWithText("Stop the transfer?").assertIsDisplayed()
        assertFalse(model.isAskedToStop.value)
        assertTrue(app.work.isTransferring.value)
    }

    @Test
    fun `the notification's Cancel reaches the app`() {
        startSaving("1")
        startService()
        val cancel =
            shadowOf(assertNotNull(shown(TransferService.PROGRESS)).actions.single().actionIntent)
                .savedIntent
        val opened = Robolectric.buildActivity(MainActivity::class.java, cancel).create()
        assertTrue(modelOf(opened.get()).isAskedToStop.value)
        opened.destroy()

        val again = Intent(cancel).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        val fromRecents = Robolectric.buildActivity(MainActivity::class.java, again).create()
        assertFalse(modelOf(fromRecents.get()).isAskedToStop.value)
        fromRecents.destroy()
    }

    @Test
    fun `asks for notifications once, when saving starts`() {
        val model = newModel()
        screen.runOnUiThread { screen.activity.setContent { DrosselRoot(model) } }
        screen.waitForIdle()
        assertNull(shadowOf(screen.activity).lastRequestedPermission)
        startSaving("1")
        screen.waitFor { shadowOf(screen.activity).lastRequestedPermission != null }
        assertContains(
            shadowOf(screen.activity).lastRequestedPermission.requestedPermissions,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        assertTrue(model.wasAskedToNotify)
        // Nobody has answered yet, and the transfer doesn't wait for it.
        app.mayGoOn.complete(Unit)
        screen.waitFor { app.library.saved.size == 1 }
    }

    /** The one that [activity] uses. */
    private fun modelOf(activity: MainActivity): AppViewModel =
        ViewModelProvider(activity, AppViewModel.Factory)[AppViewModel::class.java]
}
