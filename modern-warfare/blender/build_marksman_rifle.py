"""
Builds the marksman rifle, a 7.62 mm gun with a scope, of the kind many European armies carry: its model, its magazine, and the
pictures of it and its rounds in the inventory. Its sounds come from build_gun_sounds.py.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \\
        --python modern-warfare/blender/build_marksman_rifle.py [-- preview]

As in build_rifle.py, whose shapes and paint it borrows, the muzzle points along -Z, +Y is up and the origin is where the grip
meets the receiver. The numbers in capitals must match GunView.
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
from mathutils import Matrix  # noqa: E402

import build_rifle  # noqa: E402
from build_rifle import along, barrel, picture, slab  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import icon  # noqa: E402

BORE = build_rifle.BORE
SIGHT = 0.128          # height of the middle of the scope
SIGHT_Z = 0.050        # where its eyepiece is
MUZZLE = -0.80

TAN, SAND = "8c7a58", "7b6b4d"


def paint() -> Sheet:
    s = build_rifle.paint()
    for name in ("upper", "guard", "slots", "polymer", "stock"):  # these get a coat of their own
        del s.regions[name]
    upper = s.region("upper", 0, 0, 64, 20, TAN, 0.04)
    upper.rows((0,), 1.25).rows((19,), 0.65).rect(26, 7, 16, 6, "2a2b2c").rect(27, 8, 14, 1, "4a4f52").rect(48, 9, 3, 3, "53585c")
    s.region("guard", 64, 0, 32, 64, TAN, 0.035).rows(range(2, 64, 4), 0.62).rows(range(3, 64, 4), 1.18)
    s.region("slots", 96, 0, 16, 64, TAN, 0.03)
    for y in range(3, 60, 10):
        s.px[y:y + 6, 101:107] = np.array([0.06, 0.055, 0.045])
    s.region("polymer", 0, 44, 32, 32, SAND, 0.045).rows((0,), 1.25)
    s.region("stock", 24, 76, 40, 24, SAND, 0.04).rows((0,), 1.25).rows((23,), 0.65).rect(6, 9, 22, 2, "574b36").rect(30, 6, 4, 12, "5f523b")
    s.region("scope", 0, 100, 64, 28, "2b2d2e", 0.03).rows((0, 27), 0.7).cols((14, 15, 48, 49), 1.35).cols((16, 47), 0.6)
    s.region("glass", 112, 96, 16, 16, "27405a", 0.02).radial([(1.0, "16202b"), (0.8, "2f5478"), (0.45, "4a7fa8"), (0.2, "8fc0da")])
    s.region("germanium", 112, 112, 16, 16, "3a2a24", 0.02).radial([(1.0, "17110f"), (0.85, "4a3029"), (0.5, "7a4a3a"), (0.2, "b07a5e")])
    return s


def rifle(s: Sheet) -> Part:
    p = Part("marksman_rifle", s)
    slab(p, [(0.080, 0.030), (0.080, 0.066), (0.072, 0.074), (-0.145, 0.074), (-0.145, 0.022), (0.064, 0.022)], 0.0200, "upper")
    slab(p, [(0.074, 0.026), (-0.140, 0.026), (-0.140, -0.036), (-0.056, -0.032), (-0.050, -0.004), (0.050, -0.004), (0.074, 0.012)], 0.0180, "lower")
    slab(p, [(0.088, 0.058), (0.088, 0.070), (0.064, 0.070), (0.064, 0.058)], 0.0250, "steel")
    p.box((0.0200, 0.034, -0.045), (0.0275, 0.046, -0.034), "steel")
    p.box((0.0180, 0.004, 0.022), (0.0235, 0.011, 0.040), "steel")
    p.box((-0.0235, 0.004, 0.022), (-0.0180, 0.011, 0.040), "steel")
    slab(p, [(-0.050, -0.030), (-0.050, -0.035), (0.004, -0.035), (0.004, -0.030)], 0.0065, "steel")
    slab(p, [(-0.022, -0.003), (-0.016, -0.003), (-0.020, -0.022), (-0.026, -0.024)], 0.0035, "steel")
    slab(p, [(0.002, -0.003), (0.048, -0.003), (0.080, -0.100), (0.042, -0.110), (0.022, -0.060)], 0.0150, "grip")
    # A long handguard with a rail on top, and the bipod folded back beneath it
    along(p, -0.0245, 0.0205, 0.0245, 0.0705, -0.145, -0.520, "slots", chamfer=0.009)
    along(p, -0.0085, 0.074, 0.0085, 0.0775, 0.070, -0.516, "upper")
    for i in range(29):
        z = 0.064 - i * 0.0196
        p.box((-0.0105, 0.0775, z - 0.0055), (0.0105, 0.0815, z + 0.0055), "guard")
    p.box((-0.0150, 0.004, -0.505), (0.0150, 0.0205, -0.480), "steel")
    for side in (-1, 1):
        a, b = sorted((side * 0.0205, side * 0.0115))
        p.box((a, 0.007, -0.485), (b, 0.0165, -0.355), "dark")
        a, b = sorted((side * 0.0235, side * 0.0085))
        p.box((a, 0.004, -0.360), (b, 0.0185, -0.345), "grip")
    barrel(p, "steel", 0.0110, -0.515, -0.760)
    barrel(p, "hider", 0.0150, -0.740, MUZZLE)
    p.disc("dark", 0.0150, -MUZZLE, Matrix.Translation((0, BORE, 0)) @ frame(axis="-z"), 8)
    # Stock with a rest for the cheek, high enough for the scope
    barrel(p, "steel", 0.0160, 0.250, 0.075, 10)
    slab(p, [(0.130, 0.066), (0.150, 0.088), (0.262, 0.088), (0.275, 0.074), (0.318, 0.072), (0.318, -0.066), (0.300, -0.070), (0.262, -0.036), (0.225, 0.006), (0.130, 0.018)],
         0.0205, "stock")
    slab(p, [(0.318, 0.078), (0.334, 0.074), (0.334, -0.068), (0.318, -0.072)], 0.0215, "butt")
    scope(p)
    return p


def scope(p: Part) -> None:
    """Eyepiece, tube with its two knobs, and the wide end in front."""
    line = Matrix.Translation((0, SIGHT, 0)) @ frame(axis="-z")
    p.lathe([("scope", [(0.0200, -SIGHT_Z), (0.0215, -SIGHT_Z + 0.006), (0.0215, 0.000), (0.0150, 0.022), (0.0150, 0.128), (0.0265, 0.168), (0.0265, 0.232), (0.0245, 0.236)])], line, 14)
    p.disc("glass", 0.0235, 0.226, line, 14)
    p.lathe([("dark", [(0.0245, 0.236), (0.0235, 0.226)])], line, 14)
    back = Matrix.Translation((0, SIGHT, 0)) @ frame(axis="z")
    p.disc("glass", 0.0175, SIGHT_Z - 0.004, back, 14)
    p.lathe([("dark", [(0.0200, SIGHT_Z), (0.0175, SIGHT_Z - 0.004)])], back, 14)
    for axis in ("y", "x"):
        knob = Matrix.Translation((0, SIGHT, -0.074)) @ frame(axis=axis)
        p.lathe([("knob", [(0.0100, 0.012), (0.0100, 0.030)])], knob, 10)
        p.disc("knob", 0.0100, 0.030, knob, 10)
    for z in (-0.035, -0.112):
        along(p, -0.0125, 0.0815, 0.0125, 0.0930, z + 0.010, z - 0.010, "optic")
        along(p, -0.0175, 0.0930, 0.0175, SIGHT + 0.0175, z + 0.007, z - 0.007, "optic", "optic", chamfer=0.007)


def thermal(s: Sheet) -> Part:
    """A thermal camera that clips onto the rail in front of the scope, which looks at the little screen in its back."""
    p = Part("marksman_rifle_thermal", s)
    along(p, -0.0150, 0.0790, 0.0150, 0.0960, -0.278, -0.372, "steel", "steel", chamfer=0.003)
    along(p, -0.0310, 0.0940, 0.0310, 0.1620, -0.262, -0.385, "optic", "optic", chamfer=0.009)
    line = Matrix.Translation((0, SIGHT, 0)) @ frame(axis="-z")
    p.lathe([("knob", [(0.0270, 0.384), (0.0285, 0.388), (0.0285, 0.406), (0.0250, 0.406)]), ("dark", [(0.0250, 0.406), (0.0240, 0.394)])], line, 14)
    p.disc("germanium", 0.0240, 0.394, line, 14)
    back = Matrix.Translation((0, SIGHT, 0)) @ frame(axis="z")
    p.lathe([("dark", [(0.0250, -0.263), (0.0250, -0.246), (0.0225, -0.246), (0.0225, -0.258)])], back, 14)
    p.disc("glass", 0.0225, -0.258, back, 14)
    # Its battery on the right, and three buttons on top
    p.box((0.0300, 0.104, -0.356), (0.0400, 0.132, -0.290), "steel")
    for z in (-0.300, -0.318, -0.336):
        p.box((-0.0050, 0.1610, z - 0.005), (0.0050, 0.1650, z + 0.005), "knob")
    return p


def magazine(s: Sheet) -> Part:
    """Straight and deep, for twenty long rounds."""
    p = Part("marksman_rifle_magazine", s)
    slab(p, [(-0.058, 0.010), (-0.064, -0.122), (-0.136, -0.130), (-0.130, 0.004)], 0.0130, "magazine")
    slab(p, [(-0.062, -0.121), (-0.061, -0.131), (-0.140, -0.139), (-0.139, -0.129)], 0.0155, "dark")
    at = Matrix.Translation((0, 0.014, -0.062)) @ frame(axis="-z")
    p.lathe([("brass", [(0.0058, 0.0), (0.0058, 0.040), (0.0038, 0.046)]), ("copper", [(0.0038, 0.046), (0.0004, 0.064)])], at, 6)
    return p


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "marksman_rifle.png"))
    parts = [rifle(s), magazine(s), thermal(s)]
    for part in parts:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        place(part, image, Matrix.Translation((0, 0.17, 0)))
        print(part.name, len(part.faces), "faces")
    picture("marksman_rifle", parts[:2])
    picture("marksman_rifle_thermal", parts)
    box = ["...c....c.......", "..cC...cC.......", "..cCc..cCc......", "..cCc..cCc......", ".bBBd.bBBd......", ".bBBd.bBBd......", ".bBBd.bBBd......",
           ".bBBd.bBBd......", "gggggggggggggg..", "gGGGGGGGGGGGGh..", "gGwwwwwwwwwGGh..", "gGGGGGGGGGGGGh..", "gGGrrrrrrGGGGh..", "gGGGGGGGGGGGGh..",
           "hhhhhhhhhhhhhh..", "................"]
    colours = {"c": "8f5230", "C": "c27a4c", "b": "a37c33", "B": "dcb45c", "d": "77591f", "g": "857655", "G": "716346", "h": "4b412d", "w": "dcd6c2", "r": "a83c2c"}
    icon("marksman_rounds", box, colours)
    # The same with hard cores: black tips, in a grey box with an amber band
    icon("piercing_rounds", [row.replace("c", "k").replace("C", "K") if i < 2 else row for i, row in enumerate(box)], {**colours, "k": "1c1e20", "K": "43484c", "g": "56605f", "G": "434c4c", "h": "2b3132", "r": "e0a030"})
    if "preview" in sys.argv:
        render("marksman_rifle", [((-1.30, 0.50, -0.85), (0, 0.17, -0.20), 60), ((1.15, 0.55, 0.75), (0, 0.17, -0.16), 60),
                                  ((-1.8, 0.17, -0.22), (0, 0.17, -0.22), 60), ((0.25, 0.42, 0.55), (0, 0.24, -0.1), 45)])


if __name__ == "__main__":
    main()
