"""
The Airbus A400M: a fat round fuselage under a high wing, four propellers, wheels in pods along its sides, a tail like a T and
a ramp under it. Faces +Z with +X its left, origin on the ground under the wing. Outside it is four fifths of its real size.
Numbers shared with the game are in Vehicles.A400M.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_a400m.py [-- preview]
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
import bpy  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from aircraft_kit import armchair, bars, beam, smooth_wheel, tube  # noqa: E402
from cockpit_kit import extinguisher, inside_sheet, lamp, moving_parts, note, panel_mesh, place_moving, read_layout  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import finishes, add, buckle, burn, Hide, Livery, one_colour, quad, rim, span, window_panes  # noqa: E402

GREY, DARK, STEEL = "747b7f", "5d6468", "3a3d3e"
SEED = 400
Y = 1000
LIVERY = Livery((-19.0, 18.0), (0.4, 11.8), 2.4, {"side": (0, 0), "top": (0, 380), "front": (1200, 0), "rear": (1200, 380), "belly": (0, 540, 1184, 154)}, 32)

# Shared with Vehicles.A400M
SPAN = 17.0
ENGINES, HUB_Y, HUB_Z, PROP = (5.6, 10.4), 4.95, 5.45, 2.13
NOSE_WHEEL, MAIN_WHEELS = (0, 0.45, 11.5), [(2.45, 0.55, 1.6 - 1.6 * i) for i in range(3)]
HINGE, LEANS, OPENS, RAMP_HALF, RAMP_LONG = (0, 1.10, -8.0), 61.4, 43.1, 1.70, 4.40

HALF, BELLY, SILL, ROOF = 2.25, 0.90, 3.75, 5.40
FRONT = 12.0  # as far forward as the fuselage keeps its full width
TAIL = HINGE[2] - RAMP_LONG * math.sin(math.radians(LEANS))  # as far back as the shut ramp reaches
TAIL_Y = 3.20
FLOOR, CEILING, WALL, BULKHEAD = 1.15, 4.45, 1.80, 9.30
DECK = 2.45  # the floor of the cockpit
STAIRS, STEPS, STEP_COUNT = 0.75, (9.40, 10.90), 6  # half the width of the way up to it, and where the steps are
PILOT, COPILOT = (0.70, 3.05, 13.30), (-0.70, 3.05, 13.30)
STICK = (1.30, 3.17, 13.62)
ROWS, ROW, BENCH_X, BENCH_Y = [7.8 - i * 0.68 for i in range(12)], 0.68, 1.50, 1.58
# The left half of the fuselage, bottom to top
ROUND = [(1.78, 0.90), (2.20, 1.32), (2.25, 2.10), (2.25, 3.75), (2.05, 4.40), (1.50, 5.10), (0.70, 5.40), (0.0, 5.40)]
# Below the windows: (z, half its width, bottom, top)
NOSE = [(17.6, 0.30, 2.35, 2.75), (17.2, 0.75, 2.00, 3.10), (16.4, 1.22, 1.65, 3.50), (15.5, 1.52, 1.38, SILL), (15.0, 1.68, 1.28, SILL), (13.3, 2.10, 1.02, SILL), (FRONT, HALF, BELLY, SILL)]
PANES = {
    "windscreen_left": [(1.55, 3.75, 15.08), (0.05, 3.75, 15.50), (0.05, 4.66, 14.45), (1.15, 4.62, 14.15)],
    "window_left": [(2.06, 3.75, 13.30), (1.62, 3.75, 15.00), (1.22, 4.62, 14.10), (1.72, 4.62, 13.30)]}
for left in list(PANES):
    PANES[left.replace("left", "right")] = [(-x, y, z) for x, y, z in (PANES[left][1], PANES[left][0], PANES[left][3], PANES[left][2])]


def paint() -> Sheet:
    s = Sheet(SEED, 2048)
    s.region("grey", 0, Y, 64, 64, GREY, 0.03)
    s.region("dark_drab", 64, Y, 64, 64, DARK, 0.04)
    s.region("chassis", 128, Y, 64, 32, STEEL, 0.05, 2).rows([8, 24], 0.75)
    s.region("rubber", 128, Y + 32, 24, 24, "1f2121", 0.06)
    s.region("bright", 152, Y + 32, 16, 32, "a9adab", 0.05).cols((3, 11), 0.8)
    s.region("dark", 168, Y + 32, 16, 16, "0b0b0a", 0)
    s.region("lamp", 192, Y, 16, 16, "8b8d86", 0).radial([(1.0, "5a5c58"), (0.82, "e9e4c8"), (0.4, "fffbe8")])
    s.region("tread", 192, Y + 32, 128, 24, "1f2121", 0.08).rows((6, 12, 18), 0.55)
    s.region("tyre", 320, Y, 48, 48, "1f2121", 0.05).radial([
        (1.0, "202122"), (0.93, "2b2c2d"), (0.66, "1a1b1b"), (0.58, "c4c6bd"), (0.46, "8d9088"), (0.18, STEEL)])
    s.region("rim", 368, Y, 40, 40, DARK, 0.05).radial([(1.0, "1b1c1c"), (0.92, "b4b7ae"), (0.6, "8d9088"), (0.24, STEEL)])
    blade = s.region("blade", 0, Y + 64, 128, 24, "26282a", 0.05, 1)
    blade.rect(118, 0, 6, 24, "c9c6b4").rect(0, 0, 118, 3, "55595b")
    floor = s.region("floor", 480, Y, 96, 96, "44473f", 0.04, 1)
    for y in range(3, 96, 8):
        for x in range(3 + (y // 8 % 2) * 5, 96, 10):
            floor.rect(x, y, 4, 1, "62655c")
    web = s.region("web", 672, Y, 28, 32, "5a4a34", 0.05, 1)
    for i in range(0, 28, 6):
        web.rect(i, 0, 1, 32, "3f3423").rect(0, i, 28, 1, "463a28")
    s.region("lining", 576, Y, 96, 64, "6a7072", 0.04).cols((0, 24, 48, 72), 0.72).rows((20, 44), 0.86)
    # A wing from its root to its tip and from its front edge to its back: spars, ribs, flaps and the dark strip that keeps ice off
    for name, colour in (("wing", GREY), ("under", "7d8488")):
        w = s.region(name, 700 if name == "wing" else 1200, Y, 480, 120, colour, 0.03)
        w.rect(0, 0, 480, 5, "44494c")
        for x in range(30, 480, 30):
            w.tint(x, 5, 1, 84, 0.80)
        w.tint(0, 34, 480, 1, 0.72).tint(0, 88, 480, 2, 0.55)
        for x in (150, 300, 372):
            w.tint(x, 90, 2, 30, 0.55)
        for x in range(8, 470, 24):
            w.tint(x, 60, 3, 3, 0.70)
    details(s)
    return s


def details(s: Sheet) -> None:
    LIVERY.paint(s, SEED, one_colour(np.random.default_rng(SEED), GREY))
    spot, outline = LIVERY.spot, LIVERY.outline
    px = 1 / LIVERY.texels
    for z in np.arange(-11.0, 13.0, 1.5):
        spot("side", z, 0.9, px, 4.4, 0.80)
        spot("top", z, -2.3, px, 4.6, 0.80)
    for y in (2.3, 4.1, 4.9):
        spot("side", -17.0, y, 30.0, px, 0.78)
    # The doors that soldiers jump from, the crew's door, small windows, the seam of the rudder
    outline("side", -6.6, 1.35, 1.1, 2.1, 0.45)
    outline("side", 8.25, 1.20, 0.9, 1.95, 0.45)
    spot("side", 8.95, 2.05, 0.12, 0.05, colour="161c1f")
    for z in (-6.2, 8.55, 6.4, 4.4):
        spot("side", z, 2.75, 0.30, 0.34, colour="161c1f")
    for i in range(7):
        spot("side", -18.6 + i * 0.03, 5.4 + i * 0.85, px, 0.85, 0.5)
    for y in (7.2, 9.1):
        spot("side", -18.7, y, 1.6, px, 0.6)
    outline("side", 2.2, 1.0, 1.4, 0.7)
    outline("side", -3.6, 1.0, 1.4, 0.7)
    outline("top", 5.0, -0.5, 1.0, 1.0)
    LIVERY.underside()


def hull_ring(z: float, half: float, low: float, high: float):
    """The left half of the fuselage at one place."""
    return [(x * half / HALF, low + (y - BELLY) * (high - low) / (ROOF - BELLY), z) for x, y in ROUND]


def section(half: float, low: float, high: float):
    """The left half of the nose at one place, bottom to top."""
    return [(half * 0.62, low), (half * 0.95, low + (high - low) * 0.22), (half, low + (high - low) * 0.55), (half, high)]


def foil(p: Part, a, b, up, over: str = "wing", under: str = "under", u=(0.0, 1.0)) -> None:
    """A wing with a round front from a to b: each is (its front edge, how deep it is, how thick)."""
    up = Vector(up).normalized()

    def row(front, chord, thick):
        front, back = Vector(front), Vector((0, 0, -1))
        return [front, front + back * chord * 0.06 + up * thick * 0.40, front + back * chord * 0.32 + up * thick * 0.60, front + back * chord,
                front + back * chord * 0.32 - up * thick * 0.40, front + back * chord * 0.06 - up * thick * 0.28]
    ra, rb = row(*a), row(*b)
    along = [0, 0.06, 0.32, 1, 0.32, 0.06]
    middle = (sum(ra, Vector()) + sum(rb, Vector())) / 12
    for i in range(6):
        j = (i + 1) % 6
        pts, uv = [ra[i], ra[j], rb[j], rb[i]], [(u[0], along[i]), (u[0], along[j]), (u[1], along[j]), (u[1], along[i])]
        way = up if i < 3 else -up
        if (pts[1] - pts[0]).cross(pts[2] - pts[0]).dot(way) < 0:
            pts, uv = pts[::-1], uv[::-1]
        p.face(pts, uv, over if i < 3 else under, Matrix.Identity(4))
    for r in (ra, rb):
        out = sum(r, Vector()) / 6 - middle
        quad(p, [r[0], r[1], r[2], r[5]], "grey", out)
        quad(p, [r[5], r[2], r[3], r[4]], "grey", out)


def body(s: Sheet, name: str = "a400m") -> Part:
    p = Part(name, s)
    hide = Hide(p, LIVERY)
    # The nose up to the windows
    for (z0, *a), (z1, *b) in zip(NOSE, NOSE[1:]):
        # The last one is the fuselage itself, or there would be a slit between the two
        ra, rb = section(*a), ROUND[:4] if z1 == FRONT else section(*b)
        for k in (1, -1):
            for i in range(3):
                (xa, ya), (xb, yb), (xc, yc), (xd, yd) = ra[i], ra[i + 1], rb[i + 1], rb[i]
                hide.quad([(k * xa, ya, z0), (k * xb, yb, z0), (k * xc, yc, z1), (k * xd, yd, z1)], (k, (-1.5, -0.6, 0)[i], 0.1))
        hide.quad([(ra[0][0], ra[0][1], z0), (-ra[0][0], ra[0][1], z0), (-rb[0][0], rb[0][1], z1), (rb[0][0], rb[0][1], z1)], (0, -1, 0.1))
        if z0 > 15.6:
            hide.quad([(ra[3][0], ra[3][1], z0), (-ra[3][0], ra[3][1], z0), (-rb[3][0], rb[3][1], z1), (rb[3][0], rb[3][1], z1)], (0, 1, 0.3))
    tip = section(*NOSE[0][1:])
    for (xa, ya), (xb, yb) in zip(tip, tip[1:]):
        hide.quad([(xa, ya, NOSE[0][0]), (-xa, ya, NOSE[0][0]), (-xb, yb, NOSE[0][0]), (xb, yb, NOSE[0][0])], (0, 0, 1))
    # The ledge under the glass, and the roof over the pilots
    back_row = [(x, y, FRONT) for x, y in ROUND[3:]]
    middle_row = [(2.06, SILL, 13.30), (1.72, 4.62, 13.30), (1.35, 4.95, 13.30), (0.65, 5.10, 13.30), (0.0, 5.10, 13.30)]
    front_row = [(1.20, 4.64, 14.12), (0.92, 4.74, 14.20), (0.45, 4.74, 14.36), (0.0, 4.72, 14.46)]
    for k in (1, -1):
        def m(q):
            return k * q[0], q[1], q[2]
        hide.quad([m((1.52, SILL, 15.5)), m((1.68, SILL, 15.0)), m((1.55, SILL, 15.08)), m((0.05, SILL, 15.5))], (0, 1, 0))
        hide.quad([m((1.68, SILL, 15.0)), m((2.10, SILL, 13.3)), m((2.06, SILL, 13.3)), m((1.62, SILL, 15.0))], (0, 1, 0))
        hide.quad([m((2.10, SILL, 13.3)), m((HALF, SILL, FRONT)), m((HALF - 0.05, SILL, FRONT)), m((2.06, SILL, 13.3))], (0, 1, 0))
        for i in range(4):
            a, b, c, d = back_row[i], back_row[i + 1], middle_row[i + 1], middle_row[i]
            hide.quad([m(a), m(b), m(c), m(d)], (k * max(0.05, a[0] - 0.7), (a[1] - 3.6), 0.3))
        for i in range(3):
            a, b, c, d = middle_row[i + 1], middle_row[i + 2], front_row[i + 1], front_row[i]
            hide.quad([m(a), m(b), m(c), m(d)], (k * 0.1, 1, 0.3))
        # From the edge of the roof to the glass, seen from outside and from inside
        def glass(x):
            t = (x - 0.05) / 1.10
            return x, 4.66 - 0.04 * t, 14.45 - 0.30 * t
        for upper, after in zip(front_row, front_row[1:]):
            strip = [m(upper), m(after), m(glass(after[0])), m(glass(upper[0]))]
            quad(p, strip, "dark_drab", (0, 0.4, 1))
            quad(p, [(x, y - 0.004, z - 0.012) for x, y, z in strip], "dark_drab", (0, -0.4, -1))
        quad(p, [m((1.62, SILL, 15.0)), m((1.55, SILL, 15.08)), m((1.15, 4.62, 14.15)), m((1.22, 4.62, 14.10))], "dark_drab", (k, 0.3, 0.6))
    quad(p, [(0.05, 4.66, 14.45), (-0.05, 4.66, 14.45), (-0.05, SILL, 15.5), (0.05, SILL, 15.5)], "dark_drab", (0, 0.4, 1))
    # The fuselage. Beside the ramp it is open below
    rings = [hull_ring(FRONT, HALF, BELLY, ROOF), hull_ring(HINGE[2], HALF, BELLY, ROOF), hull_ring(TAIL, 2.20, TAIL_Y, 5.38), hull_ring(-15.2, 1.35, 3.95, 5.30), hull_ring(-18.2, 0.42, 4.55, 5.15)]
    for n, (ra, rb) in enumerate(zip(rings, rings[1:])):
        for k in (1, -1):
            for i in range(len(ra) - 1):
                (xa, ya, za), (xb, yb, zb), (xc, yc, zc), (xd, yd, zd) = ra[i], ra[i + 1], rb[i + 1], rb[i]
                out = (k * (yb - ya + 1e-3), xa - xb, 0)
                hide.quad([(k * xa, ya, za), (k * xb, yb, zb), (k * xc, yc, zc), (k * xd, yd, zd)], out)
        if n != 1:
            (xa, ya, za), (xb, yb, zb) = ra[0], rb[0]
            hide.quad([(xa, ya, za), (-xa, ya, za), (-xb, yb, zb), (xb, yb, zb)], (0, -1, 0))
    end = rings[-1]
    for (xa, ya, za), (xb, yb, zb) in zip(end, end[1:-1]):
        hide.quad([(xa, ya, za), (-xa, ya, za), (-xb, yb, zb), (xb, yb, zb)], (0, 0, -1))
    # The hump that the wing goes through
    hump, sunk = [(2.03, 4.40), (2.00, 4.95), (1.70, 5.86)], [(1.90, 4.40), (1.42, 5.00), (0.80, 5.28)]
    hide.loft([[(-x, y, z) for x, y in row] + [(x, y, z) for x, y in reversed(row)] for z, row in ((5.2, sunk), (3.7, hump), (-1.6, hump), (-3.8, sunk))])
    # Beside the shut ramp
    for k in (1, -1):
        cheek = [(k * 1.80, BELLY + 0.02, HINGE[2]), (k * 1.62, BELLY + 0.02, HINGE[2]), (k * 1.62, TAIL_Y + 0.02, TAIL), (k * 1.76, TAIL_Y + 0.02, TAIL)]
        quad(p, cheek, "dark_drab", (0, -0.9, -0.5))
        quad(p, [(x, y + 0.01, z) for x, y, z in cheek], "dark_drab", (0, 0.9, 0.5))
    pods(p, hide)
    fin(p, hide)
    shell(p, 0.04, "lining")
    cockpit(p, 0.04, "lining")
    fittings(p)
    bars(p, PANES, 0.050)
    return p


def pods(p: Part, hide: Hide) -> None:
    """The long pods for the wheels, which taper at both ends."""
    profile = [(2.10, 0.50), (2.80, 0.52), (3.00, 0.85), (3.00, 1.65), (2.75, 2.05), (2.20, 2.25)]
    ends = [(5.6, 0.05), (4.1, 0.85), (2.9, 1.0), (-2.9, 1.0), (-4.4, 0.75), (-6.2, 0.05)]
    for k in (1, -1):
        for (za, ga), (zb, gb) in zip(ends, ends[1:]):
            for (xa, ya), (xb, yb) in zip(profile, profile[1:]):
                def q(x, y, z, g):
                    return k * (2.10 + (x - 2.10) * g), 1.30 + (y - 1.30) * (0.35 + 0.65 * g), z
                hide.quad([q(xa, ya, za, ga), q(xb, yb, za, ga), q(xb, yb, zb, gb), q(xa, ya, zb, gb)], (k * (yb - ya + 0.02), xa - xb, 0))
        # Their inner side, from the bottom up into the fuselage, and what shows of their ends
        inner = (1.85, 1.00)
        low = [(2.10 + (x - 2.10) * g, 1.30 + (y - 1.30) * (0.35 + 0.65 * g), z) for z, g in ends for x, y in profile[:1]]
        for (xa, ya, za), (xb, yb, zb) in zip(low, low[1:]):
            hide.quad([(k * inner[0], inner[1], za), (k * xa, ya, za), (k * xb, yb, zb), (k * inner[0], inner[1], zb)], (-k, -0.5, 0))
        for (z, g), way in ((ends[0], 1), (ends[-1], -1)):
            edge = [(k * (2.10 + (x - 2.10) * g), 1.30 + (y - 1.30) * (0.35 + 0.65 * g), z) for x, y in profile]
            hide.quad([(k * inner[0], inner[1], z), edge[0], edge[2], edge[-1]], (0, 0, way))
        # The bays that the wheels go into
        for x, r, z in MAIN_WHEELS:
            a, b = span(k, x - 0.24, x + 0.24)
            quad(p, [(a, 0.505, z - 0.60), (b, 0.505, z - 0.60), (b, 0.505, z + 0.60), (a, 0.505, z + 0.60)], "dark", (0, -1, 0))
            quad(p, [(a, 0.497, z - 0.60), (b, 0.497, z - 0.60), (b, 0.497, z + 0.60), (a, 0.497, z + 0.60)], "dark", (0, -1, 0))


def fin(p: Part, hide: Hide) -> None:
    hide.plate([(-12.6, 5.25), (-14.2, 6.1), (-16.5, 11.35), (-18.9, 11.35), (-18.2, 5.0), (-15.0, 5.0)][::-1], -0.15, 0.15)
    for k in (1, -1):
        foil(p, ((k * 0.10, 11.40, -16.1), 2.50, 0.26), ((k * 5.2, 11.40, -17.3), 1.25, 0.13), (0, 1, 0))
    tube(hide, 0, 11.40, [(-15.7, 0.02, 0.02), (-16.3, 0.20, 0.20), (-18.6, 0.20, 0.20), (-19.0, 0.04, 0.04)], 8)


def fittings(p: Part) -> None:
    for k in (1, -1):
        # Boxes for decoys, aerials, and the lamps beside the nose wheel
        a, b = span(k, 2.98, 3.03)
        p.box((a, 1.10, -4.0), (b, 1.50, -3.2), "dark_drab", "dark")
    # The flap over the hinge of the ramp
    p.box((-1.79, 1.06, HINGE[2] - 0.15), (1.79, FLOOR + 0.006, HINGE[2] + 0.06), "dark_drab", "dark_drab")
    # The lip that covers the slit below it
    quad(p, [(-1.79, BELLY, HINGE[2]), (1.79, BELLY, HINGE[2]), (1.79, BELLY + 0.045, HINGE[2] - 0.12), (-1.79, BELLY + 0.045, HINGE[2] - 0.12)], "grey", (0, -1, 0))
    for z in (8.6, 6.4, -3.9):
        p.box((-0.015, 5.38, z - 0.14), (0.015, 5.72, z + 0.10), "dark_drab", "dark_drab")
    # The probe for refuelling in flight, over the windscreen
    beam(p, (0.55, 4.86, 14.0), (0.55, 5.20, 14.9), 0.06, "grey")
    beam(p, (0.55, 5.20, 14.9), (0.55, 5.20, 17.1), 0.05, "grey")
    p.lathe([("bright", [(0.07, 17.05), (0.06, 17.3), (0.0, 17.34)])], frame((0.55, 5.20, 0), "z"), 8)


def wing(s: Sheet, name: str, k: int) -> Part:
    """One wing with its two engines, but without their propellers."""
    p = Part(name, s)
    hide = Hide(p, LIVERY)

    def at(x):
        t = (x - 1.6) / (SPAN - 1.6)
        return (k * x, 5.42 - 0.35 * t, 3.05 - 1.25 * t), 4.1 - 2.4 * t, 0.62 - 0.44 * t
    stops = [1.6, 5.6, 10.4, SPAN]
    for a, b in zip(stops, stops[1:]):
        foil(p, at(a), at(b), (0, 1, 0), u=((a - 1.6) / (SPAN - 1.6), (b - 1.6) / (SPAN - 1.6)))
    # The tip turns up a little
    (x, y, z), chord, thick = at(SPAN)
    foil(p, ((x, y, z), chord, thick), ((x + k * 0.35, y + 0.55, z - 0.75), 0.75, 0.05), (-k * 0.8, 0.6, 0), "grey", "grey")
    for x in ENGINES:
        p.lathe([("grey", [(0.0, HUB_Z - 0.30), (0.42, HUB_Z - 0.28), (0.52, HUB_Z - 0.55), (0.60, 4.0), (0.62, 2.6), (0.50, 0.9), (0.24, -0.6), (0.0, -0.9)][::-1])], frame((k * x, HUB_Y, 0), "z"), 12)
        # The intake below the spinner and the exhaust at the side
        p.box((k * x - 0.30, HUB_Y - 0.80, 3.4), (k * x + 0.30, HUB_Y - 0.42, HUB_Z - 0.42), "grey", "grey", 0.05)
        quad(p, [(k * x - 0.25, HUB_Y - 0.76, HUB_Z - 0.415), (k * x + 0.25, HUB_Y - 0.76, HUB_Z - 0.415), (k * x + 0.25, HUB_Y - 0.50, HUB_Z - 0.415), (k * x - 0.25, HUB_Y - 0.50, HUB_Z - 0.415)], "dark", (0, 0, 1))
        for side in (1, -1):
            p.lathe([("chassis", [(0.15, 0.0), (0.15, 0.16)]), ("dark", [(0.13, 0.16), (0.0, 0.10)])], frame((k * x + side * 0.55, HUB_Y + 0.12, 2.5), "x" if side > 0 else "-x"), 8)
    # Fairings that the flaps run out on
    for x in (3.6, 8.0, 12.6):
        (_, y, z), chord, thick = at(x)
        p.box((k * x - 0.07, y - thick * 0.4 - 0.16, z - chord - 0.35), (k * x + 0.07, y - thick * 0.3, z - chord * 0.5), "grey", "grey")
    return p


def propeller(s: Sheet) -> Part:
    """Eight blades bent like sabres, about their hub, turning about Z with the spinner in front."""
    p = Part("a400m_fan", s)
    p.lathe([("dark_drab", [(0.40, -0.26), (0.42, 0.0), (0.36, 0.28), (0.20, 0.52), (0.0, 0.62)])], frame((0, 0, 0), "z"), 12)
    for i in range(8):
        turn = Matrix.Rotation(math.radians(45 * i), 4, "Z")
        rows = []
        for r, half, twist, back in ((0.34, 0.10, 62, 0.0), (0.80, 0.19, 48, 0.04), (1.40, 0.19, 36, 0.0), (1.85, 0.14, 29, -0.12), (PROP, 0.05, 25, -0.28)):
            tilt = Matrix.Rotation(math.radians(twist), 4, "X")
            rows.append([Vector((r, back, 0)) + tilt @ Vector((0, e * half, 0)) for e in (-1, 1)] + [r / PROP])
        for (a, b, u), (c, d, w) in zip(rows, rows[1:]):
            for pts, uvs in (([a, b, d, c], [(u, 0), (u, 1), (w, 1), (w, 0)]), ([c, d, b, a], [(w, 0), (w, 1), (u, 1), (u, 0)])):
                p.face(pts, uvs, "blade", turn)
    return p


def ramp(s: Sheet) -> Part:
    """The door at the back, about its hinge, as it is while shut: the outside faces down and its floor up and forwards."""
    p = Part("a400m_ramp", s)
    at = Matrix.Rotation(math.radians(-LEANS), 4, "X")
    long, half = RAMP_LONG, RAMP_HALF
    # Thinner toward its end, so that shut it lies flush with the hull and the tail
    ends = [[at @ Vector((x, y, z)) for x, z in ((-half, -0.02), (half, -0.02), (half, low), (-half, low))] for y, low in ((0.0, -0.18), (long, -0.03))]
    for i in range(1, 4):
        j = (i + 1) % 4
        quad(p, [ends[0][i], ends[0][j], ends[1][j], ends[1][i]], "grey" if i == 2 else "dark_drab", at.to_3x3() @ Vector(((1, 0, 0), (0, 0, -1), (-1, 0, 0))[i - 1]))
    quad(p, ends[0], "dark_drab", at.to_3x3() @ Vector((0, -1, 0)))
    quad(p, ends[1], "dark_drab", at.to_3x3() @ Vector((0, 1, 0)))
    for i in range(4):
        a, b = long * i / 4, long * (i + 1) / 4
        p.face([(-half, a, 0.0), (half, a, 0.0), (half, b, 0.0), (-half, b, 0.0)], [(0, 1), (1, 1), (1, 0), (0, 0)], "floor", at)
    for k in (1, -1):
        x0, x1 = span(k, half - 0.05, half)
        p.box((x0, 0.02, -0.02), (x1, long, 0.04), "dark_drab", "dark_drab", at=at)
    for x in (1.1, 0.0, -1.1):
        p.box((x - 0.30, long - 0.14, -0.055), (x + 0.30, long - 0.04, -0.03), "chassis", "chassis", at=at)
    return p


def shell(p: Part, grow: float, lining: str) -> None:
    """The walls of the hold. Drawn twice: plain and a little further out with the hull, and in full with the lining."""
    x, floor, top, back, front = WALL + grow, FLOOR - grow, CEILING + grow, HINGE[2], BULKHEAD + grow
    cut = 0.55  # the corner between a wall and the ceiling
    n = 7
    for i in range(n):
        a, b = back + (front - back) * i / n, back + (front - back) * (i + 1) / n
        for k in (1, -1):
            quad(p, [(k * x, floor, a), (k * x, floor, b), (k * x, top - cut, b), (k * x, top - cut, a)], lining, (-k, 0, 0))
            quad(p, [(k * x, top - cut, a), (k * x, top - cut, b), (k * (x - cut), top, b), (k * (x - cut), top, a)], lining, (-k, -1, 0))
            quad(p, [(k * x, floor, a), (0, floor, a), (0, floor, b), (k * x, floor, b)], "floor", (0, 1, 0))
        quad(p, [(x - cut, top, a), (cut - x, top, a), (cut - x, top, b), (x - cut, top, b)], lining, (0, -1, 0))
    # The wall toward the cockpit
    quad(p, [(STAIRS + grow, CEILING - 0.05 + grow, front), (-STAIRS - grow, CEILING - 0.05 + grow, front), (-STAIRS - grow, top, front), (STAIRS + grow, top, front)], lining, (0, 0, -1))
    for k in (1, -1):
        side, head, deck = STAIRS + grow, CEILING - 0.05 + grow, DECK - grow
        quad(p, [(k * side, floor, front), (k * x, floor, front), (k * x, top - cut, front), (k * side, top - cut, front)], lining, (0, 0, -1))
        quad(p, [(k * side, top - cut, front), (k * x, top - cut, front), (k * (x - cut), top, front), (k * side, top, front)], lining, (0, 0, -1))
        # The way up to the cockpit
        rear = 11.4 - grow
        for a, b, low_a, low_b in ((front, STEPS[0], floor, floor), (STEPS[0], STEPS[1], floor, deck), (STEPS[1], rear, deck, deck)):
            sunk = 0.02 if low_a < low_b else 0  # under the steps
            quad(p, [(k * side, low_a - 0.03, a), (k * side, low_b - 0.03, b), (k * side, head, b), (k * side, head, a)], lining, (-k, 0, 0))
            quad(p, [(k * side, low_a - sunk, a), (0, low_a - sunk, a), (0, low_b - sunk, b), (k * side, low_b - sunk, b)], "floor", (0, 1, -0.2))
            quad(p, [(k * side, head, a), (0, head, a), (0, head, b), (k * side, head, b)], lining, (0, -1, 0))
        # Over the ramp the walls run in and the ceiling comes down a little toward the tail
        end, side, low = TAIL - grow, 1.73 + grow, TAIL_Y - 0.04
        quad(p, [(k * x, BELLY + 0.05, back), (k * x, top - cut, back), (k * side, 4.10, end), (k * side, low, end)], lining, (-k, 0, 0))
        quad(p, [(k * x, top - cut, back), (k * (x - cut), top, back), (k * 1.20, top - 0.05, end), (k * side, 4.10, end)], lining, (-k, -1, 0))
        quad(p, [(0, low, end), (k * side, low, end), (k * side, 4.10, end), (0, 4.10, end)], lining, (0, 0, 1))
        quad(p, [(0, 4.10, end), (k * side, 4.10, end), (k * 1.20, top - 0.05, end), (0, top - 0.05, end)], lining, (0, 0, 1))
    quad(p, [(x - cut, top, back), (cut - x, top, back), (-1.20, top - 0.05, TAIL - grow), (1.20, top - 0.05, TAIL - grow)], lining, (0, -1, 0))


def cockpit(p: Part, grow: float, lining: str) -> None:
    """The room of the pilots, up over the front of the hold."""
    # The plain one lies a little further out on every side, or the two would flicker
    rear, fore, sill = 11.4 - grow, 14.55 + grow, SILL - grow * 0.4
    rows = [[(1.95, DECK, rear), (2.08, SILL, rear), (1.92, 4.36, rear), (1.38, 4.98, rear), (0, 5.20, rear)],
            [(1.88, DECK, 13.3), (2.00, SILL, 13.3), (1.67, 4.58, 13.3), (1.30, 4.87, 13.3), (0, 5.00, 13.3)]]
    ahead = [(1.50, DECK, fore), (1.62, sill - 0.01, fore)]
    for k in (1, -1):
        def m(q):
            return k * (q[0] + (grow if q[0] else 0)), q[1] + (grow if q[1] > 4.7 else -grow if q[1] < 3 else 0), q[2]
        for i in range(4):
            quad(p, [m(rows[0][i]), m(rows[0][i + 1]), m(rows[1][i + 1]), m(rows[1][i])], lining, (-k * (1 if i < 3 else 0.1), -0.2 if i < 2 else -1, 0))
        quad(p, [m(rows[1][0]), m(rows[1][1]), m(ahead[1]), m(ahead[0])], lining, (-k, 0, 0))
        quad(p, [m(ahead[0]), m(ahead[1]), (0, sill - 0.01, fore), (0, DECK - grow, fore)], lining, (0, 0, -1))
        quad(p, [m(rows[1][2]), m(rows[1][3]), (k * 0.90, 4.660, 14.215), (k * 1.185, 4.625, 14.13)], lining, (-k, -1, 0))
        quad(p, [m(rows[1][3]), (0, 5.00 + grow, 13.3), (0, 4.670, 14.455), (k * 0.90, 4.660, 14.215)], lining, (0, -1, 0))
        # The back wall, the floor, and what is under the glass
        d, head = k * (STAIRS + grow), CEILING - 0.05 + grow
        quad(p, [m(rows[0][0]), m(rows[0][1]), (d, SILL - grow, rear), (d, DECK - grow, rear)], lining, (0, 0, 1))
        quad(p, [m(rows[0][1]), m(rows[0][2]), (d, 4.36 - grow, rear), (d, SILL - grow, rear)], lining, (0, 0, 1))
        quad(p, [m(rows[0][2]), m(rows[0][3]), (d, 4.98 + grow, rear), (d, 4.36 - grow, rear)], lining, (0, 0, 1))
        quad(p, [(d, head, rear), (0, head, rear), (0, 4.98 + grow, rear), (d, 4.98 + grow, rear)], lining, (0, 0, 1))
        quad(p, [m(rows[0][3]), (0, 4.98 + grow, rear), m(rows[0][4]), (k * 0.69, 5.09 + grow, rear)], lining, (0, 0, 1))
        quad(p, [m(rows[0][0]), (0, DECK - grow, rear), (0, DECK - grow, 13.3), m(rows[1][0])], "floor", (0, 1, 0))
        quad(p, [m(rows[1][0]), (0, DECK - grow, 13.3), (0, DECK - grow, fore), m(ahead[0])], "floor", (0, 1, 0))
        quad(p, [m(rows[1][1]), (k * 2.05, sill - 0.004, 13.3), (k * 1.60, sill - 0.004, 15.0), m(ahead[1])], lining, (0, 1, 0))
        quad(p, [(0, sill - 0.01, fore), (k * 1.62, sill - 0.01, fore), (k * 1.54, sill - 0.004, 15.06), (0, sill - 0.004, 15.48)], "rubber", (0, 1, 0))


def bench(s: Sheet) -> Part:
    """One seat along the left wall, about where somebody sits along it. It folds up for cargo."""
    p = Part("a400m_bench", s)
    y, half = BENCH_Y - 0.06, ROW / 2
    p.box((1.24, y - 0.02, 0.02 - half), (1.74, y, half - 0.02), "web", "web")
    p.box((1.735, y + 0.06, 0.03 - half), (1.75, y + 0.80, half - 0.03), "web", "web")
    for z in (-half + 0.01, half - 0.03):
        p.box((1.22, y - 0.03, z), (1.76, y - 0.005, z + 0.02), "bright", "bright")
    p.box((1.215, y - 0.035, -half), (1.245, y - 0.005, half), "bright", "bright")
    beam(p, (1.24, y - 0.03, 0), (1.40, FLOOR, 0), 0.012, "bright")
    for z in (-0.09, 0.06):
        p.box((1.725, y + 0.02, z), (1.736, y + 0.72, z + 0.03), "dark_drab", "dark_drab")
    return p


def stick(p: Part, at: Matrix) -> None:
    """A sidestick on its box, as Airbus has them."""
    p.lathe([("rubber", [(0.05, -0.02), (0.045, 0.03), (0.02, 0.05)]), ("rubber", [(0.018, 0.05), (0.024, 0.09), (0.020, 0.16), (0.028, 0.20), (0.0, 0.22)])], at, 8)


def inside(panels: list[dict]):
    s = inside_sheet(4000, panels, white="70767a", lining="8d9598", pale="4d5356", cloth="33383d",
                     notes=(("CARGO", "MAX 32 T"), ("RAMP", "STAND CLEAR"), ("CREW", "DOOR"), ("TIE DOWN", "LOADS")))
    p = Part("a400m_inside", s)
    shell(p, 0.0, "lining")
    cockpit(p, 0.0, "lining")
    back = HINGE[2]
    for z in np.arange(-7.2, 9.0, 1.36):
        for k in (1, -1):
            a, b = span(k, WALL - 0.05, WALL + 0.01)
            p.box((a, FLOOR, z - 0.04), (b, CEILING - 0.55, z + 0.04), "edge", "edge")
            beam(p, (k * (WALL - 0.02), CEILING - 0.56, z), (k * (WALL - 0.56), CEILING - 0.02, z), 0.035, "edge")
        p.box((-(WALL - 0.55), CEILING - 0.05, z - 0.04), (WALL - 0.55, CEILING + 0.01, z + 0.04), "edge", "edge")
    for k in (1, -1):
        for i, (x, region) in enumerate(((1.02, "hose"), (0.94, "cable"), (0.86, "hose"))):
            p.box((*[span(k, x, x + 0.045)[0]], CEILING - 0.10, back + 0.1), (span(k, x, x + 0.045)[1], CEILING - 0.055, BULKHEAD), region, region)
        # Rails that a load slides along, with the rollers beside them, and rings to tie it down to
        a, b = span(k, 1.14, 1.20)
        p.box((a, FLOOR, back + 0.05), (b, FLOOR + 0.035, BULKHEAD - 0.1), "chassis", "chassis")
        a, b = span(k, 0.52, 0.66)
        p.box((a, FLOOR, back + 0.05), (b, FLOOR + 0.012, BULKHEAD - 0.1), "chassis", "chassis")
        for z in np.arange(back + 0.4, BULKHEAD - 0.2, 0.8):
            p.lathe([("bright", [(0.035, 0.0), (0.03, 0.008), (0.0, 0.009)])], frame((k * 0.92, FLOOR, z), "y"), 8)
        for z in (7.0, 3.6, 0.2, -3.2, -6.6):
            lamp(p, (k * 0.45, CEILING, z), "-y", 0.08)
        # The cable that parachutes are hooked to
        beam(p, (k * 1.12, 3.72, back + 0.2), (k * 1.12, 3.72, BULKHEAD - 0.1), 0.008, "bright")
    note(p, 0, (-1.25, 3.10, BULKHEAD - 0.005), (-1, 0, 0), (0, 1, 0), 0.34)
    note(p, 1, (WALL - 0.01, 2.90, -7.55), (0, 0, 1), (0, 1, 0), 0.30)
    note(p, 1, (-WALL + 0.01, 2.90, -7.55), (0, 0, -1), (0, 1, 0), 0.30)
    extinguisher(p, (1.62, FLOOR, 8.95), 0.42)
    # The crew's door, in both walls: its frame, the door, its window and its lever
    for k in (1, -1):
        for lo, hi in (((1.15, 8.20), (3.20, 8.27)), ((1.15, 9.13), (3.20, 9.20)), ((3.13, 8.20), (3.20, 9.20))):
            a, b = span(k, WALL - 0.045, WALL + 0.01)
            p.box((a, lo[0], lo[1]), (b, hi[0], hi[1]), "edge", "edge")
        a, b = span(k, WALL - 0.02, WALL + 0.01)
        p.box((a, FLOOR, 8.27), (b, 3.13, 9.13), "pale", "pale")
        a, b = span(k, WALL - 0.07, WALL - 0.02)
        p.box((a, 2.05, 8.40), (b, 2.10, 8.72), "bright", "bright")
        note(p, 2, (k * (WALL - 0.026), 2.62, 8.70), (0, 0, k), (0, 1, 0), 0.34)
    # The steps up to the cockpit, a frame round the doorway and rails to hold on to
    rise, tread = (DECK - FLOOR) / STEP_COUNT, (STEPS[1] - STEPS[0]) / STEP_COUNT
    for i in range(STEP_COUNT):
        y, z = FLOOR + rise * (i + 1), STEPS[0] + tread * i
        p.box((-STAIRS, y - rise - 0.02, z), (STAIRS, y - 0.004, STEPS[1] + 0.01), "pale", "floor")
        p.box((-STAIRS + 0.01, y - 0.03, z - 0.012), (STAIRS - 0.01, y, z + 0.03), "bright", "bright")
    for k in (1, -1):
        a, b = span(k, STAIRS - 0.03, STAIRS + 0.05)
        p.box((a, FLOOR, BULKHEAD - 0.03), (b, CEILING - 0.08, BULKHEAD + 0.05), "edge", "edge")
        a, b = span(k, STAIRS - 0.03, STAIRS + 0.03)
        p.box((a, DECK, 11.36), (b, CEILING - 0.08, 11.43), "edge", "edge")
        beam(p, (k * (STAIRS - 0.06), FLOOR + 0.95, 9.38), (k * (STAIRS - 0.06), DECK + 0.95, 10.88), 0.02, "bright")
        beam(p, (k * (STAIRS - 0.06), DECK + 0.95, 10.88), (k * (STAIRS - 0.06), DECK + 0.95, 11.34), 0.02, "bright")
    p.box((-STAIRS - 0.05, CEILING - 0.08, BULKHEAD - 0.03), (STAIRS + 0.05, CEILING - 0.03, BULKHEAD + 0.05), "edge", "edge")
    p.box((-STAIRS - 0.03, CEILING - 0.08, 11.36), (STAIRS + 0.03, CEILING - 0.03, 11.43), "edge", "edge")
    lamp(p, (0, CEILING - 0.05, 10.2), "-y", 0.08)
    # Racks of equipment at the other side of that wall
    p.box((0.86, FLOOR, BULKHEAD - 0.30), (1.46, 2.35, BULKHEAD), "can", "fuses")
    # The cockpit
    armchair(p, *PILOT)
    armchair(p, *COPILOT)
    for k in (1, -1):
        p.box((k * 0.70 - 0.05, DECK, 13.19), (k * 0.70 + 0.05, 2.95, 13.38), "chassis", "chassis")
        a, b = span(k, 1.18, 1.48)
        p.box((a, DECK, 13.05), (b, 3.16, 13.85), "can", "can", 0.02)
        if k < 0:
            stick(p, Matrix.Translation((k * 1.30, 3.17, 13.62)))
    # Throttles and radios between the pilots, and switches over their heads
    p.box((-0.22, DECK, 13.00), (0.22, 3.10, 14.10), "can", "radio")
    p.box((-0.26, 3.10, 13.95), (0.26, 3.60, 14.28), "can", "can")
    quad(p, [(0.23, 3.14, 13.945), (-0.23, 3.14, 13.945), (-0.23, 3.56, 13.945), (0.23, 3.56, 13.945)], "radio", (0, 0, -1))
    p.box((-1.20, 3.615, 14.10), (1.20, 3.640, 14.50), "rubber", "rubber")
    p.box((-0.34, 4.66, 13.35), (0.34, 4.80, 14.00), "can", "can")
    quad(p, [(0.32, 4.655, 13.96), (-0.32, 4.655, 13.96), (-0.32, 4.655, 13.39), (0.32, 4.655, 13.39)], "fuses", (0, -1, 0))
    for panel in panels:
        panel_mesh(p, panel, 0.14)
        x, y, z = panel["at"]
        p.box((x - 0.24, DECK, z + 0.05), (x + 0.24, y - 0.15, z + 0.16), "pale", "edge")
    return s, p


def leg(s: Sheet, name: str, tall: float, half: float) -> Part:
    """The strut over a wheel, about the wheel's middle."""
    p = Part(name, s)
    p.lathe([("bright", [(0.045, 0.0), (0.045, tall * 0.5)]), ("chassis", [(0.075, tall * 0.5), (0.075, tall)])], frame((0, 0, 0), "y"), 8)
    p.box((-half, -0.05, -0.05), (half, 0.05, 0.05), "chassis", "chassis")
    return p


def wreck(s: Sheet) -> Part:
    """On its belly, broken behind the wing, with one wing down and the tail leaning."""
    burnt = burn(s)
    p = body(burnt, "a400m_wreck")
    add(p, ramp(burnt), Matrix.Translation(HINGE))
    p.faces += wing(burnt, "", 1).faces + [f for f in wing(burnt, "", -1).faces if min(v.x for v in f[0]) > -9.8]
    for x, start in ((5.6, 10), (-5.6, 30), (10.4, 20)):
        add(p, propeller(burnt), Matrix.Translation((x, HUB_Y, HUB_Z)) @ Matrix.Rotation(math.radians(start), 4, "Z"))

    def sag(v: Vector) -> None:
        if v.x > 2.6 and v.y > 2.6:
            v.y -= (v.x - 2.6) * 0.24
        if v.x < -2.6 and v.y > 2.6:
            v.y += (v.x + 2.6) * 0.12
        if v.z < -5:
            v.x += (-5 - v.z) * 0.09
            v.y -= (-5 - v.z) * 0.05
            if v.y > 5:
                v.x += (v.y - 5) * 0.22
        v.y = max(v.y - 0.85, 0.02)
    buckle(p, 400, sag)
    return p


def strap(s: Sheet) -> Part:
    """One block of the webbing that ties a vehicle down. The game stretches it."""
    p = Part("cargo_strap", s)
    p.box((-0.028, -0.007, 0.0), (0.028, 0.007, 1.0), "web", "web")
    p.box((-0.045, -0.02, 0.60), (0.045, 0.03, 0.70), "bright", "bright")
    return p


def main() -> None:
    entity, textures = ASSETS / "models" / "entity", ASSETS / "textures" / "entity"
    s = paint()
    hull, left, right, fan, door = body(s), wing(s, "a400m_wing_left", 1), wing(s, "a400m_wing_right", -1), propeller(s), ramp(s)
    tyre, bare = smooth_wheel(s, "a400m_wheel", MAIN_WHEELS[0][1], 0.17), rim(s, "a400m_rim", MAIN_WHEELS[0][1], 0.12)
    nose_leg, main_leg = leg(s, "a400m_leg_nose", 1.0, 0.22), leg(s, "a400m_leg_main", 0.7, 0.02)
    seat, yoke = bench(s), Part("a400m_steering", s)
    stick(yoke, Matrix.Identity(4))
    panels, levers = read_layout("a400m")
    lined, cabin = inside(panels)
    ruin = wreck(s)
    glass = window_panes("a400m", PANES)
    for part in [hull, left, right, fan, door, tyre, bare, nose_leg, main_leg, seat, yoke, cabin, ruin, strap(s), *glass]:
        part.export(entity / f"{part.name}.obj")
    s.save(textures / "a400m.png")
    finishes("a400m", paint, swap={}, patterned={"wing": (GREY, 28), "grey": (GREY, 20)}, broad=2.6)
    lined.save(textures / "a400m_inside.png")
    ruin.sheet.save(textures / "a400m_wreck.png")
    if "preview" not in sys.argv:
        return
    new_scene()
    paintwork = material(bpy.data.images.load(str(textures / "a400m.png")))
    place(cabin, material(bpy.data.images.load(str(textures / "a400m_inside.png"))))
    place(yoke, paintwork, Matrix.Translation(STICK))
    for z in ROWS:
        place(seat, paintwork, Matrix.Translation((0, 0, z)))
        place(seat, paintwork, Matrix.Translation((0, 0, z)) @ Matrix.Rotation(math.pi, 4, "Y"))
    _, movers = moving_parts()
    small_parts = material(bpy.data.images.load(str(textures / "cockpit.png")))
    for part, at in place_moving(movers, panels, levers, Matrix.Identity(4), Matrix.Identity(4)):
        place(part, small_parts, at)
    place(ruin, material(bpy.data.images.load(str(textures / "a400m_wreck.png"))), Matrix.Translation((60, 0, 0)))
    for part in (hull, left, right):
        place(part, paintwork)
    place(door, paintwork, Matrix.Translation(HINGE) @ Matrix.Rotation(math.radians(0 if "shut" in sys.argv else -OPENS), 4, "X"))
    for x in ENGINES:
        for k in (1, -1):
            place(fan, paintwork, Matrix.Translation((k * x, HUB_Y, HUB_Z)) @ Matrix.Rotation(math.radians(11), 4, "Z"))
    for (x, r, z), strut in [(NOSE_WHEEL, nose_leg)] + [(w, main_leg) for w in MAIN_WHEELS]:
        for k in (1, -1):
            place(tyre, paintwork, Matrix.Translation((k * (x or 0.24), r, z)) @ Matrix.Rotation(0 if k > 0 else math.pi, 4, "Y") @ Matrix.Scale(r / MAIN_WHEELS[0][1], 4))
            if x or k > 0:
                place(strut, paintwork, Matrix.Translation((k * x, r, z)))
    render("a400m", [((4.5, 1.2, 9.6), (2.0, 1.8, 13.0), 34), ((1.8, 6.6, 17.2), (0.4, 4.6, 14.2), 34), ((3.4, 6.2, 8.4), (1.8, 5.2, 3.6), 34), ((3.2, 6.6, -7.6), (1.8, 5.2, -2.6), 34),
                     ((2.9, 0.9, -12.6), (1.0, 2.6, -10.8), 34), ((2.6, 0.6, -9.2), (1.2, 1.6, -8.8), 34), ((-0.6, 2.77, 7.4), (1.8, 2.2, 8.7), 18), ((0.0, 2.77, 6.2), (0.0, 2.6, 9.4), 18), ((0.3, 3.4, 9.6), (0.0, 3.6, 12.0), 18), ((-0.5, 4.07, 12.5), (0.2, 3.4, 10.6), 18), ((0.9, 4.0, 11.7), (-0.3, 3.4, 13.2), 18), ((26, 9, 30), (0, 4, 0), 40), ((5, 2.2, -22), (0, 2.8, -8), 38), ((0, 2.77, -7.6), (0, 2.4, 6), 16), ((0, 2.77, 8.6), (0, 2.0, -8), 16),
                     ((0.70, 3.95, 13.42), (0.5, 3.75, 15), 16), ((0.70, 3.95, 13.42), (3, 3.7, 14.2), 16), ((0, 4.2, 14.2), (0, 3.2, 11.5), 16), ((86, 11, 28), (60, 2, 0), 40), ((0, 2.9, -20), (0, 2.6, -4), 40)])


main()
