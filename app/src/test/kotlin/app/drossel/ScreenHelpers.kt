package app.drossel

import android.os.Looper
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.lifecycle.ViewModelProvider
import java.time.Duration
import org.robolectric.Shadows.shadowOf

typealias MainScreen = AndroidComposeTestRule<*, MainActivity>

/** Android's default factory keeps the app of the first test that used it. */
fun MainScreen.newViewModel(): AppViewModel {
    val factory = ViewModelProvider.AndroidViewModelFactory(activity.application)
    return ViewModelProvider(activity, factory)["test", AppViewModel::class.java]
}

/** The simulated main thread and its clock, which delays depend on, only run when told to. */
fun MainScreen.waitFor(condition: () -> Boolean) =
    waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
        condition()
    }

fun MainScreen.back() = runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
