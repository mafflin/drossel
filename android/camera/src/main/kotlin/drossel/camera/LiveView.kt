package drossel.camera

import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okio.BufferedSource

/** Names for error messages. */
private const val STREAM = "live view"
private const val STREAM_ADDRESS = "live view address"
private const val STREAM_PACKET = "live view packet"

private const val PACKET_START = 0xFF.toByte()
private const val PICTURE_PACKET = 1

/** Number and time. */
private const val PACKET_DETAILS_BYTES = 6L
private const val SIZES_START = 0x24356879

private const val SIZES_REST_BYTES = 120L

/** The content's size is above these bits, the padding's size in them. */
private const val PADDING_BITS = 8
private const val PADDING_MASK = 0xFF

/** Streams what the camera sees. */
internal class LiveView(
    private val calls: RemoteCalls,
    private val timing: RemoteTiming,
    /** Null for links to anywhere but the camera. */
    private val cameraUrl: (String) -> HttpUrl?,
    private val log: (String) -> Unit,
) {
    /** See [SonyRemote.liveView]. */
    fun pictures(awaitTurn: suspend () -> Unit): Flow<ByteArray> {
        val pictures = channelFlow {
            try {
                keepStreaming(awaitTurn)
            } finally {
                withContext(NonCancellable) { stop() }
            }
        }
        return pictures.conflate()
    }

    private suspend fun ProducerScope<ByteArray>.keepStreaming(awaitTurn: suspend () -> Unit) {
        val failures = Failures()
        while (true) {
            awaitTurn()
            val problem = streamOnce(failures)
            log("The live view broke off: ${problem.reason}")
            failures.add()
            val isHopeless = failures.count >= ATTEMPTS && failures.haveLasted(timing.repeatTime)
            if (isHopeless) throw problem
            delay(timing.retryDelay)
        }
    }

    private suspend fun ProducerScope<ByteArray>.streamOnce(failures: Failures): CameraException {
        return stream { picture ->
            failures.reset()
            calls.countPicture()
            trySend(picture)
        }
    }

    /** Returns why the pictures stopped. */
    private suspend fun stream(onPicture: (ByteArray) -> Unit): CameraException {
        return try {
            // During an exposure, this waits for its end.
            val result = calls.call(RemoteFunction.START_LIVE_VIEW)
            val address = (result.firstOrNull() as? JsonPrimitive)?.contentOrNull
            val url = address?.let(cameraUrl) ?: throw CameraException.BadReply(STREAM_ADDRESS)
            calls.fetch(url) { response ->
                response.requireOk(STREAM)
                readPictures(response.body.source(), onPicture)
            }
        } catch (e: IOException) {
            CameraException.Unreachable(e)
        } catch (e: CameraException) {
            e
        }
    }

    private suspend fun stop() {
        withTimeoutOrNull(STOP_TIMEOUT) {
            try {
                calls.call(RemoteFunction.STOP_LIVE_VIEW)
            } catch (_: CameraException) {
                // The camera may be gone, or busy with a long exposure.
            }
        }
    }

    private companion object {
        const val ATTEMPTS = 3
        val STOP_TIMEOUT = 500.milliseconds
    }
}

/**
 * Reads until the stream ends, which always throws. Each packet has 8 bytes with its kind, 128 with
 * the sizes, the content, and padding.
 */
private fun readPictures(source: BufferedSource, onPicture: (ByteArray) -> Unit): Nothing {
    while (true) {
        val packet = readPacket(source)
        // Others describe the picture, like focus frames.
        val isPicture = packet.kind == PICTURE_PACKET && packet.content.isNotEmpty()
        if (isPicture) onPicture(packet.content)
    }
}

private class Packet(val kind: Int, val content: ByteArray)

private fun readPacket(source: BufferedSource): Packet {
    if (source.readByte() != PACKET_START) throw CameraException.BadReply(STREAM_PACKET)
    val kind = source.readByte().toInt()
    source.skip(PACKET_DETAILS_BYTES)
    if (source.readInt() != SIZES_START) throw CameraException.BadReply(STREAM_PACKET)
    val sizes = source.readInt()
    source.skip(SIZES_REST_BYTES)
    val contentBytes = sizes ushr PADDING_BITS
    val paddingBytes = sizes and PADDING_MASK
    val content = source.readByteArray(contentBytes.toLong())
    source.skip(paddingBytes.toLong())
    return Packet(kind, content)
}
