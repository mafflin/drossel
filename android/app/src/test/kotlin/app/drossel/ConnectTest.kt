package app.drossel

import androidx.compose.ui.test.onNodeWithText
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import org.junit.Test

/** One button for everything that can be open on the camera. */
class ConnectTest : ConnectTestSetup() {
    @Test
    fun `saves the photos picked on the camera`() {
        pickOnCamera("DSC1.JPG")

        tap("Connect")
        waitFor("1 photo saved")

        assertEquals(listOf("DSC1.JPG"), app.library.saved.toList())
    }

    @Test
    fun `joins the Wi-Fi only once`() {
        tap("Connect")
        waitFor("Save all 1")

        assertEquals(1, app.wifi.joins)
    }

    @Test
    fun `the whole card doesn't count as a transfer`() {
        val mayGoOn = holdWholeCard()

        tap("Connect")
        screen.waitFor { model.browse.value != null }

        assertFalse(app.work.isTransferring.value)
        mayGoOn.countDown()
    }

    @Test
    fun `the remote control doesn't count as a transfer`() {
        openRemoteOnCamera()

        tap("Connect")
        waitForLiveView()

        assertFalse(app.work.isTransferring.value)
    }

    @Test
    fun `names no mode while it isn't known`() {
        pickOnCamera("DSC1.JPG")
        val mayGoOn = holdPickedPhotos()

        tap("Connect")
        waitFor("Keep Send to Smartphone or the remote control open on the camera.")

        screen.onNodeWithText("Find your picked photos").assertDoesNotExist()
        mayGoOn.countDown()
        waitFor("1 photo saved")
    }

    @Test
    fun `back leaves a camera that can't be joined`() {
        app.wifi.works = false
        tap("Connect")
        waitFor("Check password")

        screen.back()
        waitFor("Connect")

        assertNull(model.connection.value)
    }
}
