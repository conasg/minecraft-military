"""
Builds the M142 HIMARS: the armoured six-wheeled lorry, the launcher with its own crane, every kind of rocket pod, the
rockets themselves, and their icons.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_himars.py [-- preview]

Faces +Z, +X is its left, origin on the ground below the middle. Everything here must match HIMARS in
core/vehicle/Vehicles.java and PodKind.java. The turntable's mesh starts at its middle, the cage's and the crane's at
the hinge, and a pod's at its own middle.

What is inside the cab is a mesh of its own with its own, finer texture (himars_inside), and its panels come from
core/src/main/resources/cockpits/himars.txt. The wreck keeps a plainer cab.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from cockpit_kit import (cable, chair, export_moving, extinguisher, handle, headset, inside_sheet, lamp, note, on_panel,  # noqa: E402
                         panel_mesh, place_moving, read_layout)
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render, rgb  # noqa: E402
from vehicle_kit import (finishes, CANVAS, RUBBER, STEEL, Hide, Livery, buckle, burn, dashboard, one_colour,  # noqa: E402
                         rim, steering_wheel, wheel, window_panes)

GREEN, DARK, LIGHT = "4d553e", "3a4130", "626a50"
TRACK, AXLES, TYRE = 1.02, (2.25, -1.3, -2.7), 0.59
# How far out each seat is, and how far back. They stand low, as the cab leans in over them
SEATS = ((0.56, 0.0), (0.0, 0.26), (-0.56, 0.0))
CHAIR_UP = 0.455
STEERING_HUB = (0.66, 2.06, 2.88)
STEERING_TILT = 40.0
DASH_Z, DASH_SHIFT = 3.04, 0.08
TURNTABLE = (0.0, 1.30, -1.75)
HINGE = (0.0, 0.72, -1.15)
# The cage, from the hinge
BACK, FRONT, WIDE, LOW, HIGH = -0.50, 3.62, 0.68, -0.48, 0.50
# The boxes to each side of the pod: how far out they reach, and where their lower corner is cut off
BROAD, CUT_X, CUT_Y = 1.20, 0.86, -0.14
POD_Z = 1.56
BOX_FRONT = 3.46  # The boxes end sooner, or their corners would hit the cab as it turns
POD = (0.53, 0.42, 2.03)  # half sizes
TUBES = ((0.34, 0.2), (-0.34, -0.2), (0.0, 0.2), (0.0, -0.2), (-0.34, 0.2), (0.34, -0.2))
RAM_X, RAM_FOOT, RAM_HEAD, RAM_LENGTH = 0.30, (0.22, 0.90), (-0.46, 1.2), 0.80
BOOM_X, BOOM_Y = 0.62, 0.53
GANTRY = 4.0

LIVERY = Livery((-3.6, 3.6), (0.45, 3.1), 1.27,
                {"side": (0, 0), "top": (0, 106), "front": (296, 0), "rear": (296, 106)})
Y = 212
FLAT = Matrix.Identity(4)

# --- The shape of the cab ----------------------------------------------------------------------------
# It is written down as an upright box and then bent: widest at a crease below the windows, leaning in above and below it.
CREASE, SILL, ROOF = 2.06, 1.28, 2.92
OUT_X = ((SILL, 1.00), (CREASE, 1.26), (ROOF, 0.97))
OUT_Z = ((SILL, 3.25), (CREASE, 3.46), (ROOF, 2.84))
# The lining, which stays upright where the panels are
IN_X = ((1.34, 0.965), (1.70, 1.12), (2.10, 1.12), (2.82, 0.945))
IN_Z = ((1.34, 3.22), (1.70, 3.32), (2.10, 3.32), (2.82, 2.82))


def at_height(line, y: float) -> float:
    return float(np.interp(y, [q[0] for q in line], [q[1] for q in line]))


def bend(v: Vector, inner: bool = False) -> Vector:
    """Where something of the upright cab goes. What sticks out of it keeps its distance."""
    wide, x1 = (1.12, at_height(IN_X, v.y)) if inner else (1.20, at_height(OUT_X, v.y))
    long, z1 = (3.32, at_height(IN_Z, v.y)) if inner else (3.40, at_height(OUT_Z, v.y))
    long -= max(0.0, min(v.y, ROOF) - CREASE) * 0.275

    def move(q: float, start: float, old: float, new: float) -> float:
        return q if q <= start else new + q - old if q > old else start + (q - start) * (new - start) / (old - start)
    return Vector((math.copysign(move(abs(v.x), 0.8, wide, x1), v.x), v.y, move(v.z, 2.5, long, z1)))


def bent(part: Part, inner: bool = False) -> None:
    part.faces = [([bend(Vector(v), inner) for v in pts], uvs) for pts, uvs in part.faces]


def paint() -> Sheet:
    s = Sheet(5142, 512)
    s.region("plain", 0, Y, 64, 64, GREEN, 0.03)
    s.region("chassis", 64, Y, 64, 32, STEEL, 0.05, 2).rows([8, 24], 0.75)
    floor = s.region("floor", 64, Y + 32, 64, 48, "4b4d49", 0.04)
    for y in range(3, 48, 6):
        for x in range(3 + (y // 6 % 2) * 4, 64, 8):
            floor.rect(x, y, 3, 1, "60625c")
    s.region("trim", 128, Y, 64, 48, "565c4c", 0.03).panel(3, 3, 58, 42, 0.95, 0.8)
    s.region("seat", 192, Y, 64, 48, CANVAS, 0.05).cols([10, 21, 32, 43, 54], 0.72).rows([2, 45], 0.75)
    dashboard(s, 256, Y)
    tread = s.region("tread", 256, Y + 32, 128, 24, RUBBER, 0.08)
    for x in range(0, 128, 8):
        tread.rect(x, 0, 3, 9, "121313").rect(x + 4, 13, 3, 11, "121313")
    s.region("tyre", 0, Y + 64, 48, 48, RUBBER, 0.05).radial([
        (1.0, "202122"), (0.93, "2b2c2d"), (0.72, "1a1b1b"), (0.66, GREEN), (0.52, DARK), (0.40, GREEN), (0.24, DARK),
        (0.14, STEEL)]).dots([(24 + round(15.5 * math.cos(a / 10 * math.tau)), 24 + round(15.5 * math.sin(a / 10 * math.tau)))
                              for a in range(10)], 0.3)
    s.region("rim", 48, Y + 80, 40, 40, DARK, 0.05).radial([
        (1.0, "1b1c1c"), (0.92, GREEN), (0.76, DARK), (0.55, GREEN), (0.24, STEEL)]).dots(
        [(20, 8), (20, 31), (8, 20), (31, 20)], 0.3)
    s.region("lamp", 384, Y, 16, 16, "8b8d86", 0).radial([(1.0, "5a5c58"), (0.82, "e9e4c8"), (0.4, "fffbe8")])
    s.region("tail", 400, Y, 16, 16, "7e1d18", 0).rect(0, 10, 16, 6, "c9762c")
    s.region("rubber", 416, Y, 24, 24, "1b1c1c", 0.06)
    s.region("mirror", 440, Y, 16, 16, "8fa3ad", 0.05)
    s.region("edge", 456, Y, 48, 24, DARK, 0.03)
    s.region("can", 384, Y + 24, 32, 32, "464e38", 0.03).panel(4, 4, 24, 24, 0.9)
    s.region("needle", 384, Y + 16, 8, 8, "ff7a2c", 0)
    s.region("dark", 448, Y + 24, 16, 16, "0b0b0a", 0)
    s.region("bright", 464, Y + 24, 16, 32, "a9adab", 0.05).cols((3, 11), 0.8)
    grille = s.region("grille", 416, Y + 24, 32, 32, "161815", 0)
    for y in range(1, 32, 4):
        grille.rect(0, y, 32, 2, "343a2b")
    # The gunner's fire control panel: a screen, with keys down both sides and below
    panel = s.region("panel", 128, Y + 48, 72, 42, "2c2f2a", 0.04)
    panel.rect(7, 3, 58, 27, "0a120c").rect(8, 4, 56, 25, "0d1a11")
    for y in range(5, 28, 5):
        panel.rect(3, y, 3, 3, "8b8d86").rect(66, y, 3, 3, "8b8d86")
    for i, c in enumerate(("b23a2a", "c9a02c", "4f8a3c", "8b8d86", "8b8d86", "8b8d86", "8b8d86")):
        panel.rect(8 + i * 8, 33, 5, 4, c)
    map_ = s.region("map", 200, Y + 48, 48, 36, "20221f", 0.04)
    map_.rect(3, 3, 42, 28, "0e1c22").rect(8, 8, 14, 6, "1f4a3a").rect(26, 14, 12, 12, "1f4a3a").rect(30, 6, 2, 2, "c9a02c")
    # The cage's side: ribs, with a yellow stencil of what goes where
    side = s.region("cage_side", 0, Y + 124, 168, 46, GREEN, 0.03)
    for x in (0, 30, 62, 94, 126, 164):
        side.tint(x, 0, 4, 46, 1.14).cols((x, x + 4), 0.6)
    side.rows((0, 1, 44, 45), 0.72).panel(38, 12, 18, 22, 0.9).panel(102, 12, 18, 22, 0.9)
    for i in range(5):
        side.rect(70 + i * 3, 21, 2, 3, "c8b13c")
    top = s.region("cage_top", 168, Y + 124, 168, 46, GREEN, 0.03)
    for x in (0, 40, 82, 124, 164):
        top.tint(x, 0, 4, 46, 1.12).cols((x, x + 4), 0.6)
    top.rows((9, 36), 0.66)
    s.region("boom", 336, Y + 124, 96, 16, LIGHT, 0.03).rows((0, 15), 0.7).rows((7,), 0.85)
    # The launcher's side boxes: riveted sheet with two long covers
    side = s.region("box_side", 0, 384, 168, 34, GREEN, 0.03)
    side.rows((0, 33), 0.72).cols((0, 167), 0.72).cols((26, 150), 0.85)
    for x0, w in ((32, 52), (92, 52)):
        side.panel(x0, 5, w, 24, 1.05, 0.62)
        side.dots([(x0 + 4 + i * 6, y) for i in range(w // 6) for y in (7, 26)], 0.62)
    side.dots([(4 + i * 8, y) for i in range(21) for y in (2, 31)], 0.6)
    side.rect(152, 10, 9, 2, "1f231a").rect(152, 14, 6, 2, "1f231a")
    slope = s.region("box_slope", 0, 420, 168, 20, GREEN, 0.03)
    slope.rows((0, 19), 0.75).cols(range(12, 168, 24), 0.68).dots([(4 + i * 8, 3) for i in range(21)], 0.62)
    lid = s.region("box_top", 0, 442, 168, 24, GREEN, 0.03)
    lid.rows((0, 23), 0.75).cols((40, 82, 124), 0.66).dots([(4 + i * 8, y) for i in range(21) for y in (3, 20)], 0.62)
    end = s.region("box_end", 172, 384, 24, 46, GREEN, 0.03)
    end.rows((0, 45), 0.7).cols((0, 23), 0.7).dots([(3, 4 + i * 6) for i in range(7)] + [(20, 4 + i * 6) for i in range(5)], 0.55)
    s.region("amber", 200, 384, 8, 8, "e08a24", 0)
    s.region("stow", 212, 384, 48, 44, GREEN, 0.03).panel(3, 3, 42, 38, 1.06, 0.66).rect(22, 18, 5, 7, "24271f").rows((0, 43), 0.7)
    livery_details(s)
    return s


def livery_details(s: Sheet) -> None:
    LIVERY.paint(s, 43, one_colour(np.random.default_rng(8), GREEN))
    spot, outline = LIVERY.spot, LIVERY.outline
    px = 1 / LIVERY.texels
    # Doors: a thick armoured slab bolted all round, with a pistol grip handle and two hinges
    outline("side", 1.82, 1.36, 1.02, 1.42)
    outline("side", 1.90, 1.44, 0.86, 0.52, 0.72)
    spot("side", 1.90, 1.98, 0.16, 0.06, colour="1e1f1d")
    # Bolts of the armour all over the cab
    for z, y in ((1.44, 2.70), (1.44, 2.20), (1.66, 2.74), (1.74, 2.14), (1.66, 1.56), (2.10, 1.62), (2.40, 1.60), (2.66, 1.66), (2.98, 2.22), (3.08, 1.94), (3.14, 1.50), (2.96, 1.86)):
        spot("side", z, y, 2 * px, 2 * px, 0.62)
    for x in (-1.04, -0.72, -0.36, 0.0, 0.34, 0.70, 1.0):
        for y in (1.98, 2.10, 2.78):
            spot("front", x, y, 2 * px, 2 * px, 0.62)
    for x in (-0.98, 0.94):
        for y in (1.42, 1.70):
            spot("front", x, y, 2 * px, 2 * px, 0.62)
    for y in (1.46, 1.92):
        spot("side", 2.84, y, 0.07, 0.10, colour="2f3527")
    for z in np.arange(1.86, 2.84, 0.16):
        spot("side", z, 1.39, px, px, 0.45)
    # Rear quarter of the cab: air intake louvres
    outline("side", 1.38, 1.66, 0.36, 0.80)
    for i in range(9):
        spot("side", 1.43, 1.72 + i * 0.08, 0.26, px, 0.35)
    # Front corner: a filler flap and a tie-down
    outline("side", 3.00, 1.40, 0.32, 0.40, 0.65)
    # Skirt over the rear wheels
    for z in np.arange(-3.3, 0.7, 0.22):
        spot("side", z, 1.24, px, px, 0.5)
    # Roof: bolted armour in three plates, and the seams of the hatch
    for z in (1.86, 2.64):
        spot("top", z, -1.2, px, 2.4, 0.55)
        spot("top", z + px, -1.2, px, 2.4, 1.2)
    for x in np.arange(-1.1, 1.15, 0.2):
        spot("top", 1.42, x, px, px, 0.45)
        spot("top", 3.06, x, px, px, 0.45)
    # Deck: chequer plate seams, no-step warnings
    for z in np.arange(-3.3, 0.8, 0.5):
        spot("top", z, -1.2, px, 2.4, 0.7)
    for x in (-1.14, 1.06):
        spot("top", -2.2, x, 0.5, 0.05, colour="a8953a")
    # Front: panel seams and a unit plate
    outline("front", -1.14, 1.12, 0.40, 0.72, 0.7)
    outline("front", 0.74, 1.12, 0.40, 0.72, 0.7)
    outline("rear", -0.9, 0.9, 1.8, 0.30)
    spot("rear", 0.45, 1.02, 0.35, 0.10, colour="1f231a")


def span(side: int, a: float, b: float) -> tuple[float, float]:
    return tuple(sorted((side * a, side * b)))


def plate(p: Part, outline, x0: float, x1: float, region: str) -> None:
    """A flat plate of any material: a convex outline of (z, y) between two values of x."""
    turn = Matrix(((0, 1, 0, 0), (0, 0, 1, 0), (1, 0, 0, 0), (0, 0, 0, 1)))  # x from y, y from z, z from x
    area = sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(outline, outline[1:] + outline[:1]))
    p.prism(outline if area < 0 else outline[::-1], x0, x1, region, region, turn)


def body(s: Sheet, name: str = "himars", burnt: bool = False) -> Part:
    p = Part(name, s)
    hide = Hide(p, LIVERY)
    chassis(p, hide)
    cab(p, hide, s, burnt)
    between(p, hide, s, burnt)
    return p


def chassis(p: Part, hide: Hide) -> None:
    for x in (-0.48, 0.36):
        p.box((x, 0.78, -3.4), (x + 0.12, 1.04, 3.3), "chassis")
    for z in (-3.3, -2.0, -0.4, 0.9, 3.1):
        p.box((-0.38, 0.82, z), (0.38, 0.98, z + 0.12), "chassis")
    # Engine sump, gearbox, shafts
    p.box((-0.34, 0.60, 1.5), (0.34, 1.20, 2.8), "chassis")
    p.box((-0.26, 0.62, 0.5), (0.26, 1.02, 1.5), "chassis")
    p.lathe([("chassis", [(0.055, 0), (0.055, 3.2)])], frame((0, 0.76, -2.6), "z"), 8)
    for z in AXLES:
        p.lathe([("chassis", [(0.0, -0.20), (0.15, -0.18), (0.20, 0.0), (0.15, 0.18), (0.0, 0.20)])],
                frame((0, 0.58, z), "z"), 10)
        for side in (1, -1):
            x0, x1 = span(side, 0.14, 0.86)
            p.box((x0, 0.52, z - 0.07), (x1, 0.66, z + 0.07), "chassis")
            x0, x1 = span(side, 0.54, 0.66)
            p.box((x0, 0.72, z - 0.52), (x1, 0.80, z + 0.52), "rubber")
            foot, head = Vector((side * 0.76, 0.60, z + 0.16)), Vector((side * 0.62, 1.10, z + 0.24))
            damper = Matrix.Translation(foot) @ Vector((0, 1, 0)).rotation_difference(head - foot).to_matrix().to_4x4()
            p.lathe([("bright", [(0.022, 0), (0.022, 0.24)]), ("chassis", [(0.038, 0.24), (0.038, 0.52)])], damper, 8)

    for side in (1, -1):
        # Skirt over the rear wheels, turned down behind them, with mud flaps
        a, b = span(side, 1.17, 1.22)
        hide.box((a, 1.20, -3.42), (b, 1.30, 0.78))
        hide.plate([(-3.26, 1.20), (-3.42, 1.20), (-3.42, 0.92), (-3.34, 0.92)], a, b)
        x0, x1 = span(side, 0.76, 1.22)
        p.box((x0, 0.42, -3.40), (x1, 0.98, -3.37), "rubber")
        p.box((x0, 0.92, -3.48), (x1, 1.16, -3.42), "chassis")
        for i in (0.88, 1.08):
            p.disc("tail", 0.06, 0.0, frame((side * i, 1.04, -3.485), "-z"), 10, bulge=0.015)
        # Steps up to the deck, and a grab rail
        x0, x1 = span(side, 1.20, 1.28)
        for y in (0.50, 0.84):
            p.box((x0, y, -0.54), (x1, y + 0.04, -0.18), "floor")
        for z in (-0.56, -0.18):
            p.box((x0, 0.50, z), (x1, 1.24, z + 0.02), "chassis")
    # Fuel tank with its straps on the left; batteries, air bottles and tools on the right
    p.box((0.66, 0.50, -0.10), (1.19, 1.06, 1.02), "can", "can", 0.06)
    for z in (0.12, 0.74):
        p.box((0.65, 0.49, z), (1.20, 1.07, z + 0.05), "rubber")
    p.lathe([("rubber", [(0.06, 0), (0.06, 0.05), (0.0, 0.05)])], frame((1.02, 1.05, 0.92), "y"), 8)
    p.box((-1.19, 0.56, 0.44), (-0.66, 1.06, 1.02), "plain", "plain", 0.03)
    for y in (0.62, 0.88):
        p.lathe([("can", [(0.0, 0), (0.09, 0.03), (0.11, 0.08), (0.11, 0.42), (0.09, 0.47), (0.0, 0.50)])],
                frame((-1.04, y, -0.10), "z"), 10)
    # Deck, tail, tow pintle
    hide.box((-1.20, 1.24, -3.42), (1.20, 1.30, 0.80))
    hide.box((-0.74, 0.86, -3.44), (0.74, 1.24, -3.38))
    p.box((-1.05, 0.70, -3.50), (1.05, 0.86, -3.36), "chassis")
    p.box((-0.09, 0.68, -3.60), (0.09, 0.86, -3.50), "rubber")


def cab(whole: Part, below: Hide, s: Sheet, burnt: bool) -> None:
    under(whole, below)
    p = Part("", s)
    hide = Hide(p, LIVERY)
    for side in (1, -1):
        # Slab sides with a small armoured window, and the arch over the wheel
        a, b = span(side, 1.12, 1.20)
        hide.box((a, 1.28, 1.30), (b, 2.06, 3.40))
        if burnt:
            x0, x1 = span(side, 1.10, 1.12)
            p.box((x0, 1.34, 1.38), (x1, 2.04, 3.30), "trim")
        hide.box((a, 2.06, 1.30), (b, 2.86, 1.94))
        hide.plate([(2.74, 2.06), (3.40, 2.06), (3.18, 2.86), (2.74, 2.86)], a, b)
        hide.box((a, 2.64, 1.94), (b, 2.86, 2.74))
        hide.box((a, 2.06, 1.94), (b, 2.18, 2.74))
        hide.box((a, 2.18, 1.94), (b, 2.64, 2.00))
        hide.box((a, 2.18, 2.62), (b, 2.64, 2.74))
        # The window stands in a thick frame
        x0, x1 = span(side, 1.20, 1.235)
        for lo, hi in (((x0, 2.13, 1.95), (x1, 2.18, 2.67)), ((x0, 2.64, 1.95), (x1, 2.69, 2.67)),
                       ((x0, 2.18, 1.95), (x1, 2.64, 2.00)), ((x0, 2.18, 2.62), (x1, 2.64, 2.67))):
            p.box(lo, hi, "edge")
        for z in (1.78, 2.90):
            x0, x1 = span(side, 1.24, 1.265)
            p.box((x0, 1.46, z), (x1, 2.02, z + 0.025), "rubber")
            for y in (1.46, 1.995):
                q0, q1 = span(side, 1.20, 1.265)
                p.box((q0, y, z), (q1, y + 0.025, z + 0.025), "rubber")

    # Front: a flat nose with the radiator grille, then the windscreen leaning back
    hide.quad([(-1.20, 1.28, 3.40), (1.20, 1.28, 3.40), (1.20, 2.06, 3.40), (-1.20, 2.06, 3.40)], (0, 0, 1))
    hide.quad([(-1.20, 1.28, 1.30), (1.20, 1.28, 1.30), (1.20, 1.28, 3.40), (-1.20, 1.28, 3.40)], (0, -1, 0))
    for x0, x1, y0, y1 in ((-0.40, -0.01, 1.60, 1.84), (0.01, 0.40, 1.60, 1.84), (-0.46, 0.46, 1.32, 1.56)):
        p.box((x0, y0, 3.39), (x1, y1, 3.415), "edge")
        p.face([(x0 + 0.03, y0 + 0.03, 3.417), (x1 - 0.03, y0 + 0.03, 3.417), (x1 - 0.03, y1 - 0.03, 3.417), (x0 + 0.03, y1 - 0.03, 3.417)],
               [(0, 1), (1, 1), (1, 0), (0, 0)], "grille", FLAT)
    # The unit's round plate, and lugs to lift it by
    p.disc("edge", 0.10, 0.0, frame((0.72, 1.78, 3.41), "z"), 12, bulge=0.01)
    for x in (-0.78, 0.94):
        p.box((x - 0.05, 1.52, 3.40), (x + 0.05, 1.64, 3.44), "plain")
    if burnt:
        p.box((-1.12, 1.34, 3.30), (1.12, 2.04, 3.33), "trim")

    def lean(y: float) -> float:
        """How far forward the outside of the windscreen's frame is at a height."""
        return 3.40 - (y - 2.06) * 0.275

    for x0, x1 in ((-1.20, -0.98), (-0.12, 0.12), (0.98, 1.20)):
        hide.plate([(lean(2.06) - 0.09, 2.06), (lean(2.06), 2.06), (lean(2.86), 2.86), (lean(2.86) - 0.09, 2.86)], x0, x1)
    hide.plate([(lean(2.70) - 0.09, 2.70), (lean(2.70), 2.70), (lean(2.86), 2.86), (lean(2.86) - 0.09, 2.86)], -1.12, 1.12)
    hide.plate([(lean(2.06) - 0.09, 2.06), (lean(2.06), 2.06), (lean(2.18), 2.18), (lean(2.18) - 0.09, 2.18)], -1.12, 1.12)
    for x0, x1 in ((-0.98, -0.12), (0.12, 0.98)):
        for y in (2.14, 2.70):
            p.box((x0 - 0.04, y, lean(y + 0.02) - 0.01), (x1 + 0.04, y + 0.04, lean(y + 0.02) + 0.018), "edge")
    # The glass sits in a bolted frame, and the wipers hang from above
    for x0, x1 in ((-0.98, -0.12), (0.12, 0.98)):
        middle = (x0 + x1) / 2
        p.box((middle - 0.05, 2.735, 3.20), (middle + 0.05, 2.785, 3.24), "rubber")
        wiper = Matrix.Translation((middle, 2.74, 3.238)) @ Matrix.Rotation(math.radians(-15.4), 4, "X") @ Matrix.Rotation(math.radians(128), 4, "Z")
        p.box((-0.008, 0.0, 0.0), (0.008, 0.44, 0.012), "rubber", at=wiper)
    # Back wall and roof
    hide.box((-1.20, 1.28, 1.30), (1.20, 2.06, 1.36), skip="+y")
    hide.box((-1.20, 2.06, 1.30), (1.20, 2.86, 1.36), skip="-y")
    if burnt:
        p.box((-1.12, 1.34, 1.36), (1.12, 2.84, 1.38), "trim")
        p.box((-1.19, 2.82, 1.31), (1.19, 2.85, 3.10), "trim")
    hide.box((-1.20, 2.86, 1.28), (1.20, 2.92, 3.19))
    # Roof hatch, two aerials, a satellite navigation dome and a marker lamp row
    p.lathe([("edge", [(0.34, 0), (0.34, 0.07), (0.28, 0.10), (0.0, 0.11)])], frame((-0.52, 2.92, 2.20), "y"), 12)
    p.box((-0.56, 3.02, 1.92), (-0.48, 3.05, 2.02), "chassis")
    p.lathe([("bright", [(0.09, 0), (0.09, 0.04), (0.05, 0.09), (0.0, 0.10)])], frame((0.80, 2.92, 1.52), "y"), 10)
    p.lathe([("rubber", [(0.045, 0), (0.035, 0.12), (0.010, 0.16), (0.007, 1.15), (0.0, 1.16)])], frame((1.02, 2.92, 1.42), "y"), 6)
    p.lathe([("plain", [(0.05, 0), (0.05, 0.78), (0.0, 0.79)])], frame((-1.02, 2.92, 1.42), "y"), 8)
    # Marker lamps along the front edge: one at each side and three in the middle
    for x in (-0.86, -0.16, 0.0, 0.16, 0.86):
        p.box((x - 0.055, 2.92, 3.09), (x + 0.055, 2.96, 3.15), "amber")
    p.box((-1.12, 1.29, 1.36), (1.12, 1.34, 3.32), "chassis", "floor")
    if burnt:
        bare_cab(p)
    bent(p)
    add(whole, p, FLAT)


def under(p: Part, hide: Hide) -> None:
    """What stands below the cab, square to the road: wheel arches, steps and the bumper with its lamps."""
    for side in (1, -1):
        a, b = span(side, 1.12, 1.20)
        # Arch: in front of the wheel a step box, behind it a splash plate
        hide.plate([(2.92, 0.86), (3.40, 0.78), (3.40, 1.28), (2.84, 1.28)], a, b)
        hide.plate([(1.30, 0.98), (1.52, 0.98), (1.66, 1.28), (1.30, 1.28)], a, b)
        x0, x1 = span(side, 0.62, 0.66)
        p.box((x0, 0.90, 1.45), (x1, 1.30, 3.05), "chassis")
        x0, x1 = span(side, 0.66, 1.20)
        p.box((x0, 1.22, 1.45), (x1, 1.28, 3.05), "chassis")
        # Two steps under the door, and rails to climb by
        x0, x1 = span(side, 1.00, 1.27)
        p.box((x0, 0.62, 2.96), (x1, 0.66, 3.28), "floor")
        p.box((x0, 0.94, 2.96), (x1, 0.98, 3.28), "floor")
        for z in (2.94, 3.28):
            p.box((x0, 0.62, z), (x1, 1.02, z + 0.02), "chassis")
        # Mirror on two arms
        x0, x1 = span(side, 1.04, 1.42)
        for y in (2.20, 2.60):
            p.box((x0, y, 3.10), (x1, y + 0.025, 2.985), "rubber")
        x0, x1 = span(side, 1.32, 1.54)
        p.box((x0, 2.10, 2.95), (x1, 2.68, 3.01), "edge", "edge", 0.015)
        m0, m1 = span(side, 1.34, 1.52)
        p.face([(m1, 2.13, 2.948), (m0, 2.13, 2.948), (m0, 2.65, 2.948), (m1, 2.65, 2.948)],
               [(0, 1), (1, 1), (1, 0), (0, 0)], "mirror", FLAT)
        # Lamps in armoured boxes on the bumper
        k = side * 0.90
        p.box((k - 0.18, 0.96, 3.40), (k + 0.18, 1.26, 3.50), "edge")
        for dx, r in ((-0.075, 0.075), (0.085, 0.055)):
            p.disc("lamp", r, 0.006, frame((k + side * dx, 1.11, 3.50), "z"), 12, bulge=0.02)
        for dx in (-0.16, 0.0, 0.16):
            p.box((k + dx - 0.008, 0.95, 3.53), (k + dx + 0.008, 1.27, 3.546), "rubber")
        # Tow eyes
        p.box((side * 0.46 - 0.035, 0.72, 3.48), (side * 0.46 + 0.035, 0.90, 3.60), "rubber")
    p.box((-1.22, 0.70, 3.32), (1.22, 0.96, 3.50), "edge", chamfer=0.03)
    # The bumper bends back under the nose, with a grille in it
    p.box((-0.72, 0.96, 3.30), (0.72, 1.22, 3.42), "edge")
    p.face([(-0.44, 0.73, 3.505), (0.44, 0.73, 3.505), (0.44, 0.93, 3.505), (-0.44, 0.93, 3.505)], [(0, 1), (1, 1), (1, 0), (0, 0)], "grille", FLAT)


def bare_cab(p: Part) -> None:
    """What is left inside after a fire."""
    p.box((-1.12, 1.68, DASH_Z), (1.12, 2.02, 3.32), "trim", "rubber")
    right, left = -1.0 + DASH_SHIFT, 1.10
    whole = (left - right) / 2.16
    p.face([(left, 1.70, DASH_Z - 0.002), (right, 1.70, DASH_Z - 0.002), (right, 2.02, DASH_Z - 0.002),
            (left, 2.02, DASH_Z - 0.002)], [(whole, 1), (0, 1), (0, 0), (whole, 0)], "dash", FLAT)
    # The gunner's panel in the middle, the chief's map in front of the right-hand seat
    p.box((-0.31, 1.74, DASH_Z - 0.09), (0.31, 2.12, DASH_Z), "edge", "edge")
    p.face([(0.30, 1.75, DASH_Z - 0.092), (-0.30, 1.75, DASH_Z - 0.092), (-0.30, 2.11, DASH_Z - 0.092),
            (0.30, 2.11, DASH_Z - 0.092)], [(1, 1), (0, 1), (0, 0), (1, 0)], "panel", FLAT)
    p.box((-0.94, 1.76, DASH_Z - 0.06), (-0.52, 2.08, DASH_Z), "edge", "edge")
    p.face([(-0.53, 1.77, DASH_Z - 0.062), (-0.93, 1.77, DASH_Z - 0.062), (-0.93, 2.07, DASH_Z - 0.062),
            (-0.53, 2.07, DASH_Z - 0.062)], [(1, 1), (0, 1), (0, 0), (1, 0)], "map", FLAT)
    tilt = Matrix.Translation(STEERING_HUB) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X")
    p.lathe([("rubber", [(0.045, 0.02), (0.045, 0.40)])], tilt @ frame((0, 0, 0), "z"), 8)
    for x in (0.58, 0.74):
        p.box((x - 0.05, 1.40, 3.14), (x + 0.05, 1.54, 3.18), "rubber")
    # Push-button gear selector and the parking brake, on a ledge at the driver's right
    p.box((0.30, 1.34, 2.62), (0.44, 1.80, 3.0), "trim")
    p.box((0.33, 1.80, 2.70), (0.41, 1.82, 2.92), "rubber")
    for i, c in enumerate(("tail", "lamp", "lamp")):
        p.box((0.35, 1.82, 2.72 + i * 0.07), (0.39, 1.828, 2.76 + i * 0.07), c)
    for x, back in SEATS:
        middle = 2.2 - back
        p.box((x - 0.21, 1.34, middle - 0.26), (x + 0.21, 1.46, middle + 0.18), "chassis")
    # Racks on the back wall
    p.box((-1.08, 2.36, 1.38), (1.08, 2.40, 1.59), "chassis")
    for x, w in ((-0.95, 0.44), (-0.42, 0.5), (0.24, 0.62)):
        p.box((x, 2.40, 1.40), (x + w, 2.62, 1.57), "can", "can", 0.02)


def inside(panels: list[dict]) -> tuple[Sheet, Part]:
    """The inside of the cab: thick walls, three seats, the panels in front of them, and what is stowed behind."""
    s = inside_sheet(1420, panels, white="8b917c", lining="747b66", pale="666c5a", cloth="4c4f45",
                     notes=(("DO NOT FIRE", "DOORS OPEN"), ("DIESEL", "FUEL ONLY"), ("MAX SPEED", "85 KMH"), ("CRANE", "STAND CLEAR")))
    p = Part("himars_inside", s)
    p.box((-1.12, 1.335, 1.38), (1.12, 1.345, 3.30), "floor", "floor")
    for lo, hi in ((1.34, 1.70), (1.70, 2.10), (2.10, 2.82)):
        p.box((-1.12, lo, 1.36), (1.12, hi, 1.39), "lining", "edge")
    p.box((-1.12, 1.34, 3.27), (1.12, 1.70, 3.32), "lining", "edge")
    p.box((-1.12, 1.70, 3.27), (1.12, 2.04, 3.32), "lining", "edge")
    p.box((-1.17, 2.02, 3.20), (1.17, 2.05, 3.40), "edge", "edge")
    # Round the windscreen, whose armour leans back
    def wind(x0: float, x1: float, y0: float, y1: float) -> None:
        def z(y: float) -> float:
            return 3.40 - (y - 2.06) * 0.275 - 0.095
        for z_, back in ((0.0, False), (-0.03, True)):
            pts = [(x0, y0, z(y0) + z_), (x1, y0, z(y0) + z_), (x1, y1, z(y1) + z_), (x0, y1, z(y1) + z_)]
            uv = [(0, 1), (1, 1), (1, 0), (0, 0)]
            glass.face(pts[::-1] if back else pts, uv[::-1] if back else uv, "lining", FLAT)
        for y, up in ((y0, -1), (y1, 1)):
            pts = [(x0, y, z(y) - 0.03), (x1, y, z(y) - 0.03), (x1, y, z(y) + 0.06), (x0, y, z(y) + 0.06)]
            glass.face(pts if up < 0 else pts[::-1], [(0, 1), (1, 1), (1, 0), (0, 0)], "rubber", FLAT)
        for x, right in ((x0, -1), (x1, 1)):
            pts = [(x, y0, z(y0) - 0.03), (x, y1, z(y1) - 0.03), (x, y1, z(y1) + 0.06), (x, y0, z(y0) + 0.06)]
            glass.face(pts if right > 0 else pts[::-1], [(0, 1), (0, 0), (1, 0), (1, 1)], "rubber", FLAT)
    glass = Part("", s)
    wind(-1.16, 1.16, 2.05, 2.185)
    wind(-1.16, 1.16, 2.695, 2.85)
    for x0, x1 in ((-1.16, -0.975), (-0.125, 0.125), (0.975, 1.16)):
        wind(x0, x1, 2.185, 2.695)
    bent(glass)
    p.box((-1.12, 2.80, 1.36), (1.12, 2.85, 3.12), "white", "white")
    for side in (1, -1):
        wall(p, side)
    for x, back in SEATS:
        seat = Part("", s)
        chair(seat, x, 1.34 - CHAIR_UP)
        add(p, seat, Matrix.Translation((0, CHAIR_UP, 2.31 - back)))
    dash(p, panels)
    beside_the_driver(p)
    stowed(p)
    overhead(p)
    bent(p, inner=True)
    add(p, glass, FLAT)
    return s, p


def wall(p: Part, side: int) -> None:
    """The armour is thick, so the window sits deep in it. Below are the catch, a strap and a pocket."""
    def x(a: float, b: float) -> tuple[float, float]:
        return tuple(sorted((side * a, side * b)))

    a, b = x(1.075, 1.12)
    p.box((a, 1.34, 1.38), (b, 1.70, 3.30), "lining", "edge")
    p.box((a, 1.70, 1.38), (b, 2.045, 3.30), "lining", "edge")
    p.box((a, 2.045, 1.38), (b, 2.82, 1.93), "lining", "edge")
    p.box((a, 2.68, 1.93), (b, 2.82, 2.75), "lining", "edge")
    plate(p, [(2.75, 2.045), (3.30, 2.045), (3.09, 2.82), (2.75, 2.82)], a, b, "lining")
    # A padded frame round the glass
    a, b = x(1.075, 1.12)
    for lo, hi in (((a, 2.045, 1.93), (b, 2.15, 2.75)), ((a, 2.67, 1.93), (b, 2.68, 2.75)), ((a, 2.15, 1.93), (b, 2.67, 1.98)), ((a, 2.15, 2.64), (b, 2.67, 2.75))):
        p.box(lo, hi, "lining", "edge")
    a, b = x(1.055, 1.18)
    for lo, hi in (((a, 2.15, 1.96), (b, 2.185, 2.66)), ((a, 2.635, 1.96), (b, 2.67, 2.66)), ((a, 2.185, 1.96), (b, 2.635, 2.005)), ((a, 2.185, 2.615), (b, 2.635, 2.66))):
        p.box(lo, hi, "rubber", "rubber")
    # The door's edge, held by bolts
    for z in (1.86, 2.84):
        p.box((x(1.068, 1.075)[0], 1.40, z), (x(1.068, 1.075)[1], 2.02, z + 0.02), "edge", "edge")
        for y in (1.46, 1.70, 1.94):
            p.lathe([("bright", [(0.012, 0.0), (0.012, 0.007), (0.0, 0.009)])], frame((side * 1.068, y, z + 0.01), "-x" if side > 0 else "x"), 6)
    a, b = x(1.055, 1.075)
    p.box((a, 1.765, 2.545), (b, 1.915, 2.695), "edge", "edge")
    a, b = x(1.035, 1.075)
    p.box((a, 1.90, 2.04), (b, 1.97, 2.16), "chassis", "chassis")
    p.box((a - side * 0.012, 1.925, 1.97), (b - side * 0.012, 1.945, 2.11), "bright", "bright")
    handle(p, (side * 1.075, 1.80, 2.00), (side * 1.075, 1.80, 2.36), (-side * 0.05, 0, 0), "canvas")
    a, b = x(1.015, 1.075)
    p.box((a, 1.42, 1.98), (b, 1.68, 2.50), "canvas", "canvas", 0.012)
    handle(p, (side * 1.075, 2.10, 2.92), (side * 1.075, 2.56, 2.86), (-side * 0.05, 0, 0))
    note(p, 1 if side > 0 else 3, (side * 1.073, 1.96, 2.36), (0, 0, side), (0, 1, 0), 0.13)


def dash(p: Part, panels: list[dict]) -> None:
    p.box((-1.08, 1.66, DASH_Z), (1.08, 2.02, 3.29), "pale", "edge")
    p.box((-1.08, 2.015, DASH_Z - 0.03), (1.08, 2.05, 3.29), "cushion", "cushion", 0.012)
    for panel in panels:
        if panel["id"] == "wheel":
            continue
        if panel["id"] in ("dash", "launcher", "map"):
            # Each stands in a housing of its own, leaning back
            w, h = panel["size"]
            p.box((-w / 2 - 0.012, -h / 2 - 0.012, -0.14), (w / 2 + 0.012, h / 2 + 0.012, -0.002), "edge", "edge", at=on_panel(panel))
        panel_mesh(p, panel, {"gears": 0.02}.get(panel["id"], 0.004))
        if panel["id"] == "gears":
            # Reverse, neutral and drive, and below them two to hold a lower gear
            for x, y, region in ((-0.032, -0.022, "red"), (0.0, -0.022, "bright"), (0.032, -0.022, "bright"), (-0.017, -0.056, "chassis"), (0.017, -0.056, "chassis")):
                p.box((x - 0.012, y - 0.012, 0.0), (x + 0.012, y + 0.012, 0.010), region, region, at=on_panel(panel))
    # The launcher's computer hangs below its screen, with its leads
    p.box((-0.20, 1.46, 3.00), (0.20, 1.76, 3.26), "can", "edge")
    p.face([(0.19, 1.48, 2.998), (-0.19, 1.48, 2.998), (-0.19, 1.74, 2.998), (0.19, 1.74, 2.998)], [(0, 1), (1, 1), (1, 0), (0, 0)], "radio", FLAT)
    for x in (-0.216, 0.216):
        handle(p, (x, 1.50, 3.00), (x, 1.72, 3.00), (0, 0, -0.04), "bright")
    for i, region in enumerate(("cable", "hose", "wire")):
        x = -0.12 + i * 0.05
        cable(p, [(x, 1.49, 3.01), (x - 0.01, 1.43, 2.98), (x - 0.10, 1.40, 3.05), (x - 0.30, 1.40, 3.24)], 0.010, region)
    # Fuses in front of the chief, and a rail to hold on to
    p.box((-0.90, 1.50, 3.20), (-0.52, 1.66, 3.28), "edge", "edge")
    p.face([(-0.53, 1.505, 3.198), (-0.89, 1.505, 3.198), (-0.89, 1.655, 3.198), (-0.53, 1.655, 3.198)], [(0, 1), (1, 1), (1, 0), (0, 0)], "fuses", FLAT)
    handle(p, (-1.00, 1.74, DASH_Z), (-0.46, 1.74, DASH_Z), (0, 0, -0.05))
    # Warm air for the windscreen
    for x0 in (-0.94, -0.44, 0.20, 0.66):
        for i in range(5):
            p.box((x0 + i * 0.055, 2.049, 3.14), (x0 + i * 0.055 + 0.04, 2.055, 3.24), "dark", "dark")
    note(p, 2, (0.26, 1.73, DASH_Z - 0.002), (-1, 0, 0), (0, 1, 0), 0.10)
    tilt = Matrix.Translation(STEERING_HUB) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X")
    p.lathe([("rubber", [(0.03, -0.02), (0.03, 0.02)]), ("chassis", [(0.045, 0.02), (0.045, 0.42)])], tilt @ frame((0, 0, 0), "z"), 10)
    p.box((-0.055, -0.05, 0.05), (0.055, 0.05, 0.13), "edge", "edge", at=tilt)
    cable(p, [tilt @ Vector(q) for q in ((0.05, 0.0, 0.09), (0.12, 0.01, 0.075), (0.17, 0.02, 0.06))], 0.007, "rubber")
    p.box((0.44, 1.65, 3.00), (0.84, 1.69, 3.10), "chassis", "chassis")


def beside_the_driver(p: Part) -> None:
    """The ledge with the gear buttons, and the parking brake in front of it."""
    p.box((0.285, 1.34, 2.60), (0.415, 1.77, 3.02), "pale", "edge")
    p.box((0.29, 1.77, 2.62), (0.41, 1.80, 2.80), "edge", "edge")
    p.box((0.31, 1.34, 2.04), (0.41, 1.48, 2.24), "pale", "edge")
    p.box((0.335, 1.48, 2.07), (0.385, 1.505, 2.17), "rubber", "rubber")
    extinguisher(p, (-0.62, 1.345, 1.50), 0.30)


def stowed(p: Part) -> None:
    """On the back wall: a shelf with ammunition boxes and packs, two radios' worth of cable, and the first aid box."""
    p.box((-1.06, 2.40, 1.39), (1.06, 2.425, 1.59), "chassis", "chassis")
    p.box((-1.06, 2.425, 1.575), (1.06, 2.455, 1.59), "bright", "bright")
    for x in (-1.0, -0.36, 0.34, 0.98):
        plate(p, [(1.39, 2.22), (1.41, 2.22), (1.64, 2.40), (1.39, 2.40)], x, x + 0.02, "chassis")
    for x, w, region in ((-1.02, 0.40, "can"), (-0.58, 0.44, "canvas"), (-0.08, 0.36, "can"), (0.34, 0.62, "canvas")):
        p.box((x, 2.425, 1.42), (x + w, 2.62, 1.63), region, region, 0.02)
        for dx in (0.25, 0.75):
            p.box((x + w * dx - 0.012, 2.424, 1.415), (x + w * dx + 0.012, 2.625, 1.635), "cable", "cable")
    p.box((-0.52, 1.90, 1.39), (-0.24, 2.18, 1.47), "edge", "edge")
    p.face([(-0.51, 1.91, 1.472), (-0.25, 1.91, 1.472), (-0.25, 2.17, 1.472), (-0.51, 2.17, 1.472)], [(0, 1), (1, 1), (1, 0), (0, 0)], "aid", FLAT)
    for x in (0.36, 1.02):
        cable(p, [(x, 1.40, 1.40), (x, 1.80, 1.405), (x, 2.38, 1.40)], 0.010, "hose")
    note(p, 0, (0.36, 2.12, 1.392), (1, 0, 0), (0, 1, 0), 0.18)


def overhead(p: Part) -> None:
    for z in (1.70, 2.72):
        p.box((-1.075, 2.775, z), (1.075, 2.80, z + 0.05), "edge", "edge")
    # The hatch over the chief, with its catch
    p.lathe([("edge", [(0.32, 0.0), (0.32, 0.03), (0.28, 0.035)]), ("pale", [(0.28, 0.022), (0.0, 0.022)])], frame((-0.52, 2.80, 2.22), "-y"), 16)
    handle(p, (-0.62, 2.778, 2.22), (-0.42, 2.778, 2.22), (0, -0.045, 0), "bright")
    for x in (0.56, -0.56):
        visor = Matrix.Translation((x, 2.79, 3.03)) @ Matrix.Rotation(math.radians(6), 4, "X")
        p.box((-0.36, -0.02, -0.18), (0.36, 0.0, 0.0), "cushion", "cushion", 0.006, at=visor)
    lamp(p, (0.30, 2.80, 2.10), "-y", 0.055)
    cable(p, [(0.30, 2.79, 2.05), (0.31, 2.785, 1.80), (0.36, 2.77, 1.48), (0.36, 2.64, 1.41)], 0.008, "hose")
    for x in (0.42, -0.42):  # clear of the head of whoever sits in the middle
        headset(p, (x, 2.72, 1.66))
        p.box((x - 0.012, 2.72, 1.62), (x + 0.012, 2.80, 1.66), "chassis", "chassis")


def between(p: Part, hide: Hide, s: Sheet, burnt: bool) -> None:
    """The gap between the cab and the launcher: stowage, the crane's oil pump, exhaust and air intake."""
    # Stowage boxes, set back far enough for the launcher to swing past
    p.box((0.30, 1.30, 0.90), (1.16, 1.50, 1.26), "stow", "plain")
    p.box((0.42, 1.50, 1.04), (1.12, 2.30, 1.28), "stow", "plain")
    hide.box((-0.62, 1.30, 1.02), (0.20, 2.10, 1.28))
    p.box((-0.54, 1.40, 1.00), (0.12, 1.96, 1.022), "grille")
    # Exhaust stack in its guard, on the right
    p.lathe([("chassis", [(0.10, 0), (0.10, 0.80)]), ("rubber", [(0.055, 0.80), (0.055, 1.14), (0.042, 1.14), (0.042, 1.0)])],
            frame((-0.95, 1.30, 1.16), "y"), 10)
    p.disc("dark", 0.044, 1.02, frame((-0.95, 1.30, 1.16), "y"), 10)
    p.lathe([("grille", [(0.125, 0.10), (0.125, 0.74)])], frame((-0.95, 1.30, 1.16), "y"), 10)
    # Hoses from the pump to the turntable
    for x in (-0.44, -0.34, -0.24):
        hose = Matrix.Translation((x, 1.34, 1.02)) @ Matrix.Rotation(math.radians(-90), 4, "X")
        p.lathe([("rubber", [(0.022, 0), (0.022, 1.7)])], hose, 6)


def turntable(s: Sheet) -> Part:
    """Turns about its middle. Two arms reach back to the hinge."""
    p = Part("himars_turntable", s)
    p.lathe([("chassis", [(0.92, -0.04), (0.92, 0.05)]), ("edge", [(0.86, 0.05), (0.86, 0.14), (0.0, 0.14)])], None, 24)
    hx, hy, hz = HINGE
    for side in (1, -1):
        x0, x1 = span(side, WIDE + 0.02, WIDE + 0.10)
        plate(p, [(hz - 0.18, 0.06), (0.62, 0.06), (0.62, 0.16), (hz + 0.30, hy + 0.06), (hz + 0.12, hy + 0.16),
                  (hz - 0.12, hy + 0.16), (hz - 0.18, hy)], x0, x1, "edge")
        x0, x1 = span(side, WIDE + 0.10, WIDE + 0.13)
        p.lathe([("bright", [(0.10, 0), (0.10, 0.03), (0.0, 0.03)])], frame((side * (WIDE + 0.10), hy, hz),
                                                                           "x" if side > 0 else "-x"), 12)
        # Brackets that the rams push against
        x0, x1 = span(side, RAM_X - 0.10, RAM_X - 0.06)
        q0, q1 = span(side, RAM_X + 0.06, RAM_X + 0.10)
        for a, b in ((x0, x1), (q0, q1)):
            p.box((a, 0.05, RAM_FOOT[1] - 0.09), (b, RAM_FOOT[0] + 0.06, RAM_FOOT[1] + 0.09), "edge")
    p.box((-WIDE - 0.02, 0.05, hz - 0.18), (WIDE + 0.02, 0.17, hz + 0.02), "edge")
    p.box((-0.46, 0.05, 0.62), (0.46, 0.12, 1.0), "edge")
    return p


def ram(s: Sheet) -> tuple[Part, Part]:
    """The cylinder that lifts the cage, from its foot along +Y, and its rod, from the head back down along -Y."""
    tube, rod = Part("himars_ram", s), Part("himars_rod", s)
    tube.lathe([("chassis", [(0.0, -0.05), (0.06, -0.05), (0.06, RAM_LENGTH - 0.05)]),
                ("edge", [(0.068, RAM_LENGTH - 0.05), (0.068, RAM_LENGTH), (0.0, RAM_LENGTH)])], None, 10)
    rod.lathe([("bright", [(0.0, -RAM_LENGTH), (0.034, -RAM_LENGTH), (0.034, 0.0)]),
               ("chassis", [(0.05, 0.0), (0.05, 0.05), (0.0, 0.05)])], None, 10)
    return tube, rod


def cage(s: Sheet) -> Part:
    """The frame that a pod is drawn into, open at both ends, between two broad flat boxes."""
    p = Part("himars_packs", s)
    for side in (1, -1):
        def strip(a, b, region: str, out, front: float = BOX_FRONT) -> None:
            """A panel the whole length of it, between two corners of its section, the first of them higher or further in."""
            (x0, y0), (x1, y1) = a, b
            pts = [(side * x0, y0, BACK), (side * x0, y0, front), (side * x1, y1, front), (side * x1, y1, BACK)]
            uv = [(0, 0), (1, 0), (1, 1), (0, 1)]
            if (Vector(pts[1]) - Vector(pts[0])).cross(Vector(pts[2]) - Vector(pts[0])).dot(Vector((side * out[0], out[1], 0))) < 0:
                pts, uv = pts[::-1], uv[::-1]
            p.face(pts, uv, region, FLAT)
        inner = WIDE - 0.05
        strip((inner, HIGH), (inner, LOW), "cage_side", (-1, 0), FRONT)
        strip((inner, HIGH), (BROAD, HIGH), "box_top", (0, 1))
        strip((BROAD, HIGH), (BROAD, CUT_Y), "box_side", (1, 0))
        strip((BROAD, CUT_Y), (CUT_X, LOW), "box_slope", (0.75, -0.66))
        strip((CUT_X, LOW), (inner, LOW), "cage_top", (0, -1))
        for z, out in ((BACK, -1), (BOX_FRONT, 1)):
            section = [(inner, LOW), (CUT_X, LOW), (BROAD, CUT_Y), (BROAD, HIGH), (inner, HIGH)]
            for tri in ((0, 1, 2), (0, 2, 3, 4)):
                pts = [(side * section[i][0], section[i][1], z) for i in tri]
                uv = [((section[i][0] - inner) / (BROAD - inner), (HIGH - section[i][1]) / (HIGH - LOW)) for i in tri]
                if side * out < 0:
                    pts, uv = pts[::-1], uv[::-1]
                p.face(pts, uv, "box_end", FLAT)
        w0, w1 = span(side, inner, WIDE)
        p.box((w0, LOW, BOX_FRONT), (w1, HIGH, FRONT), "edge")
        # Rails that the pod stands on
        b0, b1 = span(side, 0.30, 0.50)
        p.box((b0, LOW + 0.03, BACK + 0.05), (b1, -POD[1], FRONT - 0.05), "chassis")
        # Hinges and catches of the covers, a grab rail, and lifting eyes on top
        r0, r1 = span(side, BROAD, BROAD + 0.025)
        for z in (0.40, 0.95, 1.92, 2.48):
            p.box((r0, 0.44, z), (r1, 0.50, z + 0.12), "edge")
        t0, t1 = span(side, 1.04, 1.10)
        for z in (-0.20, 3.10):
            p.box((t0, HIGH, z), (t1, HIGH + 0.06, z + 0.14), "edge")
    for y, out in ((HIGH, 1), (HIGH - 0.03, -1), (LOW + 0.03, 1), (LOW, -1)):
        w = WIDE - 0.05
        pts = [(-w, y, BACK), (-w, y, FRONT), (w, y, FRONT), (w, y, BACK)]
        uv = [(0, 1), (1, 1), (1, 0), (0, 0)]
        p.face(pts if out > 0 else pts[::-1], uv if out > 0 else uv[::-1], "cage_top", FLAT)
    # Frames round both openings
    for z0, z1 in ((BACK - 0.03, BACK + 0.05), (FRONT - 0.05, FRONT + 0.03)):
        for side in (1, -1):
            x0, x1 = span(side, WIDE - 0.08, WIDE - 0.04)
            p.box((x0, LOW - 0.01, z0), (x1, HIGH + 0.01, z1), "edge")
        p.box((-WIDE + 0.05, LOW - 0.01, z0), (WIDE - 0.05, LOW + 0.05, z1), "edge")
        p.box((-WIDE + 0.05, HIGH - 0.05, z0), (WIDE - 0.05, HIGH + 0.01, z1), "edge")
    # Beams across the underside
    for z in (0.10, 0.75, 1.75, 2.70):
        p.box((-CUT_X + 0.02, LOW - 0.05, z), (CUT_X - 0.02, LOW, z + 0.09), "edge")
    # Axle, and the lugs that the rams push on
    p.lathe([("chassis", [(0.07, -WIDE - 0.02), (0.07, -WIDE + 0.06)]), ("chassis", [(0.07, WIDE - 0.06), (0.07, WIDE + 0.02)])],
            frame((0, 0, 0), "x"), 12)
    for side in (1, -1):
        for a in (-0.10, 0.06):
            x = side * RAM_X + a
            p.box((x, RAM_HEAD[0] - 0.05, RAM_HEAD[1] - 0.10), (x + 0.04, LOW + 0.01, RAM_HEAD[1] + 0.10), "edge")
    # Winch on top
    p.box((-0.24, HIGH, 0.10), (0.24, HIGH + 0.13, 0.62), "can", "can", 0.03)
    p.lathe([("chassis", [(0.0, -0.32), (0.08, -0.32), (0.08, 0.32), (0.0, 0.32)])], frame((0, HIGH + 0.08, 0.80), "x"), 10)
    return p


def crane(s: Sheet) -> list[Part]:
    """Two stages of boom that slide out of the cage, the hook with its lifting frame, and a block's length of cable."""
    first, tip = Part("himars_boom", s), Part("himars_boom_tip", s)
    for side in (1, -1):
        x = side * BOOM_X
        first.box((x - 0.06, BOOM_Y - 0.06, -0.35), (x + 0.06, BOOM_Y + 0.06, 1.95), "boom")
        tip.box((x - 0.045, BOOM_Y - 0.045, -0.40), (x + 0.045, BOOM_Y + 0.045, GANTRY), "boom", "edge")
        # The gantry stands up over the ends of the beams
        a, b = span(side, BOOM_X - 0.07, BOOM_X + 0.07)
        tip.box((a, BOOM_Y - 0.09, GANTRY - 0.16), (b, BOOM_Y + 0.12, GANTRY), "boom", "edge")
        plate(tip, [(GANTRY - 0.16, BOOM_Y + 0.12), (GANTRY, BOOM_Y + 0.12), (GANTRY, BOOM_Y + 0.38), (GANTRY - 0.13, BOOM_Y + 0.38)], a, b, "boom")
    first.box((-BOOM_X, BOOM_Y - 0.03, 1.86), (BOOM_X, BOOM_Y + 0.03, 1.93), "edge")
    tip.box((-BOOM_X - 0.05, BOOM_Y - 0.05, POD_Z - 0.08), (BOOM_X + 0.05, BOOM_Y + 0.05, POD_Z + 0.08), "edge")
    tip.box((-BOOM_X - 0.07, BOOM_Y + 0.28, GANTRY - 0.13), (BOOM_X + 0.07, BOOM_Y + 0.38, GANTRY), "boom", "edge")
    for x in (-0.22, 0.22):
        tip.lathe([("rubber", [(0.0, -0.03), (0.055, -0.03), (0.055, 0.03), (0.0, 0.03)])],
                  frame((x, BOOM_Y - 0.02, POD_Z), "x"), 10)
    # The hook starts at the top of the pod
    hook = Part("himars_hook", s)
    hook.box((-0.30, 0.0, -0.05), (0.30, 0.05, 0.05), "edge")
    for side in (1, -1):
        hook.box((side * 0.30 - 0.03, 0.0, -0.34), (side * 0.30 + 0.03, 0.04, 0.34), "edge")
        hook.box((side * 0.22 - 0.03, 0.05, -0.03), (side * 0.22 + 0.03, 0.08, 0.03), "chassis")
    cable = Part("himars_cable", s)
    cable.box((-0.009, -1.0, -0.009), (0.009, 0.0, 0.009), "rubber")
    return [first, tip, hook, cable]


# --- Pods and rockets ----------------------------------------------------------------------------

def pod_paint() -> Sheet:
    s = Sheet(6420, 256)
    for name, y in (("rockets_side", 0), ("missile_side", 34)):
        side = s.region(name, 0, y, 162, 34, "565d45", 0.03)
        for x in (0, 28, 54, 80, 106, 132, 158):
            side.tint(x, 0, 4, 34, 1.18).cols((x, x + 4), 0.6)
        side.rows((0, 1, 32, 33), 0.7)
        # Yellow stencils: live rounds, and how many
        side.rect(9, 7, 14, 2, "c8b13c").rect(9, 11, 10, 2, "c8b13c")
        for i in range(6 if name == "rockets_side" else 1):
            side.rect(9 + i * 3, 16, 2 if name == "rockets_side" else 14, 6, "c8b13c")
        side.rect(110, 8, 18, 2, "c9ccbe").rect(110, 12, 13, 2, "c9ccbe")
        if name == "missile_side":
            side.rect(36, 0, 3, 34, "c8b13c").rect(142, 0, 3, 34, "c8b13c")
    top = s.region("top", 0, 68, 162, 42, "50573f", 0.03)
    for x in (0, 28, 54, 80, 106, 132, 158):
        top.tint(x, 0, 4, 42, 1.15).cols((x, x + 4), 0.6)
    top.rect(74, 6, 14, 30, "3a3d3e").rect(77, 10, 8, 22, "2a2c2c")
    s.region("frame", 162, 0, 48, 36, "33382a", 0.04)
    s.region("bore", 162, 36, 32, 16, "24231f", 0.05).cols(range(0, 32, 4), 0.8)
    s.region("black", 194, 36, 16, 16, "0b0b0a", 0)
    s.region("skid", 162, 52, 48, 16, "2c2f28", 0.05)
    # Covers the rockets burst through
    cover = s.region("cover", 210, 0, 32, 32, "8d8f82", 0.03)
    cover.radial([(1.0, "4f5344"), (0.90, "a7a998"), (0.55, "999b8a"), (0.50, "a7a998")])
    cover.cols((15, 16), 0.72).rows((15, 16), 0.72)
    big = s.region("big_cover", 210, 32, 46, 46, "8d8f82", 0.03)
    big.radial([(1.0, "4f5344"), (0.93, "a7a998"), (0.70, "8f9181"), (0.66, "a7a998"), (0.22, "7b7d6f")])
    big.cols((22, 23), 0.72).rows((22, 23), 0.72)
    # The rockets
    body = s.region("rocket", 0, 112, 48, 96, "6b7053", 0.03)
    body.rows((0, 20, 22, 60, 95), 0.7).rect(0, 14, 48, 3, "c8b13c").rect(0, 66, 48, 2, "3d3a2c")
    for x in (4, 28):
        body.rect(x, 28, 2, 14, "c9ccbe").rect(x + 3, 28, 2, 9, "c9ccbe").panel(x + 9, 74, 8, 8)
    s.region("nose", 48, 112, 32, 28, "5c6048", 0.04).rows((27, 13), 0.7)
    s.region("tip", 80, 112, 12, 10, "3e4038").rows((8,), 0.7)
    s.region("collar", 48, 140, 32, 8, "34362d").cols(range(0, 32, 4), 0.7)
    s.region("fin", 48, 148, 24, 14, "454936").cols((7, 17), 0.8)
    missile = s.region("missile", 96, 112, 96, 96, "6b7053", 0.03)
    missile.rows((0, 24, 26, 62, 80, 95), 0.7).rect(0, 16, 96, 4, "c8b13c").rect(0, 70, 96, 2, "3d3a2c")
    for x in (8, 56):
        missile.rect(x, 32, 3, 18, "c9ccbe").rect(x + 5, 32, 3, 12, "c9ccbe").panel(x + 16, 36, 12, 10).panel(x + 30, 84, 8, 6)
    s.region("missile_nose", 192, 112, 64, 48, "565a48", 0.04).rows((47, 45, 20), 0.7)
    s.region("bell", 48, 164, 32, 12, "4a4642").rows((3, 7), 0.8)
    s.region("bell_in", 48, 176, 32, 8, "2a2624")
    s.region("throat", 80, 164, 16, 16, "1a1614").radial([(0.7, "3a2418"), (0.4, "6a3416")])
    # The same pod with grey bands: a burst above the target
    other = s.region("tungsten_side", 0, 212, 162, 34, "565d45", 0.03)
    for x in (0, 28, 54, 80, 106, 132, 158):
        other.tint(x, 0, 4, 34, 1.18).cols((x, x + 4), 0.6)
    other.rows((0, 1, 32, 33), 0.7).rect(36, 2, 6, 30, "b9bdbd").rect(46, 2, 3, 30, "b9bdbd").rect(140, 2, 6, 30, "b9bdbd")
    other.rect(9, 7, 14, 2, "c8b13c").rect(9, 11, 10, 2, "c8b13c")
    for i in range(6):
        other.rect(9 + i * 3, 16, 2, 6, "c8b13c")
    other.rect(110, 8, 18, 2, "c9ccbe").rect(110, 12, 13, 2, "c9ccbe")
    return s


def pod(s: Sheet, missile: bool, name: str = "") -> Part:
    """A pod about its own middle, with open tubes. Covers are separate, so that a used pod shows which have gone."""
    p = Part(name or ("missile_pod" if missile else "rocket_pod"), s)
    x, y, z = POD
    side = "tungsten_side" if name else "missile_side" if missile else "rockets_side"
    for k in (1, -1):
        pts = [(k * x, -y, -z), (k * x, y, -z), (k * x, y, z), (k * x, -y, z)]
        uv = [(0, 1), (0, 0), (1, 0), (1, 1)] if k > 0 else [(1, 1), (1, 0), (0, 0), (0, 1)]
        p.face(pts if k > 0 else pts[::-1], uv if k > 0 else uv[::-1], side, FLAT)
        pts = [(-x, k * y, -z), (-x, k * y, z), (x, k * y, z), (x, k * y, -z)]
        uv = [(0, 1), (1, 1), (1, 0), (0, 0)]
        p.face(pts if k > 0 else pts[::-1], uv if k > 0 else uv[::-1], "top", FLAT)
        # Frames at each end, ribs round the middle, skids below
        for a in (-z - 0.02, z - 0.06):
            x0, x1 = span(k, x - 0.05, x + 0.015)
            p.box((x0, -y - 0.012, a), (x1, y + 0.012, a + 0.08), "frame")
            y0, y1 = span(k, y - 0.05, y + 0.012)
            p.box((-x, y0, a), (x, y1, a + 0.08), "frame")
        for a in (-1.33, -0.68, 0.62, 1.27):
            x0, x1 = span(k, x, x + 0.015)
            p.box((x0, -y, a), (x1, y, a + 0.07), "frame")
        for a in (-1.2, 1.0):
            x0, x1 = span(k, 0.30, 0.48)
            p.box((x0, -y - 0.012, a), (x1, -y, a + 0.2), "skid")
    holes = [(0.0, 0.0, 0.36)] if missile else [(a, b, 0.15) for a, b in TUBES]
    for end, out in ((z, "z"), (-z, "-z")):
        bulkhead(p, x - 0.04, y - 0.04, end - math.copysign(0.03, end), holes, end > 0)
        for a, b, r in holes:
            p.lathe([("bore", [(r, 0.0), (r, -0.9)])], frame((a, b, end - math.copysign(0.03, end)), out), 14)
            p.disc("black", r, -0.9, frame((a, b, end - math.copysign(0.03, end)), out), 14)
    return p


def bulkhead(p: Part, x: float, y: float, z: float, holes, front: bool) -> None:
    """A flat end with round holes in it: a square of plate round each hole, cut into strips."""
    if len(holes) == 1:
        cells = [(-x, -y, x, y)]
    else:
        cells = [(-x + i * 2 * x / 3, -y + j * y, -x + (i + 1) * 2 * x / 3, -y + (j + 1) * y) for i in range(3) for j in range(2)]
    for x0, y0, x1, y1 in cells:
        cx, cy, r = min(holes, key=lambda h: math.hypot(h[0] - (x0 + x1) / 2, h[1] - (y0 + y1) / 2))
        n = 14

        def edge(a: float) -> tuple[float, float]:
            """Where a line out of the hole's middle meets the edge of the plate."""
            c, d = math.sin(a), math.cos(a)
            reach = min((((x1 if c > 0 else x0) - cx) / c) if abs(c) > 1e-9 else 1e9,
                        (((y1 if d > 0 else y0) - cy) / d) if abs(d) > 1e-9 else 1e9)
            return cx + c * reach, cy + d * reach

        angles = sorted({(i + 0.5) / n * math.tau for i in range(n)} | {
            math.atan2(a - cx, b - cy) % math.tau for a in (x0, x1) for b in (y0, y1)})
        rim_ = [(i + 0.5) / n * math.tau for i in range(-1, n + 1)]

        def ring(a: float) -> tuple[float, float]:
            """On the many-sided hole itself, so that no gap shows between it and the tube."""
            for lo, hi in zip(rim_, rim_[1:]):
                if lo - 1e-9 <= a <= hi + 1e-9:
                    t = (a - lo) / (hi - lo)
                    return (cx + r * (math.sin(lo) * (1 - t) + math.sin(hi) * t),
                            cy + r * (math.cos(lo) * (1 - t) + math.cos(hi) * t))
            raise ValueError(a)
        for a, b in zip(angles, angles[1:] + [angles[0] + math.tau]):
            b0 = b % math.tau if b >= math.tau else b
            pts = [ring(a), ring(b0), edge(b0), edge(a)]
            flat = [(q[0], q[1], z) for q in pts]
            uvs = [((q[0] + x) / (2 * x), (y - q[1]) / (2 * y)) for q in pts]
            p.face(flat[::-1] if front else flat, uvs[::-1] if front else uvs, "frame", FLAT)


def covers(s: Sheet, missile: bool) -> Part:
    """What closes a full tube at both ends, from its mouth."""
    p = Part(("missile_pod" if missile else "rocket_pod") + "_cover", s)
    r, region = (0.36, "big_cover") if missile else (0.15, "cover")
    for at in (frame((0, 0, 0.012 - 0.03), "z"), frame((0, 0, -2 * POD[2] - 0.012 + 0.03), "-z")):
        p.disc(region, r, 0.0, at, 14, bulge=0.035 if missile else 0.02)
        p.lathe([("bore", [(r, -0.03), (r, 0.0)])], at, 14)
    return p


FORWARD, AFT = frame(axis="-z"), frame(axis="z")


def rockets(s: Sheet) -> list[Part]:
    """In flight, as every missile here: nose along -Z, about the middle."""
    def nozzle(part: Part, wide: float, tail: float, deep: float, throat: float) -> None:
        h = -tail
        part.lathe([("bell", [(wide, h), (wide * 0.8, h + deep * 0.45), (throat, h + deep)])], FORWARD)
        part.lathe([("bell_in", [(throat, h + deep * 0.95), (wide * 0.72, h + deep * 0.45), (wide * 0.93, h), (wide, h)])],
                   FORWARD)
        part.disc("throat", throat, tail - deep * 0.95, AFT)

    small = Part("guided_rocket", s)
    nozzle(small, 0.085, 1.94, 0.12, 0.04)
    small.disc("collar", 0.110, 1.84, AFT)
    small.lathe([("collar", [(0.110, -1.84), (0.114, -1.82), (0.114, -1.56)]), ("rocket", [(0.112, -1.56), (0.112, 1.18)]),
                 ("nose", [(0.112, 1.18), (0.108, 1.32), (0.092, 1.52), (0.068, 1.72), (0.040, 1.88)]),
                 ("tip", [(0.040, 1.88), (0.022, 1.95), (0.0, 1.97)])], FORWARD, 14)
    small.fin((1.50, 1.80), (1.62, 1.82), 0.10, 0.30, 0.010, 0.006, "fin", (45, 135, 225, 315))
    small.fin((-1.62, -1.44), (-1.54, -1.43), 0.07, 0.20, 0.009, 0.005, "fin", (0, 90, 180, 270))  # what steers it
    big = Part("tactical_missile", s)
    nozzle(big, 0.20, 1.98, 0.22, 0.09)
    big.disc("collar", 0.30, 1.84, AFT)
    big.lathe([("collar", [(0.30, -1.84), (0.305, -1.82), (0.305, -1.62)]), ("missile", [(0.30, -1.62), (0.30, 0.82)]),
               ("missile_nose", [(0.30, 0.82), (0.29, 1.02), (0.245, 1.34), (0.175, 1.64), (0.095, 1.88)]),
               ("tip", [(0.095, 1.88), (0.05, 1.97), (0.0, 2.0)])], FORWARD, 18)
    big.fin((1.36, 1.78), (1.58, 1.80), 0.28, 0.62, 0.020, 0.010, "fin", (45, 135, 225, 315))
    return [small, big]


def icons() -> None:
    """Pods seen from a corner, and one of each rocket lying across the square."""
    def blank() -> np.ndarray:
        return np.zeros((16, 16, 4), np.float32)

    def dot(px, x, y, colour, k: float = 1.0) -> None:
        if 0 <= x < 16 and 0 <= y < 16:
            px[y, x] = (*np.clip(rgb(colour) * k, 0, 1), 1)

    out = {}
    for name, holes, colour in (("rocket_pod", "six", "626a4c"), ("missile_pod", "one", "626a4c"), ("tungsten_pod", "six", "626a4c"), ("empty_pod", "none", "5a5f50")):
        px = blank()
        for x in range(1, 11):  # the end, seen face on
            for y in range(6, 14):
                dot(px, x, y, "33382a")
        for i in range(5):  # the side and the top, running away up to the right
            for y in range(6, 14):
                dot(px, 11 + i, y - i if y - i > 0 else 0, colour, 0.80 if i % 3 else 1.0)
            for x in range(1, 11):
                dot(px, x + i, 5 - i, colour, 1.18 if i % 3 else 1.35)
        lid = "a7a998" if holes != "none" else "0b0b0a"
        if holes == "one":
            for x in range(3, 9):
                for y in range(7, 13):
                    if (x, y) not in ((3, 7), (8, 7), (3, 12), (8, 12)):
                        dot(px, x, y, lid, 1.0 if y < 10 else 0.85)
            dot(px, 12, 7, "c8b13c"), dot(px, 13, 6, "c8b13c")
        else:
            for x in (2, 5, 8):
                for y in (7, 11):
                    for dx in (0, 1):
                        for dy in (0, 1):
                            dot(px, x + dx, y + dy, lid, 1.0 if dy == 0 else 0.82)
        if name == "tungsten_pod":  # the same bands as on the pod itself
            for y in range(7, 13):
                dot(px, 12, y - 1, "b9bdbd"), dot(px, 14, y - 3, "b9bdbd")
        out[name] = px
    for name, fat in (("guided_rocket", 1), ("tungsten_rocket", 1), ("tactical_missile", 2)):
        px = blank()
        for i in range(13):
            for w in range(-fat, fat + 1):
                x, y = 1 + i + (w + 1) // 2 + fat // 2, 14 - i + w // 2
                colour = "3e4038" if i > 11 else "565a48" if i > 9 else "c8b13c" if i == 8 else "b9bdbd" if i in (4, 6) and name == "tungsten_rocket" else "6b7053"
                if i < 12 or abs(w) < fat:
                    dot(px, x, y, colour, 1.15 if w < 0 else 0.78 if w == fat else 1.0)
        for x, y in ((0, 11), (1, 11), (4, 15), (4, 14)):
            dot(px, x, y, "454936")
        out[name] = px
    import bpy
    for name, px in out.items():
        image = bpy.data.images.new(name, width=16, height=16, alpha=True)
        image.pixels.foreach_set(px[::-1].ravel())
        image.filepath_raw = str(ASSETS / "textures" / "item" / f"{name}.png")
        image.file_format = "PNG"
        image.save()


# --- Putting it together ---------------------------------------------------------------------------

def add(p: Part, other: Part, at: Matrix) -> None:
    p.faces += [([at @ v for v in pts], uvs) for pts, uvs in other.faces]


def rams_at(raised: float):
    """Where each ram's foot and head are, from the turntable's middle, and the turn that points +Y from one to the other."""
    r = math.radians(raised)
    y, z = RAM_HEAD
    head = (HINGE[1] + y * math.cos(r) + z * math.sin(r), HINGE[2] + z * math.cos(r) - y * math.sin(r))
    for side in (1, -1):
        a, b = Vector((side * RAM_X, *RAM_FOOT)), Vector((side * RAM_X, *head))
        yield a, b, Vector((0, 1, 0)).rotation_difference(b - a).to_matrix().to_4x4()


def wreck(s: Sheet) -> Part:
    """What a fire leaves, in one piece, on its rims."""
    p = body(s, "himars_wreck", burnt=True)
    on = Matrix.Translation(TURNTABLE) @ Matrix.Rotation(math.radians(-16), 4, "Y")
    add(p, turntable(s), on)
    add(p, cage(s), on @ Matrix.Translation(HINGE) @ Matrix.Rotation(math.radians(-11), 4, "X"))
    tube, rod = ram(s)
    for a, b, turn in rams_at(11):
        add(p, tube, on @ Matrix.Translation(a) @ turn)
        add(p, rod, on @ Matrix.Translation(b) @ turn)

    def sag(v: Vector) -> None:
        if v.z > 1.2 and v.y > 2.7:
            v.y -= 0.20 * max(0.0, 1.0 - abs(v.x + 0.2)) + 0.05
        elif v.z < 0.8 and v.y > 1.5:
            v.y += 0.05 * math.sin(v.z * 2.3 + v.x * 3)
    buckle(p, 142, sag)
    for i, z in enumerate(AXLES):
        for side in (1, -1):
            turn = Matrix.Rotation(0 if side > 0 else math.pi, 4, "Y") @ Matrix.Rotation(
                math.radians((6, -4, 3)[i] * side), 4, "Z")
            add(p, rim(s, "", TYRE), Matrix.Translation((side * TRACK, TYRE, z)) @ turn)
    return p


def windows() -> list[Part]:
    panes = {f"windscreen_{side}": [(x0, 2.17, 3.33), (x1, 2.17, 3.33), (x1, 2.71, 3.18), (x0, 2.71, 3.18)]
             for side, x0, x1 in (("right", -0.99, -0.11), ("left", 0.11, 0.99))}
    for side, x in (("right", -1.17), ("left", 1.17)):
        panes[f"window_{side}"] = [(x, 2.17, 1.99), (x, 2.17, 2.63), (x, 2.65, 2.63), (x, 2.65, 1.99)]
    return window_panes("himars", {name: [tuple(bend(Vector(q))) for q in pts] for name, pts in panes.items()})


def main() -> None:
    sheet, podded = paint(), pod_paint()
    burnt = burn(sheet)
    lorry, table, box = body(sheet), turntable(sheet), cage(sheet)
    tube, rod = ram(sheet)
    first, tip, hook, cable = crane(sheet)
    tyre, wheelless, wrecked = wheel(sheet, "himars_wheel", TYRE, 0.195), rim(sheet, "himars_rim", TYRE), wreck(burnt)
    steer = steering_wheel(sheet, "himars_steering")
    panels, levers = read_layout("himars")
    lined, cabin = inside([q for q in panels if q["id"] != "wheel"])
    pods = {m: (pod(podded, m), covers(podded, m)) for m in (False, True)}
    flying = rockets(podded)
    other = pod(podded, False, "tungsten_pod"), covers(podded, False)
    other[1].name = "tungsten_pod_cover"
    for part in [lorry, table, box, tube, rod, first, tip, hook, cable, tyre, wheelless, wrecked, steer,
                 cabin, *pods[False], *pods[True], *other, *flying] + windows():
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    if "preview" in sys.argv:
        new_scene()
    icons()
    image = sheet.save(ASSETS / "textures" / "entity" / "himars.png")
    finishes("himars", paint, swap={GREEN: 1.0, DARK: 0.72, LIGHT: 1.12, "464e38": 0.85}, patterned={"cage_side": (GREEN, 32), "cage_top": (GREEN, 32), "box_side": (GREEN, 40), "box_slope": (GREEN, 40), "box_top": (GREEN, 40), "box_end": (GREEN, 40), "boom": (LIGHT, 32)})
    scorched = burnt.save(ASSETS / "textures" / "entity" / "himars_wreck.png")
    pod_image = podded.save(ASSETS / "textures" / "entity" / "rocket_pod.png")
    lining = lined.save(ASSETS / "textures" / "entity" / "himars_inside.png")
    fitted, moving = export_moving()
    if "preview" not in sys.argv:
        return
    mat, pod_mat = material(image), material(pod_image)

    def show_pod(at: Matrix, missile: bool, gone=()) -> None:
        shell, lid = pods[missile]
        place(shell, pod_mat, at)
        for i, (x, y) in enumerate([(0, 0)] if missile else TUBES):
            if i not in gone:
                place(lid, pod_mat, at @ Matrix.Translation((x, y, POD[2])))

    def himars(at: Matrix, turned: float, raised: float, out: float = 0, down: float = 0, missile=False, gone=()) -> None:
        place(lorry, mat, at)
        for side in (1, -1):
            for z in AXLES:
                turn = Matrix.Identity(4) if side > 0 else Matrix.Rotation(math.pi, 4, "Y")
                place(tyre, mat, at @ Matrix.Translation((side * TRACK, TYRE, z)) @ turn)
        place(steer, mat, at @ Matrix.Translation(STEERING_HUB) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X"))
        on = at @ Matrix.Translation(TURNTABLE) @ Matrix.Rotation(math.radians(turned), 4, "Y")
        place(table, mat, on)
        for a, b, turn in rams_at(raised):
            place(tube, mat, on @ Matrix.Translation(a) @ turn)
            place(rod, mat, on @ Matrix.Translation(b) @ turn)
        tipped = on @ Matrix.Translation(HINGE) @ Matrix.Rotation(math.radians(-raised), 4, "X")
        place(box, mat, tipped)
        place(first, mat, tipped @ Matrix.Translation((0, 0, out / 2)))
        place(tip, mat, tipped @ Matrix.Translation((0, 0, out)))
        show_pod(tipped @ Matrix.Translation((0, -down, POD_Z + out)), missile, gone)
        place(hook, mat, tipped @ Matrix.Translation((0, POD[1] - down, POD_Z + out)))
        for x in (-0.22, 0.22):
            place(cable, mat, tipped @ Matrix.Translation((x, BOOM_Y, POD_Z + out)) @ Matrix.Diagonal(
                (1, BOOM_Y - POD[1] - 0.06 + down, 1, 1)))

    himars(Matrix.Identity(4), 0, 0)
    place(cabin, material(lining))
    small = material(fitted)
    for part, there in place_moving(moving, panels, levers, Matrix.Identity(4), Matrix.Identity(4)):
        place(part, small, there)
    himars(Matrix.Translation((9, 0, 0)), 35, 52, gone=(0, 1))
    himars(Matrix.Translation((19, 0, 0)), 90, 0, out=3.6, down=1.1, missile=True)
    place(wrecked, material(scorched), Matrix.Translation((-9, -0.17, 0)))
    for i, part in enumerate(flying):
        place(part, pod_mat, Matrix.Translation((-4.5 - i * 1.2, 0.4, 0)))
    show_pod(Matrix.Translation((4.2, 0.43, -4.5)), False)
    render("himars", [
        ((5.6, 2.8, 7.4), (0, 1.5, 0), 40), ((-5.6, 3.6, -7.0), (0, 1.5, 0), 40), ((15.4, 3.6, 7.6), (9, 2.2, -0.8), 38),
        ((3.8, 4.0, -7.6), (9, 2.0, -1.0), 38), ((27.0, 4.2, 4.6), (20.4, 1.4, -1.6), 36),
        ((0.62, 2.45, 2.32), (0.62, 2.2, 3.4), 18), ((0.0, 2.45, 2.19), (0.0, 2.0, 3.0), 20), ((-0.62, 2.45, 2.32), (-0.72, 2.0, 3.0), 18),
        ((0.62, 2.45, 2.32), (0.35, 1.7, 2.6), 18), ((0.62, 2.45, 2.32), (1.1, 1.95, 2.45), 18), ((0.0, 2.45, 2.19), (0.3, 2.2, 1.4), 16),
        ((-0.62, 2.45, 2.32), (0.5, 2.0, 2.2), 16), ((0.0, 2.3, 2.6), (-0.3, 2.8, 2.1), 16), ((0.62, 2.45, 2.32), (0.68, 1.5, 3.1), 18),
        ((-3.6, 3.4, 7.2), (-9, 1.3, 0), 40), ((-3.4, 1.8, -3.0), (-5.0, 0.4, 0), 40),
        ((8.6, 1.5, 0.2), (0, 1.5, 0), 36), ((0.3, 1.6, 8.4), (0, 1.6, 0), 46)])


main()
