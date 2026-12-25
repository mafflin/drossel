package app.drossel

/** Body shapes we have an icon for. */
enum class CameraShape {
    A5100,
    A6400,
    A6600,
    FULL_SIZE,
    FULL_SIZE_FIRST,
    A7C,
    A_MOUNT,
    POCKET,
    TRAVEL,
    LONG_ZOOM,
    RX1,
    RX0,
    ZV_1,
    ZV_E10,
}

/** Sony's camera series, as they start a model code. */
private enum class Series(
    /** What the name on the box has in its place. */
    val prefix: String
) {
    ILCE("a"),
    ILCA("a"),
    DSC(""),
    ZV("ZV-"),
}

/** What a camera's Wi-Fi name, such as `DIRECT-xxE0:ILCE-5100`, says about the camera. */
@JvmInline
value class CameraModel(val code: String) {

    /** Null if we don't know this model. That doesn't mean it won't work. */
    val shape: CameraShape?
        get() = SHAPES.firstOrNull { [pattern, _] -> pattern.matches(code) }?.second

    /** The name on the box: `ILCE-7RM3` is the "Sony a7R III". Null if it isn't a Sony code. */
    val displayName: String?
        get() {
            val [series, name, version, revision] =
                CODE.matchEntire(code)?.destructured ?: return null
            val prefix = Series.valueOf(series).prefix
            val suffix =
                version
                    .toIntOrNull()
                    ?.let { ROMAN.getOrNull(it) }
                    ?.let { " $it$revision" }
                    .orEmpty()
            return "Sony $prefix$name$suffix"
        }

    companion object {
        /** Our own cameras, the only ones whose menus are known. */
        const val A5100 = "ILCE-5100"
        const val A6400 = "ILCE-6400"

        fun fromSsid(ssid: String) = CameraModel(ssid.substringAfter(':', "").trim().uppercase())

        private val CODE = Regex("""(${Series.entries.joinToString("|")})-(\w+?)(?:M(\d)(A?))?""")
        private val ROMAN = listOf("", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX")
        private val SHAPES =
            listOf(
                Regex("ILCE-5[01]00") to CameraShape.A5100,
                Regex("ILCE-6[0134]00A?") to CameraShape.A6400,
                Regex("ILCE-6[56]00") to CameraShape.A6600,
                Regex("ILCE-(7M[23]|7RM[234]A?|7SM2|9|9M2)") to CameraShape.FULL_SIZE,
                Regex("ILCE-7[RS]?") to CameraShape.FULL_SIZE_FIRST,
                Regex("ILCE-7C") to CameraShape.A7C,
                Regex("ILCA-(77|99)M2") to CameraShape.A_MOUNT,
                Regex("DSC-RX100M[2-7]A?") to CameraShape.POCKET,
                Regex("DSC-(HX[569]0V?|HX80|HX9[59]|WX220|WX3[05]0|WX500)") to CameraShape.TRAVEL,
                Regex("DSC-(RX10(M[234])?|HX400V?)") to CameraShape.LONG_ZOOM,
                Regex("DSC-RX1RM2") to CameraShape.RX1,
                Regex("DSC-RX0(M2)?") to CameraShape.RX0,
                Regex("ZV-1A?") to CameraShape.ZV_1,
                Regex("ZV-E10") to CameraShape.ZV_E10,
            )
    }
}
