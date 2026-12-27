package app.drossel

import drossel.camera.FakeCamera
import drossel.camera.SonyCamera
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.runBlocking

class CameraConnectorTest {
    private val fake = FakeCamera()
    private val wifi = FakeWifi({ SonyCamera(address = fake.address) })
    private val connector =
        CameraConnector(wifi, patience = 100.milliseconds, retryDelay = 10.milliseconds)
    private val camera = SavedCamera("DIRECT-xxE0:ILCE-5100", "12345678")

    @AfterTest fun stop() = fake.close()

    private fun connect(): FoundCamera? = runBlocking { connector.connect(camera) }

    @Test
    fun `leaves a camera that doesn't answer`() {
        fake.stopAnswering()

        val found = connect()

        assertNull(found)
        assertEquals(Problem.NO_ANSWER, connector.state.value?.problem)
        assertEquals(0, wifi.open)
    }

    @Test
    fun `leaves a camera with an unreadable reply`() {
        fake.describeA5100()
        fake.folders["PushRoot"] = { _, _ -> "garbage" }

        val found = connect()

        assertNull(found)
        assertEquals(Problem.BAD_REPLY, connector.state.value?.problem)
        assertEquals(0, wifi.open)
    }
}
