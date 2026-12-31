"""Paints the rank symbols for name tags, as letters of a font of their own. Needs no Blender: python3 build_rank_patches.py

The symbols are read from TeamRank.java, so they only need to be changed there."""
import json
import re
import struct
import zlib
from pathlib import Path

MODULE = Path(__file__).resolve().parent.parent
RANKS = MODULE / "core/src/main/java/com/conasg/modernwarfare/core/team/TeamRank.java"
ASSETS = MODULE / "fabric/src/main/resources/assets/modern_warfare"
CLOTH, THREAD = (0x3B, 0x44, 0x31, 255), (0xF0, 0xE3, 0xAE, 255)  # as in RankPatch.java
FIRST = 0xE000  # as in RankTag.java
BACK, GAP = "\ue010", "\ue011"  # as in RankTag.java: to the very edge of the tag, and what lies between patch and name

rows = re.findall(r'^\s+"([.#]{7})"', RANKS.read_text(), re.M)
symbols = [rows[i:i + 11] for i in range(0, len(rows), 11)]
assert len(symbols) == 5 and len(symbols[-1]) == 11
picture = []
for y in range(-1, 12):
    line = b"\0"
    for symbol in symbols:
        for x in range(-1, 8):
            line += bytes(THREAD if 0 <= y < 11 and 0 <= x < 7 and symbol[y][x] == "#" else CLOTH)
    picture.append(line)


def chunk(kind: bytes, data: bytes) -> bytes:
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))


png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 9 * len(symbols), 13, 8, 6, 0, 0, 0))
       + chunk(b"IDAT", zlib.compress(b"".join(picture), 9)) + chunk(b"IEND", b""))
(ASSETS / "textures/font").mkdir(parents=True, exist_ok=True)
(ASSETS / "textures/font/ranks.png").write_bytes(png)
(ASSETS / "font").mkdir(exist_ok=True)
(ASSETS / "font/ranks.json").write_text(json.dumps({"providers": [{"type": "space", "advances": {BACK: -1, GAP: 1}}, {
    "type": "bitmap", "file": "modern_warfare:font/ranks.png", "height": 10, "ascent": 8,
    "chars": ["".join(chr(FIRST + i) for i in range(len(symbols)))]}]}, indent=2) + "\n")
