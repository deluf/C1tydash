#pragma once
#include <FastLED.h>

enum Effect : uint8_t { OFF, STATIC, PULSE, CYCLE, EFFECT_COUNT };

constexpr uint8_t PALETTE_COUNT = 4;
constexpr uint8_t MAX_SPEED = 50;

/** Memory layout = SET_ALL payload (docs/led-protocol.md), also what goes in the EEPROM. */
struct __attribute__((packed)) Settings {
    uint8_t brightness;
    CRGB color;
    uint8_t effect;
    uint8_t speed;  // Cycles per minute
    uint8_t depth;  // Of Pulse
    uint8_t palette;
    CRGB correction;
    CRGB temperature;
    uint8_t gamma10;

    bool valid() const {
        return effect < EFFECT_COUNT && speed >= 1 && speed <= MAX_SPEED && palette < PALETTE_COUNT
            && gamma10 >= 10 && gamma10 <= 30;
    }
};
static_assert(sizeof(Settings) == 15, "Settings must match the SET_ALL payload");
