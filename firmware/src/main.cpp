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

static_assert(NUM_LEDS >= 1 && NUM_LEDS < NO_LED, "The LED numbers must fit in a byte");

const uint8_t ledCount = NUM_LEDS;
Settings settings;

namespace {

/** Used until the app connects, if nothing was ever saved. Same defaults as the app (LedState.kt). */
const Settings DEFAULTS = {
    128, CRGB(0xFFFFFF), STATIC, 10, 204, 0, CRGB(0xFFFFFF), CRGB(0xFFE4CE), 10,
};

constexpr uint32_t MIN_FRAME_US = 2500;  // 400 Hz, the limit of the WS2812B
constexpr uint32_t TEST_TIMEOUT_MS = 5000;  // The app moves to the next LED every 3 s

struct Saved {
    uint8_t version;  // To be changed together with the layout of Settings
    Settings settings;
    uint8_t crc;
};
constexpr uint8_t SAVED_VERSION = 5;

CRGB leds[NUM_LEDS];
uint8_t testedLed = NO_LED;
uint32_t testStartMs = 0;

uint8_t crcOf(const Saved& saved) {
    return crc8(reinterpret_cast<const uint8_t*>(&saved), sizeof(Saved) - 1);
}

/** The LED test shows plain white at full brightness, whatever the settings are. */
void configureOutput() {
    const bool testing = testedLed != NO_LED;
    FastLED.setBrightness(testing ? 255 : settings.brightness);
    FastLED.setCorrection(testing ? CRGB(0xFFFFFF) : settings.correction);
    FastLED.setTemperature(testing ? CRGB(0xFFFFFF) : settings.temperature);
}

void draw() {
    if (testedLed != NO_LED) {
        fill_solid(leds, NUM_LEDS, CRGB::Black);
        leds[testedLed] = CRGB::White;
        return;
    }
    drawEffect(settings, leds, NUM_LEDS);
    if (settings.gamma10 != 10) napplyGamma_video(leds, NUM_LEDS, settings.gamma10 / 10.0f);
}

}  // namespace

Settings savedSettings() {
    Saved saved;
    EEPROM.get(0, saved);
    const bool good = saved.version == SAVED_VERSION && saved.crc == crcOf(saved) && saved.settings.valid();
    return good ? saved.settings : DEFAULTS;
}

void saveSettings() {
    Saved saved = {SAVED_VERSION, settings, 0};
    saved.crc = crcOf(saved);
    EEPROM.put(0, saved);  // Only writes the bytes that changed
}

void applySettings(const Settings& next) {
    if (next.effect != settings.effect) resetEffect();
    settings = next;
    loadPalette(settings);
    configureOutput();
}

void testLed(uint8_t led) {
    testedLed = led;
    testStartMs = millis();
    configureOutput();
}

void setup() {
    Serial.begin(115200);
    FastLED.addLeds<LED_TYPE, LED_PIN, COLOR_ORDER>(leds, NUM_LEDS);
    FastLED.setDither(DISABLE_DITHER);
    FastLED.setMaxRefreshRate(0);  // It would wait inside show(), delaying the replies: loop() does it instead
    applySettings(savedSettings());
}

void loop() {
    static uint32_t lastFrame = 0;
    pollSerial();

    const uint32_t now = micros();
    if (now - lastFrame < MIN_FRAME_US) return;
    // Do not get stuck on a test if the app disappears
    if (testedLed != NO_LED && millis() - testStartMs > TEST_TIMEOUT_MS) testLed(NO_LED);
    draw();
    // show() disables the interrupts: if a request started arriving in the meantime, read it and draw again
    if (!serialIdle()) return;
    lastFrame = now;
    FastLED.show();
}
