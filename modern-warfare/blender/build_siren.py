"""
Builds the siren: a stack of all-round electronic speaker cells on a mast, as on a modern air base.
Run from the repository root:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_siren.py [-- preview]
"""

import sys
from math import cos, pi, sin
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

CELLS = 4
CELL = 0.26
FIRST = 0.40


def paint(lit: bool, flash: bool) -> Sheet:
    s = Sheet(6101)
    shell = "d9d8cf"
    s.region("shell", 0, 0, 64, 16, shell, 0.015).rows((15,), 0.72).rows((0,), 0.85).cols(range(0, 64, 16), 0.86)
    s.region("under", 0, 16, 64, 16, "a9a99f", 0.02).rows((0,), 0.8).cols(range(0, 64, 16), 0.86)
    s.region("throat", 0, 32, 64, 8, "17191b", 0.1).cols(range(0, 64, 4), 1.9)
    s.region("mast", 64, 0, 16, 32, "8b9296", 0.03).rows((8, 24), 0.8)
    s.region("steel", 80, 0, 24, 8, "6d7478").rows((0,), 1.3)
    s.region("plate", 80, 8, 24, 24, "7a8185", 0.04).radial([(0.92, "828a8e"), (0.5, "6d7478")]) \
        .dots([(12 + int(8.5 * cos(a * pi / 3)), 12 + int(8.5 * sin(a * pi / 3))) for a in range(6)], 0.4)
    door = s.region("door", 0, 40, 24, 32, "c9ccc8", 0.015).panel(2, 2, 20, 28, 1.0, 0.72)
    door.rect(18, 14, 2, 5, "3c4144").rect(6, 5, 11, 4, "c79a2a").rect(7, 6, 9, 1, "2c2a20").rect(6, 23, 11, 1, "8c918e") \
        .rect(6, 25, 11, 1, "8c918e").rect(17, 6, 2, 2, ("ff4030" if flash else "7a1c14") if lit else "3f9a48")
    s.region("cabinet", 24, 40, 24, 32, "bfc3bf", 0.015).louvres(5, 20, 14, 8, "7c827f", "cdd1cd")
    s.region("strobe", 64, 32, 32, 12, ("ff5a3c" if flash else "a01c14") if lit else "7c2a24", 0.05) \
        .cols(range(0, 32, 4), 1.25 if flash else 0.8).rows((2,), 1.3)
    return s


def build(sheet: Sheet) -> Part:
    m = Part("siren", sheet)
    m.lathe([("steel", [(0.20, 0.0), (0.20, 0.035)])], sides=8)
    m.disc("plate", 0.20, 0.035, sides=8)
    m.lathe([("steel", [(0.085, 0.035), (0.055, 0.09)]), ("mast", [(0.055, 0.09), (0.055, FIRST - 0.02)])], sides=10)
    # control box strapped to the mast
    m.box((-0.13, 0.08, 0.055), (0.13, 0.36, 0.20), "cabinet", "steel", 0.0)
    m.face([(-0.13, 0.08, 0.202), (0.13, 0.08, 0.202), (0.13, 0.36, 0.202), (-0.13, 0.36, 0.202)],
           [(0, 1), (1, 1), (1, 0), (0, 0)], "door", Matrix.Identity(4))
    m.lathe([("steel", [(0.055, FIRST - 0.05), (0.13, FIRST - 0.02), (0.13, FIRST)])], sides=16)
    for i in range(CELLS):  # sound leaves through the dark slot between each pair of dishes
        at = frame((0, FIRST + i * CELL, 0))
        m.lathe([
            ("under", [(0.13, 0.0), (0.20, 0.015), (0.375, 0.065)]),
            ("shell", [(0.375, 0.065), (0.385, 0.085), (0.365, 0.098)]),
            ("under", [(0.365, 0.098), (0.17, 0.082)]),
            ("throat", [(0.17, 0.082), (0.17, 0.158)]),
            ("under", [(0.17, 0.158), (0.365, 0.142)]),
            ("shell", [(0.365, 0.142), (0.385, 0.155), (0.375, 0.175), (0.20, 0.235), (0.13, 0.245), (0.13, 0.26)]),
        ], at, sides=20)
    top = FIRST + CELLS * CELL
    m.disc("steel", 0.13, top, sides=20)
    m.lathe([("steel", [(0.075, top), (0.075, top + 0.03)]),
             ("strobe", [(0.062, top + 0.03), (0.062, top + 0.09), (0.045, top + 0.125), (0.0, top + 0.14)])], sides=12)
    m.disc("steel", 0.075, top + 0.03, sides=12)
    return m


def main() -> None:
    new_scene()
    idle, dim, bright = paint(False, False), paint(True, False), paint(True, True)
    textures = ASSETS / "textures" / "block"
    image = material(idle.save(textures / "siren.png"))
    # the strobe is an animated texture: on briefly, then off
    dim.save(textures / "siren_lit.png", [bright.px, dim.px])
    part = build(idle)
    part.export(ASSETS / "models" / "block" / "siren.obj", offset=(0.5, 0.0, 0.5))
    place(part, image)
    if "preview" in sys.argv:
        render("siren", [((1.3, 1.5, 3.0), (0, 0.85, 0), 45), ((-1.6, 0.5, 2.2), (0, 0.85, 0), 40)])


main()
