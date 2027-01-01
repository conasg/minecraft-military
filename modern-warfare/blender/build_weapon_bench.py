"""
Builds the weapon bench: a steel table with a rubber mat, a cradle to lay a gun in, a vice, drawers, and tools along its back.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \\
        --python modern-warfare/blender/build_weapon_bench.py [-- preview]

Its front faces -Z, which the block states turn towards the player. It is as wide as its block, so that several make one long bench.
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

TOP = 0.84               # the height of the table, which the block's shape must match
FRONT, BACK = -0.44, 0.48


def paint() -> Sheet:
    s = Sheet(7310)
    s.region("steel", 0, 0, 32, 16, "565d58", 0.04).rows((0,), 1.25).rows((15,), 0.7)
    s.region("dark", 32, 0, 16, 16, "202322", 0.04)
    s.region("bright", 48, 0, 16, 16, "9aa2a3", 0.05).cols((3, 11), 1.15)
    top = s.region("top", 0, 16, 64, 40, "6b6f5c", 0.03).panel(0, 0, 64, 40, 1.0, 0.75)
    top.rect(6, 8, 52, 24, "26332d").panel(6, 8, 52, 24, 1.0, 0.75).rect(8, 10, 48, 1, "33453c").rect(8, 29, 48, 1, "33453c")
    for x in range(12, 56, 8):  # a measure along the front of the mat
        top.rect(x, 27, 1, 2, "4f6a5c")
    drawer = s.region("drawer", 64, 0, 32, 16, "4d5340", 0.03).panel(1, 1, 30, 14, 1.0, 0.7)
    drawer.rect(11, 6, 10, 3, "1d201b").rect(12, 6, 8, 1, "a9afa4").rect(3, 3, 6, 3, "cfc8ac")
    s.region("side", 64, 16, 32, 32, "4d5340", 0.03).panel(1, 1, 30, 30, 0.98, 0.72)
    s.region("board", 0, 56, 64, 8, "3b4036", 0.03).rows((0,), 1.3).dots([(x, 4) for x in range(2, 64, 4)], 0.55)
    s.region("red", 96, 0, 8, 8, "a8392a", 0.04)
    s.region("amber", 104, 0, 8, 8, "c98a2a", 0.04)
    s.region("box", 96, 16, 24, 16, "5d6b3d", 0.03).panel(1, 1, 22, 14, 1.0, 0.75).rect(8, 5, 8, 5, "d6c65a")
    s.region("pad", 112, 0, 8, 8, "161817", 0.05)
    return s


def build(s: Sheet) -> Part:
    m = Part("weapon_bench", s)
    here = Matrix.Identity(4)
    # The table and its four legs
    m.box((-0.5, TOP - 0.06, FRONT), (0.5, TOP - 0.001, BACK), "steel", "steel")
    m.face([(-0.5, TOP, BACK), (0.5, TOP, BACK), (0.5, TOP, FRONT), (-0.5, TOP, FRONT)], [(1, 0), (0, 0), (0, 1), (1, 1)], "top", here)
    for x in (-0.49, 0.42):
        for z in (FRONT + 0.03, BACK - 0.10):
            m.box((x, 0.0, z), (x + 0.07, TOP - 0.06, z + 0.07), "steel", "steel")
    m.box((-0.42, 0.13, BACK - 0.09), (0.42, 0.17, BACK - 0.05), "steel", "steel")
    # Drawers on one side, a shelf with a box of rounds on the other
    x0, x1, z0 = 0.02, 0.42, FRONT + 0.03
    m.box((x0, 0.20, z0 + 0.012), (x1, TOP - 0.06, BACK - 0.11), "side", "side")
    for i in range(3):
        low = 0.215 + i * 0.187
        m.box((x0 + 0.012, low, z0), (x1 - 0.012, low + 0.172, z0 + 0.012), "steel", "steel")
        m.face([(x1 - 0.012, low, z0 - 0.001), (x0 + 0.012, low, z0 - 0.001), (x0 + 0.012, low + 0.172, z0 - 0.001), (x1 - 0.012, low + 0.172, z0 - 0.001)], [(0, 1), (1, 1), (1, 0), (0, 0)], "drawer", here)
    m.box((-0.42, 0.19, FRONT + 0.06), (x0, 0.22, BACK - 0.05), "steel", "steel")
    m.box((-0.36, 0.22, -0.22), (-0.10, 0.42, 0.10), "box", "box")
    m.box((-0.37, 0.42, -0.23), (-0.09, 0.45, 0.11), "box", "box")
    # The board along the back, with what hangs on it
    m.box((-0.5, TOP, BACK - 0.03), (0.5, 0.995, BACK), "board", "board")
    for x, size, colour in ((-0.40, 0.014, "red"), (-0.35, 0.012, "red"), (-0.30, 0.010, "amber"), (-0.25, 0.010, "amber")):
        m.box((x - size, TOP + 0.075, BACK - 0.055), (x + size, TOP + 0.145, BACK - 0.03), colour, colour)
        m.box((x - 0.004, TOP + 0.012, BACK - 0.046), (x + 0.004, TOP + 0.075, BACK - 0.038), "bright", "bright")
    for x in (0.16, 0.22, 0.28):
        m.box((x - 0.016, TOP + 0.02, BACK - 0.05), (x + 0.016, TOP + 0.13, BACK - 0.03), "bright", "bright")
    # A cradle: two padded forks for a gun to lie in
    for x in (-0.24, 0.16):
        m.box((x - 0.035, TOP, -0.07), (x + 0.035, TOP + 0.022, 0.07), "steel", "steel")
        m.box((x - 0.016, TOP + 0.022, -0.045), (x + 0.016, TOP + 0.065, 0.045), "steel", "steel")
        for z in (-0.045, 0.021):
            m.box((x - 0.016, TOP + 0.065, z), (x + 0.016, TOP + 0.135, z + 0.024), "pad", "pad")
    # The vice at the front corner
    m.box((0.33, TOP, -0.40), (0.45, TOP + 0.04, -0.20), "dark", "dark")
    m.box((0.33, TOP + 0.04, -0.26), (0.45, TOP + 0.12, -0.21), "dark", "dark")
    m.box((0.33, TOP + 0.04, -0.37), (0.45, TOP + 0.12, -0.33), "dark", "dark")
    m.lathe([("bright", [(0.011, -0.05), (0.011, 0.10)])], frame((0.39, TOP + 0.065, -0.37), "-z"), 8)
    m.disc("bright", 0.011, 0.10, frame((0.39, TOP + 0.065, -0.37), "-z"), 8)
    m.box((0.335, TOP + 0.060, -0.460), (0.445, TOP + 0.070, -0.450), "bright", "bright")
    return m


def main() -> None:
    new_scene()
    image = material(paint().save(ASSETS / "textures" / "block" / "weapon_bench.png"))
    part = build(paint())
    part.export(ASSETS / "models" / "block" / "weapon_bench.obj", offset=(0.5, 0.0, 0.5))
    place(part, image)
    if "preview" in sys.argv:
        render("weapon_bench", [((0.9, 1.7, -1.6), (0, 0.5, 0), 45), ((-1.1, 1.6, 1.4), (0, 0.5, 0), 45), ((0, 0.9, -1.8), (0, 0.5, 0), 40)])


if __name__ == "__main__":
    main()
