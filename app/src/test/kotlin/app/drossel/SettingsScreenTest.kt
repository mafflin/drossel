package app.drossel

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import androidx.core.net.toUri
import app.drossel.ui.SettingsScreen
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val PRIVACY_POLICY = "https://mafflin.github.io/drossel/privacy.html"

@RunWith(RobolectricTestRunner::class)
class SettingsScreenTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val sony =
        "content://com.android.externalstorage.documents/tree/primary%3APictures%2FSony".toUri()
    private var folder by mutableStateOf<SaveFolder>(SaveFolder.Default)

    /** Stands in for Android's folder picker, and answers right away. */
    private class FakePicker(val answer: Uri?, val exists: Boolean) :
        ActivityResultRegistry(), ActivityResultRegistryOwner {
        override val activityResultRegistry
            get() = this

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            if (!exists) throw ActivityNotFoundException()
            val code = if (answer == null) Activity.RESULT_CANCELED else Activity.RESULT_OK
            dispatchResult(requestCode, code, Intent().setData(answer))
        }
    }

    private val opened = mutableListOf<String>()

    @Test
    fun `choose a folder, then go back to the default`() {
        show(sony)
        screen.onNodeWithText("Pictures/Drossel").assertIsDisplayed()
        screen.onNodeWithText("Use default folder").assertDoesNotExist()
        change()
        screen.onNodeWithText("Pictures/Sony").assertIsDisplayed()
        screen.onNodeWithText("Use default folder").performClick()
        screen.onNodeWithText("Pictures/Drossel").assertIsDisplayed()
    }

    @Test
    fun `closing the picker changes nothing`() {
        show(null)
        change()
        screen.onNodeWithText("Pictures/Drossel").assertIsDisplayed()
        screen.onNodeWithText("Photos can't be saved there", substring = true).assertDoesNotExist()
    }

    @Test
    fun `refused folder is explained`() {
        show(sony, accepted = false)
        change()
        screen.onNodeWithText("Photos can't be saved there", substring = true).assertIsDisplayed()
        screen.onNodeWithText("Pictures/Drossel").assertIsDisplayed()
    }

    @Test
    fun `phone without a folder picker`() {
        show(sony, exists = false)
        change()
        screen.onNodeWithText("This phone has no folder picker.").assertIsDisplayed()
    }

    @Test
    fun `privacy policy opens in the browser`() {
        show()
        screen.onNodeWithText("Privacy policy").performScrollTo().performClick()
        assertEquals(listOf(PRIVACY_POLICY), opened)
    }

    @Test
    fun `phone without a browser shows the address`() {
        show(
            browser =
                object : UriHandler {
                    override fun openUri(uri: String): Unit = throw IllegalArgumentException()
                }
        )
        screen.onNodeWithText("Privacy policy").performScrollTo().performClick()
        screen
            .onNodeWithText(PRIVACY_POLICY, substring = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    private fun show(
        answer: Uri? = null,
        accepted: Boolean = true,
        exists: Boolean = true,
        browser: UriHandler =
            object : UriHandler {
                override fun openUri(uri: String) {
                    opened += uri
                }
            },
    ) {
        val picker = FakePicker(answer, exists)
        screen.runOnUiThread {
            screen.activity.setContent {
                CompositionLocalProvider(
                    LocalActivityResultRegistryOwner provides picker,
                    LocalUriHandler provides browser,
                ) {
                    SettingsScreen(
                        folder,
                        onChoose = { uri ->
                            if (accepted) folder = SaveFolder.Chosen(uri)
                            accepted
                        },
                        onUseDefault = { folder = SaveFolder.Default },
                        onBack = {},
                    )
                }
            }
        }
    }

    private fun change() = screen.onNodeWithText("Save photos to").performClick()
}
