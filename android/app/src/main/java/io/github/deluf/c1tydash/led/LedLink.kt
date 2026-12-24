package io.github.deluf.c1tydash.led

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/** A raw byte pipe to the microcontroller. All calls may block and throw [IOException]. */
interface SerialTransport {
    val name: String
    fun write(data: ByteArray)
    /** Returns whatever arrived, or an empty array after [timeoutMs]. */
    fun read(timeoutMs: Long): ByteArray
    fun close()
}

sealed interface LinkStatus {
    data object Disconnected : LinkStatus
    data object NoPermission : LinkStatus
    data class Connecting(val device: String) : LinkStatus
    data class Incompatible(val protocol: Int) : LinkStatus
    /** [saved] are the settings the strip starts with at power-on, in the format of [toBytes]. */
    data class Connected(val firmware: FirmwareInfo, val saved: List<Byte>) : LinkStatus
}

class LinkTiming(
    val helloTimeout: Long = 500,
    val ackTimeout: Long = 100,
    val saveTimeout: Long = 500,
    val attempts: Int = 5,
    val heartbeat: Long = 2000,
    val giveUp: Long = 10_000,
)

/**
 * Keeps the microcontroller in the state the app wants.
 *
 * Rather than queueing commands, it compares the desired state with the last acknowledged one and
 * sends the differences one at a time. A slider drag therefore collapses into as many updates as the
 * link can take, and always ends on the final value.
 */
class LedLink(
    private val desired: () -> LedState,
    private val status: MutableStateFlow<LinkStatus>,
    private val timing: LinkTiming = LinkTiming(),
) {
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val requests = Channel<Request>(Channel.UNLIMITED)
    private var seq = 0

    private class Request(val cmd: Int, val payload: ByteArray, val timeout: Long) {
        val result = CompletableDeferred<Boolean>()
    }

    fun stateChanged() { wake.trySend(Unit) }

    /** Asks the firmware to remember the current settings; false if it did not confirm. */
    suspend fun save() = request(Cmd.SAVE, timeout = timing.saveTimeout)

    /** Lights only the given LED, or ends the test with [NO_LED]; false if the firmware did not confirm. */
    suspend fun testLed(led: Int) = request(Cmd.TEST_LED, byteArrayOf(led.toByte()))

    private suspend fun request(
        cmd: Int, payload: ByteArray = ByteArray(0), timeout: Long = timing.ackTimeout,
    ): Boolean {
        val request = Request(cmd, payload, timeout)
        requests.send(request)
        stateChanged()
        try {
            return withTimeoutOrNull(4000) { request.result.await() } ?: false
        } finally {
            request.result.cancel()  // Has no effect if completed, otherwise it must not be sent any more
        }
    }

    /** Runs until the device goes away (IOException) or never answers the handshake (returns). */
    suspend fun run(transport: SerialTransport) {
        val session = Session(transport)
        while (true) {
            val firmware = session.handshake() ?: return
            session.sync(firmware)
        }
    }

    private inner class Session(private val transport: SerialTransport) {
        private val parser = FrameParser()

        suspend fun handshake(): FirmwareInfo? {
            status.value = LinkStatus.Connecting(transport.name)
            val giveUpAt = now() + timing.giveUp
            while (now() < giveUpAt) {
                val info = hello() ?: continue
                if (info.protocol == PROTOCOL_VERSION) return info
                status.value = LinkStatus.Incompatible(info.protocol)
                delay(timing.heartbeat)
            }
            return null
        }

        /** Returns when the firmware stops answering or has rebooted. */
        suspend fun sync(firmware: FirmwareInfo) {
            var acked = desired().toBytes()
            if (exchange(Cmd.SET_ALL, acked)?.isOk() != true) {
                // Without this pause a firmware that refuses SET_ALL would be hammered in a tight loop.
                delay(timing.helloTimeout)
                return
            }
            val saved = exchange(Cmd.GET_SAVED)?.takeIf { it.isOk() && it.size == 1 + STATE_SIZE } ?: return
            status.value = LinkStatus.Connected(firmware, saved.drop(1))
            while (true) {
                val target = desired().toBytes()
                val field = Field.entries.firstOrNull { !it.slice(acked).contentEquals(it.slice(target)) }
                if (field != null) {
                    val value = field.slice(target)
                    exchange(field.cmd, value) ?: return
                    // A refused value counts as delivered, retrying it would never help.
                    acked = acked.copyOf().also { value.copyInto(it, field.offset) }
                    continue
                }
                val request = requests.tryReceive().getOrNull()
                if (request != null) {
                    if (!request.result.isCancelled) {
                        val ok = exchange(request.cmd, request.payload, request.timeout)?.isOk() == true
                        if (ok && request.cmd == Cmd.SAVE) status.value = LinkStatus.Connected(firmware, acked.toList())
                        request.result.complete(ok)
                    }
                    continue
                }
                if (withTimeoutOrNull(timing.heartbeat) { wake.receive() } == null) {
                    // "synced" is cleared by a reboot, for example a brown-out while cranking the engine.
                    val info = (1..3).firstNotNullOfOrNull { hello() }
                    if (info?.synced != true) return
                }
            }
        }

        private suspend fun hello() =
            exchange(Cmd.HELLO, timeout = timing.helloTimeout, attempts = 1)?.let(FirmwareInfo::parse)

        private fun ByteArray.isOk() = this[0].toInt() == 0

        /** Sends a request until it is answered. All requests are idempotent, so repeating them is safe. */
        private suspend fun exchange(
            cmd: Int,
            payload: ByteArray = ByteArray(0),
            timeout: Long = timing.ackTimeout,
            attempts: Int = timing.attempts,
        ): ByteArray? = runInterruptible {
            seq = (seq + 1) and 0xFF
            val request = Frame(seq, cmd, payload).encode()
            repeat(attempts) {
                transport.write(request)
                val deadline = now() + timeout
                var left = timeout
                while (left > 0) {
                    parser.feed(transport.read(left)).firstOrNull {
                        it.seq == seq && it.cmd == (cmd or Cmd.REPLY) && it.payload.isNotEmpty()
                    }?.let { return@runInterruptible it.payload }
                    left = deadline - now()
                }
            }
            null
        }
    }

    private fun now() = System.nanoTime() / 1_000_000
}
