package drossel.camera

import com.sun.net.httpserver.HttpExchange

/** Sends pictures like a camera, or whatever else a test wants. */
class FakeLiveView(private val exchange: HttpExchange) {
    fun picture(jpeg: ByteArray) = packet(1, jpeg)

    fun packet(kind: Int, content: ByteArray, padding: Int = 0) =
        bytes(
            byteArrayOf(-1, kind.toByte(), 0, 0, 0, 0, 0, 0, 0x24, 0x35, 0x68, 0x79) +
                byteArrayOf(
                    (content.size shr 16).toByte(),
                    (content.size shr 8).toByte(),
                    content.size.toByte(),
                ) +
                padding.toByte() +
                ByteArray(120) +
                content +
                ByteArray(padding)
        )

    fun bytes(bytes: ByteArray) {
        exchange.responseBody.write(bytes)
        exchange.responseBody.flush()
    }
}
