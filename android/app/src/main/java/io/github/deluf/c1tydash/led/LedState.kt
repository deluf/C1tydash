package io.github.deluf.c1tydash.led

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** Which knobs an effect reacts to; the UI only shows the relevant ones. */
enum class Param { COLOR, PALETTE, SPEED, DEPTH }

/** Effects rendered by the firmware. The ids are part of the protocol. */
enum class Effect(val id: Int, val title: String, vararg params: Param) {
    OFF(0, "Off"),
    STATIC(1, "Static", Param.COLOR),
    PULSE(2, "Pulse", Param.COLOR, Param.SPEED, Param.DEPTH),
    CYCLE(3, "Cycle", Param.PALETTE, Param.SPEED);

    val params: Set<Param> = params.toSet()

    companion object {
        fun of(id: Int) = entries.firstOrNull { it.id == id } ?: STATIC
    }
}

/**
 * The palettes of the firmware, which only receives the id. [colors] is a copy of its 16 entries for the UI;
 * after the last one it starts over.
 */
enum class Palette(val id: Int, val title: String, vararg val colors: Int) {
    RAINBOW(
        0, "Rainbow",
        0xFF0000, 0xD52A00, 0xAB5500, 0xAB7F00, 0xABAB00, 0x56D500, 0x00FF00, 0x00D52A,
        0x00AB55, 0x0056AA, 0x0000FF, 0x2A00D5, 0x5500AB, 0x7F0081, 0xAB0055, 0xD5002B,
    ),
    LAVA(
        1, "Lava",
        0x400000, 0x680000, 0x900000, 0xB80800, 0xE01800, 0xFF3000, 0xFF5800, 0xFF8000,
        0xFFA000, 0xFF8000, 0xFF5800, 0xFF3000, 0xE01800, 0xB80800, 0x900000, 0x680000,
    ),
    FOREST(
        2, "Forest",
        0x5A3200, 0x5C3C00, 0x5C4800, 0x585400, 0x4E6000, 0x426C00, 0x367600, 0x2A8000,
        0x208A08, 0x2A8000, 0x367600, 0x426C00, 0x4E6000, 0x585400, 0x5C4800, 0x5C3C00,
    ),
    BEIGE(
        3, "Beige",
        0x96643C, 0xA2734B, 0xAE825A, 0xBA9169, 0xC6A078, 0xD1AF87, 0xDDBE96, 0xE9CDA5,
        0xF5DCB4, 0xE9CDA5, 0xDDBE96, 0xD1AF87, 0xC6A078, 0xBA9169, 0xAE825A, 0xA2734B,
    );

    companion object {
        fun of(id: Int) = entries.firstOrNull { it.id == id } ?: RAINBOW
    }
}

val SPEED_RANGE = 1..50
val KELVIN_RANGE = 1900..20000

/** 0xRRGGBB tint of a black body at [kelvin] (Tanner Helland's approximation). 6600 K is neutral. */
fun kelvinToRgb(kelvin: Int): Int {
    val t = kelvin / 100.0
    fun channel(v: Double) = v.roundToInt().coerceIn(0, 255)
    val red = if (t <= 66) 255 else channel(329.698727446 * (t - 60).pow(-0.1332047592))
    val green = channel(if (t <= 66) 99.4708025861 * ln(t) - 161.1195681661 else 288.1221695283 * (t - 60).pow(-0.0755148492))
    val blue = when {
        t >= 66 -> 255
        t <= 19 -> 0
        else -> channel(138.5177312231 * ln(t - 10) - 305.0447927307)
    }
    return (red shl 16) or (green shl 8) or blue
}

/** Everything the app can ask the strip to do. Colors are 0xRRGGBB. */
data class LedState(
    val brightness: Int = 128,
    val color: Int = 0xFFFFFF,
    val effect: Effect = Effect.STATIC,
    /** Cycles per minute. */
    val speed: Int = 10,
    /** Of [Effect.PULSE], 0 to 255. */
    val depth: Int = 204,
    val palette: Palette = Palette.RAINBOW,
    /** White balance. */
    val correction: Int = 0xFFFFFF,
    /** Color temperature in kelvin. */
    val kelvin: Int = 5000,
    /** Gamma x10; 10 means no gamma correction. */
    val gamma10: Int = 10,
)
