"""
Builds the fuel refinery, the diesel generator and the jerrycan's icon. Run from the repository root:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-engineering/blender/build_diesel.py [-- preview]

Machines face -Z, which the block states turn towards the player. Their live displays are drawn by the game just in
front of z = -0.5, so the panel there has to stay flat and flush.
"""

import sys
from math import radians
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "modern-warfare" / "blender"))
import bpy  # noqa: E402
import numpy as np  # noqa: E402
from mathutils import Matrix  # noqa: E402

from mesh_kit import Part, Sheet, frame, material, new_scene, place, render, rgb  # noqa: E402

ASSETS = ROOT / "modern-engineering" / "fabric" / "src" / "main" / "resources" / "assets" / "modern_engineering"
STEEL, DARK, SILVER = "5a6063", "2b2e30", "a9afb1"


def hazard(sheet: Sheet, x: int, y: int, w: int, h: int) -> None:
    stripes = sheet.region("stripes", x, y, w, h, "d8a51e", 0.02)
    for j in range(h):
        for i in range(w):
            if (i + j) % 12 < 6:
                stripes.rect(i, j, 1, 1, "20211e")


def quad(m: Part, region: str, x0: float, x1: float, y0: float, y1: float, z: float) -> None:
    """A panel facing -Z."""
    m.face([(x1, y0, z), (x0, y0, z), (x0, y1, z), (x1, y1, z)], [(0, 1), (1, 1), (1, 0), (0, 0)], region,
           Matrix.Identity(4))


def flange(m: Part, at, axis: str = "y", radius: float = 0.05) -> None:
    m.lathe([("dark", [(0.0, -0.015), (radius, -0.015), (radius, 0.015), (0.0, 0.015)])], frame(at, axis), 8)


def refinery_sheet() -> Sheet:
    s = Sheet(8841)
    front = s.region("front", 0, 0, 64, 52, STEEL).panel(4, 7, 56, 37, 0.42, 0.55)
    front.dots([(3, 3), (60, 3), (3, 48), (60, 48)], 0.5).rect(6, 46, 5, 3, "c03a28").rect(13, 46, 5, 3, "4f8a3c")
    front.rect(44, 46, 14, 3, "d8b02c").rect(46, 47, 10, 1, "20211e")
    side = s.region("side", 64, 0, 40, 40, STEEL).panel(4, 4, 32, 32, 0.95, 0.7).louvres(10, 10, 20, 12, DARK, "717779")
    side.dots([(6, 6), (33, 6), (6, 33), (33, 33)], 0.5)
    s.region("dark", 104, 0, 24, 24, DARK, 0.05)
    column = s.region("column", 0, 52, 48, 48, SILVER, 0.04)
    column.rows((10, 22, 34, 46), 0.62).rows((11, 23, 35), 1.12).cols((12, 36), 0.85)
    column.rect(4, 15, 6, 3, "c03a28")
    drum = s.region("drum", 48, 52, 48, 32, "8a5a22", 0.05).cols((0, 16, 32, 47), 0.7).rows((8, 24), 0.9)
    drum.rect(20, 11, 8, 8, "e0b23a").rect(22, 13, 4, 4, "20211e")
    s.region("cap", 96, 52, 24, 24, "8a5a22", 0.05).radial([(1.0, "6a441a"), (0.8, "8a5a22"), (0.3, "a26c2c")])
    s.region("dome", 96, 76, 24, 16, SILVER, 0.04).rows((14, 15), 0.7)
    s.region("copper", 48, 84, 40, 12, "b06a3a", 0.05).rows((0, 11), 0.75).rows((4,), 1.25)
    s.region("dial", 96, 92, 12, 12, "e9e6d8", 0).radial([(1.0, DARK), (0.78, "e9e6d8")]).rect(5, 3, 1, 4, "c03a28")
    hazard(s, 0, 100, 64, 6)
    return s


def refinery(s: Sheet) -> Part:
    m = Part("fuel_refinery", s)
    m.box((-0.5, 0.0, -0.5), (0.5, 0.05, 0.5), "dark")
    m.box((-0.49, 0.05, -0.49), (0.49, 0.12, 0.49), "stripes", "dark")
    # Control cabinet across the front
    m.box((-0.5, 0.12, -0.495), (0.5, 0.92, -0.10), "side", "side")
    quad(m, "front", -0.5, 0.5, 0.12, 0.92, -0.5)
    m.box((-0.5, 0.90, -0.5), (0.5, 0.95, -0.42), "dark")
    # Column at the back on one side, with rings round it
    x, z = 0.24, 0.20
    m.lathe([("column", [(0.17, 0.12), (0.17, 0.86)]), ("dome", [(0.17, 0.86), (0.13, 0.94), (0.05, 0.965)]),
             ("dark", [(0.05, 0.965), (0.05, 1.0)])], frame((x, 0, z)), 12)
    m.disc("dark", 0.05, 1.0, frame((x, 0, z)), 12)
    for y in (0.20, 0.45, 0.70):
        m.lathe([("dark", [(0.165, y - 0.015), (0.19, y - 0.015), (0.19, y + 0.015), (0.165, y + 0.015)])],
                frame((x, 0, z)), 12)
    # Storage drum lying behind the cabinet on the other side, on two feet
    drum = frame((-0.22, 0.42, 0.20), "z")
    m.lathe([("cap", [(0.0, -0.29), (0.14, -0.275), (0.21, -0.25)]), ("drum", [(0.21, -0.25), (0.21, 0.25)]),
             ("cap", [(0.21, 0.25), (0.14, 0.275), (0.0, 0.29)])], drum, 12)
    for foot in (0.04, 0.36):
        m.box((-0.38, 0.12, foot - 0.03), (-0.06, 0.28, foot + 0.03), "dark")
    # Copper pipes: over the top of the column to the drum, and low down between them
    m.box((-0.22, 0.76, 0.17), (0.10, 0.82, 0.23), "copper")
    m.box((-0.25, 0.60, 0.17), (-0.19, 0.82, 0.23), "copper")
    flange(m, (-0.22, 0.635, 0.20))
    flange(m, (0.06, 0.79, 0.20), "x")
    m.box((-0.05, 0.24, 0.30), (0.12, 0.29, 0.35), "copper")
    # A gauge on the back of the column, and a filler tap on the drum's end
    gauge = Matrix.Translation((x, 0.57, z + 0.17)) @ Matrix.Rotation(radians(90), 4, "X")
    m.lathe([("dark", [(0.055, -0.01), (0.055, 0.03)])], gauge, 10)
    m.disc("dial", 0.055, 0.03, gauge, 10)
    m.box((-0.245, 0.26, 0.45), (-0.195, 0.31, 0.49), "copper")
    # Where cables go in
    for side in (-1, 1):
        cx = side * 0.47
        m.box((min(cx, side * 0.5), 0.25, 0.10), (max(cx, side * 0.5), 0.38, 0.28), "dark")
        m.box((min(side * 0.41, cx), 0.12, 0.13), (max(side * 0.41, cx), 0.36, 0.25), "dark")
    m.box((-0.24, 0.25, 0.485), (0.24, 0.38, 0.5), "dark")
    m.box((-0.24, 0.12, 0.44), (0.24, 0.25, 0.49), "dark")
    m.box((-0.05, 0.95, 0.20), (0.05, 1.0, 0.30), "dark")
    m.box((-0.03, 0.12, 0.23), (0.03, 0.95, 0.27), "dark")
    return m


def generator_sheet() -> Sheet:
    s = Sheet(4417)
    yellow = "c9921e"
    front = s.region("front", 0, 0, 64, 56, yellow).panel(4, 5, 56, 42, 0.30, 0.55)
    front.dots([(2, 2), (61, 2), (2, 53), (61, 53)], 0.55).rect(7, 50, 4, 4, "c03a28").rect(14, 50, 4, 4, "3f8a3c")
    front.rect(46, 49, 12, 5, "20211e").rect(48, 50, 8, 3, "d8d4c0")
    side = s.region("side", 64, 0, 56, 44, yellow).panel(3, 4, 23, 34, 0.96, 0.66).panel(30, 4, 23, 34, 0.96, 0.66)
    side.louvres(6, 9, 17, 16, DARK, "d8a636").louvres(33, 9, 17, 16, DARK, "d8a636")
    side.rect(22, 30, 2, 5, DARK).rect(32, 30, 2, 5, DARK).rows((42, 43), 0.7)
    s.region("top", 0, 56, 56, 40, yellow).panel(6, 6, 44, 28, 0.95, 0.7).dots([(8, 8), (47, 8), (8, 31), (47, 31)], 0.5)
    grille = s.region("grille", 64, 44, 48, 40, "1c1e1f", 0.05)
    grille.cols(range(1, 48, 4), 2.4).rows((0, 39), 2.0)
    s.region("dark", 104, 84, 24, 24, DARK, 0.05)
    s.region("pipe", 64, 84, 32, 16, "6e5a4a", 0.08).rows((0, 15), 0.6).rows((5, 10), 0.8)
    s.region("tank", 0, 96, 64, 12, "33373a", 0.04).rows((0,), 1.4).rect(29, 3, 8, 5, "d8b02c")
    hazard(s, 0, 108, 64, 6)
    return s


def generator(s: Sheet) -> Part:
    m = Part("diesel_generator", s)
    for x in (-0.38, 0.38):
        m.box((x - 0.10, 0.0, -0.5), (x + 0.10, 0.05, 0.5), "dark")
    # The tank is the base it stands on
    m.box((-0.5, 0.05, -0.49), (0.5, 0.20, 0.49), "tank", "dark")
    m.box((-0.46, 0.20, -0.46), (0.46, 0.23, 0.46), "stripes", "dark")
    # Canopy, with its top edges bevelled
    m.box((-0.5, 0.23, -0.495), (0.5, 0.86, 0.46), "side", "top")
    m.box((-0.46, 0.86, -0.46), (0.46, 0.90, 0.42), "top", "top")
    quad(m, "front", -0.5, 0.5, 0.20, 0.88, -0.5)
    # Radiator at the back, in a frame
    m.face([(-0.40, 0.42, 0.468), (0.40, 0.42, 0.468), (0.40, 0.82, 0.468), (-0.40, 0.82, 0.468)],
           [(0, 1), (1, 1), (1, 0), (0, 0)], "grille", Matrix.Identity(4))
    for lo, hi in (((-0.44, 0.38), (0.44, 0.42)), ((-0.44, 0.82), (0.44, 0.86)), ((-0.44, 0.42), (-0.40, 0.82)),
                   ((0.40, 0.42), (0.44, 0.82))):
        m.box((*lo, 0.455), (*hi, 0.49), "dark")
    # Silencer and upturned exhaust; the smoke leaves from its top
    m.lathe([("dark", [(0.0, -0.20), (0.05, -0.20), (0.055, -0.19)]), ("pipe", [(0.055, -0.19), (0.055, 0.17)]),
             ("dark", [(0.055, 0.17), (0.05, 0.18), (0.0, 0.18)])], frame((-0.26, 0.93, 0.02), "z"), 10)
    m.lathe([("pipe", [(0.032, 0.90), (0.032, 1.0)])], frame((-0.26, 0, 0.22)), 8)
    m.disc("dark", 0.032, 0.995, frame((-0.26, 0, 0.22)), 8)
    m.box((-0.285, 0.91, 0.16), (-0.235, 0.95, 0.24), "pipe")
    # Filler cap and lifting eyes
    m.lathe([("dark", [(0.05, 0.90), (0.05, 0.94), (0.0, 0.945)])], frame((0.28, 0, -0.30)), 8)
    # Where cables go in
    for side in (-1, 1):
        m.box((min(side * 0.49, side * 0.505), 0.25, 0.10), (max(side * 0.49, side * 0.505), 0.38, 0.28), "dark")
    m.box((-0.24, 0.25, 0.46), (0.24, 0.38, 0.5), "dark")
    m.box((-0.06, 0.90, 0.19), (0.06, 1.0, 0.31), "dark")
    return m


CAN = """
................
.....kkkkkk.....
....kLLLLLLk....
....kLkkkkLkkk..
...kGkkkkkkGkrk.
..kGLGGGGGGGGkk.
..kGLGGGGGGGDDk.
..kGLDGGGGDGGDk.
..kGLGDGGDGGGDk.
..kGLGGDDGGGGDk.
..kGLGGDDGGGGDk.
..kGLGDGGDGGGDk.
..kGLDGGGGDGGDk.
..kGLGGGGGGGGDk.
..kGDDDDDDDDDDk.
...kkkkkkkkkkk..
"""


def jerrycan() -> None:
    colours = {"k": "23281c", "G": "5b6a3c", "L": "7d8d58", "D": "465230", "r": "b23a26"}
    rows = CAN.strip().splitlines()
    pixels = np.zeros((16, 16, 4), dtype=np.float32)
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c in colours:
                pixels[15 - y, x] = (*rgb(colours[c]), 1.0)
    image = bpy.data.images.new("jerrycan", 16, 16, alpha=True)
    image.colorspace_settings.name = "sRGB"
    image.pixels.foreach_set(pixels.ravel())
    image.filepath_raw = str(ASSETS / "textures" / "item" / "jerrycan.png")
    image.file_format = "PNG"
    image.save()


def main() -> None:
    new_scene()
    jerrycan()
    for i, (sheet, build) in enumerate(((refinery_sheet(), refinery), (generator_sheet(), generator))):
        part = build(sheet)
        image = material(sheet.save(ASSETS / "textures" / "block" / f"{part.name}.png"))
        part.export(ASSETS / "models" / "block" / f"{part.name}.obj", offset=(0.5, 0.0, 0.5))
        place(part, image, Matrix.Translation((1.4 * i, 0, 0)))
    if "preview" in sys.argv:
        render("diesel", [((0.0, 1.3, -2.6), (0.7, 0.5, 0), 45), ((-1.2, 1.7, 2.1), (0.5, 0.5, 0), 45),
                          ((2.6, 1.7, 2.1), (0.8, 0.5, 0), 45)])


main()
