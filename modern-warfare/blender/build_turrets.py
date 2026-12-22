"""
Builds the laser turret and the Phalanx CIWS. Run from the repository root:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_turrets.py [-- preview]

Each turret is a fixed base, a mount that turns, and a head that tilts about (0, PIVOT, 0). The
game aims from that same point, so beams and tracers leave exactly where the model says.
"""

import sys
from math import cos, pi, radians, sin
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

PIVOT = 1.02
OUT = frame(axis="z")
BACK = frame(axis="-z")


def bolts(part: Part, spots, y: float, region: str, radius: float = 0.028, tall: float = 0.03) -> None:
    for x, z in spots:
        at = frame((x, y, z))
        part.lathe([(region, [(radius, 0), (radius, tall)])], at, sides=6)
        part.disc(region, radius, tall, at, sides=6)


def cheek(part: Part, side: int, inner: float, outer: float, foot: float, half: float, top: float,
          region: str) -> None:
    """One upright of the fork that carries the head: broad at the foot, rounded round the pivot."""
    outline = [(foot, -half), (PIVOT - 0.12, -top)]
    outline += [(PIVOT + top * sin(a), -top * cos(a)) for a in (0, pi / 4, pi / 2, 3 * pi / 4, pi)]
    outline += [(PIVOT - 0.12, top), (foot, half)]
    # local x is up, local z is fore and aft, local y runs outwards
    at = Matrix(((0, side, 0, 0), (1, 0, 0, 0), (0, 0, -side, 0), (0, 0, 0, 1)))
    part.prism([(x, z) for x, z in outline], inner, outer - 0.02, "edge", region, at)
    part.prism([(x, z) for x, z in outline], outer - 0.02, outer, "edge", region, at, shrink=0.94)


def laser():
    s = Sheet(5101)
    olive, dark = "5f6b4e", "2b2f31"
    plate = s.region("plate", 0, 0, 40, 40, "4e5942", 0.05)
    plate.panel(3, 3, 34, 34, 1.0, 0.75).dots([(6, 6), (33, 6), (6, 33), (33, 33)], 0.4)
    s.region("edge", 40, 0, 40, 6, "465039").rows((5,), 0.7)
    s.region("drum", 40, 6, 64, 20, olive, 0.045).rows((0, 19), 0.65).cols(range(0, 64, 16), 0.7) \
        .panel(3, 5, 10, 10).panel(35, 5, 10, 10).rect(19, 4, 10, 2, "c2a23a").rect(51, 4, 10, 2, "c2a23a")
    s.region("bearing", 40, 26, 64, 4, dark).cols(range(0, 64, 2), 1.5)
    s.region("deck", 0, 40, 32, 32, "525d46", 0.05).radial([(0.95, "4a553f"), (0.80, "566149")])
    s.region("cheek", 32, 40, 32, 32, olive, 0.045).panel(4, 8, 24, 17).rows((31,), 0.7) \
        .dots([(6, 10), (25, 10), (6, 22), (25, 22)], 0.45).rect(8, 14, 5, 1, "c9ccba").rect(8, 16, 8, 1, "c9ccba")
    s.region("cap", 104, 6, 16, 16, "3a4138").radial([(0.85, "454d41"), (0.45, "2c312c")]) \
        .dots([(8 + int(5.5 * cos(a * pi / 3)), 8 + int(5.5 * sin(a * pi / 3))) for a in range(6)], 1.8)
    s.region("ball", 64, 40, 64, 28, olive, 0.04).rows((14,), 0.75).cols((0, 16, 32, 48), 0.78).tint(0, 0, 64, 2, 0.8)
    s.region("bezel", 0, 72, 64, 10, dark, 0.06).rows((0, 5), 1.5)
    s.region("glass", 64, 68, 32, 32, "0b1016", 0.0).radial([
        (1.5, "14181c"), (0.97, "101a2c"), (0.86, "142444"), (0.66, "16305c"), (0.42, "0f2344"), (0.2, "0a1628")])
    lens = s.regions["glass"]
    for i in range(9):  # coated optics pick up a violet sheen and a bright streak of sky
        s.px[lens[1] + 14 - i, lens[0] + 5 + i:lens[0] + 8 + i] = (0.36, 0.52, 0.78)
        s.px[lens[1] + 17 - i, lens[0] + 7 + i:lens[0] + 8 + i] = (0.45, 0.32, 0.68)
    s.region("sight", 96, 68, 12, 12, "121517").radial([(0.95, "2a2f33"), (0.7, "4a1712"), (0.35, "8a2a1c")])
    s.region("sight2", 108, 68, 12, 12, "121517").radial([(0.95, "2a2f33"), (0.7, "14302c"), (0.35, "2f6a5c")])
    s.region("grille", 0, 82, 24, 16, "3c4437").louvres(2, 2, 20, 12, "20251f", "4d5745")
    s.region("steel", 24, 82, 16, 8, "6f767a").rows((0,), 1.3)
    s.region("warn", 40, 82, 16, 8, "c2a23a").cols((2, 3, 6, 7, 10, 11, 14, 15), 0.2)

    base = Part("laser_turret_base", s)
    base.box((-0.46, 0.0, -0.46), (0.46, 0.07, 0.46), "edge", "plate", 0.12)
    bolts(base, [(x * 0.355, z * 0.355) for x in (-1, 1) for z in (-1, 1)], 0.07, "steel")
    base.lathe([("bearing", [(0.41, 0.07), (0.41, 0.10), (0.37, 0.11)]),
                ("drum", [(0.37, 0.11), (0.37, 0.31), (0.33, 0.36)]),
                ("bearing", [(0.345, 0.36), (0.345, 0.41)])], sides=20)
    base.disc("deck", 0.345, 0.41, sides=20)
    for side in (-1, 1):  # chillers: most of what goes into a laser comes out as heat
        at = Matrix.Rotation(side * pi / 2, 4, "Y")
        base.box((-0.15, 0.07, 0.34), (0.15, 0.27, 0.45), "grille", "edge", 0.02, at)

    mount = Part("laser_turret_mount", s)
    mount.lathe([("edge", [(0.36, 0.415), (0.36, 0.455), (0.34, 0.47)])], sides=20)
    mount.disc("deck", 0.34, 0.47, sides=20)
    mount.box((-0.35, 0.47, -0.17), (0.35, 0.56, 0.17), "drum", "deck", 0.03)
    for side in (-1, 1):
        cheek(mount, side, 0.345, 0.435, 0.45, 0.20, 0.135, "cheek")
        at = frame((side * 0.435, PIVOT, 0), "x" if side > 0 else "-x")
        mount.lathe([("bezel", [(0.10, 0), (0.10, 0.025), (0.085, 0.035)])], at, sides=12)
        mount.disc("cap", 0.085, 0.035, at, sides=12)

    head = Part("laser_turret_head", s)
    front = 38
    arc = [(0.33 * cos(radians(a)), 0.33 * sin(radians(a))) for a in range(-75, front + 1, 113 // 7)]
    arc.append((0.33 * cos(radians(front)), 0.33 * sin(radians(front))))
    head.lathe([("ball", arc),
                ("bezel", [arc[-1], (0.275, 0.215), (0.275, 0.30), (0.262, 0.315), (0.236, 0.315), (0.232, 0.275)])],
               OUT, sides=20)
    head.disc("glass", 0.234, 0.275, OUT, sides=20, bulge=0.022)
    head.disc("cap", arc[0][0], -arc[0][1], BACK, sides=20)
    head.box((-0.15, -0.13, -0.385), (0.15, 0.13, -0.27), "grille", "edge", 0.02)
    # tracking camera and rangefinder, looking along the beam from the top of the ball
    head.box((-0.115, 0.265, -0.10), (0.115, 0.385, 0.18), "cheek", "deck", 0.02)
    for x, region in ((-0.055, "sight"), (0.055, "sight2")):
        at = frame((x, 0.325, 0.18), "z")
        head.lathe([("bezel", [(0.046, 0), (0.046, 0.03), (0.036, 0.03), (0.036, 0.012)])], at, sides=10)
        head.disc(region, 0.037, 0.012, at, sides=10)
    return s, "laser_turret", base, mount, [head]


def phalanx():
    s = Sheet(5202)
    haze, dark, white = "7d868c", "2c3034", "e3e6e6"
    s.region("plate", 0, 0, 40, 40, "5c646a", 0.05).panel(3, 3, 34, 34, 1.0, 0.75) \
        .dots([(6, 6), (33, 6), (6, 33), (33, 33)], 0.4)
    s.region("edge", 40, 0, 40, 6, "555d63").rows((5,), 0.7)
    s.region("drum", 40, 6, 64, 18, haze, 0.035).rows((0, 17), 0.65).cols(range(0, 64, 16), 0.7) \
        .panel(3, 4, 10, 10).panel(35, 4, 10, 10).rect(20, 6, 8, 1, "2f3438").rect(20, 8, 6, 1, "2f3438")
    s.region("bearing", 40, 24, 64, 4, dark).cols(range(0, 64, 2), 1.5)
    s.region("deck", 0, 40, 32, 32, "646c72", 0.05).radial([(0.95, "5a6268"), (0.80, "697177")])
    s.region("cheek", 32, 40, 32, 32, haze, 0.035).panel(4, 7, 24, 18).rows((31,), 0.7) \
        .dots([(6, 9), (25, 9), (6, 22), (25, 22)], 0.45).rect(9, 12, 14, 5, "c33a30").rect(10, 13, 12, 3, white) \
        .rect(11, 14, 10, 1, "c33a30")
    s.region("radome", 64, 28, 64, 36, white, 0.012).rows((2, 34), 0.8).cols(range(0, 64, 16), 0.88) \
        .rect(0, 27, 64, 1, "b9bfc2").dots([(x, 32) for x in range(2, 64, 4)], 0.72)
    s.region("dome", 64, 64, 64, 16, white, 0.012).rows((15,), 0.8).cols(range(0, 64, 16), 0.9)
    s.region("collar", 0, 72, 64, 8, "4a5156").cols(range(0, 64, 4), 0.75).rows((0,), 1.3)
    s.region("gun", 0, 80, 32, 20, "3b4146", 0.05).panel(3, 4, 12, 11).panel(18, 4, 11, 11).rows((19,), 0.7)
    s.region("shroud", 32, 80, 32, 10, "33383c").rows((2, 7), 1.35)
    s.region("ammo", 64, 80, 48, 16, "50575b", 0.05).rows((1, 5, 10, 14), 0.65).cols(range(0, 48, 8), 0.85)
    s.region("ammo_end", 112, 80, 16, 16, "454b4f").radial([(0.9, "50575b"), (0.4, "2f3438")])
    s.region("barrel", 32, 90, 32, 10, "26292c", 0.08).rows((0,), 0.5).rows((3, 7), 1.35)
    s.region("bore", 104, 0, 8, 8, "0a0b0c")
    s.region("steel", 104, 8, 16, 8, "7b8287").rows((0,), 1.3)
    s.region("grille", 0, 100, 24, 16, "545c62").louvres(2, 2, 20, 12, "2b3034", "69727a")
    s.region("box", 24, 100, 24, 16, haze, 0.035).panel(2, 2, 20, 12)
    s.region("flir", 48, 100, 16, 16, "1d2124").radial([(0.95, "3a4045"), (0.78, "0f1720"), (0.5, "1f4258"),
                                                         (0.2, "4c86a0")])

    base = Part("ciws_base", s)
    base.box((-0.47, 0.0, -0.47), (0.47, 0.06, 0.47), "edge", "plate", 0.12)
    bolts(base, [(x * 0.365, z * 0.365) for x in (-1, 1) for z in (-1, 1)], 0.06, "steel")
    base.lathe([("bearing", [(0.445, 0.06), (0.445, 0.085), (0.415, 0.10)]),
                ("drum", [(0.415, 0.10), (0.395, 0.27), (0.36, 0.30)]),
                ("bearing", [(0.37, 0.30), (0.37, 0.345)])], sides=20)
    base.disc("deck", 0.37, 0.345, sides=20)

    mount = Part("ciws_mount", s)
    mount.lathe([("edge", [(0.41, 0.35), (0.41, 0.39), (0.39, 0.405)])], sides=20)
    mount.disc("deck", 0.39, 0.405, sides=20)
    for side in (-1, 1):
        cheek(mount, side, 0.285, 0.395, 0.39, 0.25, 0.145, "cheek")
        at = frame((side * 0.395, PIVOT, 0), "x" if side > 0 else "-x")
        mount.lathe([("shroud", [(0.10, 0), (0.10, 0.02), (0.085, 0.03)])], at, sides=12)
        mount.disc("ammo_end", 0.085, 0.03, at, sides=12)
    mount.box((-0.27, 0.40, -0.40), (0.27, 0.64, -0.20), "box", "deck", 0.03)
    mount.box((-0.20, 0.44, -0.425), (0.20, 0.60, -0.39), "grille", "edge")

    # The white barrel is the tracking radar, and it tips back as the gun comes up.
    head = Part("ciws_head", s)
    head.box((-0.25, 0.115, -0.24), (0.25, 0.195, 0.22), "collar", "deck", 0.06)
    dome = [(0.275 * cos(radians(a)), 0.80 + 0.235 * sin(radians(a))) for a in (0, 18, 36, 54, 72)] + [(0, 1.035)]
    head.lathe([("collar", [(0.262, 0.195), (0.29, 0.20), (0.29, 0.25), (0.275, 0.26)]),
                ("radome", [(0.275, 0.26), (0.275, 0.80)]), ("dome", dome)], sides=20)
    head.box((-0.17, 0.22, -0.355), (0.17, 0.66, -0.22), "box", "edge", 0.03)
    head.box((-0.12, 0.28, -0.375), (0.12, 0.44, -0.35), "grille", "edge")
    head.box((-0.40, 0.30, -0.06), (-0.27, 0.45, 0.16), "box", "edge", 0.02)  # thermal camera
    eye = frame((-0.338, 0.375, 0.16), "z")
    head.lathe([("shroud", [(0.056, 0), (0.056, 0.035), (0.045, 0.035), (0.045, 0.015)])], eye, sides=12)
    head.disc("flir", 0.046, 0.015, eye, sides=12)
    head.box((-0.17, -0.125, -0.27), (0.17, 0.125, 0.22), "gun", "gun", 0.045)
    head.lathe([("shroud", [(0.125, 0.22), (0.125, 0.27), (0.10, 0.33), (0.085, 0.33), (0.085, 0.29)])], OUT, sides=16)
    head.disc("bore", 0.086, 0.29, OUT, sides=16)
    drum = frame((0, -0.265, -0.21), "z")
    head.lathe([("ammo", [(0.13, 0), (0.155, 0.02), (0.155, 0.40), (0.13, 0.42)])], drum, sides=16)
    head.disc("ammo_end", 0.13, 0.42, drum, sides=16)
    head.disc("ammo_end", 0.13, 0.0, frame((0, -0.265, -0.21), "-z"), sides=16)
    head.box((0.14, -0.30, -0.06), (0.20, 0.06, 0.08), "collar", "edge", 0.015)  # feed chute
    # brace that keeps the long barrels from whipping
    for angle in (45, 135, 225, 315):
        at = Matrix.Rotation(radians(angle), 4, "Z") @ frame((0, 0.098, 0), "z")
        head.lathe([("barrel", [(0.010, 0.28), (0.010, 0.86)])], at, sides=5)
    head.lathe([("shroud", [(0.090, 0.84), (0.112, 0.84), (0.112, 0.885), (0.090, 0.885), (0.090, 0.84)])],
               OUT, sides=16)

    barrels = Part("ciws_barrels", s)
    for i in range(6):
        at = frame((0.047 * cos(i * pi / 3), 0.047 * sin(i * pi / 3), 0), "z")
        barrels.lathe([("barrel", [(0.0195, 0.29), (0.0195, 1.06), (0.011, 1.06), (0.011, 1.04)])], at, sides=8)
        barrels.disc("bore", 0.0115, 1.04, at, sides=8)
    for z0, z1, r in ((0.55, 0.58, 0.074), (0.845, 0.88, 0.080), (1.00, 1.025, 0.074)):
        barrels.lathe([("shroud", [(0.0, z0), (r, z0), (r, z1), (0.0, z1)])], OUT, sides=12)
    return s, "ciws", base, mount, [head, barrels]


def main() -> None:
    for build in (laser, phalanx):
        new_scene()
        sheet, name, base, mount, heads = build()
        image = material(sheet.save(ASSETS / "textures" / "block" / f"{name}.png"))
        for part in (base, mount, *heads):
            part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        for x, yaw, pitch in ((-0.9, 0.3, 0.12), (0.9, -0.5, 0.9)):
            spot = Matrix.Translation((x, 0, 0))
            turn = spot @ Matrix.Rotation(yaw, 4, "Y")
            place(base, image, spot)
            place(mount, image, turn)
            for part in heads:
                place(part, image, turn @ Matrix.Translation((0, PIVOT, 0)) @ Matrix.Rotation(-pitch, 4, "X"))
        if "preview" in sys.argv:
            render(name, [((1.2, 1.9, 4.2), (0, 0.85, 0), 45), ((-3.0, 2.4, -3.2), (0, 0.85, 0), 45),
                          ((-1.9, 1.35, 2.0), (-0.9, 0.95, 0), 40), ((2.6, 2.0, 1.4), (0.9, 1.0, 0), 38)])


main()
