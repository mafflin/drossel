package app.drossel

import app.drossel.ui.text
import drossel.camera.ExposureCompensation
import kotlin.test.Test
import kotlin.test.assertEquals

class ExposureTextTest {
    @Test
    fun `exposure is written like on the camera`() {
        val thirds = listOf(-4 to "−1⅓", -3 to "−1", -1 to "−⅓", 0 to "0", 2 to "+⅔", 15 to "+5")
        for ([step, text] in thirds) {
            assertEquals(text, ExposureCompensation(step, -15..15, stepsPerStop = 3).text())
        }
        assertEquals("+1½", ExposureCompensation(step = 3, -6..6, stepsPerStop = 2).text())
    }
}
