"""
Builds the ballistic missile, its reentry vehicle, the SAM and ABM interceptors and the artillery
rocket. Run from the repository root:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_rockets.py [-- preview]
"""

import sys
from math import cos, pi, sin
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import icon  # noqa: E402

FORWARD = frame(axis="-z")  # lathe heights then run towards the nose, so height = -z
AFT = frame(axis="z")
CROSS = (0, 90, 180, 270)
DIAGONAL = (45, 135, 225, 315)


def ogive(radius: float, base: float, tip: float, steps: int = 7, blunt: float = 0.0, power: float = 0.62):
    """A rounded nose profile from ``base`` to ``tip``."""
    out = []
    for i in range(steps + 1):
        t = i / steps
        out.append((max(blunt * (1 - t ** 6), radius * (1 - t) ** power) if i < steps else 0.0, base + (tip - base) * t))
    return out


def nozzle(part: Part, exit_radius: float, exit_z: float, depth: float, throat: float) -> None:
    """An engine bell seen from both sides, with the burnt-out throat inside."""
    h = -exit_z
    part.lathe([("bell", [(throat, h + depth), (exit_radius * 0.78, h + depth * 0.45), (exit_radius, h)][::-1])],
               FORWARD)
    inner = [(exit_radius, h), (exit_radius * 0.92, h), (exit_radius * 0.70, h + depth * 0.45), (throat * 0.8, h + depth * 0.95)]
    # coming back down the inside: reversed so the walls face the axis
    part.lathe([("bell_in", inner[::-1])], FORWARD)
    part.disc("throat", throat * 0.8, exit_z - depth * 0.95, AFT)


def nozzle_paint(sheet: Sheet, x: int, y: int) -> None:
    sheet.region("bell", x, y, 32, 12, "4a4642").rows((3, 7), 0.8).tint(0, 9, 32, 3, 0.75)
    sheet.region("bell_in", x, y + 12, 32, 8, "2a2624").tint(0, 5, 32, 3, 1.35)
    sheet.region("throat", x + 32, y, 16, 16, "1a1614").radial([(0.7, "3a2418"), (0.4, "6a3416")])


def ballistic():
    s = Sheet(4101)
    white, black = "dcdfe0", "23262a"
    first = s.region("stage1", 0, 0, 64, 48, white, 0.02)
    for i in range(4):  # roll pattern: lets cameras see how fast it spins
        first.rect(i * 16, 2, 8, 9, black).rect(i * 16 + 8, 11, 8, 9, black)
    first.rows((1, 20, 34, 46), 0.72).rect(0, 38, 64, 2, "b8982f").cols((0, 32), 0.85)
    for x in (4, 36):
        first.panel(x, 23, 9, 8).rect(x + 14, 24, 3, 6, black).rect(x + 19, 24, 3, 6, black)
        for dx in range(0, 12, 3):
            first.rect(x + 13 + dx, 42, 2, 1, "8a2a26")
    second = s.region("stage2", 0, 48, 64, 30, "5d6448", 0.05)
    second.rows((0, 8, 22, 29), 0.65).rect(0, 4, 64, 2, "b8982f").cols((0, 32), 0.8)
    for x in (6, 38):
        second.panel(x, 11, 10, 8).rect(x + 14, 13, 8, 1, "c9ccc4").rect(x + 14, 15, 5, 1, "c9ccc4")
    s.region("ribs", 64, 0, 32, 12, "34383d").cols(range(0, 32, 2), 0.6)
    s.region("skirt", 64, 12, 32, 14, "3b4046").rows((0, 12), 0.6).dots([(x, 3) for x in range(1, 32, 4)], 1.5)
    s.region("cone", 64, 26, 64, 40, "34322f", 0.07).rows((38, 30, 18), 0.65).rect(0, 36, 64, 1, "8c2f29") \
        .tint(0, 0, 64, 6, 1.35).cols((0, 16, 32, 48), 0.88)
    s.region("adapter", 96, 0, 32, 10, "9aa0a4").cols(range(0, 32, 4), 0.75)
    s.region("fin", 96, 10, 24, 16, white, 0.02).rows((15,), 0.6).rect(0, 0, 24, 3, black).cols((7, 18), 0.82)
    s.region("race", 0, 78, 48, 4, "4c5258").cols(range(0, 48, 6), 0.65)
    s.region("base", 0, 82, 24, 24, "2b2c2e", 0.08).radial([(0.8, "35373a"), (0.35, "232426")]) \
        .dots([(12 + int(9 * cos(a * pi / 4)), 12 + int(9 * sin(a * pi / 4))) for a in range(8)], 2.0)
    s.region("tip", 24, 82, 16, 8, "77736c")
    nozzle_paint(s, 64, 70)

    m = Part("ballistic_missile", s)
    nozzle(m, 0.19, 2.42, 0.34, 0.085)
    m.disc("base", 0.29, 2.17, AFT)
    m.lathe([
        ("skirt", [(0.29, -2.17), (0.30, -2.10), (0.275, -1.86)]),
        ("stage1", [(0.275, -1.86), (0.275, -0.30)]),
        ("ribs", [(0.275, -0.30), (0.258, -0.28), (0.235, -0.08)]),
        ("stage2", [(0.235, -0.08), (0.235, 0.98)]),
        ("adapter", [(0.235, 0.98), (0.245, 1.0), (0.245, 1.12), (0.228, 1.15)]),
        ("cone", [(0.228, 1.15), (0.222, 1.30), (0.165, 1.80), (0.075, 2.26)]),
        ("tip", [(0.075, 2.26), (0.045, 2.36), (0.0, 2.40)]),
    ], FORWARD)
    for side in (-1, 1):
        at = Matrix.Rotation(pi / 2 * side, 4, "Z") @ FORWARD
        for lo, hi, r in ((-1.80, -0.36, 0.275), (-0.02, 0.92, 0.235)):
            m.box((-0.035, lo, -r - 0.028), (0.035, hi, -r + 0.03), "race", chamfer=0.012, at=at)
    m.fin((1.52, 2.12), (1.88, 2.16), 0.25, 0.60, 0.022, 0.010, "fin", DIAGONAL)

    # What is left of it on the way down: just the scorched warhead cone.
    rv = Part("reentry_vehicle", s)
    rv.disc("base", 0.25, 0.62, AFT)
    rv.lathe([
        ("adapter", [(0.25, -0.62), (0.262, -0.58), (0.255, -0.50)]),
        ("cone", [(0.255, -0.50), (0.215, -0.16), (0.13, 0.40), (0.07, 0.70)]),
        ("tip", [(0.07, 0.70), (0.042, 0.77), (0.0, 0.80)]),
    ], FORWARD)
    rv.fin((0.30, 0.60), (0.46, 0.61), 0.22, 0.34, 0.016, 0.010, "race", CROSS)
    return s, "ballistic_missile", [m, rv]


def sam():
    s = Sheet(4202)
    body = s.region("body", 0, 0, 48, 64, "667050", 0.05)
    body.rows((0, 12, 26, 44, 63), 0.66).rect(0, 6, 48, 3, "b99a34").rect(0, 48, 48, 2, "7a4a2a")
    for x in (3, 27):
        body.panel(x, 15, 8, 8).rect(x + 11, 30, 2, 9, "d5d8cc").rect(x + 14, 30, 2, 6, "d5d8cc")
        body.dots([(x + d, 41) for d in range(0, 14, 3)], 0.5)
    s.region("radome", 48, 0, 32, 32, "c3c2b2", 0.02).rows((31, 29), 0.7).tint(0, 0, 32, 5, 0.8)
    s.region("tip", 80, 0, 8, 8, "5a5c5a")
    s.region("collar", 48, 32, 32, 8, "42484a").cols(range(0, 32, 4), 0.7)
    s.region("fin", 48, 40, 24, 20, "454c3c", 0.05).rows((18, 19), 0.6).cols((7, 17), 0.8).rect(9, 3, 7, 1, "b99a34")
    s.region("canard", 72, 40, 16, 12, "4a5052").cols((5, 11), 0.8)
    s.region("race", 88, 0, 32, 4, "4b5440").cols(range(0, 32, 6), 0.7)
    nozzle_paint(s, 0, 66)

    m = Part("sam_interceptor", s)
    nozzle(m, 0.080, 1.26, 0.12, 0.035)
    m.lathe([
        ("collar", [(0.070, -1.17), (0.094, -1.15), (0.100, -1.10), (0.100, -0.98)]),
        ("body", [(0.100, -0.98), (0.100, 0.58)]),
        ("collar", [(0.100, 0.58), (0.104, 0.59), (0.104, 0.66), (0.098, 0.68)]),
        ("radome", ogive(0.098, 0.68, 1.24)[:-1]),
        ("tip", [ogive(0.098, 0.68, 1.24)[-2], (0.0, 1.24)]),
    ], FORWARD, sides=14)
    m.fin((0.62, 1.10), (0.94, 1.13), 0.09, 0.33, 0.013, 0.006, "fin", DIAGONAL)
    m.fin((-0.60, -0.42), (-0.48, -0.40), 0.09, 0.235, 0.012, 0.006, "canard", DIAGONAL)
    for side in (-1, 1):
        m.box((-0.016, -0.95, -0.116), (0.016, 0.42, -0.09), "race", chamfer=0.006,
              at=Matrix.Rotation(pi / 2 * side, 4, "Z") @ FORWARD)
    return s, "sam_interceptor", [m]


def abm():
    s = Sheet(4303)
    white, navy = "d3d6d8", "2b3a55"
    boost = s.region("booster", 0, 0, 64, 56, white, 0.02)
    boost.rows((0, 14, 34, 55), 0.7).rect(0, 4, 64, 6, navy).rect(0, 38, 64, 2, navy).cols((0, 32), 0.85)
    for x in (5, 37):
        boost.panel(x, 17, 10, 7).rect(x + 14, 18, 2, 12, navy).rect(x + 17, 18, 2, 8, navy)
        for dx in range(0, 12, 3):
            boost.rect(x + dx, 43, 2, 1, "9c302a")
    s.region("ribs", 64, 0, 32, 8, "2e3238").cols(range(0, 32, 2), 0.6)
    s.region("skirt", 64, 8, 32, 16, "4a5058").rows((0, 14), 0.65).cols(range(0, 32, 4), 0.85)
    kill = s.region("kill", 0, 56, 64, 24, navy, 0.05)
    kill.rows((0, 11, 23), 0.6).rect(0, 20, 64, 1, "c5c9cc")
    for x in range(4, 64, 16):  # side thrusters that shove it into the target's path
        kill.rect(x, 14, 8, 4, "14181e").rect(x + 2, 15, 4, 2, "80522c").panel(x + 1, 3, 6, 6)
    s.region("shroud", 64, 24, 48, 36, "bfc3c4", 0.02).rows((35, 33, 20), 0.68).tint(0, 0, 48, 7, 0.62) \
        .cols((0, 24), 0.7)
    s.region("window", 112, 24, 12, 28, "10182a").rect(1, 1, 10, 26, "1d3a5c").rect(2, 3, 3, 14, "4f8fb8") \
        .rect(6, 6, 1, 9, "356c94")
    s.region("fin", 96, 0, 24, 16, "3a4048").cols((7, 17), 0.75).rows((14,), 0.7)
    s.region("race", 64, 60, 48, 4, "8f959a").cols(range(0, 48, 6), 0.75)
    s.region("tip", 112, 52, 8, 8, "33383f")
    nozzle_paint(s, 64, 64)

    m = Part("abm_interceptor", s)
    nozzle(m, 0.135, 2.10, 0.20, 0.06)
    m.lathe([
        ("skirt", [(0.13, -1.98), (0.205, -1.96), (0.205, -1.88), (0.150, -1.58)]),
        ("booster", [(0.150, -1.58), (0.150, 0.18)]),
        ("ribs", [(0.150, 0.18), (0.144, 0.20), (0.144, 0.28), (0.150, 0.30)]),
        ("kill", [(0.150, 0.30), (0.172, 0.40), (0.172, 0.84)]),
        ("shroud", [(0.172, 0.84)] + ogive(0.168, 0.86, 2.06, 8, power=0.72)[:-1]),
        ("tip", [ogive(0.168, 0.86, 2.06, 8, power=0.72)[-2], (0.0, 2.06)]),
    ], FORWARD, sides=16)
    # The seeker looks out sideways through a cooled window.
    m.prism([(-0.028, -0.03), (0.028, -0.03), (0.028, 0.010), (-0.028, 0.010)], 0.0, 0.38, "window",
            at=FORWARD @ Matrix.Translation((0, 0.95, 0.156)) @ Matrix.Rotation(-0.108, 4, "X"))
    m.fin((1.62, 1.94), (1.80, 1.95), 0.17, 0.36, 0.016, 0.008, "fin", DIAGONAL)
    for side in (-1, 1):
        m.box((-0.022, -1.55, -0.168), (0.022, 0.14, -0.13), "race", chamfer=0.008,
              at=Matrix.Rotation(pi / 2 * side, 4, "Z") @ FORWARD)
    return s, "abm_interceptor", [m]


ROCKET_PICTURE = ["................",
                       "................",
                       "............t...",
                       "..........b.tt..",
                       ".........bbtttt.",
                       "........bbbtb...",
                       ".......bbbbb....",
                       "......bbbbb.....",
                       ".....bbbbb......",
                       "....bcbbb.......",
                       "....cccb........",
                       "...cccb.........",
                       "..nnn...........",
                       "..nnn...........",
                       "..nnn...........",
                       "................"]


def artillery(name="artillery_rocket", painted="7b7458", nose="6a644b"):
    s = Sheet(4404)
    body = s.region("body", 0, 0, 48, 72, painted, 0.05)
    body.rows((0, 20, 22, 48, 71), 0.66).rect(0, 12, 48, 3, "b99a34").rect(0, 60, 48, 2, "55503c")
    for x in (4, 28):
        body.rect(x, 27, 2, 12, "35331f").rect(x + 3, 27, 2, 8, "35331f").panel(x + 8, 50, 8, 6)
    s.region("nose", 48, 0, 32, 28, nose, 0.05).rows((27, 14), 0.7)
    s.region("tip", 80, 0, 12, 10, "8d8f8c").rows((8,), 0.7)
    s.region("collar", 48, 28, 32, 8, "3f3d33").cols(range(0, 32, 4), 0.7)
    s.region("fin", 48, 36, 24, 14, "4a4838").cols((7, 17), 0.8)
    nozzle_paint(s, 0, 74)
    m = Part("artillery_rocket", s)
    nozzle(m, 0.075, 1.32, 0.12, 0.035)
    m.lathe([
        ("collar", [(0.072, -1.22), (0.098, -1.20), (0.098, -0.92)]),
        ("body", [(0.098, -0.92), (0.098, 0.72)]),
        ("nose", ogive(0.098, 0.72, 1.34, 6, power=0.70)[:-1]),
        ("tip", [ogive(0.098, 0.72, 1.34, 6, power=0.70)[-2], (0.018, 1.30), (0.0, 1.31)]),
    ], FORWARD, sides=14)
    m.fin((0.92, 1.16), (1.02, 1.20), 0.09, 0.25, 0.009, 0.005, "fin", CROSS)
    return s, name, [m]


def icons() -> None:
    same = {"t": "28282c", "c": "785a32", "n": "5a5e54"}
    icon("artillery_incendiary_rocket", ROCKET_PICTURE, same | {"b": "b8675a"})
    icon("artillery_mine_rocket", ROCKET_PICTURE, same | {"b": "a08c5c"})


def main() -> None:
    new_scene()
    icons()
    models = [build() for build in (ballistic, sam, abm, artillery)]
    # The same shape in the colours of what is in it
    models += [artillery("artillery_incendiary_rocket", "b8675a", "a35a4e"), artillery("artillery_mine_rocket", "a08c5c", "8c7a4e")]
    row = 0
    for sheet, name, parts in models:
        image = material(sheet.save(ASSETS / "textures" / "entity" / f"{name}.png"))
        for part in parts:
            part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
            place(part, image, Matrix.Translation((row * 1.15 - 2.3, 1.0, 0)))
            row += 1
    if "preview" in sys.argv:
        render("rockets", [
            ((-3.6, 3.2, -5.2), (0.0, 0.9, 0.0), 40),
            ((3.6, 2.6, 5.2), (0.0, 0.9, 0.2), 40),
            ((-3.5, 1.7, -2.9), (-2.1, 1.0, -0.8), 45),
            ((1.0, 1.9, -3.6), (0.7, 1.0, -0.9), 45),
            ((-0.6, 1.8, 3.9), (-0.6, 1.0, 1.2), 36),
        ])


main()
