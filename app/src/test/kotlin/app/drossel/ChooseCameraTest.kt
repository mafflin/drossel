package app.drossel

import android.app.Activity
import android.app.PendingIntent
import android.companion.CompanionDeviceManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.wifi.ScanResult
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.app.ActivityOptionsCompat
import app.drossel.ui.CAMERA_WIFI_NAME
import app.drossel.ui.DetailsScreen
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ChooseCameraTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val manager
        get() = shadowOf(screen.activity.getSystemService(CompanionDeviceManager::class.java))

    private val saved = mutableListOf<Pair<String, String>>()

    /** Stands in for Android's list, and answers right away. */
    private inner class FakeList(val code: Int, val data: Intent?) :
        ActivityResultRegistry(), ActivityResultRegistryOwner {
        override val activityResultRegistry
            get() = this

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            dispatchResult(requestCode, code, data)
        }
    }

    private fun show(
        code: Int = Activity.RESULT_CANCELED,
        data: Intent? = null,
        hasList: Boolean = true,
    ) {
        shadowOf(screen.activity.packageManager)
            .setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, hasList)
        val list = FakeList(code, data)
        screen.runOnUiThread {
            screen.activity.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides list) {
                    DetailsScreen(
                        null,
                        onSave = { ssid, password -> saved += ssid to password },
                        onBack = {},
                    )
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun choose(ssid: String) =
        Intent().putExtra(CompanionDeviceManager.EXTRA_DEVICE, ScanResult().apply { SSID = ssid })

    @Suppress("DEPRECATION")
    private fun androidOpensList() = screen.runOnUiThread {
        val list =
            PendingIntent.getActivity(
                screen.activity,
                0,
                Intent("list"),
                PendingIntent.FLAG_IMMUTABLE,
            )
        manager.lastAssociationCallback.onDeviceFound(list.intentSender)
    }

    private val button
        get() = screen.onNodeWithText("Choose camera")

    private val notFound
        get() = screen.onNodeWithText("No camera found", substring = true)

    @Test
    fun `chosen camera only needs its password`() {
        show(Activity.RESULT_OK, choose("DIRECT-xxE0:ILCE-5100"))
        button.performClick()
        screen.onNodeWithText("Looking for cameras…").assertIsNotEnabled()
        androidOpensList()
        screen.onNodeWithText("Sony a5100").assertIsDisplayed()
        screen.onNodeWithText("Password").assertIsFocused().performTextInput("12345678")
        screen.onNodeWithText("Save").performScrollTo().performClick()
        assertEquals(listOf("DIRECT-xxE0:ILCE-5100" to "12345678"), saved)
    }

    @Test
    fun `nothing found leaves typing the name`() {
        show()
        button.performClick()
        screen.runOnUiThread { manager.lastAssociationCallback.onFailure("timeout") }
        notFound.assertIsDisplayed()
        button.assertIsEnabled()
        screen
            .onNodeWithText("Wi-Fi name (SSID)")
            .performScrollTo()
            .performTextInput("DIRECT-x:ILCE-6400")
        screen.onNodeWithText("Password").performScrollTo().performTextInput("12345678")
        screen.onNodeWithText("Save").performScrollTo().performClick()
        assertEquals("DIRECT-x:ILCE-6400", saved.single().first)
    }

    @Test
    fun `Android's list finds nothing`() {
        show(CompanionDeviceManager.RESULT_DISCOVERY_TIMEOUT)
        button.performClick()
        androidOpensList()
        notFound.assertIsDisplayed()
    }

    @Test
    fun `closing the list isn't an error`() {
        show()
        button.performClick()
        androidOpensList()
        screen.runOnUiThread { manager.lastAssociationCallback.onFailure("canceled") }
        notFound.assertDoesNotExist()
        button.assertIsEnabled()
    }

    @Test
    fun `Android never answers`() {
        show()
        button.performClick()
        screen.mainClock.advanceTimeBy(31_000)
        notFound.assertIsDisplayed()
    }

    @Test
    fun `phone without such a list`() {
        show(hasList = false)
        button.assertDoesNotExist()
        screen.onNodeWithText("Wi-Fi name (SSID)").assertIsDisplayed()
    }

    @Test
    fun `lists only names that cameras use`() {
        assertTrue(CAMERA_WIFI_NAME.matcher("DIRECT-xxE0:ILCE-5100").matches())
        assertFalse(CAMERA_WIFI_NAME.matcher("Home Wi-Fi").matches())
    }
}
