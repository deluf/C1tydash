package io.github.deluf.c1tydash.led

/*
 * Wire format, see docs/led-protocol.md:
 *   A5 | LEN | SEQ | CMD | PAYLOAD (LEN bytes) | CRC8(LEN..PAYLOAD)
 */
const val PROTOCOL_VERSION = 1
const val MAX_PAYLOAD = 32
private const val SOF = 0xA5
private const val OVERHEAD = 5

object Cmd {
    const val HELLO = 0x01
    const val SAVE = 0x02
    const val SET_ALL = 0x03
    const val REPLY = 0x80
}

/** Each setting is one command, whose payload is also a slice of the SET_ALL payload. */
enum class Field(val cmd: Int, val offset: Int, val size: Int) {
    POWER(0x10, 0, 1),
    BRIGHTNESS(0x11, 1, 1),
    COLOR1(0x12, 2, 3),
    COLOR2(0x13, 5, 3),
    EFFECT(0x14, 8, 1),
    SPEED(0x15, 9, 1),
    INTENSITY(0x16, 10, 1),
    DIRECTION(0x17, 11, 1),
    PALETTE(0x18, 12, 1),
    BLEND(0x19, 13, 1),
    CORRECTION(0x1A, 14, 3),
    TEMPERATURE(0x1B, 17, 3),
    DITHER(0x1C, 20, 1),
    GAMMA(0x1D, 21, 1),
    POWER_LIMIT(0x1E, 22, 3),
    MAX_REFRESH(0x1F, 25, 2);

    fun slice(all: ByteArray) = all.copyOfRange(offset, offset + size)
}

const val STATE_SIZE = 27

private fun ByteArray.u8(i: Int) = this[i].toInt() and 0xFF
private fun ByteArray.u16(i: Int) = u8(i) or (u8(i + 1) shl 8)
private fun ByteArray.rgb(i: Int) = (u8(i) shl 16) or (u8(i + 1) shl 8) or u8(i + 2)

fun LedState.toBytes(): ByteArray {
    val out = ArrayList<Int>(STATE_SIZE)
    fun rgb(c: Int) { out += c shr 16; out += c shr 8; out += c }
    fun u16(v: Int) { out += v; out += v shr 8 }
    fun flag(b: Boolean) { out += if (b) 1 else 0 }
    flag(power)
    out += brightness
    rgb(color1)
    rgb(color2)
    out += effect.id
    out += speed
    out += intensity
    flag(reverse)
    out += palette.id
    flag(blend)
    rgb(correction)
    rgb(temperature)
    flag(dither)
    out += gamma10
    out += volts
    u16(maxMilliamps)
    u16(maxRefreshHz)
    return ByteArray(out.size) { out[it].toByte() }
}

fun ledStateFromBytes(b: ByteArray): LedState? = if (b.size != STATE_SIZE) null else LedState(
    power = b.u8(0) != 0,
    brightness = b.u8(1),
    color1 = b.rgb(2),
    color2 = b.rgb(5),
    effect = Effect.of(b.u8(8)),
    speed = b.u8(9),
    intensity = b.u8(10),
    reverse = b.u8(11) != 0,
    palette = Palette.of(b.u8(12)),
    blend = b.u8(13) != 0,
    correction = b.rgb(14),
    temperature = b.rgb(17),
    dither = b.u8(20) != 0,
    gamma10 = b.u8(21),
    volts = b.u8(22),
    maxMilliamps = b.u16(23),
    maxRefreshHz = b.u16(25),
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

data class FirmwareInfo(val protocol: Int, val version: String, val synced: Boolean, val effects: Long) {
    fun supports(effect: Effect) = effects shr effect.id and 1L == 1L

    companion object {
        /** HELLO reply: status, protocol, major, minor, synced, effect bitmask (u32 LE). */
        fun parse(p: ByteArray): FirmwareInfo? = if (p.size < 9 || p.u8(0) != 0) null else FirmwareInfo(
            protocol = p.u8(1),
            version = "${p.u8(2)}.${p.u8(3)}",
            synced = p.u8(4) != 0,
            effects = p.u16(5).toLong() or (p.u16(7).toLong() shl 16),
        )
    }
}
