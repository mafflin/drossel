package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import app.drossel.ui.BurstActions
import app.drossel.ui.DrosselRoot
import app.drossel.ui.ProblemActions
import app.drossel.ui.RemoteActions
import app.drossel.ui.ShootingActions
import app.drossel.ui.VideoActions
import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.RemoteTiming
import drossel.camera.SonyRemote
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Longer than a tap on the shutter. */
const val HOLD_MS = 500L

/** Until the dial has moved to its value. */
const val DIAL_MOVE_MS = 1_000L

/** A finger moves over the dial by this much at a time. */
val FINGER_STEP = Offset(x = -20f, y = 0f)
const val FINGER_STEPS = 10

private const val PICTURE_INTERVAL_MS = 20L

@RunWith(RobolectricTestRunner::class)
@Config(application = RemoteScreenTestSetup.App::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Otherwise text is much taller than on a phone.
abstract class RemoteScreenTestSetup {
    class App : DrosselApp() {
        lateinit var fake: FakeRemote
        public override val wifi =
            FakeWifi(
                remote = {
                    SonyRemote(
                        descriptions = fake.descriptions,
                        timing =
                            RemoteTiming(
                                timeout = 5.seconds,
                                retryDelay = 10.milliseconds,
                                repeatTime = 1.seconds,
                            ),
                    )
                }
            )
        override val remoteControl by lazy {
            RemoteControl(
                RemoteTimes(
                    ConnectionTimes(
                        patience = 5.seconds,
                        retryDelay = 10.milliseconds,
                        statusDelay = 50.milliseconds,
                    )
                ),
                isBluetoothOn = ::isBluetoothOn,
            )
        }
    }

    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    protected val app
        get() = screen.activity.application as App

    protected val fake
        get() = app.fake

    protected val model by lazy { screen.newViewModel() }

    /** The values from the left, or sideways from the bottom. */
    protected val inTheRow =
        listOf("White balance", "Shutter", "Aperture", "Exposure compensation", "ISO")

    /** For a screen without a camera. */
    protected val noProblemActions = ProblemActions({}, {}, {}, {})

    /** Far enough for the finger to have left the shutter. */
    protected val TouchInjectionScope.besideShutter
        get() = Offset(-width * 2f, centerY)

    protected val TouchInjectionScope.aboveShutter
        get() = Offset(centerX, -height * 2f)

    protected val shutter
        get() = screen.onNodeWithContentDescription("Take a photo")

    protected val dial
        get() = screen.onNode(isDial)

    /** Ready to be opened. */
    protected val miniature
        get() = value("Last photo") and isEnabled()

    protected val isDial = SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)

    /** One half of the switch below the shutter. */
    protected fun chosen(name: String) = value(name) and isSelected()

    protected fun start(kind: Model) {
        app.cameras.forgetAll()
        app.fake = FakeRemote(kind)
        screen.runOnUiThread {
            val code = if (kind == Model.A5100) "ILCE-5100" else "ILCE-6400"
            app.cameras.save(SavedCamera(ssidOf(code), PASSWORD))
            showApp()
        }
    }

    /** Android starts the activity again. */
    protected fun rotateTo(qualifiers: String) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        screen.activityRule.scenario.recreate()
        // Instead of the activity's own model, which has no camera.
        screen.runOnUiThread { showApp() }
        screen.waitForIdle()
    }

    protected fun startLive(kind: Model) {
        start(kind)
        connect()
    }

    protected fun connect() {
        screen.onNodeWithText("Connect").performClick()
        waitFor(hasContentDescription("Live view"))
    }

    protected fun takePhoto() {
        shutter.performClick()
        waitFor(miniature)
    }

    /** Call it before [connect]. Returns what pauses the live view. */
    protected fun sendPicturesUntilPaused(): () -> Unit {
        val isPaused = AtomicBoolean(false)
        fake.pictures.liveView = {
            while (!isPaused.get()) {
                picture(FakeRemote.picture)
                Thread.sleep(PICTURE_INTERVAL_MS)
            }
            Thread.sleep(HANG_MS)
        }
        return { isPaused.set(true) }
    }

    protected fun remoteActions(loadWhiteBalances: () -> Unit = {}) =
        RemoteActions(
            setWatched = {},
            shooting = ShootingActions({}, BurstActions({}, {}, {}), {}, {}, {}),
            video = VideoActions({}, {}, {}),
            change = {},
            loadWhiteBalances = loadWhiteBalances,
            leave = {},
        )

    @After
    fun close() {
        screen.runOnUiThread { model.leaveCamera() }
        fake.close()
    }

    protected fun waitFor(what: SemanticsMatcher) = screen.waitFor(what)

    protected fun waitFor(text: String) = waitFor(hasText(text, substring = true))

    protected fun waitForCall(method: String) = screen.waitFor { method in fake.calls }

    /** The dial has the same name, but can't be clicked. */
    protected fun value(name: String) = hasContentDescription(name) and hasClickAction()

    protected fun tapValue(name: String) {
        waitFor(value(name))
        screen.onNode(value(name)).performClick()
    }

    protected fun turnTo(index: Int) {
        dial.performSemanticsAction(SemanticsActions.SetProgress) { set ->
            check(set(index.toFloat()))
        }
    }

    protected fun waitForSetting(method: String, value: String) = screen.waitFor {
        fake.requests.any { request -> "\"$method\"" in request && "[$value]" in request }
    }

    protected fun waitUntilClosed() = screen.waitFor {
        screen.onAllNodes(isDial).fetchSemanticsNodes().isEmpty()
    }

    protected fun place(what: SemanticsMatcher) =
        screen.onNode(what).fetchSemanticsNode().boundsInRoot

    protected fun place(name: String) = place(hasContentDescription(name))

    /** Unlike assertIsDisplayed, which is happy with a part. */
    protected fun SemanticsNodeInteraction.assertIsFullyVisible() {
        val node = fetchSemanticsNode()
        assertEquals(node.size.height.toFloat(), node.boundsInRoot.height, absoluteTolerance = 1f)
        assertEquals(node.size.width.toFloat(), node.boundsInRoot.width, absoluteTolerance = 1f)
        assertTrue(node.size.height > 0)
    }

    private fun showApp() = screen.activity.setContent { DrosselRoot(model) }
}
