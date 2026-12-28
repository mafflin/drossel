package app.drossel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private val RECORDED_TIME = 65.seconds

class RecordingStartTest {
    private val clock = TestTimeSource()
    private val start = RecordingStart(clock)

    @Test
    fun `counts from the first status with a recording`() {
        start.onStatus(isRecording = false)
        clock += 1.seconds
        start.onStatus(isRecording = true)
        clock += RECORDED_TIME
        start.onStatus(isRecording = true)
        assertEquals(RECORDED_TIME, assertNotNull(start.mark).elapsedNow())
    }

    @Test
    fun `doesn't know the start of a recording that was already running`() {
        start.onStatus(isRecording = true)
        assertNull(start.mark)
        clock += 1.seconds
        start.onStatus(isRecording = true)
        assertNull(start.mark)
    }

    @Test
    fun `doesn't know the start if the app was hidden meanwhile`() {
        start.onStatus(isRecording = false)
        clock += 2.minutes
        start.onStatus(isRecording = true)
        assertNull(start.mark)
    }

    @Test
    fun `forgets the start when the recording ends`() {
        start.onStatus(isRecording = false)
        start.onStatus(isRecording = true)
        start.onStatus(isRecording = false)
        assertNull(start.mark)
    }
}
