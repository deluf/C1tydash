#include "effects.h"

/*
 * Apart from Fire, every effect is a pure function of the time, so it looks the same at any frame rate
 * and never reads back the previous frame (which has already been gamma corrected).
 * Positions along the strip are in 1/256ths of a LED, so that dots move smoothly.
 */
namespace {

constexpr uint8_t MAX_LEDS = 128;  // Limited by the Scanner path, which is twice as long as the strip

uint32_t cycles = 0;  // Animation clock: completed cycles in the high half, phase in the low half
CRGBPalette16 palette;
uint8_t heat[MAX_LEDS];
uint8_t fireStep = 0;

/** Integrating the speed, unlike beat16(), keeps the animation from jumping when the speed changes. */
void advanceClock(uint8_t speed) {
    static uint32_t lastMs = 0;
    static uint32_t remainder = 0;
    const uint32_t now = millis();
    const uint32_t elapsed = min(now - lastMs, uint32_t(250));  // Avoids an overflow
    lastMs = now;
    remainder += elapsed * speed * 65536UL;
    cycles += remainder / 60000;
    remainder %= 60000;
}

/** Position of `phase` along a path of `length` LEDs. */
uint16_t along(uint16_t phase, uint8_t length) {
    return (uint32_t(phase) * length) >> 8;
}

uint8_t random8For(uint8_t led, uint16_t cycle) {
    uint16_t h = (cycle ^ (led * 0x9E37U)) * 0x6255U;
    h ^= h >> 7;
    h *= 0x2C9BU;
    return h >> 8;
}

/** Brightness at `position` of a dot that travels around a ring with a fading tail behind it. */
uint8_t dotWithTail(uint16_t head, uint16_t position, uint16_t ring, uint16_t tail) {
    const uint16_t behind = head >= position ? head - position : head + (ring - position);
    if (behind < tail) return dim8_raw(255 - uint32_t(behind) * 255 / tail);
    const uint16_t ahead = ring - behind;
    return ahead < 256 ? dim8_raw(256 - ahead) : 0;
}

/** Tail length for a ring: from a single LED up to `longest` LEDs. */
uint16_t tailLength(uint8_t intensity, uint8_t longest) {
    return 256 + uint16_t(intensity) * (longest - 1);
}

/** A dot bouncing between the ends: a ring that goes over the strip twice, once in each direction. */
uint8_t bouncingDot(uint16_t phase, uint8_t led, uint8_t count, uint8_t intensity) {
    const uint8_t length = 2 * (count - 1);
    const uint16_t ring = length * 256U;
    const uint16_t head = along(phase, length);
    const uint16_t tail = tailLength(intensity, count);
    const uint8_t there = dotWithTail(head, led * 256U, ring, tail);
    if (led == 0 || led == count - 1) return there;
    return max(there, dotWithTail(head, (length - led) * 256U, ring, tail));
}

CRGB scaled(CRGB color, uint8_t scale) {
    return color.nscale8(scale);
}

/** Replaces blend(), whose AVR version returns wrong colours in FastLED 3.10.10 (blend8_8bit() misuses r1). */
CRGB mix(const CRGB& from, const CRGB& to, uint8_t amount) {
    return CRGB(lerp8by8(from.r, to.r, amount), lerp8by8(from.g, to.g, amount), lerp8by8(from.b, to.b, amount));
}

/** One step of Fire2012 by Mark Kriegsman, adapted to work on very short strips too. */
void stepFire(uint8_t sparking, uint8_t count) {
    const uint8_t cooling = min(550 / count + 2, 50);
    for (uint8_t i = 0; i < count; i++) heat[i] = qsub8(heat[i], random8(cooling));
    for (uint8_t i = count - 1; i >= 2; i--) heat[i] = (heat[i - 1] + heat[i - 2] + heat[i - 2]) / 3;
    if (random8() < sparking) {
        const uint8_t i = random8(min(count, uint8_t(7)));
        heat[i] = qadd8(heat[i], random8(160, 255));
    }
}

void drawFire(const Settings& s, CRGB* leds, uint8_t count) {
    // 64 steps per cycle: 60 cycles per minute give the original Fire2012 look
    const uint8_t now = cycles >> 10;
    for (; fireStep != now; fireStep++) stepFire(20 + scale8(s.intensity, 235), count);
    for (uint8_t i = 0; i < count; i++) {
        leds[i] = ColorFromPalette(HeatColors_p, scale8(heat[i], 240));
    }
}

bool hasDirection(uint8_t effect) {
    switch (effect) {
        case RAINBOW: case PALETTE_FLOW: case WIPE: case CHASE: case COMET: case FIRE: return true;
        default: return false;
    }
}

}  // namespace

void resetEffect() {
    cycles = 0;
    fireStep = 0;
    memset(heat, 0, sizeof(heat));
}

void loadPalette(const Settings& s) {
    switch (s.palette) {
        case 0: palette = RainbowColors_p; break;
        case 1: palette = RainbowStripeColors_p; break;
        case 2: palette = CloudColors_p; break;
        case 3: palette = LavaColors_p; break;
        case 4: palette = OceanColors_p; break;
        case 5: palette = ForestColors_p; break;
        case 6: palette = PartyColors_p; break;
        case 7: palette = HeatColors_p; break;
        case PALETTE_CUSTOM: palette = CRGBPalette16(s.color1, s.color2); break;
    }
}

void drawEffect(const Settings& s, CRGB* leds, uint8_t count) {
    advanceClock(s.speed);
    const uint16_t phase = cycles;
    const uint8_t phase8 = phase >> 8;
    const TBlendType blending = s.blend ? LINEARBLEND : NOBLEND;
    // Above half a turn per LED the pattern would look like it is going backwards
    const uint8_t density = s.intensity / 2;

    switch (s.effect) {
        case STATIC:
            fill_solid(leds, count, s.color1);
            break;

        case PULSE: {
            const uint8_t dimming = (32768L + cos16(phase)) >> 8;
            fill_solid(leds, count, scaled(s.color1, 255 - scale8(s.intensity, dimming)));
            break;
        }

        case CYCLE_RGB:
            fill_solid(leds, count, CHSV(phase8, 255, 255));
            break;

        case RAINBOW:
            fill_rainbow(leds, count, -phase8, density);
            break;

        case PALETTE_FLOW:
            fill_palette(leds, count, -phase8, density, palette, 255, blending);
            break;

        case GRADIENT:
            fill_gradient_RGB(leds, count, s.color1, s.color2);
            break;

        case WIPE: {
            const bool second = phase & 0x8000;
            const uint16_t edge = along(phase << 1, count);
            for (uint8_t i = 0; i < count; i++) {
                const uint16_t start = i * 256U;
                const uint8_t filled = edge <= start ? 0 : min(uint16_t(edge - start), uint16_t(255));
                leds[i] = second ? mix(s.color1, s.color2, filled) : mix(s.color2, s.color1, filled);
            }
            break;
        }

        case CHASE: {
            const uint8_t widest = constrain(count, 2, 10);
            const uint8_t spacing = 2 + ((uint16_t(s.intensity) * (widest - 1)) >> 8);
            const uint8_t lit = along(phase, spacing) >> 8;
            for (uint8_t i = 0; i < count; i++) leds[i] = i % spacing == lit ? s.color1 : s.color2;
            break;
        }

        case SCANNER:
            for (uint8_t i = 0; i < count; i++) {
                leds[i] = scaled(s.color1, bouncingDot(phase, i, count, s.intensity));
            }
            break;

        case COMET: {
            const uint16_t head = along(phase, count);
            const uint16_t tail = tailLength(s.intensity, count - 1);
            for (uint8_t i = 0; i < count; i++) {
                leds[i] = scaled(s.color1, dotWithTail(head, i * 256U, count * 256U, tail));
            }
            break;
        }

        case TWINKLE:
        case CONFETTI:
            // Once per cycle, each at its own moment, every LED draws lots to decide whether to light up
            for (uint8_t i = 0; i < count; i++) {
                const uint32_t clock = cycles + (uint16_t(random8For(i, 0x5A5A)) << 8);
                const uint16_t cycle = clock >> 16;
                const uint8_t age = clock >> 8;
                const bool lit = random8For(i, cycle) <= 16 + scale8(s.intensity, 239);
                if (s.effect == TWINKLE) {
                    leds[i] = mix(s.color2, s.color1, lit ? quadwave8(age) : 0);
                } else {
                    const uint8_t color = random8For(i + MAX_LEDS, cycle);
                    leds[i] = lit ? ColorFromPalette(palette, color, dim8_raw(255 - age), blending) : CRGB(CRGB::Black);
                }
            }
            break;

        case FIRE:
            drawFire(s, leds, count);
            break;

        case WAVES: {
            const uint8_t slow = cycles >> 9;
            const uint8_t fast = (cycles * 3) >> 9;
            for (uint8_t i = 0; i < count; i++) {
                const uint8_t a = sin8(i * 23 + phase8);
                const uint8_t b = sin8(i * 37 - fast);
                const uint8_t c = sin8(i * 11 + slow);
                const uint8_t brightness = 255 - scale8(s.intensity, 255 - avg8(a, b));
                leds[i] = ColorFromPalette(palette, avg8(b, c), brightness, blending);
            }
            break;
        }

        case JUGGLE:
            fill_solid(leds, count, CRGB::Black);
            for (uint8_t dot = 0; dot < 3; dot++) {
                const uint16_t dotPhase = cycles + ((cycles * dot) >> 2);  // Each a bit faster than the last
                const CRGB color = ColorFromPalette(palette, dot * 85, 255, blending);
                for (uint8_t i = 0; i < count; i++) {
                    leds[i] += scaled(color, bouncingDot(dotPhase, i, count, s.intensity));
                }
            }
            break;

        case STROBE: {
            const uint16_t flash = s.speed * 44U;  // 40 ms, whatever the speed
            fill_solid(leds, count, phase < flash ? s.color1 : CRGB(CRGB::Black));
            break;
        }
    }

    if (s.reverse && hasDirection(s.effect)) {
        for (uint8_t i = 0, j = count - 1; i < j; i++, j--) {
            const CRGB swapped = leds[i];
            leds[i] = leds[j];
            leds[j] = swapped;
        }
    }
}
