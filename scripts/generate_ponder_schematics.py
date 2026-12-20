#!/usr/bin/env python3
"""Generates the all-air Ponder schematics (with Create-style checkerboard base plates).

Ponder derives its scene bounds from the blocks placed from the schematic. The scenes place
their actual machinery in code at tick 0, so these templates only carry the base layer plus air
cells up to the height needed for top-mounted gauges. Run this script after changing a scene's
configureBasePlate size or max Y.
"""
import gzip
import struct
from pathlib import Path

OUT_DIR = Path("src/main/resources/assets/create_pneumatics/ponder/pneumatic")

# name -> (size_x, size_y, size_z)
SCHEMATICS = {
    "compressor": (7, 3, 7),
    "terminal": (9, 3, 9),
    "gauge": (7, 3, 7),
    "pipe": (7, 3, 7),
    "station": (7, 4, 7),
}


def tag_string(name, value):
    data = value.encode("utf-8")
    return b"\x08" + struct.pack(">H", len(name)) + name.encode() + struct.pack(">H", len(data)) + data


def tag_int(name, value):
    return b"\x03" + struct.pack(">H", len(name)) + name.encode() + struct.pack(">i", value)


def tag_compound(name, payload):
    return b"\x0a" + struct.pack(">H", len(name)) + name.encode() + payload + b"\x00"


def tag_list(name, element_type, payloads):
    return (b"\x09" + struct.pack(">H", len(name)) + name.encode() + bytes([element_type])
            + struct.pack(">i", len(payloads)) + b"".join(payloads))


def payload_string(value):
    data = value.encode("utf-8")
    return struct.pack(">H", len(data)) + data


def payload_int(value):
    return struct.pack(">i", value)


def payload_compound(payload):
    return payload + b"\x00"


def payload_list(element_type, payloads):
    return bytes([element_type]) + struct.pack(">i", len(payloads)) + b"".join(payloads)


def block_payload(x, y, z, state):
    pos = payload_list(3, [payload_int(x), payload_int(y), payload_int(z)])
    return (tag_list("pos", 3, [payload_int(x), payload_int(y), payload_int(z)])
            + tag_int("state", state))


def palette_payload(name):
    return tag_string("Name", name)


def build_schematic(size_x, size_y, size_z):
    # palette: 0 = white_concrete, 1 = snow_block, 2 = air
    palette = tag_list("palette", 10, [
        payload_compound(palette_payload("minecraft:white_concrete")),
        payload_compound(palette_payload("minecraft:snow_block")),
        payload_compound(palette_payload("minecraft:air")),
    ])
    blocks = []
    for y in range(size_y):
        for z in range(size_z):
            for x in range(size_x):
                if y == 0:
                    state = 0 if (x + z) % 2 == 0 else 1
                else:
                    state = 2
                blocks.append(payload_compound(block_payload(x, y, z, state)))
    root = (
        tag_list("size", 3, [payload_int(size_x), payload_int(size_y), payload_int(size_z)])
        + tag_list("entities", 10, [])
        + tag_list("blocks", 10, blocks)
        + palette
        + tag_int("DataVersion", 3955)
    )
    return b"\x0a\x00\x00" + root + b"\x00"


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    for name, (sx, sy, sz) in SCHEMATICS.items():
        out = OUT_DIR / f"{name}.nbt"
        out.write_bytes(gzip.compress(build_schematic(sx, sy, sz)))
        print(f"Wrote {out} ({sx}x{sy}x{sz})")


if __name__ == "__main__":
    main()
