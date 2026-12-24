package io.github.deluf.c1tydash.led

/*
 * Wire format, see docs/led-protocol.md:
 *   A5 | LEN | SEQ | CMD | PAYLOAD (LEN bytes) | CRC8(LEN..PAYLOAD)
 */
const val PROTOCOL_VERSION = 5
const val MAX_PAYLOAD = 32
private const val SOF = 0xA5
private const val OVERHEAD = 5

object Cmd {
    const val HELLO = 0x01
    const val SAVE = 0x02
    const val SET_ALL = 0x03
    const val TEST_LED = 0x04
    const val GET_SAVED = 0x05
    const val REPLY = 0x80
}

/** Payload of [Cmd.TEST_LED] that ends the test. */
const val NO_LED = 0xFF

/** Each setting is one command, whose payload is also a slice of the SET_ALL payload. */
enum class Field(val cmd: Int, val offset: Int, val size: Int) {
    BRIGHTNESS(0x10, 0, 1),
    COLOR(0x11, 1, 3),
    EFFECT(0x12, 4, 1),
    SPEED(0x13, 5, 1),
    DEPTH(0x14, 6, 1),
    PALETTE(0x15, 7, 1),
    CORRECTION(0x16, 8, 3),
    TEMPERATURE(0x17, 11, 3),
    GAMMA(0x18, 14, 1);

    fun slice(all: ByteArray) = all.copyOfRange(offset, offset + size)
}

const val STATE_SIZE = 15

private fun ByteArray.u8(i: Int) = this[i].toInt() and 0xFF
private fun ByteArray.rgb(i: Int) = (u8(i) shl 16) or (u8(i + 1) shl 8) or u8(i + 2)

fun LedState.toBytes(): ByteArray {
    val out = ArrayList<Int>(STATE_SIZE)
    fun rgb(c: Int) { out += c shr 16; out += c shr 8; out += c }
    out += brightness
    rgb(color)
    out += effect.id
    out += speed
    out += depth
    out += palette.id
    rgb(correction)
    rgb(kelvinToRgb(kelvin))
    out += gamma10
    return ByteArray(out.size) { out[it].toByte() }
}

/** The inverse of [toBytes], except for the temperature, which cannot be recovered from its tint. */
fun ledStateFromBytes(b: ByteArray, kelvin: Int): LedState? = if (b.size != STATE_SIZE) null else LedState(
    brightness = b.u8(0),
    color = b.rgb(1),
    effect = Effect.of(b.u8(4)),
    speed = b.u8(5),
    depth = b.u8(6),
    palette = Palette.of(b.u8(7)),
    correction = b.rgb(8),
    kelvin = kelvin,
    gamma10 = b.u8(14),
)

/** CRC-8/SMBUS: poly 0x07, init 0x00, no reflection, no final xor. */
fun crc8(data: ByteArray, from: Int, to: Int): Int {
    var crc = 0
    for (i in from until to) {
        crc = crc xor data.u8(i)
        repeat(8) { crc = if (crc and 0x80 != 0) (crc shl 1) xor 0x07 else crc shl 1 }
        crc = crc and 0xFF
    }
    return crc
}

class Frame(val seq: Int, val cmd: Int, val payload: ByteArray = ByteArray(0)) {
    fun encode(): ByteArray {
        require(payload.size <= MAX_PAYLOAD)
        val out = ByteArray(payload.size + OVERHEAD)
        out[0] = SOF.toByte()
        out[1] = payload.size.toByte()
        out[2] = seq.toByte()
        out[3] = cmd.toByte()
        payload.copyInto(out, 4)
        out[out.size - 1] = crc8(out, 1, out.size - 1).toByte()
        return out
    }
}

/** Incremental decoder. Skips noise (such as bootloader output) and resynchronises after corruption. */
class FrameParser {
    private var buffer = ByteArray(0)

    fun feed(data: ByteArray): List<Frame> {
        buffer += data
        val frames = mutableListOf<Frame>()
        var i = 0
        while (i < buffer.size) {
            if (buffer.u8(i) != SOF) { i++; continue }
            if (i + 1 >= buffer.size) break
            val len = buffer.u8(i + 1)
            if (len > MAX_PAYLOAD) { i++; continue }
            val end = i + len + OVERHEAD
            if (end > buffer.size) break
            if (crc8(buffer, i + 1, end - 1) != buffer.u8(end - 1)) { i++; continue }
            frames += Frame(buffer.u8(i + 2), buffer.u8(i + 3), buffer.copyOfRange(i + 4, end - 1))
            i = end
        }
        buffer = buffer.copyOfRange(i, buffer.size)
        return frames
    }
}

data class FirmwareInfo(val protocol: Int, val version: String, val synced: Boolean, val ledCount: Int) {
    companion object {
        /** HELLO reply: status, protocol, major, minor, synced, LED count. */
        fun parse(p: ByteArray): FirmwareInfo? = if (p.size < 6 || p.u8(0) != 0) null else FirmwareInfo(
            protocol = p.u8(1),
            version = "${p.u8(2)}.${p.u8(3)}",
            synced = p.u8(4) != 0,
            ledCount = p.u8(5),
        )
    }
}
