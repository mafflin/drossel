package drossel.camera

import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Takes single photos, and never a second one by accident. */
internal class RemoteShutter(private val calls: RemoteCalls, private val timing: RemoteTiming) {
    /**
     * Returns once the photo is on the camera's card. The result is where its preview is, or null
     * if the camera has none.
     */
    suspend fun takePhoto(): HttpUrl? {
        try {
            val reply = calls.withoutOthers { shoot() }
            return previewUrl(reply)
        } catch (e: CameraException.Declined) {
            if (e.code == SHOOTING_FAILED) throw CameraException.NoPhotoTaken()
            throw e
        }
    }

    private suspend fun shoot(): JsonArray {
        try {
            return calls.callPatiently(RemoteFunction.TAKE_PHOTO)
        } catch (e: CameraException.Declined) {
            if (e.code != STILL_SHOOTING) throw e
        }
        return awaitPhoto()
    }

    /**
     * Unlike taking a photo, this can be repeated. After a lost reply, a refusal may also mean that
     * the photo is done.
     */
    private suspend fun awaitPhoto(): JsonArray {
        var firstLoss: Loss? = null
        while (true) {
            delay(timing.retryDelay)
            val sent = TimeSource.Monotonic.markNow()
            val answer = askForPhoto(firstLoss)
            if (answer is PhotoAnswer.Done) return answer.reply
            firstLoss =
                if (answer is PhotoAnswer.Lost) keepTrying(answer, firstLoss, sent) else null
        }
    }

    /** Fails if there have been no answers for too long. */
    private fun keepTrying(answer: PhotoAnswer.Lost, firstLoss: Loss?, sent: TimeMark): Loss {
        val loss = firstLoss ?: Loss(sent)
        if (isHopeless(loss)) throw answer.problem
        return loss
    }

    /** A request without an answer. */
    private class Loss(val sent: TimeMark) {
        val failed = TimeSource.Monotonic.markNow()
    }

    private fun isHopeless(firstLoss: Loss): Boolean =
        firstLoss.sent.elapsedNow() >= timing.shootingTimeout ||
            firstLoss.failed.elapsedNow() >= timing.repeatTime

    private sealed interface PhotoAnswer {
        class Done(val reply: JsonArray) : PhotoAnswer

        data object StillShooting : PhotoAnswer

        class Lost(val problem: CameraException) : PhotoAnswer
    }

    private suspend fun askForPhoto(firstLoss: Loss?): PhotoAnswer {
        val sinceFirstLoss = firstLoss?.sent?.elapsedNow() ?: Duration.ZERO
        try {
            val reply =
                withTimeoutOrNull(timing.shootingTimeout - sinceFirstLoss) {
                    calls.callPatiently(RemoteFunction.AWAIT_PHOTO)
                }
            return if (reply == null) PhotoAnswer.Lost(timeout()) else PhotoAnswer.Done(reply)
        } catch (e: CameraException.Declined) {
            return answerFor(e, firstLoss)
        } catch (e: CameraException) {
            return PhotoAnswer.Lost(e)
        }
    }

    private fun timeout() = CameraException.Unreachable(SocketTimeoutException("No photo in time"))

    private fun answerFor(refusal: CameraException.Declined, firstLoss: Loss?): PhotoAnswer {
        if (refusal.code == STILL_SHOOTING) return PhotoAnswer.StillShooting
        if (firstLoss == null) throw refusal
        throw CameraException.Unreachable(IOException("Lost the reply", refusal))
    }

    /** The reply has a list of addresses inside a list. */
    private fun previewUrl(reply: JsonArray): HttpUrl? {
        val addresses = reply.firstOrNull().texts()
        return addresses.firstOrNull()?.toHttpUrlOrNull()
    }

    private companion object {
        const val SHOOTING_FAILED = 40400
        const val STILL_SHOOTING = 40403
    }
}
