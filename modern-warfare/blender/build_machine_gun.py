"""
Builds the light machine gun, a 5.56 mm gun fed from a belt, of the kind many European armies carry: the gun, the cover over
its belt, the box the belt comes in, its bipod, and its picture in the inventory. Its sounds come from build_gun_sounds.py.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \\
        --python modern-warfare/blender/build_machine_gun.py [-- preview]

As in build_rifle.py, whose shapes and paint it borrows, the muzzle points along -Z, +Y is up and the origin is where the grip
meets the receiver. The numbers in capitals must match GunView.
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

import build_rifle  # noqa: E402
from build_rifle import BLACK, along, barrel, picture, red_dot, slab  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

BORE = build_rifle.BORE
SIGHT = 0.155                    # height of the middle of the red dot's glass
SIGHT_Z = -0.085                 # where that glass is
COVER_HINGE = (0.084, -0.175)    # height and place of the pin in front that the cover turns on
BIPOD_HINGE = (0.022, -0.425)    # the same for the bipod's legs, which lie folded back under the barrel
MUZZLE = -0.72


def paint() -> Sheet:
    s = build_rifle.paint()
    box = s.region("box", 0, 100, 64, 28, "4a5138", 0.045)
    box.rows((0, 27), 0.6).rows((1,), 1.3).rect(6, 7, 52, 1, "3a402c").rect(6, 20, 52, 1, "3a402c").rect(20, 11, 22, 5, "8c8a5c").cols((0, 63), 0.7)
    cover = s.region("cover", 64, 112, 64, 16, BLACK, 0.04)
    cover.rows((0,), 1.35).rows((15,), 0.6).rect(8, 6, 14, 3, "2b2e30").rect(40, 6, 14, 3, "2b2e30")
    return s


def gun(s: Sheet) -> Part:
    p = Part("light_machine_gun", s)
    # One long pressed receiver, open on top where the belt runs through
    slab(p, [(0.105, 0.012), (0.105, 0.074), (0.095, 0.080), (0.004, 0.080), (0.000, 0.072), (-0.172, 0.072), (-0.178, 0.080), (-0.205, 0.076), (-0.205, -0.004), (0.080, -0.004)],
         0.0215, "upper")
    along(p, -0.0190, 0.0720, 0.0190, 0.0745, -0.004, -0.168, "dark", "dark")                            # the tray
    p.box((-0.034, 0.040, -0.150), (-0.0215, 0.070, -0.045), "lower")                                    # where the belt goes in
    p.box((0.0215, 0.046, -0.130), (0.026, 0.066, -0.060), "dark")                                       # where the cases come out
    p.box((0.0215, 0.036, -0.175), (0.027, 0.042, 0.030), "steel")                                       # slot of the bolt's handle
    p.box((0.026, 0.038, -0.160), (0.048, 0.056, -0.146), "steel")
    p.box((-0.012, 0.080, 0.012), (0.012, 0.092, 0.040), "steel")                                        # rear sight
    # Trigger, its guard and the grip
    slab(p, [(-0.056, -0.034), (-0.056, -0.039), (0.004, -0.039), (0.004, -0.034)], 0.0065, "steel")
    slab(p, [(-0.050, -0.003), (-0.056, -0.003), (-0.056, -0.038), (-0.050, -0.038)], 0.0065, "steel")
    slab(p, [(-0.022, -0.003), (-0.016, -0.003), (-0.020, -0.024), (-0.026, -0.026)], 0.0035, "steel")
    slab(p, [(0.002, -0.003), (0.050, -0.003), (0.082, -0.098), (0.044, -0.108), (0.022, -0.060)], 0.0150, "grip")
    # Handguard, gas tube, barrel and its carrying handle
    along(p, -0.0250, -0.0060, 0.0250, 0.0420, -0.205, -0.400, "polymer", chamfer=0.010)
    along(p, -0.0180, 0.0420, 0.0180, 0.0560, -0.205, -0.330, "guard", chamfer=0.004)
    p.lathe([("steel", [(0.0085, 0.205), (0.0085, 0.470)])], Matrix.Translation((0, 0.012, 0)) @ frame(axis="-z"), 8)
    p.box((-0.0125, 0.000, -0.480), (0.0125, 0.062, -0.456), "steel")
    barrel(p, "steel", 0.0125, -0.200, -0.470)
    barrel(p, "steel", 0.0100, -0.470, -0.680)
    barrel(p, "hider", 0.0140, -0.665, MUZZLE)
    p.disc("dark", 0.0140, -MUZZLE, Matrix.Translation((0, BORE, 0)) @ frame(axis="-z"), 8)
    slab(p, [(-0.610, 0.054), (-0.634, 0.054), (-0.628, 0.098), (-0.616, 0.098)], 0.0035, "steel")       # front sight
    slab(p, [(-0.222, 0.056), (-0.238, 0.056), (-0.246, 0.092), (-0.232, 0.092)], 0.0045, "steel", x=0.012)
    along(p, 0.0050, 0.0880, 0.0190, 0.1020, -0.232, -0.330, "polymer", chamfer=0.004)
    # Stock
    slab(p, [(0.105, 0.070), (0.330, 0.074), (0.342, 0.066), (0.342, -0.070), (0.328, -0.076), (0.290, -0.052), (0.215, 0.004), (0.105, 0.012)], 0.0185, "stock")
    slab(p, [(0.342, 0.078), (0.356, 0.074), (0.356, -0.074), (0.342, -0.078)], 0.0200, "butt")
    return p


def cover(s: Sheet) -> Part:
    """Closed. It turns on the pin at its front end, and the sight sits on it."""
    p = Part("light_machine_gun_cover", s)
    slab(p, [(0.000, 0.076), (0.000, 0.088), (-0.012, 0.099), (-0.160, 0.099), (-0.175, 0.090), (-0.175, 0.078)], 0.0225, "cover")
    along(p, -0.0105, 0.099, 0.0105, 0.1045, -0.012, -0.158, "guard")
    p.box((-0.0265, 0.080, -0.012), (0.0265, 0.087, 0.002), "steel")
    red_dot(p, SIGHT, SIGHT_Z, 0.1045)
    return p


def rounds(p: Part, x: float, y: float, z: float) -> None:
    """One round of the belt, lying across the way the belt runs."""
    at = Matrix.Translation((x, y, z)) @ frame(axis="-z")
    p.lathe([("brass", [(0.0044, 0.0), (0.0044, 0.036), (0.0028, 0.041)]), ("copper", [(0.0028, 0.041), (0.0004, 0.056)])], at, 6)
    p.disc("brass", 0.0044, 0.0, Matrix.Translation((x, y, z)) @ frame(axis="z"), 6)


def box(s: Sheet) -> Part:
    """The box under the gun and the piece of belt that runs from it up into the tray."""
    p = Part("light_machine_gun_magazine", s)
    slab(p, [(-0.046, -0.010), (-0.046, -0.140), (-0.056, -0.150), (-0.176, -0.150), (-0.186, -0.140), (-0.186, -0.010)], 0.0420, "box", x=-0.010)
    p.box((-0.030, -0.012, -0.160), (0.012, -0.003, -0.070), "steel")
    for x, y in ((-0.047, -0.004), (-0.049, 0.006), (-0.050, 0.016), (-0.050, 0.026), (-0.049, 0.036), (-0.047, 0.046), (-0.044, 0.056), (-0.039, 0.065), (-0.032, 0.0725),
                 (-0.023, 0.0785), (-0.013, 0.0795), (-0.003, 0.0795)):
        rounds(p, x, y, -0.062)
    return p


def bipod(s: Sheet) -> Part:
    p = Part("light_machine_gun_bipod", s)
    y, z = BIPOD_HINGE
    p.box((-0.022, y - 0.012, z - 0.010), (0.022, y + 0.004, z + 0.010), "steel")
    for side in (-1, 1):
        a, b = sorted((side * 0.0300, side * 0.0200))
        p.box((a, y - 0.013, z), (b, y - 0.003, z + 0.205), "steel")
        a, b = sorted((side * 0.0340, side * 0.0160))
        p.box((a, y - 0.017, z + 0.200), (b, y + 0.002, z + 0.216), "polymer")
    return p


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "light_machine_gun.png"))
    parts = [gun(s), cover(s), box(s), bipod(s)]
    for part in parts:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        place(part, image, Matrix.Translation((0, 0.17, 0)))
        print(part.name, len(part.faces), "faces")
    picture("light_machine_gun", parts)
    if "preview" in sys.argv:
        render("machine_gun", [((-1.25, 0.50, -0.80), (0, 0.17, -0.18), 60), ((1.15, 0.55, 0.75), (0, 0.17, -0.18), 60),
                               ((-1.7, 0.17, -0.18), (0, 0.17, -0.18), 60), ((0, 0.17 + SIGHT, 0.55), (0, 0.17 + SIGHT, -1), 35)])


if __name__ == "__main__":
    main()
