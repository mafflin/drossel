package drossel.camera

import drossel.camera.FakeRemote.Model

private val SETTING_FUNCTIONS = Regex(""""set\w+",\s*""")

/** Takes the place of the function for the self-timer, which bursts don't have. */
private const val NO_SELF_TIMER = "noSelfTimer"

private val SHOOTING_MODE = Regex("\"contShootingMode\":\"(Single|Continuous)\"")

/** What a [FakeRemote] reports, and how calls change it. */
class FakeRemoteState(private val model: Model) {
    @Volatile var status: String = resource("${model.folder}/status.json")

    val burst = FakeBurst()

    @Volatile private var isShooting = model == Model.A6400
    @Volatile private var isFocusHeld = false

    /** Leaves entries out of the status, like the a6400 in the first seconds. */
    fun leaveOut(vararg types: String) {
        for (type in types) status = status.without(type)
    }

    /** The reply with the functions that the camera offers now. */
    internal fun listFunctions(): String {
        val name = if (isShooting) "functions" else "functions-before"
        return resource("${model.folder}/$name.json")
    }

    /** The reply to a request for the status. */
    internal fun report(request: String): String {
        val isTooNew = model == Model.A5100 && "\"version\":\"1.0\"" !in request
        if (isTooNew) return FakeRemote.error(FakeRemote.VERSION_TOO_NEW, "1.1")
        return if (isFocusHeld) statusWhileHeld() else burst.showIn(status)
    }

    internal fun act(method: String, request: String) {
        when (method) {
            SonyFunction.START_SHOOTING_MODE -> isShooting = true
            SonyFunction.HOLD_FOCUS -> isFocusHeld = true
            SonyFunction.RELEASE_FOCUS -> isFocusHeld = false
            SonyFunction.SET_CONTINUOUS -> setShootingMode(request)
            SonyFunction.START_CONTINUOUS -> burst.start()
            SonyFunction.STOP_CONTINUOUS -> burst.stop()
        }
    }

    /** Applies a changed setting. */
    internal fun takeOver(method: String, request: String) {
        val name =
            when (method) {
                SonyFunction.SET_EXPOSURE_COMPENSATION -> StatusField.EXPOSURE_COMPENSATION
                SonyFunction.SET_SELF_TIMER -> StatusField.SELF_TIMER
                SonyFunction.SET_APERTURE -> StatusField.APERTURE
                SonyFunction.SET_SHUTTER_SPEED -> StatusField.SHUTTER_SPEED
                SonyFunction.SET_ISO -> StatusField.ISO
                SonyFunction.SET_WHITE_BALANCE -> StatusField.WHITE_BALANCE
                else -> return
            }
        val value = Regex("""\[($STATUS_VALUE)""").find(request)!!.groupValues[1]
        status = status.withValue(name, value)
    }

    private fun setShootingMode(request: String) =
        if ("Continuous" in request) useBursts() else useSinglePhotos()

    private fun useBursts() {
        status =
            status
                .withFunction(SonyFunction.TAKE_PHOTO, SonyFunction.START_CONTINUOUS)
                .withFunction(SonyFunction.SET_SELF_TIMER, NO_SELF_TIMER)
                .replace(SHOOTING_MODE, "\"contShootingMode\":\"Continuous\"")
    }

    private fun useSinglePhotos() {
        status =
            status
                .withFunction(SonyFunction.START_CONTINUOUS, SonyFunction.TAKE_PHOTO)
                .withFunction(NO_SELF_TIMER, SonyFunction.SET_SELF_TIMER)
                .replace(SHOOTING_MODE, "\"contShootingMode\":\"Single\"")
    }

    /** The a6400 leaves out settings, the self-timer and the white balance. */
    private fun statusWhileHeld() =
        status
            .with(StatusField.WHITE_BALANCE, "")
            .replace(SETTING_FUNCTIONS, "")
            .withoutChoices()
            .without(StatusEntry.SELF_TIMER)
}
