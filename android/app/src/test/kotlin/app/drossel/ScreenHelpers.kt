package app.drossel

import android.os.Looper
import androidx.activity.BackEventCompat
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.Duration
import org.robolectric.Shadows.shadowOf

/** How long a test waits for the screen before it fails. */
private const val WAIT_TIMEOUT_MS = 10_000L

/** How far the simulated clock moves between two checks. */
private val CLOCK_STEP = Duration.ofMillis(10)

/** Longer than a card must be held before it can be dragged. */
const val CARD_HOLD_MS = 1_000L

typealias MainScreen = AndroidComposeTestRule<*, MainActivity>

fun MainScreen.newViewModel(): AppViewModel {
    val factory = viewModelFactory(activity.application as DrosselApp)
    return ViewModelProvider(activity, factory)["test", AppViewModel::class.java]
}

/** With nothing saved from before. Unlike the app's own factory, it needs no activity. */
fun viewModelFactory(app: DrosselApp) = viewModelFactory {
    initializer { app.newViewModel(SavedScreen(SavedStateHandle())) }
}

/** The simulated main thread and its clock, which delays depend on, only run when told to. */
fun MainScreen.waitFor(condition: () -> Boolean) =
    waitUntil(WAIT_TIMEOUT_MS) {
        shadowOf(Looper.getMainLooper()).idleFor(CLOCK_STEP)
        condition()
    }

fun MainScreen.waitFor(what: SemanticsMatcher) = waitFor {
    onAllNodes(what).fetchSemanticsNodes().isNotEmpty()
}

fun MainScreen.waitFor(text: String) = waitFor(hasText(text))

fun MainScreen.tap(text: String) = onNodeWithText(text).performClick()

fun MainScreen.tapIcon(name: String) = onNodeWithContentDescription(name).performClick()

/** Also lets go after [swipeBack]. */
fun MainScreen.back() = runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }

/** Swipes back without letting go. */
fun MainScreen.swipeBack(progress: Float = 0.4f) = runOnUiThread {
    val back = activity.onBackPressedDispatcher
    back.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
    back.dispatchOnBackProgressed(BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT))
}

/** Moves the finger on after [swipeBack]. */
fun MainScreen.swipeFurther(progress: Float) = runOnUiThread {
    val event = BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT)
    activity.onBackPressedDispatcher.dispatchOnBackProgressed(event)
}

/** Cameras from earlier tests may still be stored. */
fun CameraStore.forgetAll() {
    for (camera in cameras.value) forget(camera.ssid)
}
