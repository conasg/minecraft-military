"""
Builds the base station: a rack of two radio sets over their power supply, in a frame on rubber feet, with a handset.
Run from the repository root:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_base_station.py [-- preview]

The front faces -Z, which the block states turn towards the player.
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

WIDE, FRONT, BACK = 0.42, -0.30, 0.36
GREEN, DARK = "5a6446", "343a2a"
# The three drawers, from the floor up
SUPPLY, LOWER, UPPER = (0.09, 0.35), (0.38, 0.64), (0.67, 0.93)


def paint(lit: bool) -> Sheet:
    s = Sheet(6620)
    glow, line = ("123a2c", "7dffb4") if lit else ("0d1412", "1c2a24")
    lamp = "63ff7e" if lit else "24402a"
    for name, y in (("upper", 0), ("lower", 24)):
        face = s.region(name, 0, y, 64, 24, GREEN, 0.02).panel(1, 1, 62, 22, 0.98, 0.7)
        face.dots([(3, 3), (60, 3), (3, 20), (60, 20)], 0.45)
        face.rect(7, 5, 24, 9, "20251c").rect(8, 6, 22, 7, glow)
        if name == "upper":  # the channel, and how strong it is
            for x, h in ((10, 2), (12, 3), (14, 4), (16, 5)):
                face.rect(x, 12 - h, 1, h, line)
            face.rect(20, 8, 8, 1, line).rect(20, 10, 5, 1, line)
        else:
            for x, h in enumerate((1, 2, 1, 4, 2, 1, 3, 5, 3, 1, 2, 1, 2, 4, 2, 1)):
                face.rect(11 + x, 12 - h, 1, h, line)
        for i in range(5):
            face.rect(8 + i * 5, 17, 3, 3, "c3c6b4").rect(8 + i * 5, 19, 3, 1, "8b8f7e")
        face.rect(35, 5, 2, 2, lamp).rect(35, 9, 2, 2, "ffb428" if lit else "4a3a1a").rect(35, 13, 2, 2, "3a1713")
        face.rect(40, 4, 19, 1, "d7d9c8").rect(46, 18, 12, 1, "d7d9c8")
    supply = s.region("supply", 0, 48, 64, 24, DARK, 0.02).panel(1, 1, 62, 22, 1.0, 0.7).louvres(6, 5, 30, 14, "161912", "4b5340")
    supply.rect(41, 5, 7, 5, "20251c").rect(42, 6, 5, 3, "e8e2c8" if lit else "8d897a").rect(44, 6, 1, 3, "a02a1c").rect(52, 5, 6, 8, "20251c")
    supply.rect(54, 6 if lit else 9, 2, 3, "d23a28").rect(41, 14, 2, 2, lamp).dots([(3, 3), (60, 3), (3, 20), (60, 20)], 0.45)
    side = s.region("side", 64, 0, 40, 48, GREEN, 0.02)
    for y in (2, 18, 34):
        side.panel(3, y, 34, 13, 0.97, 0.72).louvres(9, y + 3, 14, 7, "2a3022", "667050")
    side.rect(27, 7, 7, 4, "d8b02c").rect(28, 8, 5, 2, "22231f")
    s.region("back", 64, 48, 40, 24, DARK, 0.02).panel(2, 2, 36, 20, 1.0, 0.75).louvres(6, 6, 16, 12, "161912", "4b5340").rect(27, 6, 6, 6, "8d8f86").rect(28, 7, 4, 4, "1b1c1a")
    s.region("steel", 0, 72, 32, 8, "454b42").rows((0,), 1.25)
    s.region("rubber", 32, 72, 16, 8, "1c1d1c", 0.04)
    s.region("knob", 48, 72, 16, 8, "23251f", 0.04).cols(range(0, 16, 2), 1.4)
    s.region("dial", 64, 72, 8, 8, "2c2f28").rect(3, 0, 2, 4, "e6e6da")
    s.region("brass", 72, 72, 16, 8, "b39a4e", 0.04)
    return s


def build(sheet: Sheet) -> Part:
    m = Part("base_station", sheet)
    here = Matrix.Identity(4)
    # Frame: four posts, joined top and bottom, on rubber feet
    for x in (-WIDE, WIDE - 0.04):
        for z in (FRONT, BACK - 0.04):
            m.box((x, 0.04, z), (x + 0.04, 0.96, z + 0.04), "steel", "steel")
            m.box((x - 0.01, 0.0, z - 0.01), (x + 0.05, 0.04, z + 0.05), "rubber", "rubber")
        for y in (0.05, 0.93):
            m.box((x, y, FRONT + 0.04), (x + 0.04, y + 0.03, BACK - 0.04), "steel", "steel")
    for y in (0.05, 0.93):
        for z in (FRONT, BACK - 0.04):
            m.box((-WIDE + 0.04, y, z), (WIDE - 0.04, y + 0.03, z + 0.04), "steel", "steel")
    # Dark behind the gaps round the drawers, reaching into the frame on all sides
    m.box((-WIDE + 0.014, 0.06, FRONT + 0.02), (WIDE - 0.014, 0.929, BACK - 0.036), "rubber", "rubber")
    for (low, high), face in ((SUPPLY, "supply"), (LOWER, "lower"), (UPPER, "upper")):
        out, w = FRONT - 0.02, WIDE - 0.045
        m.box((-w, low, FRONT + 0.005), (w, high, BACK - 0.035), "steel", "steel")
        m.box((-w, low, out), (w, high, FRONT + 0.005), "steel", "steel")
        m.face([(w, low, out - 0.001), (-w, low, out - 0.001), (-w, high, out - 0.001), (w, high, out - 0.001)], [(0, 1), (1, 1), (1, 0), (0, 0)], face, here)
        m.face([(-w, low, BACK - 0.034), (w, low, BACK - 0.034), (w, high, BACK - 0.034), (-w, high, BACK - 0.034)], [(0, 1), (1, 1), (1, 0), (0, 0)], "back", here)
        for x in (-w - 0.001, w + 0.001):  # handles to pull it out by
            at = x * 0.94
            m.box((at - 0.012, low + 0.05, out - 0.05), (at + 0.012, high - 0.05, out - 0.03), "steel", "steel")
            for y in (low + 0.05, high - 0.075):
                m.box((at - 0.012, y, out - 0.03), (at + 0.012, y + 0.025, out), "steel", "steel")
    for x in (-WIDE + 0.012, WIDE - 0.012):  # closed at the sides
        z0, z1 = FRONT + 0.04, BACK - 0.04
        corners = [(x, 0.08, z0), (x, 0.08, z1), (x, 0.93, z1), (x, 0.93, z0)]
        uv = [(0, 1), (1, 1), (1, 0), (0, 0)]
        m.face(corners if x < 0 else corners[::-1], uv if x < 0 else uv[::-1], "side", here)
    for low, high in (LOWER, UPPER):
        for x, y, r in ((-0.17, low + 0.13, 0.042), (-0.27, low + 0.17, 0.026), (-0.27, low + 0.09, 0.026)):
            at = frame((x, y, FRONT - 0.02), "-z")
            m.lathe([("knob", [(r, 0.0), (r * 0.9, 0.035)])], at, 10)
            m.disc("dial", r * 0.9, 0.035, at, 10)
    # Where the antennas are wired to
    for x in (-0.24, -0.12, 0.0):
        m.lathe([("steel", [(0.035, 0.0), (0.035, 0.012)]), ("brass", [(0.022, 0.012), (0.022, 0.035)])], frame((x, 0.96, 0.20)), 8)
        m.disc("steel", 0.035, 0.012, frame((x, 0.96, 0.20)), 8)
        m.disc("brass", 0.022, 0.035, frame((x, 0.96, 0.20)), 8)
    m.box((-0.32, 0.945, 0.13), (0.08, 0.962, 0.27), "steel", "steel")
    # The handset lies on top, its cord down the front
    m.box((0.13, 0.955, -0.10), (0.21, 0.985, 0.16), "rubber", "rubber", 0.01)
    for z in (-0.13, 0.12):
        m.box((0.12, 0.945, z), (0.22, 0.998, z + 0.08), "rubber", "rubber", 0.012)
    m.box((0.293, 0.645, FRONT - 0.045), (0.33, 0.69, FRONT - 0.02), "rubber", "rubber")
    m.box((0.304, 0.68, FRONT - 0.04), (0.319, 0.985, FRONT - 0.025), "rubber", "rubber")
    m.box((0.304, 0.97, FRONT - 0.04), (0.319, 0.985, -0.09), "rubber", "rubber")
    m.box((0.20, 0.97, -0.105), (0.319, 0.985, -0.09), "rubber", "rubber")
    return m


def main() -> None:
    new_scene()
    off, on = paint(False), paint(True)
    textures = ASSETS / "textures" / "block"
    off.save(textures / "base_station.png")
    image = material(on.save(textures / "base_station_lit.png"))
    part = build(on)
    part.export(ASSETS / "models" / "block" / "base_station.obj", offset=(0.5, 0.0, 0.5))
    place(part, image)
    if "preview" in sys.argv:
        render("base_station", [((0.9, 1.3, -1.7), (0, 0.5, 0), 45), ((-1.2, 1.2, 1.6), (0, 0.5, 0), 45), ((0, 0.6, -1.7), (0, 0.5, 0), 40)])


main()
