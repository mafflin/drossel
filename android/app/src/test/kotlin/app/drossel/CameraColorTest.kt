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
@Config(qualifiers = PHONE)
class CameraColorTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val store
        get() = (screen.activity.application as DrosselApp).cameras

    private val colors
        get() = store.cameras.value.map { camera -> camera.color }

    private val preferences
        get() = screen.activity.getSharedPreferences(SAVED_CAMERAS, Context.MODE_PRIVATE)

    private val model by lazy { screen.newViewModel() }

    @Before
    fun start() = screen.runOnUiThread {
        store.forgetAll()
        for (code in CAMERA_CODES) add(code)
        screen.activity.setContent { DrosselRoot(model) }
    }

    @Test
    fun `a color that's free again is used first`() {
        screen.runOnUiThread {
            store.forget(ssidOf("ILCE-6400"))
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
        screen.tap("Teal")
        screen.onNodeWithText("Card color").assertDoesNotExist()
        assertEquals(listOf(TEAL, BLUE, ORANGE), colors)
        assertEquals(store.cameras.value, CameraStore(screen.activity).cameras.value)
        openColors()
        screen.onNodeWithText("Teal").assertIsSelected()
    }

    @Test
    fun `cancelling changes nothing`() {
        openColors()
        screen.tap("Cancel")
        screen.onNodeWithText("Card color").assertDoesNotExist()
        assertEquals(listOf(GREY, BLUE, ORANGE), colors)
    }

    @Test
    fun `the colors have two rows`() {
        openColors()
        assertEquals(2, CameraColor.entries.map(::top).distinct().size)
    }

    @Test
    @Config(qualifiers = PHONE_SIDEWAYS)
    fun `the colors have one row sideways`() {
        openColors()
        assertEquals(1, CameraColor.entries.map(::top).distinct().size)
    }

    @Test
    fun `a camera keeps its color and when it was last used if its details change`() {
        // As after a problem, which still knows the camera by its earlier color.
        val outdated = store.cameras.value.first()
        useAndColor(outdated.ssid)

        screen.runOnUiThread {
            model.saveCamera(outdated, outdated.ssid, OTHER_PASSWORD)
            model.saveCamera(outdated, ssidOf("ILCE-5000"), OTHER_PASSWORD)
        }

        assertEquals(listOf(PURPLE, BLUE, ORANGE), colors)
        assertNotNull(store.cameras.value.first().lastUsed)
    }

    @Test
    fun `a camera keeps its color and when it was last used if it's added again`() {
        useAndColor(ssidOf("ILCE-5100"))

        screen.runOnUiThread { add("ILCE-5100") }

        assertEquals(listOf(PURPLE, BLUE, ORANGE), colors)
        assertNotNull(store.cameras.value.first().lastUsed)
    }

    @Test
    fun `a camera keeps its color and when it was last used if it's moved`() {
        useAndColor(ssidOf("ILCE-5100"))

        screen.runOnUiThread { model.moveCamera(ssidOf("ILCE-5100"), index = 2) }

        assertEquals(listOf(BLUE, ORANGE, PURPLE), colors)
        assertNotNull(store.cameras.value.last().lastUsed)
    }

    @Test
    fun `cameras saved before colors existed get one`() {
        saveWithoutColors("ILCE-5100", "ILCE-6400")

        assertEquals(listOf(GREY, BLUE), storedColors())
    }

    @Test
    fun `the colors of cameras from before are stored right away`() {
        saveWithoutColors("ILCE-5100", "ILCE-6400")

        CameraStore(screen.activity)

        val stored = JSONArray(preferences.getString(SAVED_CAMERAS, null))
        assertEquals(
            listOf("GREY", "BLUE"),
            List(stored.length()) { index -> stored.getJSONObject(index).getString("color") },
        )
    }

    @Test
    fun `cameras from before keep their color when they're moved`() {
        saveWithoutColors("ILCE-5100", "ILCE-6400")

        CameraStore(screen.activity).move(ssidOf("ILCE-6400"), index = 0)

        assertEquals(listOf(BLUE, GREY), storedColors())
    }

    /** The camera also gets a name, which must not get in the way. */
    private fun useAndColor(ssid: String) = screen.runOnUiThread {
        model.setCameraColor(ssid, PURPLE)
        model.renameCamera(ssid, CUSTOM_NAME)
        store.markUsed(ssid)
    }

    private fun saveWithoutColors(vararg codes: String) {
        val cameras =
            codes.joinToString(prefix = "[", postfix = "]") { code ->
                """{"ssid":"${ssidOf(code)}","password":"$PASSWORD"}"""
            }
        preferences.edit(commit = true) { putString(SAVED_CAMERAS, cameras) }
    }

    /** As the app finds them when it starts. */
    private fun storedColors() =
        CameraStore(screen.activity).cameras.value.map { camera -> camera.color }

    private fun add(code: String) = model.saveCamera(replaced = null, ssidOf(code), PASSWORD)

    private fun openColors() {
        screen.onNodeWithContentDescription("More options for Sony a5100").performClick()
        screen.tap("Color")
    }

    private fun top(color: CameraColor) =
        screen
            .onNodeWithText(screen.activity.getString(color.label))
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
            .top
}
