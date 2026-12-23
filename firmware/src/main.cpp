#include <EEPROM.h>
#include <FastLED.h>
#include "effects.h"
#include "protocol.h"

/**
 * LED strip controller, driven by the dashboard app: see docs/led-protocol.md
 *
 * Looking at the connector from the metal pads side (not from the two plastic clips side)
 * Connector facing down, wires entering up
 *
 * 5v | dIN | GND | dOUT
 */

#define LED_PIN     8
#define NUM_LEDS    4
#define LED_TYPE    WS2812B
#define COLOR_ORDER GRB

static_assert(NUM_LEDS >= 2 && NUM_LEDS <= 128, "Not supported by the effects");

/** Used until the app connects, if nothing was ever saved. Same defaults as the app (LedState.kt). */
Settings settings = {
    1, 128, CRGB(0xFF8C32), CRGB(0x0050FF), STATIC, 30, 128, 0, 0, 1,
    CRGB(0xFFB0F0), CRGB(0xFFFFFF), BINARY_DITHER, 10, 5, 2000, 0,
};

namespace {

constexpr uint32_t MIN_FRAME_US = 2500;  // 400 Hz, the limit of the WS2812B

struct Saved {
    uint8_t version;  // To be changed together with the layout of Settings
    Settings settings;
    uint8_t crc;
};
constexpr uint8_t SAVED_VERSION = 1;

CRGB leds[NUM_LEDS];
uint32_t frameUs = MIN_FRAME_US;
bool dark = false;  // Powered off, and the strip has been told

uint8_t crcOf(const Saved& saved) {
    return crc8(reinterpret_cast<const uint8_t*>(&saved), sizeof(Saved) - 1);
}

void loadSettings() {
    Saved saved;
    EEPROM.get(0, saved);
    if (saved.version == SAVED_VERSION && saved.crc == crcOf(saved) && saved.settings.valid()) {
        settings = saved.settings;
    }
}

}  // namespace

void saveSettings() {
    Saved saved = {SAVED_VERSION, settings, 0};
    saved.crc = crcOf(saved);
    EEPROM.put(0, saved);  // Only writes the bytes that changed
}

void applySettings(const Settings& next) {
    if (next.effect != settings.effect) resetEffect();
    settings = next;
    loadPalette(settings);
    if (settings.power) dark = false;

    FastLED.setBrightness(settings.brightness);
    FastLED.setCorrection(settings.correction);
    FastLED.setTemperature(settings.temperature);
    FastLED.setMaxPowerInMilliWatts(
        settings.maxMilliamps ? uint32_t(settings.volts) * settings.maxMilliamps : 0xFFFFFFFF);
    frameUs = settings.maxRefreshHz ? max(1000000UL / settings.maxRefreshHz, MIN_FRAME_US) : MIN_FRAME_US;
}

void setup() {
    Serial.begin(115200);
    FastLED.addLeds<LED_TYPE, LED_PIN, COLOR_ORDER>(leds, NUM_LEDS);
    FastLED.setMaxRefreshRate(0);  // It would wait inside show(), delaying the replies: loop() does it instead
    loadSettings();
    applySettings(settings);
}

void loop() {
    static uint32_t lastFrame = 0;
    pollSerial();

    if (!settings.power) {
        if (!dark && serialIdle()) {
            FastLED.clear(true);
            dark = true;
        }
        return;
    }

    const uint32_t now = micros();
    if (now - lastFrame < frameUs) return;
    drawEffect(settings, leds, NUM_LEDS);
    if (settings.gamma10 != 10) napplyGamma_video(leds, NUM_LEDS, settings.gamma10 / 10.0f);
    // show() disables the interrupts: if a request started arriving in the meantime, read it and draw again
    if (!serialIdle()) return;
    lastFrame = now;
    FastLED.setDither(settings.dither);  // FastLED turns it off by itself when the frame rate drops
    FastLED.show();
}
