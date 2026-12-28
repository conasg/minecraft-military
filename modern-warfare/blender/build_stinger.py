"""
Builds the FIM-92 Stinger: the reusable gripstock (with its right-side folding IFF interrogator antenna, BCU canister,
and safety/uncaging controls), the disposable missile launch tube with its open ring sight on the left, which goes onto it
from above, and the inventory icons of both.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \\
        --python modern-warfare/blender/build_stinger.py [-- preview]

As with the guns, the front points along -Z and +Y is up. The origin is above the trigger grip. The numbers in capitals
must match GunView.Hold.STINGER, and the grips/tube the hand places in GunMotion.stinger().
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from build_rifle import along, picture, slab  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

# Centre of the open optical ring sight (left side). Any lower, and the tube passes so close to the eye that it is cut open
SIGHT_X, SIGHT_Y, SIGHT_Z = -0.068, 0.148, -0.065
TUBE_X, TUBE_Y = 0.0, 0.072                         # centre of the launch tube
RADIUS = 0.036
CAP = 0.056                                         # front & rear shock-absorber bumpers
FRONT, BACK = -0.78, 0.56

GREEN, DARK, BODY = "4f583c", "1f221c", "434a35"


def paint() -> Sheet:
    s = Sheet(148, 128)
    tube = s.region("tube", 0, 0, 64, 64, GREEN, 0.045)
    tube.rows((0, 63), 0.6).rows((18, 46), 0.78).rows((19, 47), 1.18)
    tube.rect(0, 10, 64, 2, "c9a632").rect(0, 14, 64, 1, "1a1c17")
    tube.rect(26, 26, 18, 8, "d0c9a2").rect(28, 28, 14, 1, "33362a").rect(28, 30, 10, 1, "33362a").rect(28, 32, 12, 1, "33362a")
    s.region("cap", 64, 0, 32, 24, "272a23", 0.05).rows(range(3, 24, 5), 0.7)
    s.region("end", 96, 0, 32, 32, "30332b", 0.04).radial([(1.0, "20221c"), (0.84, "383b32"), (0.35, "2e3128"), (0.12, "191b16")])
    # Gripstock & sight control plate: stencilled markings, safety switch indicators, recessed bolts
    body = s.region("body", 0, 64, 48, 32, BODY, 0.04)
    body.rows((0,), 1.35).rows((31,), 0.6)
    body.rect(4, 6, 18, 14, "292d22").rect(6, 8, 6, 4, "b53a2a").rect(14, 8, 6, 4, "c9a632").rect(6, 14, 14, 3, "565b53")
    body.rect(28, 8, 14, 2, "cfc8a4").rect(28, 13, 10, 2, "313627").rect(28, 18, 12, 2, "313627")
    s.region("grip", 48, 64, 32, 24, DARK, 0.05).rows(range(2, 24, 3), 0.65)
    s.region("dark", 80, 64, 16, 16, "141611", 0.03)
    s.region("metal", 80, 80, 16, 16, "666c62", 0.04).rows((0, 15), 0.7)
    s.region("switch", 96, 64, 16, 16, "a83628", 0.04).rows((0, 15), 0.7)
    s.region("bcu", 64, 24, 32, 24, "3a3f30", 0.04).rows((0, 23), 0.65).rect(8, 8, 16, 6, "c9a632")
    s.region("iff", 96, 32, 24, 24, "3d4332", 0.04).rows(range(2, 24, 4), 0.75)
    return s


def ring(p: Part, region: str, x: float, y: float, radius: float, inner: float, back: float, front: float, sides: int = 16) -> None:
    p.lathe([(region, [(inner, -back), (radius, -back), (radius, -front), (inner, -front), (inner, -back)])],
            Matrix.Translation((x, y, 0)) @ frame(axis="-z"), sides)


def gripstock(s: Sheet) -> Part:
    p = Part("stinger", s)
    # Main under-tube gripstock body
    along(p, -0.028, 0.008, 0.028, 0.042, 0.045, -0.340, "body", "body", chamfer=0.005)
    # Rear pistol grip, firing trigger, thumb uncaging bar, and IFF challenge switch
    slab(p, [(0.034, 0.016), (-0.014, 0.016), (-0.004, -0.088), (0.044, -0.088)], 0.016, "grip", x=0.0)
    slab(p, [(-0.014, -0.008), (-0.024, -0.014), (-0.020, -0.034), (-0.011, -0.036)], 0.005, "dark", x=0.0)
    # Safety & actuator switch (red-tipped lever on left side of gripstock)
    p.box((-0.035, 0.016, -0.025), (-0.026, 0.032, 0.005), "switch", chamfer=0.001)
    # Thumb uncaging bar on the left rear of the gripstock
    p.box((-0.034, 0.012, -0.070), (-0.026, 0.026, -0.038), "metal", chamfer=0.001)
    # IFF challenge button at the rear of the gripstock
    p.box((-0.010, -0.010, 0.036), (0.010, 0.006, 0.048), "metal", chamfer=0.001)
    # Forward handgrip / handguard
    along(p, -0.024, -0.006, 0.024, 0.012, -0.175, -0.310, "grip", "grip", chamfer=0.003)
    # Signature Battery Coolant Unit (BCU) canister & locking collar under the forward gripstock
    bcu = Matrix.Translation((0.0, -0.038, -0.265)) @ Matrix.Rotation(-0.42, 4, "X") @ frame(axis="-z")
    p.lathe([("bcu", [(0.0, -0.070), (0.022, -0.068), (0.022, 0.055), (0.018, 0.064), (0.0, 0.064)])], bcu, 12)
    p.lathe([("metal", [(0.022, -0.012), (0.026, -0.010), (0.026, 0.008), (0.022, 0.010)])], bcu, 12)

    # Folding IFF interrogator antenna on the RIGHT side (+X) of the forward gripstock (never blocks the left sight!)
    p.box((0.024, 0.024, -0.320), (0.072, 0.046, -0.275), "body", chamfer=0.002)
    p.box((0.068, 0.032, -0.312), (0.155, 0.128, -0.300), "iff", chamfer=0.002)
    for bar_y in (0.052, 0.080, 0.108):
        p.box((0.073, bar_y - 0.004, -0.316), (0.150, bar_y + 0.004, -0.296), "metal")
    return p


def tube(s: Sheet) -> Part:
    p = Part("stinger_magazine", s)
    line = Matrix.Translation((TUBE_X, TUBE_Y, 0)) @ frame(axis="-z")
    p.lathe([("cap", [(CAP - 0.006, -BACK), (CAP, -BACK + 0.010), (CAP, -BACK + 0.072), (RADIUS, -BACK + 0.088)]),
             ("tube", [(RADIUS, -BACK + 0.088), (RADIUS, -FRONT - 0.088)]),
             ("cap", [(RADIUS, -FRONT - 0.088), (CAP, -FRONT - 0.072), (CAP, -FRONT - 0.010), (CAP - 0.006, -FRONT)])], line, 14)
    p.disc("end", CAP - 0.006, -FRONT, line, 14)
    p.disc("end", CAP - 0.006, BACK, Matrix.Translation((TUBE_X, TUBE_Y, 0)) @ frame(axis="z"), 14)
    for z in (0.240, -0.240):
        p.lathe([("cap", [(RADIUS, -z - 0.010), (RADIUS + 0.004, -z - 0.008), (RADIUS + 0.004, -z + 0.008), (RADIUS, -z + 0.010)])], line, 14)
    # Shoulder pad underneath the rear half of the tube
    slab(p, [(0.190, TUBE_Y - 0.032), (0.310, TUBE_Y - 0.032), (0.298, TUBE_Y - 0.060), (0.204, TUBE_Y - 0.060)], 0.022, "cap", x=TUBE_X)
    # The sight is part of the tube, as on the real one: left-side bracket, acquisition indicator housing, and brightness dial
    p.box((-0.072, 0.050, SIGHT_Z - 0.016), (-0.026, SIGHT_Y - 0.023, SIGHT_Z + 0.016), "body", chamfer=0.002)
    # Recessed indicator & knob module on the rear face of the sight bracket (visible while aiming)
    p.box((-0.066, 0.066, SIGHT_Z + 0.014), (-0.038, 0.090, SIGHT_Z + 0.022), "dark", chamfer=0.001)
    p.box((-0.080, 0.070, SIGHT_Z - 0.006), (-0.071, 0.084, SIGHT_Z + 0.006), "metal", chamfer=0.001)
    # Front open optical range-ring with superelevation & lead crossbars
    ring(p, "dark", SIGHT_X, SIGHT_Y, 0.026, 0.022, SIGHT_Z + 0.014, SIGHT_Z - 0.016, 16)
    p.box((SIGHT_X - 0.022, SIGHT_Y - 0.0012, SIGHT_Z - 0.002), (SIGHT_X - 0.006, SIGHT_Y + 0.0012, SIGHT_Z + 0.002), "metal")
    p.box((SIGHT_X + 0.006, SIGHT_Y - 0.0012, SIGHT_Z - 0.002), (SIGHT_X + 0.022, SIGHT_Y + 0.0012, SIGHT_Z + 0.002), "metal")
    p.box((SIGHT_X - 0.0012, SIGHT_Y - 0.022, SIGHT_Z - 0.002), (SIGHT_X + 0.0012, SIGHT_Y - 0.006, SIGHT_Z + 0.002), "metal")
    p.box((SIGHT_X - 0.0012, SIGHT_Y + 0.006, SIGHT_Z - 0.002), (SIGHT_X + 0.0012, SIGHT_Y + 0.022, SIGHT_Z + 0.002), "metal")
    return p


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "stinger.png"))
    parts = [gripstock(s), tube(s)]
    for part in parts:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        place(part, image, Matrix.Translation((0, 0.12, 0)))
        print(part.name, len(part.faces), "faces")
    picture("stinger", parts[:1], tilt=0.0)
    picture("stinger_tube", parts[1:])
    if "preview" in sys.argv:
        render("stinger", [((-1.10, 0.60, -0.95), (0, 0.20, 0), 50), ((-0.75, 0.55, 0.95), (0, 0.20, 0), 50),
                           ((1.6, 0.3, 0), (0, 0.20, 0), 50), ((-0.45, 0.32, -0.55), (-0.05, 0.18, 0), 50)])


if __name__ == "__main__":
    main()
