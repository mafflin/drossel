package app.drossel

import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.drossel.ui.DrosselRoot
import kotlin.test.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Long enough to scroll to the last card. */
private const val SCROLL_TO_END_MS = 3_000L

/** Long enough to notice if it scrolls. */
private const val NO_SCROLL_MS = 2_000L

/** The screen has room for all three cameras. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h900dp")
class CameraOrderTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val store
        get() = (screen.activity.application as DrosselApp).cameras

    private val model by lazy { screen.newViewModel() }

    @Before
    fun start() = screen.runOnUiThread {
        store.forgetAll()
        for (code in listOf("ILCE-5100", "ILCE-6400", "DSC-RX100M7")) store.save(
            SavedCamera("DIRECT-xxE0:$code", "12345678")
        )
        screen.activity.setContent { DrosselRoot(model) }
    }

    private fun assertOrder(vararg names: String) {
        screen.waitForIdle()
        assertEquals(
            names.toList(),
            store.cameras.value.map { camera -> camera.name.removePrefix("Sony ") },
        )
        val tops = names.map { name ->
            screen.onNodeWithText("Sony $name").fetchSemanticsNode().boundsInRoot.top
        }
        assertEquals(tops.sorted(), tops, "Shown in another order")
    }

    private fun card(name: String) = screen.onNodeWithText("Sony $name")

    /** Drags by [cards] places. The cards are 12 dp apart, and all have the same height. */
    private fun SemanticsNodeInteraction.drag(
        cards: Float,
        hold: Long = CARD_HOLD_MS,
        cancel: Boolean = false,
    ) {
        val slot =
            card("a6400").fetchSemanticsNode().boundsInRoot.top -
                card("a5100").fetchSemanticsNode().boundsInRoot.top
        performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(hold)
        repeat(10) {
            performTouchInput { moveBy(Offset(0f, slot * cards / 10)) }
            screen.mainClock.advanceTimeByFrame()
        }
        performTouchInput { if (cancel) cancel() else up() }
    }

    @Test
    fun `hold a card and drag it down`() {
        card("a5100").drag(1f)
        assertOrder("a6400", "a5100", "RX100 VII")
    }

    @Test
    fun `drag the first card to the end, and keep that order`() {
        card("a5100").drag(2f)
        assertOrder("a6400", "RX100 VII", "a5100")
        assertEquals(store.cameras.value, CameraStore(screen.activity).cameras.value)
    }

    @Test
    fun `drag the last card to the top`() {
        card("RX100 VII").drag(-2f)
        assertOrder("RX100 VII", "a5100", "a6400")
    }

    @Test
    fun `a short drag, a swipe or a cancelled drag changes nothing`() {
        card("a5100").drag(0.3f)
        assertOrder("a5100", "a6400", "RX100 VII")
        card("a5100").drag(1f, hold = 0)
        assertOrder("a5100", "a6400", "RX100 VII")
        card("a5100").drag(1f, cancel = true)
        assertOrder("a5100", "a6400", "RX100 VII")
    }

    @Test
    fun `holding a button doesn't move the card`() {
        screen.onAllNodesWithText("Get picked photos")[0].drag(1f)
        assertOrder("a5100", "a6400", "RX100 VII")
    }

    @Test
    @Config(qualifiers = "w400dp-h400dp")
    fun `holding a card at the edge scrolls`() {
        card("a5100").performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(CARD_HOLD_MS)
        val height = screen.onRoot().fetchSemanticsNode().size.height
        card("a5100").performTouchInput { moveBy(Offset(0f, height * 0.6f)) }
        screen.mainClock.advanceTimeBy(SCROLL_TO_END_MS)
        screen.onRoot().performTouchInput { up() }
        screen.waitForIdle()
        assertEquals(
            listOf("Sony a6400", "Sony RX100 VII", "Sony a5100"),
            store.cameras.value.map { camera -> camera.name },
        )
        card("a5100").assertIsDisplayed()
        card("a6400").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w400dp-h400dp")
    fun `holding a card that is cut off doesn't scroll`() {
        val before = card("a6400").fetchSemanticsNode().boundsInRoot.top
        card("a6400").performTouchInput { down(center) }
        screen.mainClock.advanceTimeBy(CARD_HOLD_MS)
        card("a6400").performTouchInput { moveBy(Offset(0f, 1f)) }
        screen.mainClock.advanceTimeBy(NO_SCROLL_MS)
        card("a6400").performTouchInput { up() }
        screen.waitForIdle()
        assertEquals(
            listOf("Sony a5100", "Sony a6400", "Sony RX100 VII"),
            store.cameras.value.map { camera -> camera.name },
        )
        assertEquals(before, card("a6400").fetchSemanticsNode().boundsInRoot.top)
    }

    @Test
    fun `screen readers can move cards`() {
        fun actions(name: String) =
            card(name)
                .fetchSemanticsNode()
                .config
                .getOrNull(SemanticsActions.CustomActions)
                .orEmpty()
        assertEquals(listOf("Move down"), actions("a5100").map { action -> action.label })
        assertEquals(
            listOf("Move up", "Move down"),
            actions("a6400").map { action -> action.label },
        )
        assertEquals(listOf("Move up"), actions("RX100 VII").map { action -> action.label })
        screen.runOnUiThread { actions("RX100 VII").single().action() }
        assertOrder("a5100", "RX100 VII", "a6400")
    }

    @Test
    fun `the tip goes away for good`() {
        val tip = screen.onNodeWithText("Press and hold a camera to move it.")
        tip.assertIsDisplayed()
        screen.onNodeWithText("Got it").performClick()
        tip.assertDoesNotExist()
        assertEquals(true, CameraStore(screen.activity).knowsMoving.value)
    }

    @Test
    fun `moving a camera makes the tip unnecessary`() {
        card("a5100").drag(1f)
        screen.waitForIdle()
        screen.onNodeWithText("Got it").assertDoesNotExist()
    }

    @Test
    fun `a camera with a new Wi-Fi name keeps its place`() {
        screen.runOnUiThread {
            model.saveCamera(store.cameras.value[0], "DIRECT-yyE0:ILCE-5100", "12345678")
        }
        assertOrder("a5100", "a6400", "RX100 VII")
    }
}
