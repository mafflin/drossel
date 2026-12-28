package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import app.drossel.ui.DrosselRoot
import app.drossel.ui.ProblemActions
import app.drossel.ui.RemoteActions
import app.drossel.ui.ShootingActions
import app.drossel.ui.VideoActions
import app.drossel.ui.text
import drossel.camera.FakeRemote
import drossel.camera.FakeRemote.Model
import drossel.camera.RemoteTiming
import drossel.camera.SonyRemote
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Longer than a tap on the shutter. */
const val HOLD_MS = 500L

/** Until the dial has moved to its value. */
const val DIAL_MOVE_MS = 1_000L

/** A finger moves over the dial by this much at a time. */
val FINGER_STEP = Offset(x = -20f, y = 0f)
const val FINGER_STEPS = 10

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

    protected fun start(kind: Model) {
        app.cameras.forgetAll()
        app.fake = FakeRemote(kind)
        screen.runOnUiThread {
            val code = if (kind == Model.A5100) "ILCE-5100" else "ILCE-6400"
            app.cameras.save(SavedCamera(ssidOf(code), PASSWORD))
            screen.activity.setContent { DrosselRoot(model) }
        }
    }

    protected fun startLive(kind: Model) {
        start(kind)
        screen.onNodeWithText("Connect").performClick()
        waitFor(hasContentDescription("Live view"))
    }

    /** For a screen without a camera. */
    protected val noProblemActions = ProblemActions({}, {}, {}, {})

    protected fun remoteActions(loadWhiteBalances: () -> Unit = {}) =
        RemoteActions(
            setWatched = {},
            shooting = ShootingActions({}, {}, {}, {}, {}),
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

    protected fun waitFor(what: SemanticsMatcher) = screen.waitFor {
        screen.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()
    }

    protected fun waitFor(text: String) = waitFor(hasText(text, substring = true))

    protected fun waitForCall(method: String) = screen.waitFor { method in fake.calls }

    /** Far enough for the finger to have left the shutter. */
    protected val TouchInjectionScope.besideShutter
        get() = Offset(-width * 2f, centerY)

    protected val TouchInjectionScope.aboveShutter
        get() = Offset(centerX, -height * 2f)

    protected val shutter
        get() = screen.onNodeWithContentDescription("Take a photo")

    protected val dial
        get() = screen.onNode(isDial)

    protected val isDial = SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)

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
}
