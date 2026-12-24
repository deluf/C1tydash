#pragma once
#include "settings.h"

/** CRC-8/SMBUS. */
uint8_t crc8(const uint8_t* data, uint8_t len);

/** Reads the UART and answers every complete request. */
void pollSerial();

/** True when no request is being received, so that show() can safely disable the interrupts. */
bool serialIdle();

// Implemented by main.cpp
constexpr uint8_t NO_LED = 0xFF;
extern const uint8_t ledCount;
extern Settings settings;
void applySettings(const Settings& next);
void saveSettings();
/** What the strip shows after a power-on. */
Settings savedSettings();
/** Lights only one LED, or goes back to the effect with NO_LED. */
void testLed(uint8_t led);
