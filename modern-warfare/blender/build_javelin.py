"""
Builds the Javelin: the sight with its thermal camera, which is kept, the tube that goes on it for each shot, and the pictures
of both. Its sounds come from build_gun_sounds.py.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \\
        --python modern-warfare/blender/build_javelin.py [-- preview]

As with the guns, the front points along -Z and +Y is up. The origin is above the right handle of the sight. The numbers in
capitals must match GunView, and the handles and the tube the places of the hands in GunMotion.
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from build_rifle import along, picture, slab  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

EYE_X, EYE = -0.070, 0.075      # the middle of the eyepiece
EYE_Z = 0.110
HANDLES = (0.0, -0.140)
TUBE_X, TUBE = 0.095, 0.112     # the middle of the tube
RADIUS = 0.060
CAP = 0.082                     # the soft ends
FRONT, BACK = -0.58, 0.50

GREEN, DARK, BODY = "555a40", "22241f", "4a4e3a"


def paint() -> Sheet:
    s = Sheet(148, 128)
    tube = s.region("tube", 0, 0, 64, 64, GREEN, 0.045)
    tube.rows((0, 63), 0.6).rows((20, 44), 0.75).rows((21, 45), 1.2)
    tube.rect(0, 8, 64, 2, "b99a34").rect(0, 12, 64, 1, "1c1d18")
    tube.rect(34, 26, 14, 9, "cfc8a4").rect(35, 28, 12, 1, "3a3b30").rect(35, 30, 8, 1, "3a3b30").rect(35, 32, 10, 1, "3a3b30")
    s.region("cap", 64, 0, 32, 24, "2b2d27", 0.05).rows(range(3, 24, 5), 0.7)
    s.region("end", 96, 0, 32, 32, "34362e", 0.04).radial([(1.0, "24261f"), (0.84, "3b3d34"), (0.3, "33352d"), (0.1, "1f201b")])
    body = s.region("body", 0, 64, 48, 32, BODY, 0.04)
    body.rows((0,), 1.35).rows((31,), 0.6).rect(6, 8, 14, 10, DARK).rect(28, 9, 12, 2, "343728").rect(28, 14, 12, 2, "343728")
    s.region("rear", 48, 64, 32, 32, "33362a", 0.04).rows((0,), 1.3).rect(22, 6, 4, 4, "8f2f22").rect(22, 13, 4, 4, "77725a").rect(22, 20, 4, 4, "77725a")
    s.region("dark", 80, 64, 16, 16, "15160f", 0.03)
    s.region("rubber", 80, 80, 16, 16, "1c1d1a", 0.05).rows(range(1, 16, 3), 0.65)
    s.region("grip", 96, 64, 32, 24, DARK, 0.05).rows(range(2, 24, 3), 0.65)
    s.region("lens", 96, 32, 24, 24, "3d2a4a", 0.03).radial([(1.0, "15160f"), (0.86, "2a2238"), (0.55, "4b3560"), (0.2, "7a5a8c")])
    s.region("bracket", 64, 24, 32, 16, "3a3d30", 0.04).rows((0,), 1.3)
    s.region("battery", 64, 40, 32, 24, "3f4232", 0.04).rows((0, 23), 0.65).rect(10, 9, 12, 5, "cfc8a4")
    return s


def ring(p: Part, region: str, x: float, y: float, radius: float, inner: float, back: float, front: float, sides: int = 14) -> None:
    """A short pipe along the line of sight, open at both ends."""
    p.lathe([(region, [(inner, -back), (radius, -back), (radius, -front), (inner, -front), (inner, -back)])],
            Matrix.Translation((x, y, 0)) @ frame(axis="-z"), sides)


def sight(s: Sheet) -> Part:
    p = Part("javelin", s)
    along(p, EYE_X - 0.062, 0.018, EYE_X + 0.062, 0.128, 0.060, -0.110, "body", "rear", chamfer=0.012)
    along(p, EYE_X - 0.050, 0.128, EYE_X + 0.034, 0.142, 0.030, -0.080, "body", "body", chamfer=0.004)
    # The eyepiece behind, a large lens for heat and a small one for daylight in front
    ring(p, "rubber", EYE_X, EYE, 0.032, 0.022, EYE_Z, 0.058)
    p.disc("dark", 0.0225, 0.070 * -1, Matrix.Translation((EYE_X, EYE, 0)) @ frame(axis="z") @ Matrix.Translation((0, 0.140, 0)), 14)
    front = lambda x, y: Matrix.Translation((x, y, 0)) @ frame(axis="-z")  # noqa: E731
    ring(p, "dark", EYE_X - 0.016, 0.080, 0.040, 0.033, -0.108, -0.150)
    p.disc("lens", 0.0335, 0.128, front(EYE_X - 0.016, 0.080), 14, bulge=0.004)
    ring(p, "dark", EYE_X + 0.042, 0.046, 0.016, 0.012, -0.108, -0.128, 10)
    p.disc("lens", 0.0125, 0.118, front(EYE_X + 0.042, 0.046), 10)
    # Handles below both sides, with the triggers in front of them
    for x in HANDLES:
        slab(p, [(0.034, 0.022), (-0.012, 0.022), (-0.004, -0.082), (0.044, -0.082)], 0.015, "grip", x=x)
        slab(p, [(-0.012, -0.006), (-0.022, -0.012), (-0.018, -0.032), (-0.009, -0.034)], 0.005, "dark", x=x)
    for side in (-1, 1):  # what joins the handles to the body
        a, b = sorted((EYE_X + side * 0.050, EYE_X + side * 0.086))
        p.box((a, 0.012, -0.018), (b, 0.052, 0.040), "bracket", chamfer=0.003)
    # What the tube is laid against
    p.box((EYE_X + 0.060, 0.050, -0.090), (TUBE_X - RADIUS + 0.004, 0.110, 0.030), "bracket")
    return p


def tube(s: Sheet) -> Part:
    p = Part("javelin_magazine", s)
    line = Matrix.Translation((TUBE_X, TUBE, 0)) @ frame(axis="-z")
    # Heights along this line are distances toward the front
    p.lathe([("cap", [(CAP - 0.008, -BACK), (CAP, -BACK + 0.012), (CAP, -BACK + 0.080), (RADIUS, -BACK + 0.095)]),
             ("tube", [(RADIUS, -BACK + 0.095), (RADIUS, -FRONT - 0.095)]),
             ("cap", [(RADIUS, -FRONT - 0.095), (CAP, -FRONT - 0.080), (CAP, -FRONT - 0.012), (CAP - 0.008, -FRONT)])], line, 14)
    p.disc("end", CAP - 0.008, -FRONT, line, 14)
    p.disc("end", CAP - 0.008, BACK, Matrix.Translation((TUBE_X, TUBE, 0)) @ frame(axis="z"), 14)
    for z in (0.210, -0.210):
        p.lathe([("cap", [(RADIUS, -z - 0.012), (RADIUS + 0.005, -z - 0.010), (RADIUS + 0.005, -z + 0.010), (RADIUS, -z + 0.012)])], line, 14)
    # The battery that cools the seeker, and the rest for the shoulder
    along(p, TUBE_X - 0.026, TUBE - 0.100, TUBE_X + 0.026, TUBE - 0.052, -0.300, -0.400, "battery", "battery", chamfer=0.006)
    slab(p, [(0.250, TUBE - 0.054), (0.345, TUBE - 0.054), (0.335, TUBE - 0.088), (0.262, TUBE - 0.088)], 0.030, "cap", x=TUBE_X)
    return p


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "javelin.png"))
    parts = [sight(s), tube(s)]
    for part in parts:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        place(part, image, Matrix.Translation((0, 0.12, 0)))
        print(part.name, len(part.faces), "faces")
    picture("javelin", parts[:1], tilt=0.0)
    picture("javelin_tube", parts[1:])
    if "preview" in sys.argv:
        render("javelin", [((-1.10, 0.60, -0.95), (0, 0.22, 0), 50), ((-0.75, 0.55, 0.95), (0, 0.22, 0), 50),
                           ((1.6, 0.3, 0), (0, 0.22, 0), 50), ((-0.45, 0.32, -0.55), (-0.05, 0.19, 0), 50)])


if __name__ == "__main__":
    main()
