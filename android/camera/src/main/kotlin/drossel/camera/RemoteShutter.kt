package drossel.camera

import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Takes single photos, and never a second one by accident. */
internal class RemoteShutter(private val calls: RemoteCalls, private val timing: RemoteTiming) {
    /** Returns once the photo is on the camera's card. */
    suspend fun takePhoto() {
        try {
            calls.withoutOthers { shoot() }
        } catch (e: CameraException.Declined) {
            if (e.code == SHOOTING_FAILED) throw CameraException.NoPhotoTaken()
            throw e
        }
    }

    private suspend fun shoot() {
        try {
            calls.callPatiently(RemoteFunction.TAKE_PHOTO)
            return
        } catch (e: CameraException.Declined) {
            if (e.code != STILL_SHOOTING) throw e
        }
        awaitPhoto()
    }

    /**
     * Unlike taking a photo, this can be repeated. After a lost reply, a refusal may also mean that
     * the photo is done.
     */
    private suspend fun awaitPhoto() {
        var firstLoss: Loss? = null
        while (true) {
            delay(timing.retryDelay)
            val sent = TimeSource.Monotonic.markNow()
            val answer = askForPhoto(firstLoss)
            if (answer.isDone) return
            firstLoss = if (answer.problem == null) null else firstLoss ?: Loss(sent)
            if (answer.problem != null && isHopeless(firstLoss)) throw answer.problem
        }
    }

    /** A request without an answer. */
    private class Loss(val sent: TimeMark) {
        val failed = TimeSource.Monotonic.markNow()
    }

    private fun isHopeless(firstLoss: Loss?): Boolean {
        if (firstLoss == null) return false
        return firstLoss.sent.elapsedNow() >= timing.shootingTimeout ||
            firstLoss.failed.elapsedNow() >= timing.repeatTime
    }

    /** Without a [problem], the camera has answered, but may not be done. */
    private class PhotoAnswer(val isDone: Boolean, val problem: CameraException? = null)

    private suspend fun askForPhoto(firstLoss: Loss?): PhotoAnswer {
        val sinceFirstLoss = firstLoss?.sent?.elapsedNow() ?: Duration.ZERO
        try {
            val reply =
                withTimeoutOrNull(timing.shootingTimeout - sinceFirstLoss) {
                    calls.callPatiently(RemoteFunction.AWAIT_PHOTO)
                }
            if (reply != null) return PhotoAnswer(isDone = true)
            val timeout = SocketTimeoutException("No photo in time")
            return PhotoAnswer(isDone = false, CameraException.Unreachable(timeout))
        } catch (e: CameraException.Declined) {
            if (e.code == STILL_SHOOTING) return PhotoAnswer(isDone = false)
            if (firstLoss == null) throw e
            throw CameraException.Unreachable(IOException("Lost the reply", e))
        } catch (e: CameraException) {
            return PhotoAnswer(isDone = false, e)
        }
    }

    private companion object {
        const val SHOOTING_FAILED = 40400
        const val STILL_SHOOTING = 40403
    }
}
