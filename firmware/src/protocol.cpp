#include "protocol.h"
#include <string.h>

namespace {

constexpr uint8_t PROTOCOL_VERSION = 5;
constexpr uint8_t FIRMWARE_MAJOR = 5;
constexpr uint8_t FIRMWARE_MINOR = 0;

constexpr uint8_t SOF = 0xA5;
constexpr uint8_t MAX_PAYLOAD = 32;
constexpr uint8_t OVERHEAD = 5;
constexpr uint8_t PARTIAL_FRAME_TIMEOUT_MS = 20;

enum Command : uint8_t {
    HELLO = 0x01, SAVE = 0x02, SET_ALL = 0x03, TEST_LED = 0x04, GET_SAVED = 0x05,
    FIRST_SETTING = 0x10, REPLY = 0x80,
};
enum Status : uint8_t { OK, UNKNOWN_COMMAND, BAD_LENGTH, UNSUPPORTED_VALUE };

/** Payload sizes of the commands from FIRST_SETTING on, in the same order as in Settings. */
constexpr uint8_t SETTING_SIZES[] = {1, 3, 1, 1, 1, 1, 3, 3, 1};

uint8_t buf[MAX_PAYLOAD + OVERHEAD];
uint8_t received = 0;
uint32_t lastByteMs = 0;
bool synced = false;

void reply(uint8_t seq, uint8_t cmd, const uint8_t* payload, uint8_t len) {
    uint8_t out[1 + sizeof(Settings) + OVERHEAD] = {SOF, len, seq, uint8_t(cmd | REPLY)};
    memcpy(out + 4, payload, len);
    out[4 + len] = crc8(out + 1, len + 3);
    Serial.write(out, len + OVERHEAD);
}

/** Replaces part of the settings, or nothing at all if the result would not be valid. */
Status change(uint8_t offset, uint8_t size, const uint8_t* payload, uint8_t len) {
    if (len != size) return BAD_LENGTH;
    Settings next = settings;
    memcpy(reinterpret_cast<uint8_t*>(&next) + offset, payload, size);
    if (!next.valid()) return UNSUPPORTED_VALUE;
    applySettings(next);
    return OK;
}

Status execute(uint8_t cmd, const uint8_t* payload, uint8_t len) {
    if (cmd == SAVE) {
        if (len != 0) return BAD_LENGTH;
        saveSettings();  // Up to 100 ms, the app allows 500
        return OK;
    }
    if (cmd == SET_ALL) {
        Status status = change(0, sizeof(Settings), payload, len);
        if (status == OK) synced = true;
        return status;
    }
    if (cmd == TEST_LED) {
        if (len != 1) return BAD_LENGTH;
        if (payload[0] >= ledCount && payload[0] != NO_LED) return UNSUPPORTED_VALUE;
        testLed(payload[0]);
        return OK;
    }
    uint8_t offset = 0;
    for (uint8_t i = 0; i < sizeof(SETTING_SIZES); i++) {
        if (cmd == FIRST_SETTING + i) return change(offset, SETTING_SIZES[i], payload, len);
        offset += SETTING_SIZES[i];
    }
    return UNKNOWN_COMMAND;
}

void handle(uint8_t seq, uint8_t cmd, const uint8_t* payload, uint8_t len) {
    if (cmd == 0 || cmd >= REPLY) return;  // Not a request
    if (cmd == HELLO && len == 0) {
        const uint8_t info[] = {OK, PROTOCOL_VERSION, FIRMWARE_MAJOR, FIRMWARE_MINOR, synced, ledCount};
        reply(seq, cmd, info, sizeof(info));
        return;
    }
    if (cmd == GET_SAVED && len == 0) {
        uint8_t out[1 + sizeof(Settings)] = {OK};
        const Settings saved = savedSettings();
        memcpy(out + 1, &saved, sizeof(Settings));
        reply(seq, cmd, out, sizeof(out));
        return;
    }
    const uint8_t status = cmd == HELLO || cmd == GET_SAVED ? BAD_LENGTH : execute(cmd, payload, len);
    reply(seq, cmd, &status, 1);
}

}  // namespace

uint8_t crc8(const uint8_t* data, uint8_t len) {
    uint8_t crc = 0;
    while (len--) {
        crc ^= *data++;
        for (uint8_t i = 0; i < 8; i++) crc = (crc & 0x80) ? (crc << 1) ^ 0x07 : crc << 1;
    }
    return crc;
}

void pollSerial() {
    if (received && !Serial.available() && millis() - lastByteMs > PARTIAL_FRAME_TIMEOUT_MS) received = 0;
    while (Serial.available()) {
        const uint8_t b = Serial.read();
        lastByteMs = millis();
        if (received == 0 && b != SOF) continue;
        buf[received++] = b;
        if (received == 2 && b > MAX_PAYLOAD) {
            received = b == SOF ? 1 : 0;  // The first one was noise, this may be the real start
            continue;
        }
        if (received >= OVERHEAD && received == buf[1] + OVERHEAD) {
            const uint8_t size = received;
            received = 0;
            if (crc8(buf + 1, size - 2) == buf[size - 1]) handle(buf[2], buf[3], buf + 4, buf[1]);
        }
    }
}

bool serialIdle() {
    return received == 0 && !Serial.available();
}
