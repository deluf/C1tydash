#pragma once
#include <FastLED.h>

enum Effect : uint8_t {
    STATIC, PULSE, CYCLE_RGB, RAINBOW, PALETTE_FLOW, GRADIENT, WIPE, CHASE,
    SCANNER, COMET, TWINKLE, FIRE, WAVES, CONFETTI, JUGGLE, STROBE,
    EFFECT_COUNT
};

constexpr uint8_t PALETTE_CUSTOM = 8;  // Built from the two colours
constexpr uint8_t PALETTE_COUNT = 9;

/** Memory layout = SET_ALL payload (docs/led-protocol.md), also what goes in the EEPROM. */
struct __attribute__((packed)) Settings {
    uint8_t power;
    uint8_t brightness;
    CRGB color1;
    CRGB color2;
    uint8_t effect;
    uint8_t speed;  // Cycles per minute
    uint8_t intensity;
    uint8_t reverse;
    uint8_t palette;
    uint8_t blend;
    CRGB correction;
    CRGB temperature;
    uint8_t dither;
    uint8_t gamma10;
    uint8_t volts;
    uint16_t maxMilliamps;  // 0 = unlimited
    uint16_t maxRefreshHz;  // 0 = unlimited

    bool valid() const {
        return power <= 1 && effect < EFFECT_COUNT && speed >= 1 && reverse <= 1
            && palette < PALETTE_COUNT && blend <= 1 && dither <= 1
            && gamma10 >= 10 && gamma10 <= 30
            && (volts > 0 || maxMilliamps == 0);
    }
};
static_assert(sizeof(Settings) == 27, "Settings must match the SET_ALL payload");
