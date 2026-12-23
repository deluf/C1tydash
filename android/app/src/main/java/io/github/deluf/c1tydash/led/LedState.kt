package io.github.deluf.c1tydash.led

/** Which knobs an effect reacts to; the UI only shows the relevant ones. */
enum class Param { COLOR1, COLOR2, PALETTE, SPEED, INTENSITY, DIRECTION }

/** Effects rendered by the firmware. The ids are part of the protocol: never renumber them. */
enum class Effect(val id: Int, val title: String, val intensityLabel: String, vararg params: Param) {
    STATIC(0, "Static", "", Param.COLOR1),
    PULSE(1, "Pulse", "Depth", Param.COLOR1, Param.SPEED, Param.INTENSITY),
    CYCLE_RGB(2, "Cycle RGB", "", Param.SPEED),
    RAINBOW(3, "Rainbow", "Density", Param.SPEED, Param.INTENSITY, Param.DIRECTION),
    PALETTE_FLOW(4, "Palette flow", "Density", Param.PALETTE, Param.SPEED, Param.INTENSITY, Param.DIRECTION),
    GRADIENT(5, "Gradient", "", Param.COLOR1, Param.COLOR2),
    WIPE(6, "Colour wipe", "", Param.COLOR1, Param.COLOR2, Param.SPEED, Param.DIRECTION),
    CHASE(7, "Chase", "Spacing", Param.COLOR1, Param.COLOR2, Param.SPEED, Param.INTENSITY, Param.DIRECTION),
    SCANNER(8, "Scanner", "Tail", Param.COLOR1, Param.SPEED, Param.INTENSITY),
    COMET(9, "Comet", "Tail", Param.COLOR1, Param.SPEED, Param.INTENSITY, Param.DIRECTION),
    TWINKLE(10, "Twinkle", "Density", Param.COLOR1, Param.COLOR2, Param.SPEED, Param.INTENSITY),
    FIRE(11, "Fire", "Sparks", Param.SPEED, Param.INTENSITY, Param.DIRECTION),
    WAVES(12, "Waves", "Height", Param.PALETTE, Param.SPEED, Param.INTENSITY),
    CONFETTI(13, "Confetti", "Density", Param.PALETTE, Param.SPEED, Param.INTENSITY),
    JUGGLE(14, "Juggle", "Tail", Param.PALETTE, Param.SPEED, Param.INTENSITY),
    STROBE(15, "Strobe", "", Param.COLOR1, Param.SPEED);

    val params: Set<Param> = params.toSet()

    companion object {
        fun of(id: Int) = entries.firstOrNull { it.id == id } ?: STATIC
    }
}

/** FastLED's predefined palettes, plus one built from the two selected colours. [swatch] is only for the UI. */
enum class Palette(val id: Int, val title: String, vararg val swatch: Int) {
    RAINBOW(0, "Rainbow", 0xFF0000, 0xFFFF00, 0x00FF00, 0x00FFFF, 0x0000FF, 0xFF00FF),
    STRIPES(1, "Stripes", 0xFF0000, 0x000000, 0xABAB00, 0x000000, 0x00AB55, 0x000000, 0x5500AB),
    CLOUD(2, "Cloud", 0x0000FF, 0x00008B, 0x87CEEB, 0xFFFFFF),
    LAVA(3, "Lava", 0x000000, 0x8B0000, 0xFF0000, 0xFFA500, 0xFFFFFF),
    OCEAN(4, "Ocean", 0x191970, 0x00008B, 0x2E8B57, 0x00FFFF, 0x87CEFA),
    FOREST(5, "Forest", 0x006400, 0x556B2F, 0x228B22, 0x7CFC00, 0x66CDAA),
    PARTY(6, "Party", 0x5500AB, 0xB5004B, 0xE81700, 0xABAB00, 0xAB5500, 0x7F0081),
    HEAT(7, "Heat", 0x000000, 0xFF0000, 0xFFFF00, 0xFFFFFF),
    CUSTOM(8, "My colours");

    companion object {
        fun of(id: Int) = entries.firstOrNull { it.id == id } ?: RAINBOW
    }
}

/** FastLED `LEDColorCorrection` values. */
enum class Correction(val title: String, val rgb: Int) {
    LED_STRIP("LED strip (SMD5050)", 0xFFB0F0),
    PIXEL_STRING("Pixel string (8 mm)", 0xFFE08C),
    NONE("None", 0xFFFFFF),
}

/** FastLED `ColorTemperature` values. DirectSunlight is identical to "uncorrected". */
enum class Temperature(val title: String, val rgb: Int) {
    NONE("Neutral 6000K", 0xFFFFFF),
    CANDLE("Candle 1900K", 0xFF9329),
    TUNGSTEN_40W("Tungsten 2600K", 0xFFC58F),
    TUNGSTEN_100W("Tungsten 2850K", 0xFFD6AA),
    HALOGEN("Halogen 3200K", 0xFFF1E0),
    CARBON_ARC("Carbon arc 5200K", 0xFFFAF4),
    HIGH_NOON("High noon 5400K", 0xFFFFFB),
    OVERCAST("Overcast 7000K", 0xC9E2FF),
    BLUE_SKY("Blue sky 20000K", 0x409CFF),
    WARM_FLUO("Warm fluorescent", 0xFFF4E5),
    STANDARD_FLUO("Std fluorescent", 0xF4FFFA),
    COOL_FLUO("Cool fluorescent", 0xD4EBFF),
    FULL_FLUO("Full spectrum", 0xFFF4F2),
    GROW_LIGHT("Grow light", 0xFFEFF7),
    BLACK_LIGHT("Black light", 0xA700FF),
    MERCURY("Mercury vapor", 0xD8F7FF),
    SODIUM("Sodium vapor", 0xFFD1B2),
    METAL_HALIDE("Metal halide", 0xF2FCFF),
    HP_SODIUM("HP sodium", 0xFFB74C),
}

/** Everything the app can ask the strip to do. Colours are 0xRRGGBB. */
data class LedState(
    val power: Boolean = true,
    val brightness: Int = 128,
    val color1: Int = 0xFF8C32,
    val color2: Int = 0x0050FF,
    val effect: Effect = Effect.STATIC,
    val speed: Int = 30,
    val intensity: Int = 128,
    val reverse: Boolean = false,
    val palette: Palette = Palette.RAINBOW,
    val blend: Boolean = true,
    val correction: Int = Correction.LED_STRIP.rgb,
    val temperature: Int = Temperature.NONE.rgb,
    val dither: Boolean = true,
    /** Gamma x10; 10 means no gamma correction. */
    val gamma10: Int = 10,
    val volts: Int = 5,
    /** Current budget for FastLED's power limiter, 0 = unlimited. */
    val maxMilliamps: Int = 2000,
    /** 0 = unlimited. */
    val maxRefreshHz: Int = 0,
)
