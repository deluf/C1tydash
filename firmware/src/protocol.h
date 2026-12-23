#pragma once
#include "settings.h"

/** CRC-8/SMBUS. */
uint8_t crc8(const uint8_t* data, uint8_t len);

/** Reads the UART and answers every complete request. */
void pollSerial();

/** True when no request is being received, so that show() can safely disable the interrupts. */
bool serialIdle();

// Implemented by main.cpp
extern Settings settings;
void applySettings(const Settings& next);
void saveSettings();
