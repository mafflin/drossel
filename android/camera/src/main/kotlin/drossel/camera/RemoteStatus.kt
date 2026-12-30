package drossel.camera

/** Values are null if the camera doesn't report them. */
public data class RemoteStatus(
    /** Sony's names of the functions that work right now. */
    val functions: Set<String>,
    /** False while taking or saving a photo, or recording a video, for example. */
    val isIdle: Boolean,
    /** The a5100 never reports it. */
    val focus: Focus?,
    /** Seconds, or 0 if it's off. */
    val selfTimer: Int?,
    val selfTimerChoices: List<Int>,
    val exposureCompensation: ExposureCompensation?,
    /** For example `Manual`. See [ExposureMode.of]. */
    val exposureMode: String?,
    /** For example `4.5`. Depends on the lens. */
    val aperture: String?,
    /** For example `1/80` or `2"`. */
    val shutterSpeed: String?,
    /** For example `400` or `AUTO`. */
    val iso: String?,
    /** For example `Daylight`. See [WhiteBalance.of]. */
    val whiteBalance: String?,
    val isBurst: Boolean?,
    /** Whether the camera supports both single photos and bursts. */
    val hasBurst: Boolean,
    /** Whether the camera is set to videos instead of photos. */
    val isVideo: Boolean,
    val isRecording: Boolean,
    /** Seconds since the start of the recording. Not every camera reports it. */
    val recordingTime: Int?,
    /** Like the other choices, also filled if only the camera itself can change it. */
    val apertureChoices: List<String>,
    /** Without BULB, which would expose until told to stop. */
    val shutterSpeedChoices: List<String>,
    val isoChoices: List<String>,
    /**
     * Sony's names of usual values that weren't sent, as on the a6400 in the first seconds. Without
     * the exposure compensation, which is also left out with a fixed ISO.
     */
    val missing: List<String>,
) {
    val canShoot: Boolean
        get() = RemoteFunction.TAKE_PHOTO in functions

    /** Whether focusing can be separate from shooting. */
    val canFocus: Boolean
        get() = RemoteFunction.HOLD_FOCUS in functions

    val canSetSelfTimer: Boolean
        get() = RemoteFunction.SET_SELF_TIMER in functions

    val canSetExposureCompensation: Boolean
        get() = RemoteFunction.SET_EXPOSURE_COMPENSATION in functions

    val canSetAperture: Boolean
        get() = RemoteFunction.SET_APERTURE in functions

    val canSetShutterSpeed: Boolean
        get() = RemoteFunction.SET_SHUTTER_SPEED in functions

    val canSetIso: Boolean
        get() = RemoteFunction.SET_ISO in functions

    val canSetWhiteBalance: Boolean
        get() = RemoteFunction.SET_WHITE_BALANCE in functions

    val canSetBurst: Boolean
        get() = hasBurst && RemoteFunction.SET_CONTINUOUS in functions

    /** Whether [SonyRemote.setVideoMode] works. Otherwise only the camera itself can change it. */
    val canSetVideo: Boolean
        get() = RemoteFunction.SET_SHOOTING_KIND in functions

    /** In continuous shooting, the camera doesn't offer single photos. */
    val isContinuous: Boolean
        get() = !canShoot && RemoteFunction.START_CONTINUOUS in functions

    /** What the camera will report after this change. */
    public fun withBurst(isBurst: Boolean): RemoteStatus {
        val single = RemoteFunction.TAKE_PHOTO
        val continuous = RemoteFunction.START_CONTINUOUS
        val newFunctions =
            if (isBurst) {
                functions - single + continuous
            } else {
                functions - continuous + single
            }
        // Bursts have no timer.
        val timer = if (isBurst && selfTimer != null) TIMER_OFF else selfTimer
        return copy(isBurst = isBurst, selfTimer = timer, functions = newFunctions)
    }

    public companion object {
        public const val AUTO_ISO: String = "AUTO"
        public const val TIMER_OFF: Int = 0
    }
}

/** Cameras may have others. */
public enum class ExposureMode(private val sonyName: String) {
    PROGRAM("Program Auto"),
    APERTURE("Aperture"),
    SHUTTER("Shutter"),
    MANUAL("Manual"),
    INTELLIGENT_AUTO("Intelligent Auto"),
    SUPERIOR_AUTO("Superior Auto");

    public companion object {
        public fun of(sonyName: String): ExposureMode? = entries.find { mode ->
            mode.sonyName == sonyName
        }
    }
}

/** Without those that need more input, such as a color temperature. */
public enum class WhiteBalance(public val sonyName: String) {
    AUTO("Auto WB"),
    DAYLIGHT("Daylight"),
    SHADE("Shade"),
    CLOUDY("Cloudy"),
    INCANDESCENT("Incandescent"),
    FLUORESCENT_WARM_WHITE("Fluorescent: Warm White (-1)"),
    FLUORESCENT_COOL_WHITE("Fluorescent: Cool White (0)"),
    FLUORESCENT_DAY_WHITE("Fluorescent: Day White (+1)"),
    FLUORESCENT_DAYLIGHT("Fluorescent: Daylight (+2)"),
    FLASH("Flash");

    public companion object {
        public fun of(sonyName: String): WhiteBalance? = entries.find { balance ->
            balance.sonyName == sonyName
        }
    }
}

public enum class Focus(private val sonyName: String) {
    NONE("Not Focusing"),
    FOCUSING("Focusing"),
    FOCUSED("Focused"),
    FAILED("Failed");

    internal companion object {
        /** The a6400 also says it in bursts. */
        private const val FOCUSED_ON_MOVING_SUBJECT = "Focused With Following Subject Movement"

        fun of(sonyName: String): Focus? {
            if (sonyName == FOCUSED_ON_MOVING_SUBJECT) return FOCUSED
            return entries.find { focus -> focus.sonyName == sonyName }
        }
    }
}

/** A step is a third or half a stop (EV). */
public data class ExposureCompensation(
    val step: Int,
    val steps: IntRange,
    val stepsPerStop: Int,
    val canChange: Boolean = true,
) {
    public companion object {
        public const val HALVES_PER_STOP: Int = 2
        public const val THIRDS_PER_STOP: Int = 3
    }
}
