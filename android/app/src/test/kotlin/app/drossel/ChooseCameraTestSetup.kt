package app.drossel

import android.app.Activity
import android.app.PendingIntent
import android.companion.CompanionDeviceManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.wifi.ScanResult
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.drossel.ui.DetailsScreen
import app.drossel.ui.LocalIsLeaving
import org.junit.Rule
import org.robolectric.Shadows.shadowOf

/** Shows the screen for a new camera, with a stand-in for the list that Android opens. */
abstract class ChooseCameraTestSetup {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    protected val manager
        get() = shadowOf(screen.activity.getSystemService(CompanionDeviceManager::class.java))

    protected val saved = mutableListOf<SavedCamera>()
    protected var timesLeft = 0
    protected var isLeaving by mutableStateOf(false)

    protected val button
        get() = screen.onNodeWithText("Choose camera")

    protected val notFound
        get() = screen.onNodeWithText("No camera found", substring = true)

    protected val name
        get() = screen.onNodeWithText("Wi-Fi name (SSID)")

    protected fun show(
        code: Int = Activity.RESULT_CANCELED,
        data: Intent? = null,
        hasList: Boolean = true,
    ) {
        shadowOf(screen.activity.packageManager)
            .setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, hasList)
        val list = FakeResultRegistry(code, data)
        screen.runOnUiThread {
            screen.activity.setContent {
                CompositionLocalProvider(
                    LocalActivityResultRegistryOwner provides list,
                    LocalIsLeaving provides isLeaving,
                ) {
                    DetailsScreen(
                        camera = null,
                        onSave = { ssid, password -> saved += SavedCamera(ssid, password) },
                        onBack = { timesLeft++ },
                    )
                }
            }
        }
    }

    @Suppress("DEPRECATION") // The replacement needs Android 13.
    protected fun choose(ssid: String) =
        Intent().putExtra(CompanionDeviceManager.EXTRA_DEVICE, ScanResult().apply { SSID = ssid })

    @Suppress("DEPRECATION") // The replacement needs Android 13.
    protected fun androidOpensList() = screen.runOnUiThread {
        val list =
            PendingIntent.getActivity(
                screen.activity,
                0,
                Intent("list"),
                PendingIntent.FLAG_IMMUTABLE,
            )
        manager.lastAssociationCallback.onDeviceFound(list.intentSender)
    }

    protected fun enterManually() = screen.onNodeWithText("Enter manually").performClick()

    protected fun tapArrow() = screen.onNodeWithContentDescription("Back").performClick()
}
