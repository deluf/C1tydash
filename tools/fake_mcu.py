#!/usr/bin/env python3
"""Stand-in for the LED firmware: speaks docs/led-protocol.md over TCP and prints every command.

Run it on the PC; the debug app running in the emulator connects to it on its own.
  --loss 0.2   ignore 20% of the requests, to exercise the app's retries
Press Ctrl+C and restart it to simulate a microcontroller reboot.
"""
import argparse
import random
import socket

FIELDS = [  # command, name, offset in SET_ALL, size
    (0x10, "power", 0, 1), (0x11, "brightness", 1, 1), (0x12, "color1", 2, 3), (0x13, "color2", 5, 3),
    (0x14, "effect", 8, 1), (0x15, "speed", 9, 1), (0x16, "intensity", 10, 1), (0x17, "direction", 11, 1),
    (0x18, "palette", 12, 1), (0x19, "blend", 13, 1), (0x1A, "correction", 14, 3), (0x1B, "temperature", 17, 3),
    (0x1C, "dither", 20, 1), (0x1D, "gamma", 21, 1), (0x1E, "power_limit", 22, 3), (0x1F, "max_refresh", 25, 2),
]
OK, UNKNOWN_CMD, BAD_LENGTH = 0, 1, 2


def crc8(data):
    crc = 0
    for byte in data:
        crc ^= byte
        for _ in range(8):
            crc = ((crc << 1) ^ 0x07 if crc & 0x80 else crc << 1) & 0xFF
    return crc


def frame(seq, cmd, payload):
    body = bytes([len(payload), seq, cmd]) + payload
    return b"\xA5" + body + bytes([crc8(body)])


class Mcu:
    def __init__(self):
        self.state = bytearray(27)
        self.synced = False

    def handle(self, cmd, payload):
        if cmd == 0x01:
            return bytes([OK, 1, 0, 1, self.synced]) + (0xFFFF).to_bytes(4, "little")
        if cmd == 0x02:
            print("SAVE", flush=True)
            return bytes([OK])
        if cmd == 0x03:
            if len(payload) != 27:
                return bytes([BAD_LENGTH])
            self.state[:] = payload
            self.synced = True
            print("SET_ALL", {n: payload[o:o + s].hex() for _, n, o, s in FIELDS}, flush=True)
            return bytes([OK])
        for code, name, offset, size in FIELDS:
            if code == cmd:
                if len(payload) != size:
                    return bytes([BAD_LENGTH])
                self.state[offset:offset + size] = payload
                print(f"{name} = {payload.hex()}", flush=True)
                return bytes([OK])
        return bytes([UNKNOWN_CMD])


def serve(conn, mcu, loss):
    buf = b""
    while data := conn.recv(256):
        buf += data
        while (start := buf.find(b"\xA5")) >= 0:
            buf = buf[start:]
            if len(buf) < 2 or (buf[1] <= 32 and len(buf) < buf[1] + 5):
                break
            size = buf[1] + 5
            if buf[1] > 32 or crc8(buf[1:size - 1]) != buf[size - 1]:
                buf = buf[1:]
                continue
            seq, cmd, payload = buf[2], buf[3], buf[4:size - 1]
            buf = buf[size:]
            if random.random() < loss:
                print(f"(dropped request 0x{cmd:02x})", flush=True)
                continue
            conn.sendall(frame(seq, cmd | 0x80, mcu.handle(cmd, payload)))


def main():
    args = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    args.add_argument("--port", type=int, default=7333)
    args.add_argument("--loss", type=float, default=0.0)
    opts = args.parse_args()
    mcu = Mcu()
    with socket.create_server(("127.0.0.1", opts.port)) as server:
        print(f"Fake MCU listening on {opts.port}", flush=True)
        while True:
            conn, _ = server.accept()
            print("App connected", flush=True)
            # The app says hello every 2 s, so silence means the emulator was killed or rebooted.
            conn.settimeout(10)
            with conn:
                try:
                    serve(conn, mcu, opts.loss)
                except OSError:
                    pass
            print("App disconnected", flush=True)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
