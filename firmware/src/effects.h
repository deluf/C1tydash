#pragma once
#include "settings.h"

/** Restarts the animation, to be called when the effect changes. */
void resetEffect();

/** Selects the palette, to be called when it changes. */
void loadPalette(const Settings& s);

/** Draws a whole new frame, without gamma. */
void drawEffect(const Settings& s, CRGB* leds, uint8_t count);
