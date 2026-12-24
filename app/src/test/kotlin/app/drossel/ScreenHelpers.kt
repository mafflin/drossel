package app.drossel

import android.os.Looper
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.lifecycle.ViewModelProvider
import org.robolectric.Shadows.shadowOf

typealias MainScreen = AndroidComposeTestRule<*, MainActivity>

/** Android's default factory keeps the app of the first test that used it. */
fun MainScreen.newViewModel(): AppViewModel {
    val factory = ViewModelProvider.AndroidViewModelFactory(activity.application)
    return ViewModelProvider(activity, factory)["test", AppViewModel::class.java]
}

/** Replies arrive on the simulated main thread, which only runs when told to. */
fun MainScreen.waitFor(condition: () -> Boolean) = waitUntil(10_000) {
    shadowOf(Looper.getMainLooper()).idle()
    condition()
}

fun MainScreen.back() = runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
