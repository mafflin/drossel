package app.drossel

/** Body shapes we have an icon for. */
enum class CameraShape { A5100, A6400, FULL_SIZE, POCKET, LONG_ZOOM }

/** What a camera's Wi-Fi name, such as `DIRECT-xxE0:ILCE-5100`, says about the camera. */
@JvmInline
value class CameraModel(val code: String) {

    /** Null if we don't know this model. That doesn't mean it won't work. */
    val shape: CameraShape? get() = SHAPES.firstOrNull { (pattern, _) -> pattern.matches(code) }?.second

    /** The name on the box: `ILCE-7RM3` is the "Sony a7R III". Null if it isn't a Sony code. */
    val displayName: String?
        get() {
            val (series, name, version) = CODE.matchEntire(code)?.destructured ?: return null
            val prefix = if (series == "DSC") "" else "a"
            val suffix = version.toIntOrNull()?.let { ROMAN.getOrNull(it) }?.let { " $it" }.orEmpty()
            return "Sony $prefix$name$suffix"
        }

    companion object {
        fun fromSsid(ssid: String) = CameraModel(ssid.substringAfter(':', "").trim().uppercase())

        private val CODE = Regex("""(ILCE|ILCA|DSC)-(\w+?)(?:M(\d))?""")
        private val ROMAN = listOf("", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX")
        private val SHAPES = listOf(
            Regex("ILCE-5100") to CameraShape.A5100,
            Regex("ILCE-6[046]00") to CameraShape.A6400,
            Regex("ILCE-7(M3|RM3|S)|ILCA-77M2") to CameraShape.FULL_SIZE,
            Regex("DSC-(RX100M[367]|HX90V|HX99|WX3[05]0)") to CameraShape.POCKET,
            Regex("DSC-RX10M4") to CameraShape.LONG_ZOOM,
        )
    }
}
