package drossel.camera

import java.net.InetAddress
import java.net.Socket
import java.net.SocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.SocketFactory

private const val NOT_USED = "Not used"

/** Makes real connections, and remembers how long each one may take. */
internal class TimeoutRecorder : SocketFactory() {
    /** In milliseconds. */
    val timeouts = CopyOnWriteArrayList<Int>()

    override fun createSocket(): Socket = RecordingSocket()

    override fun createSocket(host: String, port: Int) = error(NOT_USED)

    override fun createSocket(host: InetAddress, port: Int) = error(NOT_USED)

    override fun createSocket(
        host: String,
        port: Int,
        localHost: InetAddress,
        localPort: Int,
    ) = error(NOT_USED)

    override fun createSocket(
        host: InetAddress,
        port: Int,
        localHost: InetAddress,
        localPort: Int,
    ) = error(NOT_USED)

    private inner class RecordingSocket : Socket() {
        override fun connect(endpoint: SocketAddress, timeout: Int) {
            timeouts += timeout
            super.connect(endpoint, timeout)
        }
    }
}
