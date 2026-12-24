package app.drossel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CameraModelTest {
    private fun check(code: String, name: String?, shape: CameraShape?) {
        val model = CameraModel.fromSsid("DIRECT-xxE0:$code")
        assertEquals(name, model.displayName, code)
        assertEquals(shape, model.shape, code)
    }

    @Test
    fun `known models have a name and a drawing`() {
        check("ILCE-5100", "Sony a5100", CameraShape.A5100)
        check("ILCE-6000", "Sony a6000", CameraShape.A6400)
        check("ILCE-6400", "Sony a6400", CameraShape.A6400)
        check("ILCE-6600", "Sony a6600", CameraShape.A6400)
        check("ILCE-7M3", "Sony a7 III", CameraShape.FULL_SIZE)
        check("ILCE-7RM3", "Sony a7R III", CameraShape.FULL_SIZE)
        check("ILCE-7S", "Sony a7S", CameraShape.FULL_SIZE)
        check("ILCA-77M2", "Sony a77 II", CameraShape.FULL_SIZE)
        check("DSC-RX100M3", "Sony RX100 III", CameraShape.POCKET)
        check("DSC-RX100M6", "Sony RX100 VI", CameraShape.POCKET)
        check("DSC-RX100M7", "Sony RX100 VII", CameraShape.POCKET)
        check("DSC-HX90V", "Sony HX90V", CameraShape.POCKET)
        check("DSC-HX99", "Sony HX99", CameraShape.POCKET)
        check("DSC-WX300", "Sony WX300", CameraShape.POCKET)
        check("DSC-WX350", "Sony WX350", CameraShape.POCKET)
        check("DSC-RX10M4", "Sony RX10 IV", CameraShape.LONG_ZOOM)
    }

    @Test
    fun `other models fall back gracefully`() {
        check("ILCE-7C", "Sony a7C", null)
        check("ilce-5100 ", "Sony a5100", CameraShape.A5100)
        check("Something", null, null)
        assertNull(CameraModel.fromSsid("HomeWifi").displayName)
        assertEquals("HomeWifi", SavedCamera("HomeWifi", "12345678").name)
    }

    @Test
    fun `only details Android accepts are valid`() {
        assertTrue(SavedCamera.isValidPassword("aB3dE6gH"))
        assertFalse(SavedCamera.isValidPassword("short"))
        assertFalse(SavedCamera.isValidPassword("pässword"))
        assertFalse(SavedCamera.isValidPassword("x".repeat(64)))
        assertTrue(SavedCamera.isValidSsid("DIRECT-xxE0:ILCE-5100"))
        assertFalse(SavedCamera.isValidSsid(""))
        assertFalse(SavedCamera.isValidSsid("x".repeat(33)))
    }
}
