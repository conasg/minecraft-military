"""
Builds the runway light: a low lamp on a plate, with a glass dome in one of four colours. Run from the repository root:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_runway_light.py [-- preview]

The game draws the glow around it (AirfieldLights), whose height LAMP must match.
"""

import sys
from math import cos, pi, sin
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, material, new_scene, place, render  # noqa: E402
from vehicle_kit import icon  # noqa: E402

LAMP = 0.27
COLOURS = {"white": "fff6dc", "green": "46f27a", "red": "ff4a34", "blue": "5a8cff"}


def paint(glass: str, lit: bool) -> Sheet:
    s = Sheet(7401, 64)
    s.region("steel", 0, 0, 32, 16, "7b8287", 0.04).rows((0,), 1.2)
    s.region("yellow", 0, 18, 32, 12, "c79a2a", 0.04).cols(range(0, 32, 8), 0.8).rows((11,), 0.7)
    s.region("plate", 34, 0, 24, 24, "6d7478", 0.04).radial([(0.95, "7f878b"), (0.7, "646b6f")]) \
        .dots([(12 + int(9 * cos(a * pi / 3)), 12 + int(9 * sin(a * pi / 3))) for a in range(6)], 0.4)
    dome = s.region("glass", 0, 32, 32, 16, glass, 0.03)
    dome.tint(0, 0, 32, 16, 1.0 if lit else 0.36).cols(range(0, 32, 4), 0.86).rows((3, 8), 1.12)
    return s


def build(name: str, s: Sheet) -> Part:
    p = Part(name, s)
    p.lathe([("steel", [(0.25, 0.0), (0.25, 0.03)])], sides=12)
    p.disc("plate", 0.25, 0.03, sides=12)
    p.lathe([("steel", [(0.10, 0.03), (0.08, 0.08)]), ("yellow", [(0.08, 0.08), (0.08, 0.17)]), ("steel", [(0.08, 0.17), (0.135, 0.185), (0.135, 0.21)])], sides=12)
    p.disc("steel", 0.135, 0.21, sides=12)
    p.lathe([("glass", [(0.105, 0.21), (0.105, 0.28), (0.075, 0.33), (0.0, 0.345)])], sides=12)
    return p


def main() -> None:
    new_scene()
    textures, models = ASSETS / "textures" / "block", ASSETS / "models" / "block"
    x = -1.2
    for colour, glass in COLOURS.items():
        for lit in (True, False):
            name = f"runway_light_{colour}" + ("" if lit else "_off")
            sheet = paint(glass, lit)
            image = material(sheet.save(textures / f"{name}.png"))
            part = build(name, sheet)
            part.export(models / f"{name}.obj", offset=(0.5, 0.0, 0.5))
            place(part, image, Matrix.Translation((x, 0, 0)))
            x += 0.6 if not lit else 0.0
            if lit:
                x += 0.0001
    icon("runway_light", ["................", "................", "......www.......", ".....wwwww......", "....wwyyyww.....", "....wyyyyyw.....",
                          "....wyyyyyw.....", "...sssssssss....", "...ddddddddd....", ".....ooooo......", ".....ooooo......", ".....opppo......",
                          "....sssssss.....", "..sssssssssss...", "..ddddddddddd...", "................"],
         {"w": "fffbe8", "y": "ffe9a0", "s": "8b9297", "d": "565d61", "o": "c79a2a", "p": "94701c"})
    if "preview" in sys.argv:
        render("runway_light", [((1.4, 1.2, 2.6), (0, 0.15, 0), 40)])


main()
