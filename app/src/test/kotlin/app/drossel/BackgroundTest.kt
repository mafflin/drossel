package app.drossel

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.drossel.ui.DrosselRoot
import drossel.camera.CameraException
import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import drossel.camera.Photo
import drossel.camera.PhotoFile
import drossel.camera.SonyCamera
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/** Transfers that go on while nobody is looking at the app. */
@RunWith(RobolectricTestRunner::class)
@Config(application = BackgroundTest.App::class)
class BackgroundTest {
    class App : DrosselApp() {
        val fake = FakeCamera()
        val saved = CopyOnWriteArrayList<String>()
        val links = mutableListOf<CameraLink>()

        /** Saving waits for this. */
        var mayGoOn = CompletableDeferred<Unit>()
        private val wifi = CameraWifi {
            object : CameraLink {
                override val camera = SonyCamera(address = fake.address, timeout = 5.seconds)
                override val remote get() = error("Not used here")
                override var isUp = true
                override fun close() {
                    isUp = false
                }
            }.also { links += it }
        }
        private val library = object : PhotoLibrary {
            override suspend fun isSaved(camera: SavedCamera, photo: Photo) = photo.name in saved
            override suspend fun save(
                camera: SavedCamera,
                photo: Photo,
                file: PhotoFile,
                write: suspend (open: () -> OutputStream) -> Unit,
            ) {
                mayGoOn.await()
                write { ByteArrayOutputStream() }
                saved += photo.name
            }
        }
        override val pickedPhotos by lazy { PickedPhotos(wifi, library) }
        override val browsePhotos by lazy { BrowsePhotos(wifi, library) }
    }

    @get:Rule
    val screen = createAndroidComposeRule<MainActivity>()

    private val app get() = screen.activity.application as App
    private val notifications get() = app.getSystemService(NotificationManager::class.java)
    private val camera = SavedCamera("DIRECT-xxE0:ILCE-5100", "12345678")
    private var store = ViewModelStore()
    private val service: ServiceController<TransferService> by lazy { Robolectric.buildService(TransferService::class.java) }

    private fun newModel() = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[AppViewModel::class.java]

    @Before
    fun fill() {
        // Its own model would count as an open app. The tests use another one, see newModel().
        screen.runOnUiThread { screen.activity.viewModelStore.clear() }
        val photos = (1..3).map { app.fake.photo("$it", "DSC$it.JPG", date = "2020-01-0${it}T12:00:00") }
        app.fake.folder("PhotoRoot", photos)
        app.fake.folder("PushRoot", photos)
        for (i in 1..3) app.fake.photos["ORG_DSC$i.JPG"] = { Reply(200, ByteArray(1000)) }
    }

    @After
    fun close() {
        app.mayGoOn.complete(Unit)
        screen.runOnUiThread { newModel().leaveCamera() }
        app.fake.close()
    }

    private fun waitFor(condition: () -> Boolean) = screen.waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    /** Lists the photos and starts saving the ones given. */
    private fun startSaving(vararg ids: String): AppViewModel {
        val model = newModel()
        screen.runOnUiThread { model.browseAll(camera) }
        waitFor { model.browse.value?.step == Step.DONE && !app.work.isBusy }
        screen.runOnUiThread { model.save(ids.toSet()) }
        return model
    }

    /** Robolectric only takes note of started services, so this does what Android would. */
    private fun startService() {
        assertEquals(TransferService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
        service.create().startCommand(0, 1)
    }

    private fun leaveApp() {
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        screen.runOnUiThread { store.clear() }
    }

    private fun shown(id: Int): Notification? = shadowOf(notifications).getNotification(id)
    private val Notification.title get() = extras.getString(Notification.EXTRA_TITLE)
    private val Notification.text get() = extras.getString(Notification.EXTRA_TEXT)

    @Test
    fun `a transfer goes on after closing the app, and then leaves the camera`() {
        startSaving("1", "2", "3")
        startService()
        leaveApp()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(app.links.single().isUp)
        app.mayGoOn.complete(Unit)
        waitFor { !app.work.isTransferring.value }
        assertEquals(3, app.saved.size)
        assertFalse(app.links.single().isUp)
        waitFor { shown(TransferService.RESULT) != null }
        assertEquals("3 photos saved", shown(TransferService.RESULT)?.title)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertTrue(shadowOf(service.get()).isForegroundStopped)
    }

    @Test
    fun `reopening shows the result, and saving more connects again`() {
        startSaving("1")
        leaveApp()
        app.mayGoOn.complete(Unit)
        waitFor { !app.work.isTransferring.value }

        store = ViewModelStore()
        val model = newModel()
        assertEquals(Screen.Browse, model.screen.value)
        assertEquals(1, model.browse.value?.count(PhotoStatus.SAVED))
        val more = assertNotNull(model.browse.value).items.first { it.photo.name == "DSC2.JPG" }.photo.id
        screen.runOnUiThread { model.save(setOf(more)) }
        waitFor { !app.work.isTransferring.value }
        assertNull(model.browse.value?.problem)
        assertEquals(listOf("DSC1.JPG", "DSC2.JPG"), app.saved.toList())
        assertEquals(2, app.links.size)
    }

    @Test
    fun `reopening during a transfer stays connected`() {
        startSaving("1")
        leaveApp()
        store = ViewModelStore()
        val model = newModel()
        assertEquals(Screen.Browse, model.screen.value)
        app.mayGoOn.complete(Unit)
        waitFor { !app.work.isTransferring.value }
        assertTrue(app.links.single().isUp)
    }

    @Test
    fun `closing the app without a transfer leaves the camera`() {
        val model = newModel()
        screen.runOnUiThread { model.browseAll(camera) }
        waitFor { model.browse.value?.step == Step.DONE }
        leaveApp()
        waitFor { app.browsePhotos.state.value == null }
        assertFalse(app.links.single().isUp)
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
        waitFor { !app.work.isTransferring.value }
        assertTrue(app.links.single().isUp)

        // The same without a transfer.
        val current = store
        store = ViewModelStore()
        newModel()
        screen.runOnUiThread { current.clear() }
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(model.browse.value)
        assertTrue(app.links.single().isUp)

        screen.runOnUiThread { store.clear() }
        waitFor { app.browsePhotos.state.value == null }
        assertFalse(app.links.single().isUp)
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
    fun `Finish on camera is only offered while connected`() {
        val before = startSaving("1")
        app.mayGoOn.complete(Unit)
        waitFor { !app.work.isTransferring.value }
        screen.runOnUiThread { screen.activity.setContent { DrosselRoot(before) } }
        screen.onNodeWithContentDescription("Finish on camera").assertIsEnabled()
        screen.onNodeWithText("Finish on camera").assertExists()

        screen.runOnUiThread { app.browsePhotos.disconnect() }
        screen.onNodeWithText("1 photo saved").assertIsDisplayed()
        screen.onNodeWithContentDescription("Finish on camera").assertIsNotEnabled()
        screen.onNodeWithText("Finish on camera").assertDoesNotExist()
    }

    @Test
    fun `two transfers in a row`() {
        val model = startSaving("1")
        startService()
        app.mayGoOn.complete(Unit)
        waitFor { !app.work.isTransferring.value }
        app.mayGoOn = CompletableDeferred()
        screen.runOnUiThread { model.save(setOf("2")) }
        service.startCommand(0, 2)
        assertEquals("Saving 1 of 1", shown(TransferService.PROGRESS)?.title)
        leaveApp()
        app.mayGoOn.complete(Unit)
        waitFor { shown(TransferService.RESULT) != null }
        assertEquals("1 photo saved", shown(TransferService.RESULT)?.title)
        assertEquals(listOf("DSC1.JPG", "DSC2.JPG"), app.saved.toList())
    }

    @Test
    fun `closing the app while cancelling leaves the camera`() {
        val model = startSaving("1")
        screen.runOnUiThread {
            model.cancelTransfer()
            store.clear()
        }
        waitFor { !app.work.isBusy }
        assertFalse(app.links.single().isUp)
        assertEquals(emptyList(), app.saved.toList())
    }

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
        waitFor { shadowOf(service.get()).isStoppedBySelf }
        assertNull(shown(TransferService.RESULT))
    }

    @Test
    fun `losing the camera says what happened`() {
        startSaving("1", "2")
        startService()
        leaveApp()
        app.mayGoOn.completeExceptionally(CameraException.Unreachable(IOException()))
        waitFor { shown(TransferService.RESULT) != null }
        assertEquals(app.getString(R.string.problem_lost_title), shown(TransferService.RESULT)?.title)
        assertEquals("Saved: 0 of 2", shown(TransferService.RESULT)?.text)
    }

    @Test
    fun `picked photos go on too`() {
        val model = newModel()
        screen.runOnUiThread { model.getPicked(camera) }
        startService()
        waitFor { model.fetch.value?.step == Step.SAVE }
        leaveApp()
        app.mayGoOn.complete(Unit)
        waitFor { shown(TransferService.RESULT) != null }
        assertEquals("3 photos saved", shown(TransferService.RESULT)?.title)
        assertEquals(Step.DONE, app.pickedPhotos.state.value?.step)
    }

    @Test
    fun `a service that starts late stops again`() {
        startSaving("1")
        app.mayGoOn.complete(Unit)
        waitFor { !app.work.isTransferring.value }
        startService()
        waitFor { shadowOf(service.get()).isStoppedBySelf }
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
        val cancel = shadowOf(assertNotNull(shown(TransferService.PROGRESS)).actions.single().actionIntent).savedIntent
        val opened = Robolectric.buildActivity(MainActivity::class.java, cancel).create()
        assertTrue(ViewModelProvider(opened.get())[AppViewModel::class.java].isAskedToStop.value)
        opened.destroy()

        val again = Intent(cancel).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        val fromRecents = Robolectric.buildActivity(MainActivity::class.java, again).create()
        assertFalse(ViewModelProvider(fromRecents.get())[AppViewModel::class.java].isAskedToStop.value)
        fromRecents.destroy()
    }

    @Test
    fun `asks for notifications once, when saving starts`() {
        val model = newModel()
        screen.runOnUiThread { screen.activity.setContent { DrosselRoot(model) } }
        screen.waitForIdle()
        assertNull(shadowOf(screen.activity).lastRequestedPermission)
        startSaving("1")
        waitFor { shadowOf(screen.activity).lastRequestedPermission != null }
        assertContains(shadowOf(screen.activity).lastRequestedPermission.requestedPermissions, Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(model.shouldAskToNotify())
        // Nobody has answered yet, and the transfer doesn't wait for it.
        app.mayGoOn.complete(Unit)
        waitFor { app.saved.size == 1 }
    }
}
