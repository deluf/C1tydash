package io.github.deluf.c1tydash.led

import android.os.Build
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/** On the emulator, talks to tools/fake_mcu.py on the host (10.0.2.2) in place of a USB device. */
fun openSimulator(): SerialTransport? {
    if (Build.HARDWARE != "ranchu") return null
    val socket = Socket()
    return try {
        socket.connect(InetSocketAddress("10.0.2.2", 7333), 500)
        SocketTransport(socket)
    } catch (_: IOException) {
        socket.close()
        null
    }
}

private class SocketTransport(private val socket: Socket) : SerialTransport {
    override val name = "Simulator"
    private val buffer = ByteArray(256)

    override fun write(data: ByteArray) = socket.getOutputStream().write(data)

    override fun read(timeoutMs: Long): ByteArray {
        socket.soTimeout = timeoutMs.toInt().coerceAtLeast(1)
        return try {
            val n = socket.getInputStream().read(buffer)
            if (n < 0) throw IOException("Simulator closed")
            buffer.copyOf(n)
        } catch (_: SocketTimeoutException) {
            ByteArray(0)
        }
    }

    override fun close() = socket.close()
}
