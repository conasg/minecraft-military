"""
Builds the 81 mm mortar, its round and their pictures in the inventory.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_mortar.py [-- preview]

+Z points ahead, +X left. The tube stands on its foot along +Y, and MortarRenderer tilts it about there; the legs start at
their feet and the screw at the collar, so that one slides into the other. Their sizes must match MortarArc (:core) and
MortarRenderer. The round points along -Z, like everything that flies.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from build_rifle import dimmed, picture  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

PIVOT, TUBE = 0.10, 1.20
COLLAR = 0.80   # along the tube, where the legs hold it
FEET = 0.85     # how far ahead of the plate the legs stand
BORE = 0.046
SCREW, LEGS = 0.60, 0.70


def paint() -> Sheet:
    s = Sheet(8181, 128)
    tube = s.region("tube", 0, 0, 48, 80, "4b5239", 0.03)
    tube.rows((2, 3), 1.25).rows(range(48, 72, 4), 0.72)  # cooling ribs round the hot end
    s.region("mouth", 48, 0, 32, 8, "5b6346", 0.03).rows((0, 7), 1.2)
    s.region("bore", 48, 8, 32, 8, "15171a", 0.04)
    plate = s.region("plate", 80, 0, 48, 48, "575f41", 0.035)
    plate.radial([(1.0, "444b32"), (0.93, "5e6647"), (0.62, "4d5439"), (0.58, "626a4a"), (0.30, "3f452f"), (0.26, "575e42")])
    s.region("rim", 48, 16, 32, 8, "454c33", 0.04).rows((0,), 1.25)
    s.region("steel", 48, 24, 32, 16, "7b8184", 0.04).rows((0,), 1.2).cols(range(0, 32, 4), 0.85)
    s.region("dark", 48, 40, 32, 16, "2a2d2c", 0.05)
    s.region("green", 48, 56, 32, 24, "535b3e", 0.035).rows((0,), 1.2).rows((23,), 0.75)
    s.region("glass", 80, 48, 12, 12, "2b4a55", 0.03).rect(2, 2, 4, 3, "7fb3c0")
    s.region("wheel", 92, 48, 20, 12, "1f2121", 0.05)
    s.region("shell", 0, 80, 48, 32, "5d6a3c", 0.03).rows((8, 9), 1.9).rows((20,), 0.7)
    s.region("shell_rear", 0, 112, 48, 16, "535f36", 0.03).rows((4, 8), 0.72)
    s.region("fuse", 48, 80, 32, 16, "9a9d98", 0.03).rows((12,), 0.7)
    s.region("tail", 48, 96, 32, 16, "8a8e8c", 0.03).cols((6, 14, 22), 0.6)
    s.region("fins", 80, 80, 24, 16, "9ba09d", 0.03).rows((0,), 1.15)
    # Incendiary: light red, with a yellow band
    s.region("pale", 80, 96, 48, 20, "b8675a", 0.03).rows((5, 6, 7), 1.0).rect(0, 5, 48, 3, "c9a62e")
    s.region("pale_rear", 80, 116, 48, 12, "a55b4f", 0.03).rows((3, 7), 0.72)
    # Smoke: light green. Illumination: white, with a black band
    s.region("smoke", 80, 60, 48, 20, "8fa878", 0.03).rect(0, 5, 48, 2, "3a3f36")
    s.region("smoke_rear", 104, 80, 24, 12, "7f9769", 0.03).rows((3, 7), 0.72)
    s.region("flare", 48, 112, 32, 11, "d3d4cb", 0.02).rect(0, 3, 32, 2, "2b2d2b")
    s.region("flare_rear", 48, 123, 32, 5, "bfc0b6", 0.02)
    return s


def plate(s: Sheet, p: Part, at: Matrix) -> None:
    p.lathe([("rim", [(0.285, -0.05), (0.300, 0.0), (0.292, 0.022)])], at, 16)
    p.disc("plate", 0.292, 0.022, at, 16, bulge=0.018)
    for i in range(4):  # ribs that hold the socket
        p.box((-0.012, 0.02, 0.05), (0.012, 0.062, 0.235), "green", at=at @ Matrix.Rotation(math.tau * (i + 0.5) / 4, 4, "Y"))
    p.lathe([("green", [(0.085, 0.02), (0.078, 0.075), (0.052, 0.082)])], at, 10)
    p.box((-0.055, 0.012, -0.325), (0.055, 0.026, -0.308), "steel", at=at)
    for x in (-0.055, 0.041):
        p.box((x, 0.012, -0.312), (x + 0.014, 0.026, -0.275), "steel", at=at)


def tube(s: Sheet, p: Part, at: Matrix) -> None:
    p.lathe([("steel", [(0.0, -0.045), (0.026, -0.036), (0.040, -0.010), (0.036, 0.030)])], at, 10)
    p.lathe([("tube", [(0.036, 0.030), (0.064, 0.055), (0.064, 0.40), (0.057, 0.43), (0.055, TUBE - 0.045)])], at, 14)
    p.lathe([("mouth", [(0.055, TUBE - 0.045), (0.064, TUBE - 0.040), (0.064, TUBE), (BORE, TUBE)]),
             ("bore", [(BORE, TUBE), (BORE, TUBE - 0.45)])], at, 14)
    p.disc("bore", BORE, TUBE - 0.45, at, 14)
    p.lathe([("green", [(0.055, COLLAR - 0.05), (0.071, COLLAR - 0.045), (0.071, COLLAR + 0.045), (0.055, COLLAR + 0.05)])], at, 14)


def screw(s: Sheet, p: Part, at: Matrix) -> None:
    """Hangs from the collar and goes down into the legs."""
    p.box((-0.085, -0.030, 0.030), (0.085, 0.030, 0.085), "green", at=at)
    p.box((-0.030, -0.085, 0.034), (0.030, -0.028, 0.081), "green", at=at)
    p.lathe([("steel", [(0.0, -SCREW), (0.016, -SCREW + 0.01), (0.016, -0.08)])], at @ Matrix.Translation((0, 0, 0.0575)), 8)
    # The wheel that turns it to the side
    side = at @ frame((-0.085, 0, 0.058), "-x")
    p.lathe([("steel", [(0.010, 0.0), (0.010, 0.045)]), ("wheel", [(0.010, 0.040), (0.042, 0.040), (0.042, 0.055), (0.0, 0.055)])], side, 10)


def legs(s: Sheet, p: Part, at: Matrix) -> None:
    """From between the feet up to where the screw goes in."""
    p.lathe([("green", [(0.0, LEGS - 0.50), (0.024, LEGS - 0.48), (0.024, LEGS - 0.03)]),
             ("steel", [(0.030, LEGS - 0.05), (0.030, LEGS), (0.017, LEGS)])], at, 8)
    for sign in (-1, 1):
        spread = math.atan2(0.33, LEGS - 0.10)
        length = math.hypot(0.33, LEGS - 0.10)
        leg = at @ Matrix.Translation((sign * 0.33, 0, 0)) @ Matrix.Rotation(sign * spread, 4, "Z")
        p.lathe([("green", [(0.0, 0.03), (0.017, 0.035), (0.017, length - 0.02), (0.0, length)])], leg, 7)
        p.lathe([("steel", [(0.045, 0.0), (0.040, 0.016), (0.0, 0.040)])], at @ Matrix.Translation((sign * 0.33, 0, 0)), 8)
        p.lathe([("steel", [(0.0, -0.05), (0.012, 0.0)])], at @ Matrix.Translation((sign * 0.33, 0, 0)), 6)
        # A brace from the leg to the middle
        p.box((min(0, sign * 0.17), 0.262, -0.007), (max(0, sign * 0.17), 0.278, 0.007), "steel", at=at)
    # The wheel that lifts the tube
    low = at @ frame((0, 0.33, 0.02), "z")
    p.lathe([("steel", [(0.010, 0.0), (0.010, 0.040)]), ("wheel", [(0.010, 0.035), (0.048, 0.035), (0.048, 0.050), (0.0, 0.050)])], low, 10)


def sight(s: Sheet, p: Part, at: Matrix) -> None:
    """Stands upright beside the collar, whatever the tube does."""
    p.box((0.060, -0.012, -0.012), (0.135, 0.012, 0.012), "steel", at=at)
    p.box((0.120, -0.030, -0.035), (0.175, 0.070, 0.035), "dark", at=at)
    p.lathe([("wheel", [(0.034, 0.070), (0.034, 0.088), (0.0, 0.088)])], at @ Matrix.Translation((0.1475, 0, 0)), 10)
    eye = at @ frame((0.1475, 0.118, -0.075), "z")
    p.lathe([("dark", [(0.018, 0.0), (0.024, 0.02), (0.022, 0.13), (0.026, 0.15)])], eye, 8)
    p.disc("glass", 0.026, 0.15, eye, 8)
    p.disc("glass", 0.018, 0.0, at @ frame((0.1475, 0.118, -0.075), "-z"), 8)


def shell(s: Sheet, p: Part, at: Matrix, body: str = "shell") -> None:
    """Along +Y from the end of its tail."""
    p.disc("dark", 0.015, 0.0, at @ Matrix.Rotation(math.pi, 4, "X"), 8)
    p.lathe([("tail", [(0.015, 0.0), (0.015, 0.125)]),
             (f"{body}_rear", [(0.015, 0.125), (0.026, 0.165), (0.038, 0.225), (0.0415, 0.265)]),
             (body, [(0.0415, 0.265), (0.0415, 0.290), (0.037, 0.340), (0.026, 0.390)]),
             ("fuse", [(0.026, 0.390), (0.022, 0.415), (0.012, 0.435), (0.008, 0.440), (0.0, 0.440)])], at, 10)
    for i in range(6):
        p.box((-0.0025, 0.004, 0.012), (0.0025, 0.075, 0.041), "fins", at=at @ Matrix.Rotation(math.tau * i / 6, 4, "Y"))


def standing(s: Sheet, name: str, loft: float) -> Part:
    """All of it together, as the renderer puts it."""
    p = Part(name, s)
    plate(s, p, Matrix.Identity(4))
    lean = Matrix.Translation((0, PIVOT, 0)) @ Matrix.Rotation(math.radians(90 - loft), 4, "X")
    tube(s, p, lean)
    collar = lean @ Matrix.Translation((0, COLLAR, 0))
    y, z = collar.translation.y, collar.translation.z
    down = Matrix.Rotation(math.atan2(z - FEET, y), 4, "X")
    screw(s, p, Matrix.Translation((0, y, z)) @ down @ Matrix.Translation((0, 0, 0)))
    legs(s, p, Matrix.Translation((0, 0, FEET)) @ down @ Matrix.Translation((0, 0, 0.0575)))
    sight(s, p, Matrix.Translation((0, y, z)))
    return p


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "mortar.png"))
    for name, build in (("plate", plate), ("tube", tube), ("screw", screw), ("legs", legs), ("sight", sight)):
        part = Part(f"mortar_{name}", s)
        build(s, part, Matrix.Identity(4))
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        print(part.name, len(part.faces), "faces")
    uprights = {}
    for name, body in (("mortar_round", "shell"), ("mortar_incendiary_round", "pale"), ("mortar_smoke_round", "smoke"), ("mortar_illumination_round", "flare")):
        flying, uprights[name] = Part(name, s), Part(f"{name}_upright", s)
        shell(s, flying, frame((0, 0, 0.22), "-z"), body)
        flying.export(ASSETS / "models" / "entity" / f"{name}.obj")
        shell(s, uprights[name], Matrix.Identity(4), body)
    upright = uprights["mortar_round"]
    whole = standing(s, "mortar_whole", 58)
    if "preview" in sys.argv:
        place(whole, image)
        place(standing(s, "steep", 80), image, Matrix.Translation((1.2, 0, 0)))
        place(upright, image, Matrix.Translation((-0.7, 0, 0.3)))
        render("mortar", [((-1.9, 1.1, 2.3), (0.3, 0.5, 0.3), 45), ((2.6, 1.2, -1.9), (0.5, 0.5, 0.3), 45), ((-0.7, 0.5, 1.2), (-0.5, 0.25, 0.3), 45)])

    picture("mortar", [dimmed(whole, 0.85)], tilt=0)
    for name, part in uprights.items():
        picture(name, [dimmed(part, 0.62)], tilt=45)


main()
