package io.github.deluf.c1tydash.led

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        assertEquals("A5 01 02 10 80 1E", Frame(2, Field.BRIGHTNESS.cmd, byteArrayOf(0x80.toByte())).encode().hex())
        assertEquals("A5 03 03 11 FF 00 00 87", Frame(3, Field.COLOR.cmd, byteArrayOf(-1, 0, 0)).encode().hex())
        assertEquals("A5 01 02 90 00 21", Frame(2, Field.BRIGHTNESS.cmd or Cmd.REPLY, byteArrayOf(0)).encode().hex())
    }

    @Test fun stateRoundTripsAndFieldsTileThePayload() {
        val state = LedState(
            brightness = 200, color = 0x123456, effect = Effect.CYCLE,
            speed = 50, depth = 1, palette = Palette.BEIGE,
            correction = 0xFFB0F0, kelvin = 2700, gamma10 = 22,
        )
        assertEquals(state, ledStateFromBytes(state.toBytes(), state.kelvin))
        assertArrayEquals(state.toBytes(), Field.entries.flatMap { it.slice(state.toBytes()).toList() }.toByteArray())
    }

    /** Mirrored around entry 8, with the first one coming again after the last. The rainbow is circular instead. */
    @Test fun palettesAreSymmetrical() {
        Palette.entries.forEach { p ->
            assertEquals(p.title, 16, p.colors.size)
            if (p != Palette.RAINBOW) for (i in 1..15) assertEquals(p.title, p.colors[i], p.colors[16 - i])
        }
    }

    /** DEFAULTS in firmware/src/main.cpp must be the same. */
    @Test fun defaults() {
        assertEquals("80 FF FF FF 01 0A CC 00 FF FF FF FF E4 CE 0A", LedState().toBytes().hex())
    }

    @Test fun temperatureTint() {
        assertEquals(0xFFFFFF, kelvinToRgb(6600))
        assertEquals(0xFF8400, kelvinToRgb(1900))
        assertTrue(kelvinToRgb(20000) and 0xFF == 0xFF && kelvinToRgb(20000) shr 16 < 200)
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
