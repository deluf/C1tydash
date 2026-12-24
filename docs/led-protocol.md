# LED protocol, version 5

Link between the dashboard app (host) and the LED microcontroller (device).

- UART over USB, **115200 baud, 8N1**, no flow control. Binary frames.
- The app always asks, the device always answers. The device never sends anything unrequested.
- The app is the source of truth: it stores all settings and sends them again after every connection or
  device reboot. The device applies them to the whole strip.
- Multi-byte integers are little-endian. Colors are three bytes: R, G, B.

## Frame

| Byte | Field | Notes |
|---|---|---|
| 0 | `0xA5` | Start of frame |
| 1 | LEN | Payload length, 0–32 |
| 2 | SEQ | Chosen by the app; the reply must repeat it |
| 3 | CMD | Request: `0x01`–`0x7F`. Reply: request CMD `\| 0x80` |
| 4… | PAYLOAD | LEN bytes |
| last | CRC | CRC-8 of LEN, SEQ, CMD and PAYLOAD: polynomial `0x07`, init `0x00` (CRC-8/SMBUS) |

The longest frame is 37 bytes, and the longest one used today is 21 bytes (1.8 ms on the wire).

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
| `0x01` | HELLO | – | status, protocol version (5), firmware major, firmware minor, **synced**, **LED count** |
| `0x02` | SAVE | – | status |
| `0x03` | SET_ALL | All settings, 15 bytes, see below | status |
| `0x04` | TEST_LED | LED number from 0, or `0xFF` to end the test | status |
| `0x05` | GET_SAVED | – | status, then the settings used at power-on, laid out as in SET_ALL |

- **synced** is 0 from boot until the first successful SET_ALL, then 1. This is how the app notices a
  reboot, for example when the voltage drops while cranking, and restores the settings.
- **LED count** is set in the firmware (1–254). The app needs it to test the LEDs one by one.
- **TEST_LED** lights one LED in plain white at full brightness, ignoring all the settings, and turns the
  others off. The app sends the next one every 3 s. The device goes back to the effect on `0xFF`, or by
  itself after 5 s without a new TEST_LED.
- **GET_SAVED** returns what is in the EEPROM/NVS, or the defaults if nothing valid is. The app asks once
  per connection, to offer saving only when the settings differ.
- **SAVE** stores the current settings in EEPROM/NVS. Load them at boot, so the lights come on right away
  instead of waiting for Android. It is only sent when the user asks, so flash wear is not a concern.

## Settings

Each setting has its own command. SET_ALL is all of these payloads concatenated, in this order.

| CMD | Setting | Offset in SET_ALL | Payload | FastLED call |
|---|---|---|---|---|
| `0x10` | Brightness | 0 | 0–255 | `FastLED.setBrightness(v)` |
| `0x11` | Color | 1 | R, G, B | Used by effects |
| `0x12` | Effect | 4 | Effect id | – |
| `0x13` | Speed | 5 | 1–50 cycles per minute | The BPM argument of `beat8()` / `beatsin8()` |
| `0x14` | Depth | 6 | 0–255 | Used by Pulse |
| `0x15` | Palette | 7 | Palette id | `ColorFromPalette()`, always with `LINEARBLEND` |
| `0x16` | White balance | 8 | R, G, B | `FastLED.setCorrection(CRGB(r,g,b))` |
| `0x17` | Color temperature | 11 | R, G, B (the app converts from kelvin) | `FastLED.setTemperature(CRGB(r,g,b))` |
| `0x18` | Gamma | 14 | gamma × 10, 10–30; 10 = off | `napplyGamma_video(leds, n, v / 10.0f)` |

Apply gamma to a freshly drawn frame, right before `show()`. Applying it again to the same buffer
compounds, so redraw static effects as well.

### Effects

"Cycle" is one repetition, at *speed* cycles per minute.

| Id | Name | Uses | Behaviour |
|---|---|---|---|
| 0 | Off | – | All LEDs dark |
| 1 | Static | color | Solid color |
| 2 | Pulse | color, speed, depth | Breathes, one breath per cycle. Depth 255 fades to black |
| 3 | Cycle | palette, speed | The whole strip fades through the palette, once per cycle |

### Palettes

| Id | Name | Colors |
|---|---|---|
| 0 | Rainbow | `RainbowColors_p` |
| 1 | Lava | Dark red to orange and back |
| 2 | Forest | Brown to green and back |
| 3 | Beige | Dark to light beige and back |

Palettes start and end with the same color. The app has a copy of them in `LedState.kt` for its previews.

## Example frames

| Frame | Meaning |
|---|---|
| `A5 00 01 01 12` | HELLO, SEQ 1 |
| `A5 01 02 10 80 1E` | Brightness 128, SEQ 2 |
| `A5 01 02 90 00 21` | Reply to it: OK |
| `A5 03 03 11 FF 00 00 87` | Color = red, SEQ 3 |

The CRC of the ASCII text `123456789` is `0xF4`.

## Firmware notes

- **Classic AVR Arduinos lose serial bytes while `FastLED.show()` runs**: it disables interrupts for about
  30 µs per LED, and at 115200 baud a byte arrives every 87 µs. The app's retries hide occasional losses,
  but do not call `show()` while a frame is partially received. An ESP32 does not have this problem.
- Opening the port reboots an Uno/Nano. The app keeps sending HELLO for 10 s, then reopens the port, so
  `setup()` must finish well within that time.
- The firmware disables dithering, and paces the frames in `loop()` rather than with
  `FastLED.setMaxRefreshRate()`, whose busy-wait inside `show()` would let a request arrive just before
  the interrupts are disabled.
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
  uint8_t out[21] = {0xA5, len, seq, (uint8_t)(cmd | 0x80)};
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
