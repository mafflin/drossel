package app.drossel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Not from a camera. */
private const val OTHER_WIFI = "HomeWifi"

/** One more than Wi-Fi allows. */
private const val TOO_LONG_PASSWORD = 64
private const val TOO_LONG_SSID = 33

class CameraModelTest {
    @Test
    fun `small models with a lens mount have a name and a drawing`() {
        check("ILCE-5000", "Sony a5000", CameraShape.A5100)
        check("ILCE-5100", "Sony a5100", CameraShape.A5100)
        check("ILCE-6000", "Sony a6000", CameraShape.A6400)
        check("ILCE-6100", "Sony a6100", CameraShape.A6400)
        check("ILCE-6100A", "Sony a6100A", CameraShape.A6400)
        check("ILCE-6300", "Sony a6300", CameraShape.A6400)
        check("ILCE-6400", "Sony a6400", CameraShape.A6400)
        check("ILCE-6400A", "Sony a6400A", CameraShape.A6400)
        check("ILCE-6500", "Sony a6500", CameraShape.A6600)
        check("ILCE-6600", "Sony a6600", CameraShape.A6600)
        check("ZV-E10", "Sony ZV-E10", CameraShape.ZV_E10)
    }

    @Test
    fun `large models have a name and a drawing`() {
        check("ILCE-7M2", "Sony a7 II", CameraShape.FULL_SIZE)
        check("ILCE-7M3", "Sony a7 III", CameraShape.FULL_SIZE)
        check("ILCE-7RM3", "Sony a7R III", CameraShape.FULL_SIZE)
        check("ILCE-7RM3A", "Sony a7R IIIA", CameraShape.FULL_SIZE)
        check("ILCE-7RM4A", "Sony a7R IVA", CameraShape.FULL_SIZE)
        check("ILCE-7SM2", "Sony a7S II", CameraShape.FULL_SIZE)
        check("ILCE-9", "Sony a9", CameraShape.FULL_SIZE)
        check("ILCE-9M2", "Sony a9 II", CameraShape.FULL_SIZE)
        check("ILCE-7", "Sony a7", CameraShape.FULL_SIZE_FIRST)
        check("ILCE-7R", "Sony a7R", CameraShape.FULL_SIZE_FIRST)
        check("ILCE-7S", "Sony a7S", CameraShape.FULL_SIZE_FIRST)
        check("ILCE-7C", "Sony a7C", CameraShape.A7C)
        check("ILCA-77M2", "Sony a77 II", CameraShape.A_MOUNT)
        check("ILCA-99M2", "Sony a99 II", CameraShape.A_MOUNT)
    }

    @Test
    fun `compact models have a name and a drawing`() {
        check("DSC-RX100M2", "Sony RX100 II", CameraShape.POCKET)
        check("DSC-RX100M3", "Sony RX100 III", CameraShape.POCKET)
        check("DSC-RX100M5A", "Sony RX100 VA", CameraShape.POCKET)
        check("DSC-RX100M6", "Sony RX100 VI", CameraShape.POCKET)
        check("DSC-RX100M7", "Sony RX100 VII", CameraShape.POCKET)
        check("DSC-RX100M7A", "Sony RX100 VIIA", CameraShape.POCKET)
        check("DSC-HX50V", "Sony HX50V", CameraShape.TRAVEL)
        check("DSC-HX50", "Sony HX50", CameraShape.TRAVEL)
        check("DSC-HX60V", "Sony HX60V", CameraShape.TRAVEL)
        check("DSC-HX60", "Sony HX60", CameraShape.TRAVEL)
        check("DSC-HX80", "Sony HX80", CameraShape.TRAVEL)
        check("DSC-HX90V", "Sony HX90V", CameraShape.TRAVEL)
        check("DSC-HX90", "Sony HX90", CameraShape.TRAVEL)
        check("DSC-HX95", "Sony HX95", CameraShape.TRAVEL)
        check("DSC-HX99", "Sony HX99", CameraShape.TRAVEL)
        check("DSC-WX220", "Sony WX220", CameraShape.TRAVEL)
        check("DSC-WX300", "Sony WX300", CameraShape.TRAVEL)
        check("DSC-WX350", "Sony WX350", CameraShape.TRAVEL)
        check("DSC-WX500", "Sony WX500", CameraShape.TRAVEL)
        check("DSC-RX10", "Sony RX10", CameraShape.LONG_ZOOM)
        check("DSC-RX10M2", "Sony RX10 II", CameraShape.LONG_ZOOM)
        check("DSC-RX10M3", "Sony RX10 III", CameraShape.LONG_ZOOM)
        check("DSC-RX10M4", "Sony RX10 IV", CameraShape.LONG_ZOOM)
        check("DSC-HX400V", "Sony HX400V", CameraShape.LONG_ZOOM)
        check("DSC-HX400", "Sony HX400", CameraShape.LONG_ZOOM)
        check("DSC-RX1RM2", "Sony RX1R II", CameraShape.RX1)
        check("DSC-RX0", "Sony RX0", CameraShape.RX0)
        check("DSC-RX0M2", "Sony RX0 II", CameraShape.RX0)
        check("ZV-1", "Sony ZV-1", CameraShape.ZV_1)
        check("ZV-1A", "Sony ZV-1A", CameraShape.ZV_1)
    }

    @Test
    fun `newer models have a name, but no drawing`() {
        check("ILCE-7M4", "Sony a7 IV", shape = null)
    }

    @Test
    fun `a model is recognized in small letters and with spaces`() {
        check("ilce-5100 ", "Sony a5100", CameraShape.A5100)
    }

    @Test
    fun `an unknown model has neither a name nor a drawing`() {
        check("Something", name = null, shape = null)
    }

    @Test
    fun `another Wi-Fi is shown with its own name`() {
        assertNull(CameraModel.fromSsid(OTHER_WIFI).displayName)
        assertEquals(OTHER_WIFI, SavedCamera(OTHER_WIFI, PASSWORD).name)
    }

    @Test
    fun `only passwords that Android accepts are valid`() {
        assertTrue(SavedCamera.isValidPassword("aB3dE6gH"))
        assertFalse(SavedCamera.isValidPassword("short"))
        assertFalse(SavedCamera.isValidPassword("pässword"))
        assertFalse(SavedCamera.isValidPassword("x".repeat(TOO_LONG_PASSWORD)))
    }

    @Test
    fun `only Wi-Fi names that Android accepts are valid`() {
        assertTrue(SavedCamera.isValidSsid(A5100_SSID))
        assertFalse(SavedCamera.isValidSsid(""))
        assertFalse(SavedCamera.isValidSsid("x".repeat(TOO_LONG_SSID)))
    }

    private fun check(code: String, name: String?, shape: CameraShape?) {
        val model = CameraModel.fromSsid(ssidOf(code))
        assertEquals(name, model.displayName, code)
        assertEquals(shape, model.shape, code)
    }
}
