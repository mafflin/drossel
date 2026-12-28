package app.drossel

import android.app.Notification
import android.app.NotificationManager
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import drossel.camera.FakeCamera
import drossel.camera.FakeCamera.Reply
import drossel.camera.SonyCamera
import java.net.HttpURLConnection.HTTP_OK
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = BackgroundTestSetup.App::class)
abstract class BackgroundTestSetup {
    class App : DrosselApp() {
        val fake = FakeCamera()

        /** Saving waits for this. */
        var mayGoOn = CompletableDeferred<Unit>()
        public override val wifi =
            FakeWifi({ SonyCamera(address = fake.address, timeout = 5.seconds) })
        public override val library = MemoryLibrary { mayGoOn.await() }
    }

    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    protected val app
        get() = screen.activity.application as App

    protected val notifications
        get() = app.getSystemService(NotificationManager::class.java)

    protected val camera = SavedCamera(A5100_SSID, PASSWORD)
    protected var store = ViewModelStore()
    protected val service: ServiceController<TransferService> by lazy {
        Robolectric.buildService(TransferService::class.java)
    }

    protected fun newModel() =
        ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[
            AppViewModel::class.java]

    @Before
    fun fill() {
        // Its own model would count as an open app. The tests use newModel().
        screen.runOnUiThread { screen.activity.viewModelStore.clear() }
        val photos =
            (1..3).map { number ->
                app.fake.photo("$number", "DSC$number.JPG", date = "2020-01-0${number}T12:00:00")
            }
        app.fake.describeA5100()
        app.fake.folder(FakeCamera.WHOLE_CARD, photos)
        app.fake.folder(FakeCamera.PICKED, photos)
        for (number in 1..3) app.fake.photos["ORG_DSC$number.JPG"] = {
            Reply(HTTP_OK, ByteArray(PHOTO_BYTES))
        }
    }

    @After
    fun close() {
        app.mayGoOn.complete(Unit)
        screen.runOnUiThread { newModel().leaveCamera() }
        app.fake.close()
    }

    /** Lists the photos and starts saving the ones given. */
    protected fun startSaving(vararg ids: String): AppViewModel {
        val model = newModel()
        screen.runOnUiThread { model.browseAll(camera) }
        screen.waitFor { model.browse.value?.step == Step.DONE && !app.work.isBusy }
        screen.runOnUiThread { model.save(ids.toSet()) }
        return model
    }

    /** Robolectric only takes note of started services, so this does what Android would. */
    protected fun startService() {
        assertEquals(
            TransferService::class.java.name,
            shadowOf(app).nextStartedService?.component?.className,
        )
        service.create().startCommand(0, 1)
    }

    protected fun leaveApp() {
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        screen.runOnUiThread { store.clear() }
    }

    protected fun shown(id: Int): Notification? = shadowOf(notifications).getNotification(id)

    protected val Notification.title
        get() = extras.getString(Notification.EXTRA_TITLE)

    protected val Notification.text
        get() = extras.getString(Notification.EXTRA_TEXT)
}
