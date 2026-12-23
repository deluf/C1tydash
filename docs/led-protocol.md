# LED protocol, version 1

Link between the dashboard app (host) and the LED microcontroller (device).

- UART over USB, **115200 baud, 8N1**, no flow control. Binary frames.
- The app always asks, the device always answers. The device never sends anything unrequested.
- The app is the source of truth: it stores all settings and sends them again after every connection or
  device reboot. The device applies them to the whole strip and does not need to report its LED count.
- Multi-byte integers are little-endian. Colours are three bytes: R, G, B.

## Frame

| Byte | Field | Notes |
|---|---|---|
| 0 | `0xA5` | Start of frame |
| 1 | LEN | Payload length, 0–32 |
| 2 | SEQ | Chosen by the app; the reply must repeat it |
| 3 | CMD | Request: `0x01`–`0x7F`. Reply: request CMD `\| 0x80` |
| 4… | PAYLOAD | LEN bytes |
| last | CRC | CRC-8 of LEN, SEQ, CMD and PAYLOAD: polynomial `0x07`, init `0x00` (CRC-8/SMBUS) |

The longest frame is 37 bytes, and the longest one used today is 32 bytes (2.8 ms on the wire).

`0xA5` may also appear inside a frame. The receiver should discard a partial frame after 20 ms without
new bytes, and ignore frames with a wrong CRC or LEN > 32 **without replying**.

### Replies

Every valid request gets a reply whose first payload byte is a status:

| Status | Meaning |
|---|---|
| 0 | OK, applied |
| 1 | Unknown command |
| 2 | Wrong payload length |
| 3 | Value not supported (keep the previous one) |

### Timing and retries

- Reply within 100 ms (`HELLO` and `SAVE`: 500 ms). Reply first, redraw the strip afterwards.
- With no reply, the app repeats the same frame, same SEQ, up to 5 times. `HELLO` is sent once per try.
  All commands are idempotent, so the device can simply execute a repeated frame again.
- Only one request is in flight at a time, so a 64-byte receive buffer is enough.
- The app sends `HELLO` after 2 s of silence. A device that misses three in a row is considered lost.

## Session commands

| CMD | Name | Request payload | Reply payload |
|---|---|---|---|
| `0x01` | HELLO | – | status, protocol version (1), firmware major, firmware minor, **synced**, effects (u32) |
| `0x02` | SAVE | – | status |
| `0x03` | SET_ALL | All settings, 27 bytes, see below | status |

- **synced** is 0 from boot until the first successful SET_ALL, then 1. This is how the app notices a
  reboot, for example when the voltage drops while cranking, and restores the settings.
- **effects** has bit *n* set when effect *n* is implemented. The app disables the others, so you can add
  effects one at a time.
- **SAVE** stores the current settings in EEPROM/NVS. Load them at boot, so the lights come on right away
  instead of waiting for Android. It is only sent when the user asks, so flash wear is not a concern.

## Settings

Each setting has its own command. SET_ALL is all of these payloads concatenated, in this order.

| CMD | Setting | Offset in SET_ALL | Payload | FastLED call |
|---|---|---|---|---|
| `0x10` | Power | 0 | 0 = off, 1 = on | Off: `FastLED.clear(true)` and stop drawing. Keep all other settings |
| `0x11` | Brightness | 1 | 0–255 | `FastLED.setBrightness(v)` |
| `0x12` | Colour 1 | 2 | R, G, B | Used by effects |
| `0x13` | Colour 2 | 5 | R, G, B | Used by effects |
| `0x14` | Effect | 8 | Effect id | – |
| `0x15` | Speed | 9 | 1–255 cycles per minute | The BPM argument of `beat8()` / `beatsin8()` |
| `0x16` | Intensity | 10 | 0–255 | Meaning depends on the effect |
| `0x17` | Direction | 11 | 0 = forward, 1 = reverse | – |
| `0x18` | Palette | 12 | Palette id | `ColorFromPalette()`, `fill_palette()` |
| `0x19` | Palette blending | 13 | 0 = `NOBLEND`, 1 = `LINEARBLEND` | Same, last argument |
| `0x1A` | Colour correction | 14 | R, G, B | `FastLED.setCorrection(CRGB(r,g,b))` |
| `0x1B` | Colour temperature | 17 | R, G, B | `FastLED.setTemperature(CRGB(r,g,b))` |
| `0x1C` | Dithering | 20 | 0 = `DISABLE_DITHER`, 1 = `BINARY_DITHER` | `FastLED.setDither(v)` |
| `0x1D` | Gamma | 21 | gamma × 10, 10–30; 10 = off | `napplyGamma_video(leds, n, v / 10.0f)` |
| `0x1E` | Power limit | 22 | volts (u8), milliamps (u16); 0 mA = unlimited | `FastLED.setMaxPowerInMilliWatts((uint32_t)v * ma)`; for unlimited pass `0xFFFFFFFF` |
| `0x1F` | Max refresh rate | 25 | Hz (u16); 0 = unlimited | `FastLED.setMaxRefreshRate(hz)` |

Apply gamma to a freshly drawn frame, right before `show()`. Applying it again to the same buffer
compounds, so redraw static effects as well.

### Effects

C1 and C2 are the two colours. "Cycle" is one repetition, at *speed* cycles per minute.

| Id | Name | Uses | Behaviour | Intensity |
|---|---|---|---|---|
| 0 | Static | C1 | Solid colour | – |
| 1 | Pulse | C1, speed | Breathes, one breath per cycle | Depth: 255 fades to black |
| 2 | Cycle RGB | speed | Whole strip in one hue, full colour wheel per cycle | – |
| 3 | Rainbow | speed, direction | Moving rainbow (`fill_rainbow`) | Density: hue step between LEDs |
| 4 | Palette flow | palette, blending, speed, direction | Palette scrolls along the strip | Density: palette step between LEDs |
| 5 | Gradient | C1, C2 | Still gradient from C1 to C2 | – |
| 6 | Colour wipe | C1, C2, speed, direction | C1 fills the strip, then C2 | – |
| 7 | Chase | C1, C2, speed, direction | Theatre chase, C1 dots on C2 | Spacing between dots |
| 8 | Scanner | C1, speed | Dot going back and forth | Tail length |
| 9 | Comet | C1, speed, direction | Dot going around in one direction | Tail length |
| 10 | Twinkle | C1, C2, speed | C1 sparkles on C2 | Density |
| 11 | Fire | speed, direction | Fire2012 with `HeatColors_p` | Sparking |
| 12 | Waves | palette, blending, speed | Overlapping slow sine waves | Wave height |
| 13 | Confetti | palette, blending, speed | Random dots that fade out | Density |
| 14 | Juggle | palette, blending, speed | Several dots weaving | Tail length |
| 15 | Strobe | C1, speed | One short flash per cycle | – |

There is no "off" effect: use Power, so that switching back on restores the previous effect.

### Palettes

| Id | FastLED palette | Id | FastLED palette | Id | FastLED palette |
|---|---|---|---|---|---|
| 0 | `RainbowColors_p` | 3 | `LavaColors_p` | 6 | `PartyColors_p` |
| 1 | `RainbowStripeColors_p` | 4 | `OceanColors_p` | 7 | `HeatColors_p` |
| 2 | `CloudColors_p` | 5 | `ForestColors_p` | 8 | `CRGBPalette16(C1, C2)` |

## Example frames

| Frame | Meaning |
|---|---|
| `A5 00 01 01 12` | HELLO, SEQ 1 |
| `A5 01 02 11 80 0B` | Brightness 128, SEQ 2 |
| `A5 01 02 91 00 34` | Reply to it: OK |
| `A5 03 03 12 FF 00 00 BD` | Colour 1 = red, SEQ 3 |

The CRC of the ASCII text `123456789` is `0xF4`.

## Firmware notes

- **Classic AVR Arduinos lose serial bytes while `FastLED.show()` runs**: it disables interrupts for about
  30 µs per LED, and at 115200 baud a byte arrives every 87 µs. The app's retries hide occasional losses,
  but do not call `show()` while a frame is partially received. An ESP32 does not have this problem.
- Opening the port reboots an Uno/Nano. The app keeps sending HELLO for 10 s, then reopens the port, so
  `setup()` must finish well within that time.
- With a cap from `FastLED.setMaxRefreshRate()`, `show()` busy-waits for the next frame, which at low rates
  delays the replies past 100 ms. The firmware passes 0 and paces the frames in `loop()` instead.
- `show()` turns dithering off for good once the frame rate drops below 100 Hz, so call `setDither()` before
  every frame.
- Do not print debug text on this UART. The app skips it, but it delays the replies.

Receiver sketch:

```cpp
uint8_t buf[37], n = 0;
uint32_t lastByte = 0;

uint8_t crc8(const uint8_t* p, uint8_t len) {
  uint8_t crc = 0;
  while (len--) {
    crc ^= *p++;
    for (uint8_t i = 0; i < 8; i++) crc = (crc & 0x80) ? (crc << 1) ^ 0x07 : crc << 1;
  }
  return crc;
}

void reply(uint8_t seq, uint8_t cmd, const uint8_t* payload, uint8_t len) {
  uint8_t out[16] = {0xA5, len, seq, (uint8_t)(cmd | 0x80)};
  memcpy(out + 4, payload, len);
  out[4 + len] = crc8(out + 1, len + 3);
  Serial.write(out, len + 5);
}

void pollSerial() {
  if (n && millis() - lastByte > 20) n = 0;
  while (Serial.available()) {
    uint8_t b = Serial.read();
    lastByte = millis();
    if (n == 0 && b != 0xA5) continue;
    buf[n++] = b;
    if (n == 2 && b > 32) { n = 0; continue; }
    if (n >= 5 && n == buf[1] + 5) {
      if (crc8(buf + 1, n - 2) == buf[n - 1]) handle(buf[2], buf[3], buf + 4, buf[1]);  // calls reply()
      n = 0;
    }
  }
}

void loop() {
  pollSerial();
  if (n == 0) drawNextFrame();  // calls FastLED.show()
}
```
