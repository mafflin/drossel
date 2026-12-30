package drossel.camera

import drossel.camera.FakeRemote.Model

/** The video mode of a [FakeRemote], as recorded from the real cameras. */
class FakeVideo(private val state: FakeRemoteState, private val model: Model) {
    /** How often the camera accepts a stop, but goes on recording. */
    @Volatile var ignoredStops = 0

    /** Whether the camera replies first, and only then starts, stops or switches in steps. */
    @Volatile var isSlow = false

    /** Can't be changed while recording. */
    private val lockedSetting = if (model == Model.A5100) SHOOTING_KIND else WHITE_BALANCE

    val isRecording: Boolean
        get() = RECORDING in state.status

    /** Only the a6400 has it, and the app can't turn it. */
    fun turnDial(toVideo: Boolean) = show(isVideo = toVideo)

    /** Also what happens when the card is full. */
    fun stopOnCamera() {
        state.status = state.status.replace(RECORDING, IDLE).replace(NAMES, "$NAMES$lockedSetting,")
        replaceOnA5100(STOP, START)
    }

    /** Also what happens when someone presses the camera's own button. */
    fun startOnCamera() {
        state.status = state.status.replace(IDLE, RECORDING).replace("$lockedSetting,", "")
        replaceOnA5100(START, STOP)
    }

    /** The reply. Null for functions that have nothing to do with videos. */
    internal fun act(method: String, request: String): String? =
        when (method) {
            SonyFunction.SET_SHOOTING_KIND -> switch(isVideo = "\"movie\"" in request)
            SonyFunction.START_VIDEO -> start()
            SonyFunction.STOP_VIDEO -> stop()
            else -> null
        }

    private fun switch(isVideo: Boolean): String {
        if (SHOOTING_KIND !in state.status) return FakeRemote.DECLINED
        if (isSlow) switchSlowly(isVideo) else show(isVideo)
        return FakeRemote.OK
    }

    /** Like the a5100: first the functions, then the mode, and for photos then the exposure. */
    private fun switchSlowly(isVideo: Boolean) {
        val target = statusOf(isVideo)
        val functions = checkNotNull(FUNCTIONS.find(target)).value
        state.status = state.status.replace(FUNCTIONS) { functions }
        changeSoon {
            state.status =
                if (isVideo) target else target.replace(":-9,", ":-6,").replace(":9,", ":6,")
            changeSoon { state.status = target }
        }
    }

    /** The a6400 always offers both. */
    private fun replaceOnA5100(function: String, other: String) {
        if (model == Model.A5100) state.status = state.status.replace(function, other)
    }

    private fun start(): String {
        if (START !in state.status || isRecording) return FakeRemote.DECLINED
        changeSoon(::startOnCamera)
        return FakeRemote.OK
    }

    private fun stop(): String {
        if (!isRecording) return FakeRemote.DECLINED
        if (ignoredStops > 0) ignoredStops-- else changeSoon(::stopOnCamera)
        return STOPPED
    }

    private fun changeSoon(change: () -> Unit) {
        if (!isSlow) return change()
        Thread {
            Thread.sleep(SLOW_MS)
            change()
        }
            .start()
    }

    private fun show(isVideo: Boolean) {
        state.status = statusOf(isVideo)
    }

    private fun statusOf(isVideo: Boolean): String {
        val name = if (isVideo) "status-video" else "status"
        return resource("${model.folder}/$name.json")
    }

    private companion object {
        const val IDLE = "\"cameraStatus\":\"IDLE\""
        const val RECORDING = "\"cameraStatus\":\"MovieRecording\""
        const val START = "\"${SonyFunction.START_VIDEO}\""
        const val STOP = "\"${SonyFunction.STOP_VIDEO}\""
        const val SHOOTING_KIND = "\"${SonyFunction.SET_SHOOTING_KIND}\""
        const val WHITE_BALANCE = "\"${SonyFunction.SET_WHITE_BALANCE}\""
        const val NAMES = "\"names\":["
        const val STOPPED = """{"id":1,"result":[""]}"""
        const val SLOW_MS = 150L

        val FUNCTIONS = Regex("\"names\":\\[[^]]*]")
    }
}
