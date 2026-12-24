#include "effects.h"

/*
 * Every effect is a pure function of the time, so it looks the same at any frame rate and never reads
 * back the previous frame (which has already been gamma corrected).
 */
namespace {

// The app draws its previews with the same palettes (LedState.kt). Apart from the rainbow, which is circular,
// they go to the middle color and back, so that the cycle has no jumps.
const TProgmemRGBPalette16 Lava_p FL_PROGMEM = {
    0x400000, 0x680000, 0x900000, 0xB80800, 0xE01800, 0xFF3000, 0xFF5800, 0xFF8000,
    0xFFA000, 0xFF8000, 0xFF5800, 0xFF3000, 0xE01800, 0xB80800, 0x900000, 0x680000,
};
const TProgmemRGBPalette16 Forest_p FL_PROGMEM = {
    0x5A3200, 0x5C3C00, 0x5C4800, 0x585400, 0x4E6000, 0x426C00, 0x367600, 0x2A8000,
    0x208A08, 0x2A8000, 0x367600, 0x426C00, 0x4E6000, 0x585400, 0x5C4800, 0x5C3C00,
};
const TProgmemRGBPalette16 Beige_p FL_PROGMEM = {
    0x96643C, 0xA2734B, 0xAE825A, 0xBA9169, 0xC6A078, 0xD1AF87, 0xDDBE96, 0xE9CDA5,
    0xF5DCB4, 0xE9CDA5, 0xDDBE96, 0xD1AF87, 0xC6A078, 0xBA9169, 0xAE825A, 0xA2734B,
};

uint16_t phase = 0;  // Position in the current cycle
CRGBPalette16 palette;

/** Integrating the speed, unlike beat16(), keeps the animation from jumping when the speed changes. */
void advanceClock(uint8_t speed) {
    static uint32_t lastMs = 0;
    static uint32_t remainder = 0;
    const uint32_t now = millis();
    const uint32_t elapsed = min(now - lastMs, uint32_t(250));  // Avoids an overflow
    lastMs = now;
    remainder += elapsed * speed * 65536UL;
    phase += remainder / 60000;
    remainder %= 60000;
}

}  // namespace

void resetEffect() {
    phase = 0;
}

void loadPalette(const Settings& s) {
    switch (s.palette) {
        case 0: palette = RainbowColors_p; break;
        case 1: palette = Lava_p; break;
        case 2: palette = Forest_p; break;
        case 3: palette = Beige_p; break;
    }
}

void drawEffect(const Settings& s, CRGB* leds, uint8_t count) {
    advanceClock(s.speed);

    switch (s.effect) {
        case OFF:
            fill_solid(leds, count, CRGB::Black);
            break;

        case STATIC:
            fill_solid(leds, count, s.color);
            break;

        case PULSE: {
            const uint8_t dimming = (32768L + cos16(phase)) >> 8;
            CRGB color = s.color;
            fill_solid(leds, count, color.nscale8(255 - scale8(s.depth, dimming)));
            break;
        }

        case CYCLE:
            fill_solid(leds, count, ColorFromPalette(palette, phase >> 8, 255, LINEARBLEND));
            break;
    }
}
