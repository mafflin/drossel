package app.drossel

import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import app.drossel.ui.DrosselRoot
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

class BackgroundTest : BackgroundTestSetup() {
    @Test
    fun `a transfer goes on after closing the app, and then leaves the camera`() {
        startSaving("1", "2", "3")
        startService()
        leaveApp()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(app.wifi.links.single().isUp)
        app.mayGoOn.complete(Unit)
        screen.waitFor { !app.work.isTransferring.value }
        assertEquals(3, app.library.saved.size)
        assertFalse(app.wifi.links.single().isUp)
        screen.waitFor { shown(TransferService.RESULT) != null }
        assertEquals("3 photos saved", shown(TransferService.RESULT)?.title)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertTrue(shadowOf(service.get()).isForegroundStopped)
    }

    @Test
    fun `reopening shows the result, and saving more connects again`() {
        startSaving("1")
        leaveApp()
        app.mayGoOn.complete(Unit)
        screen.waitFor { !app.work.isTransferring.value }

        store = ViewModelStore()
        val model = newModel()
        assertEquals(Screen.Browse, model.screen.value)
        assertEquals(1, model.browse.value?.count(PhotoStatus.SAVED))
        val items = assertNotNull(model.browse.value).items
        val more = items.first { item -> item.photo.name == "DSC2.JPG" }.photo.id
        screen.runOnUiThread { model.save(setOf(more)) }
        screen.waitFor { !app.work.isTransferring.value }
        assertNull(model.browse.value?.problem)
        assertEquals(listOf("DSC1.JPG", "DSC2.JPG"), app.library.saved.toList())
        assertEquals(2, app.wifi.links.size)
    }

    @Test
    fun `reopening during a transfer stays connected`() {
        startSaving("1")
        leaveApp()
        store = ViewModelStore()
        val model = newModel()
        assertEquals(Screen.Browse, model.screen.value)
        app.mayGoOn.complete(Unit)
        screen.waitFor { !app.work.isTransferring.value }
        assertTrue(app.wifi.links.single().isUp)
    }

    @Test
    fun `closing the app without a transfer leaves the camera`() {
        val model = newModel()
        screen.runOnUiThread { model.browseAll(camera) }
        screen.waitFor { model.browse.value?.step == Step.DONE }
        leaveApp()
        screen.waitFor { app.browsePhotos.state.value == null }
        assertFalse(app.wifi.links.single().isUp)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun `an old screen that closes late changes nothing`() {
        startSaving("1")
        val old = store
        store = ViewModelStore()
        val model = newModel()
        screen.runOnUiThread { old.clear() }
        app.mayGoOn.complete(Unit)
        screen.waitFor { !app.work.isTransferring.value }
        assertTrue(app.wifi.links.single().isUp)

        // The same without a transfer.
        val current = store
        store = ViewModelStore()
        newModel()
        screen.runOnUiThread { current.clear() }
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(model.browse.value)
        assertTrue(app.wifi.links.single().isUp)

        screen.runOnUiThread { store.clear() }
        screen.waitFor { app.browsePhotos.state.value == null }
        assertFalse(app.wifi.links.single().isUp)
    }

    @Test
    fun `the app stays visible when a new screen starts before the old one stops`() {
        val second = Robolectric.buildActivity(MainActivity::class.java).create().start()
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertTrue(app.isVisible)
        second.stop().destroy()
        assertFalse(app.isVisible)
    }

    @Test
    fun `disconnecting is only offered while connected`() {
        val before = startSaving("1")
        app.mayGoOn.complete(Unit)
        screen.waitFor { !app.work.isTransferring.value }
        screen.runOnUiThread { screen.activity.setContent { DrosselRoot(before) } }
        screen.onNodeWithContentDescription("Disconnect").assertIsEnabled()

        screen.runOnUiThread { app.browsePhotos.disconnect() }
        screen.onNodeWithText("1 photo saved").assertIsDisplayed()
        screen.onNodeWithContentDescription("Disconnect").assertIsNotEnabled()
    }

    @Test
    fun `two transfers in a row`() {
        val model = startSaving("1")
        startService()
        app.mayGoOn.complete(Unit)
        screen.waitFor { !app.work.isTransferring.value }
        app.mayGoOn = CompletableDeferred()
        screen.runOnUiThread { model.save(setOf("2")) }
        service.startCommand(0, 2)
        assertEquals("Saving 1 of 1", shown(TransferService.PROGRESS)?.title)
        leaveApp()
        app.mayGoOn.complete(Unit)
        screen.waitFor { shown(TransferService.RESULT) != null }
        assertEquals("1 photo saved", shown(TransferService.RESULT)?.title)
        assertEquals(listOf("DSC1.JPG", "DSC2.JPG"), app.library.saved.toList())
    }

    @Test
    fun `closing the app while cancelling leaves the camera`() {
        val model = startSaving("1")
        screen.runOnUiThread {
            model.cancelTransfer()
            store.clear()
        }
        screen.waitFor { !app.work.isBusy }
        assertFalse(app.wifi.links.single().isUp)
        assertEquals(emptyList(), app.library.saved.toList())
    }

    @Test
    fun `a service that starts late stops again`() {
        startSaving("1")
        app.mayGoOn.complete(Unit)
        screen.waitFor { !app.work.isTransferring.value }
        startService()
        screen.waitFor { shadowOf(service.get()).isStoppedBySelf }
    }
}
