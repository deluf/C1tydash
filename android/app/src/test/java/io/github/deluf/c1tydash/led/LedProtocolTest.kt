package io.github.deluf.c1tydash.led

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

private fun ByteArray.hex() = joinToString(" ") { "%02X".format(it) }

class LedProtocolTest {
    @Test fun crcMatchesStandardCheckValue() {
        val data = "123456789".toByteArray()
        assertEquals(0xF4, crc8(data, 0, data.size))
    }

    /** The same frames are listed as examples in docs/led-protocol.md. */
    @Test fun documentedFrames() {
        assertEquals("A5 00 01 01 12", Frame(1, Cmd.HELLO).encode().hex())
        assertEquals("A5 01 02 11 80 0B", Frame(2, Field.BRIGHTNESS.cmd, byteArrayOf(0x80.toByte())).encode().hex())
        assertEquals("A5 03 03 12 FF 00 00 BD", Frame(3, Field.COLOR1.cmd, byteArrayOf(-1, 0, 0)).encode().hex())
        assertEquals("A5 01 02 91 00 34", Frame(2, Field.BRIGHTNESS.cmd or Cmd.REPLY, byteArrayOf(0)).encode().hex())
    }

    @Test fun stateRoundTripsAndFieldsTileThePayload() {
        val state = LedState(
            power = false, brightness = 200, color1 = 0x123456, color2 = 0xFEDCBA, effect = Effect.STROBE,
            speed = 255, intensity = 1, reverse = true, palette = Palette.CUSTOM, blend = false,
            correction = 0xFFB0F0, temperature = 0x409CFF, dither = false, gamma10 = 22,
            maxMilliamps = 10000, maxRefreshHz = 400,
        )
        assertEquals(state, ledStateFromBytes(state.toBytes()))
        assertArrayEquals(state.toBytes(), Field.entries.flatMap { it.slice(state.toBytes()).toList() }.toByteArray())
    }

    @Test fun parserSurvivesNoiseCorruptionAndSplitReads() {
        val good = Frame(7, 0x90, byteArrayOf(0)).encode()
        val corrupt = good.copyOf().also { it[4] = 9 }
        val stream = byteArrayOf(1, 0xA5.toByte(), 0x7F) + corrupt + good + good
        val parser = FrameParser()
        val frames = stream.toList().flatMap { parser.feed(byteArrayOf(it)) }
        assertEquals(listOf(7, 7), frames.map { it.seq })
    }
}
