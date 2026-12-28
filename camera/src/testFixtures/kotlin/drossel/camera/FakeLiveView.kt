package drossel.camera

import com.sun.net.httpserver.HttpExchange
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import javax.imageio.ImageIO

private const val PICTURE_PACKET = 1
private const val PACKET_START: Byte = -1

/** The packet's number and time, which the app ignores. */
private val PACKET_DETAILS = ByteArray(6)
private val SIZES_START = byteArrayOf(0x24, 0x35, 0x68, 0x79)

/** The rest of the sizes, which the app ignores too. */
private val SIZES_REST = ByteArray(120)

private const val PICTURE_WIDTH = 640
private const val PICTURE_HEIGHT = 424
private val SKY_BLUE = Color(0x4FA3D9)

/** Sends pictures like a camera, or whatever else a test wants. */
class FakeLiveView(private val exchange: HttpExchange) {
    fun picture(jpeg: ByteArray) = packet(PICTURE_PACKET, jpeg)

    fun packet(kind: Int, content: ByteArray, padding: Int = 0) {
        val kindPart = byteArrayOf(PACKET_START, kind.toByte()) + PACKET_DETAILS
        // The content's size takes three bytes, and the padding's size the last one.
        val sizes = ByteBuffer.allocate(Int.SIZE_BYTES).putInt(content.size shl Byte.SIZE_BITS)
        val sizesPart = SIZES_START + sizes.array().dropLast(1) + padding.toByte() + SIZES_REST
        bytes(kindPart + sizesPart + content + ByteArray(padding))
    }

    fun bytes(bytes: ByteArray) {
        exchange.responseBody.write(bytes)
        exchange.responseBody.flush()
    }
}

/** Has the size of a real picture. */
internal fun drawPicture(): ByteArray {
    val image = BufferedImage(PICTURE_WIDTH, PICTURE_HEIGHT, BufferedImage.TYPE_INT_RGB)
    image.createGraphics().apply {
        color = SKY_BLUE
        fillRect(0, 0, PICTURE_WIDTH, PICTURE_HEIGHT)
        dispose()
    }
    val jpeg = ByteArrayOutputStream()
    ImageIO.write(image, "jpg", jpeg)
    return jpeg.toByteArray()
}
