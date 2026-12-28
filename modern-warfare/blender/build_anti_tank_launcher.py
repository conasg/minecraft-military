"""
Builds the anti-tank launcher, a light tube with one rocket in it that is thrown away after its shot: the tube, the covers over its
ends, which are gone once it has been fired, and the pictures of it before and after. Its sounds come from build_gun_sounds.py.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \\
        --python modern-warfare/blender/build_anti_tank_launcher.py [-- preview]

As with the guns, the front points along -Z and +Y is up. The origin is just below the tube, where the hand at the trigger holds
it. The numbers in capitals must match GunView.
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from build_rifle import along, picture, slab  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

TUBE = 0.120           # height of the middle of the tube
RADIUS = 0.052
FRONT, BACK = -0.52, 0.52
SIGHT_X = -0.095       # the sights stand to the left of the tube, where the eye is
SIGHT = 0.190
SIGHT_Z = -0.060       # the hole to look through
POST_Z = -0.400

GREEN, DARK = "565b3f", "24261f"


def paint() -> Sheet:
    s = Sheet(84, 128)
    tube = s.region("tube", 0, 0, 64, 64, GREEN, 0.045)
    tube.rows((0, 63), 0.6).rows((9, 40), 0.72).rows((10, 41), 1.22)
    tube.rect(0, 14, 64, 2, "b99a34").rect(0, 18, 64, 1, "1c1d18")
    tube.rect(36, 24, 12, 9, "d0c9a6").rect(37, 26, 10, 1, "3a3b30").rect(37, 28, 7, 1, "3a3b30").rect(37, 30, 9, 1, "3a3b30")
    s.region("ring", 64, 0, 32, 16, DARK, 0.04).rows((0, 15), 1.5).rows((7,), 0.6)
    s.region("flare", 64, 16, 32, 24, "494d37", 0.04).rows((0,), 1.4).rows((22, 23), 0.55)
    s.region("bore", 96, 0, 16, 32, "12130f", 0.03)
    s.region("cover", 96, 32, 32, 32, "6f6a50", 0.04).radial([(1.0, "3c3b2e"), (0.86, "77725a"), (0.3, "6a664f"), (0.1, "4a4838")])
    s.region("sight", 64, 40, 16, 16, DARK, 0.03)
    s.region("post", 80, 40, 8, 8, "e6e2cc", 0.02)
    s.region("strap", 0, 64, 64, 8, "3f4230", 0.06).cols(range(0, 64, 4), 0.8)
    s.region("pad", 0, 72, 32, 24, "1d1e1b", 0.05).rows(range(2, 24, 4), 0.65)
    s.region("trigger", 32, 72, 24, 16, "33362a", 0.04).rows((0,), 1.4).rect(8, 5, 8, 6, "8f2f22")
    return s


def launcher(s: Sheet) -> Part:
    p = Part("anti_tank_launcher", s)
    line = Matrix.Translation((0, TUBE, 0)) @ frame(axis="-z")
    inner = RADIUS - 0.007
    # Heights along this line are distances toward the front. The rear opens like a bell
    p.lathe([("flare", [(0.066, -BACK), (0.063, -BACK + 0.020), (RADIUS, -BACK + 0.100)]),
             ("tube", [(RADIUS, -BACK + 0.100), (RADIUS, -FRONT - 0.030)]),
             ("ring", [(RADIUS, -FRONT - 0.030), (RADIUS + 0.007, -FRONT - 0.028), (RADIUS + 0.007, -FRONT), (inner, -FRONT)]),
             ("bore", [(inner, -FRONT), (inner, -FRONT - 0.250)])], line, 14)
    p.disc("bore", inner, -FRONT - 0.250, line, 14)
    back = Matrix.Translation((0, TUBE, 0)) @ frame(axis="z")
    p.lathe([("bore", [(0.066, BACK), (0.058, BACK), (inner, BACK - 0.110), (inner, BACK - 0.300)])], back, 14)
    p.disc("bore", inner, BACK - 0.300, back, 14)
    for z in (0.300, -0.180, -0.330):
        p.lathe([("ring", [(RADIUS, -z - 0.012), (RADIUS + 0.005, -z - 0.010), (RADIUS + 0.005, -z + 0.010), (RADIUS, -z + 0.012)])], line, 14)
    # Shoulder rest, front handle and the trigger on top
    slab(p, [(0.170, 0.078), (0.270, 0.078), (0.262, 0.036), (0.226, 0.024), (0.186, 0.040)], 0.024, "pad")
    slab(p, [(-0.225, 0.074), (-0.315, 0.074), (-0.306, 0.056), (-0.236, 0.056)], 0.017, "pad")
    along(p, -0.018, 0.166, 0.018, 0.186, 0.070, -0.050, "trigger", "trigger", chamfer=0.005)
    along(p, 0.014, 0.163, 0.024, 0.178, 0.055, 0.010, "trigger", "trigger")
    # Its strap hangs along the right side
    for i in range(8):
        z0, z1 = 0.300 - i * 0.060, 0.240 - i * 0.060
        sag = [0.030 * (1 - ((k - 4) / 4) ** 2) for k in (i, i + 1)]
        slab(p, [(z1, TUBE - 0.006 - sag[1]), (z0, TUBE - 0.006 - sag[0]), (z0, TUBE - 0.022 - sag[0]), (z1, TUBE - 0.022 - sag[1])], 0.0022, "strap",
             x=RADIUS + 0.0075)
    sights(p)
    return p


def sights(p: Part) -> None:
    """A ring to look through and a post under a hood, on arms from the tube."""
    for z in (SIGHT_Z, POST_Z):
        along(p, SIGHT_X - 0.004, 0.146, -0.034, 0.156, z + 0.007, z - 0.007, "sight", "sight")
    ring = Matrix.Translation((SIGHT_X, SIGHT, 0)) @ frame(axis="z")
    p.lathe([("sight", [(0.0095, SIGHT_Z - 0.003), (0.0150, SIGHT_Z - 0.003), (0.0150, SIGHT_Z + 0.003), (0.0095, SIGHT_Z + 0.003), (0.0095, SIGHT_Z - 0.003)])], ring, 14)
    p.box((SIGHT_X - 0.0035, 0.156, SIGHT_Z - 0.003), (SIGHT_X + 0.0035, SIGHT - 0.012, SIGHT_Z + 0.003), "sight")
    p.box((SIGHT_X - 0.0020, 0.156, POST_Z - 0.002), (SIGHT_X + 0.0020, SIGHT - 0.0065, POST_Z + 0.002), "sight")
    p.box((SIGHT_X - 0.0018, SIGHT - 0.0065, POST_Z - 0.0015), (SIGHT_X + 0.0018, SIGHT, POST_Z + 0.0015), "post")
    for side in (-1, 1):
        a, b = sorted((SIGHT_X + side * 0.0190, SIGHT_X + side * 0.0215))
        p.box((a, 0.156, POST_Z - 0.008), (b, SIGHT + 0.010, POST_Z + 0.008), "sight")
    p.box((SIGHT_X - 0.0215, 0.154, POST_Z - 0.008), (SIGHT_X + 0.0215, 0.158, POST_Z + 0.008), "sight")


def covers(s: Sheet) -> Part:
    p = Part("anti_tank_launcher_magazine", s)
    p.disc("cover", RADIUS + 0.002, -FRONT + 0.002, Matrix.Translation((0, TUBE, 0)) @ frame(axis="-z"), 14, bulge=0.006)
    p.disc("cover", 0.062, BACK + 0.001, Matrix.Translation((0, TUBE, 0)) @ frame(axis="z"), 14, bulge=0.005)
    return p


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "anti_tank_launcher.png"))
    parts = [launcher(s), covers(s)]
    for part in parts:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        place(part, image, Matrix.Translation((0, 0.05, 0)))
        print(part.name, len(part.faces), "faces")
    picture("anti_tank_launcher", parts)
    picture("empty_launcher_tube", parts[:1], tilt=-35.0)
    if "preview" in sys.argv:
        render("anti_tank_launcher", [((-1.20, 0.55, -0.95), (0, 0.17, 0), 50), ((1.10, 0.50, 0.95), (0, 0.17, 0), 50),
                                      ((-1.7, 0.17, 0), (0, 0.17, 0), 50), ((SIGHT_X, SIGHT + 0.05, SIGHT_Z + 0.175), (SIGHT_X, SIGHT + 0.05, -3), 22)])


if __name__ == "__main__":
    main()
