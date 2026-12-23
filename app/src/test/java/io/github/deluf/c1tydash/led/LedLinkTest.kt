package io.github.deluf.c1tydash.led

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** In-memory firmware that can drop requests or replies, reject commands and reboot. */
private class FakeMcu : SerialTransport {
    override val name = "fake"
    private val parser = FrameParser()
    private val out = LinkedBlockingQueue<ByteArray>()
    val seen = CopyOnWriteArrayList<Int>()
    @Volatile var state = ByteArray(STATE_SIZE)
    @Volatile var synced = false
    @Volatile var protocol = PROTOCOL_VERSION
    @Volatile var dropRequest: (Int) -> Boolean = { false }
    @Volatile var dropReply: (Int) -> Boolean = { false }
    @Volatile var reject: Int? = null
    private var count = 0

    override fun write(data: ByteArray) = parser.feed(data).forEach { f ->
        val n = count++
        if (dropRequest(n)) return@forEach
        seen += f.cmd
        val status: Byte = if (f.cmd == reject) 3 else 0
        var reply = byteArrayOf(status)
        when (f.cmd) {
            Cmd.HELLO -> reply = byteArrayOf(0, protocol.toByte(), 1, 2, if (synced) 1 else 0, -1, -1, 0, 0)
            Cmd.SET_ALL -> { state = f.payload; synced = true }
            Cmd.SAVE -> Unit
            else -> if (status == 0.toByte()) {
                state = state.copyOf().also { f.payload.copyInto(it, Field.entries.first { e -> e.cmd == f.cmd }.offset) }
            }
        }
        if (!dropReply(n)) out.put(Frame(f.seq, f.cmd or Cmd.REPLY, reply).encode())
    }

    override fun read(timeoutMs: Long) = out.poll(timeoutMs, TimeUnit.MILLISECONDS) ?: ByteArray(0)
    override fun close() = Unit
}

class LedLinkTest {
    private val desired = MutableStateFlow(LedState())
    private val status = MutableStateFlow<LinkStatus>(LinkStatus.Disconnected)
    private val link = LedLink({ desired.value }, status, LinkTiming(50, 20, 50, 5, 60, 400))

    private fun test(mcu: FakeMcu, body: suspend CoroutineScope.() -> Unit) = runBlocking {
        val job = launch(Dispatchers.IO) { link.run(mcu) }
        try { withTimeout(5000) { body() } } finally { job.cancelAndJoin() }
    }

    private suspend fun until(check: () -> Boolean) { while (!check()) delay(5) }
    private fun FakeMcu.matches() = state.contentEquals(desired.value.toBytes())
    private fun set(s: LedState) { desired.value = s; link.stateChanged() }

    @Test fun pushesFullStateOnConnectThenOnlyDifferences() {
        val mcu = FakeMcu()
        test(mcu) {
            until { status.value is LinkStatus.Connected }
            assertTrue(mcu.matches())
            set(LedState(brightness = 10, effect = Effect.FIRE))
            until { mcu.matches() }
            assertEquals(
                listOf(Field.BRIGHTNESS.cmd, Field.EFFECT.cmd),
                mcu.seen.filter { it != Cmd.HELLO && it != Cmd.SET_ALL },
            )
        }
    }

    @Test fun recoversFromLostRequestsAndReplies() {
        val mcu = FakeMcu().apply { dropRequest = { it % 3 == 0 }; dropReply = { it % 4 == 1 } }
        test(mcu) {
            until { status.value is LinkStatus.Connected }
            for (b in 0..100) { set(LedState(brightness = b, speed = 255 - b)); delay(1) }
            until { mcu.matches() }
        }
    }

    @Test fun resendsEverythingAfterMicrocontrollerReboot() {
        val mcu = FakeMcu()
        test(mcu) {
            until { status.value is LinkStatus.Connected }
            mcu.state = ByteArray(STATE_SIZE)
            mcu.synced = false
            until { mcu.matches() }
        }
    }

    @Test fun reportsRejectedSettingWithoutGettingStuck() {
        val mcu = FakeMcu().apply { reject = Field.GAMMA.cmd }
        test(mcu) {
            until { status.value is LinkStatus.Connected }
            set(LedState(gamma10 = 22, maxRefreshHz = 100))
            until { (status.value as? LinkStatus.Connected)?.rejected == Field.GAMMA }
            until { Field.MAX_REFRESH.cmd in mcu.seen }
            assertEquals(1, mcu.seen.count { it == Field.GAMMA.cmd })
        }
    }

    @Test fun saveIsConfirmed() = test(FakeMcu()) {
        until { status.value is LinkStatus.Connected }
        assertTrue(link.save())
    }

    @Test fun refusesOtherProtocolVersions() {
        val mcu = FakeMcu().apply { protocol = 9 }
        test(mcu) {
            until { status.value == LinkStatus.Incompatible(9) }
            assertTrue(Cmd.SET_ALL !in mcu.seen)
        }
    }

    @Test fun givesUpOnSilentDevice() = runBlocking {
        withTimeout(3000) { link.run(FakeMcu().apply { dropRequest = { true } }) }
    }
}
