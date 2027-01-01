"""
Builds one paddle of the defibrillator, its texture and the picture of both in the inventory. The game draws it once for each hand.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \\
        --python modern-warfare/blender/build_defibrillator.py [-- preview]

The handle stands upright in the middle, +Y is up and the metal plate points ahead along -Z, away from the arm that holds it.
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from build_rifle import dimmed, picture  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, material, new_scene, place, render  # noqa: E402

DARK, SHELL, METAL = "24272a", "d9a521", "b9c0c4"


def paint() -> Sheet:
    s = Sheet(7, 64)
    shell = s.region("shell", 0, 0, 32, 40, SHELL, 0.035)
    shell.panel(3, 3, 26, 34)
    shell.rect(13, 8, 6, 16, "f2efe6").rect(8, 13, 16, 6, "f2efe6")  # a white cross
    s.region("rim", 32, 0, 32, 12, SHELL, 0.03).rows((0,), 1.2).rows((11,), 0.65)
    s.region("plate", 32, 12, 24, 28, METAL, 0.03).panel(2, 2, 20, 24, 1.0, 0.8).rows((0,), 1.25).rows((27,), 0.7)
    s.region("handle", 0, 40, 24, 24, DARK, 0.05).rows(range(3, 24, 4), 0.6).rows(range(4, 24, 4), 1.25)
    s.region("button", 24, 40, 8, 8, "c2382c", 0.03).rows((0,), 1.35).rows((7,), 0.6)
    s.region("cord", 32, 40, 8, 24, "1b1d1f", 0.03).rows(range(0, 24, 3), 1.7)
    return s


def paddle(s: Sheet) -> Part:
    p = Part("defibrillator", s)
    p.box((-0.062, -0.082, -0.092), (0.062, 0.082, -0.058), "rim", "rim", chamfer=0.010)
    p.box((-0.050, -0.068, -0.0585), (0.050, 0.068, -0.0555), "shell")
    p.box((-0.052, -0.072, -0.1000), (0.052, 0.072, -0.0915), "plate")
    for y in (-0.058, 0.044):  # what the handle stands on
        p.box((-0.012, y, -0.058), (0.012, y + 0.014, 0.012), "handle")
    p.box((-0.014, -0.058, -0.012), (0.014, 0.058, 0.016), "handle", "handle", chamfer=0.004)
    p.box((-0.008, 0.056, -0.010), (0.008, 0.067, 0.010), "button")  # under the thumb
    y, z = -0.056, 0.002
    for dy, dz in ((-0.030, 0.004), (-0.030, 0.012), (-0.028, 0.020), (-0.022, 0.028)):
        p.box((-0.006, y + dy, min(z, z + dz) - 0.005), (0.006, y + 0.004, max(z, z + dz) + 0.005), "cord")
        y, z = y + dy, z + dz
    return p


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "defibrillator.png"))
    part = paddle(s)
    part.export(ASSETS / "models" / "entity" / "defibrillator.obj")
    print(part.name, len(part.faces), "faces")
    place(part, image, Matrix.Translation((0, 0.2, 0)))
    if "preview" in sys.argv:
        render("defibrillator", [((-0.35, 0.35, -0.40), (0, 0.18, -0.04), 50), ((0.30, 0.34, 0.42), (0, 0.18, -0.04), 50)])
    both = []
    for x in (-0.075, 0.075):
        one = paddle(s)
        one.faces = [([Matrix.Translation((x, 0, 0)) @ v for v in f], uv) for f, uv in one.faces]
        both.append(dimmed(one, 0.8))
    picture("defibrillator", both, turn=Matrix.Rotation(0.30, 4, "X") @ Matrix.Rotation(0.35, 4, "Y"))


if __name__ == "__main__":
    main()
