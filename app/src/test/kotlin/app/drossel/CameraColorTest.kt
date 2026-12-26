package app.drossel

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.edit
import app.drossel.CameraColor.BLUE
import app.drossel.CameraColor.GREY
import app.drossel.CameraColor.ORANGE
import app.drossel.CameraColor.PURPLE
import app.drossel.CameraColor.TEAL
import app.drossel.ui.DrosselRoot
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import org.json.JSONArray
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp")
class CameraColorTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val store
        get() = (screen.activity.application as DrosselApp).cameras

    private val colors
        get() = store.cameras.value.map { camera -> camera.color }

    private val model by lazy { screen.newViewModel() }

    @Before
    fun start() = screen.runOnUiThread {
        store.forgetAll()
        for (code in listOf("ILCE-5100", "ILCE-6400", "DSC-RX100M7")) add(code)
        screen.activity.setContent { DrosselRoot(model) }
    }

    private fun ssid(code: String) = "DIRECT-xxE0:$code"

    private fun add(code: String) = model.saveCamera(null, ssid(code), "12345678")

    private fun tap(text: String) = screen.onNodeWithText(text).performClick()

    private fun openColors() {
        screen.onNodeWithContentDescription("More options for Sony a5100").performClick()
        tap("Color")
    }

    private fun top(color: CameraColor) =
        screen
            .onNodeWithText(screen.activity.getString(color.label))
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
            .top

    @Test
    fun `new cameras get the next color`() {
        assertEquals(listOf(GREY, BLUE, ORANGE), colors)
    }

    @Test
    fun `a color that's free again is used first`() {
        screen.runOnUiThread {
            store.forget(ssid("ILCE-6400"))
            add("ILCE-7C")
        }
        assertEquals(listOf(GREY, ORANGE, BLUE), colors)
    }

    @Test
    fun `colors start over when all are used`() {
        screen.runOnUiThread { for (number in 1..4) add("ILCE-$number") }
        assertEquals(CameraColor.entries + GREY, colors)
    }

    @Test
    fun `tapping a color chooses it and closes the dialog`() {
        openColors()
        screen.onNodeWithText("Grey").assertIsSelected()
        screen.onNodeWithText("Teal").assertIsNotSelected()
        tap("Teal")
        screen.onNodeWithText("Card color").assertDoesNotExist()
        assertEquals(listOf(TEAL, BLUE, ORANGE), colors)
        assertEquals(store.cameras.value, CameraStore(screen.activity).cameras.value)
        openColors()
        screen.onNodeWithText("Teal").assertIsSelected()
    }

    @Test
    fun `cancelling changes nothing`() {
        openColors()
        tap("Cancel")
        screen.onNodeWithText("Card color").assertDoesNotExist()
        assertEquals(listOf(GREY, BLUE, ORANGE), colors)
    }

    @Test
    fun `the colors have two rows`() {
        openColors()
        assertEquals(2, CameraColor.entries.map(::top).distinct().size)
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun `the colors have one row sideways`() {
        openColors()
        assertEquals(1, CameraColor.entries.map(::top).distinct().size)
    }

    @Test
    fun `a camera keeps its color and when it was last used`() {
        screen.runOnUiThread {
            // As after a problem, which still knows the camera by its old color.
            val old = store.cameras.value.first()
            model.setCameraColor(old.ssid, PURPLE)
            model.renameCamera(old.ssid, "Travel camera")
            store.markUsed(old.ssid)
            model.saveCamera(old, old.ssid, "87654321")
            model.saveCamera(old, ssid("ILCE-5000"), "87654321")
            // Adding a camera again only updates it.
            add("ILCE-5000")
            model.moveCamera(ssid("ILCE-5000"), 2)
        }
        assertEquals(listOf(BLUE, ORANGE, PURPLE), colors)
        assertNotNull(store.cameras.value.last().lastUsed)
    }

    @Test
    fun `cameras saved before colors existed get one for good`() {
        val saved =
            listOf("ILCE-5100", "ILCE-6400").joinToString(prefix = "[", postfix = "]") { code ->
                """{"ssid":"${ssid(code)}","password":"12345678"}"""
            }
        val preferences = screen.activity.getSharedPreferences("cameras", Context.MODE_PRIVATE)
        preferences.edit(commit = true) { putString("cameras", saved) }
        val old = CameraStore(screen.activity)
        assertEquals(listOf(GREY, BLUE), old.cameras.value.map { camera -> camera.color })
        // Stored right away, not only with the next change.
        val stored = JSONArray(preferences.getString("cameras", null))
        assertEquals(
            listOf("GREY", "BLUE"),
            List(stored.length()) { index -> stored.getJSONObject(index).getString("color") },
        )
        old.move(ssid("ILCE-6400"), 0)
        assertEquals(
            listOf(BLUE, GREY),
            CameraStore(screen.activity).cameras.value.map { camera -> camera.color },
        )
    }
}
