"""
The CH-47F Chinook: a long square cabin with a ramp at its tail, a rotor at each end, engines on its shoulders and bulging
fuel tanks along both sides. Faces +Z with +X its left, origin on the ground halfway between the rotors. Numbers shared with
the game are in Vehicles.CHINOOK.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_chinook.py [-- preview]
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
import bpy  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from aircraft_kit import armchair, bars, beam, smooth_wheel, tube  # noqa: E402
from cockpit_kit import cable, extinguisher, handle, inside_sheet, lamp, moving_parts, note, panel_mesh, place_moving, read_layout  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import finishes, FLAT, Hide, Livery, add, buckle, burn, one_colour, quad, rim, span, window_panes  # noqa: E402

DRAB, DARK, STEEL = "4a4e3d", "3a3d31", "3a3d3e"
SEED = 4747
Y = 440
LIVERY = Livery((-8.1, 8.1), (0.2, 5.5), 2.0, {"side": (0, 0), "top": (0, 214), "front": (652, 0), "rear": (652, 214)})

# Shared with Vehicles.CHINOOK
FRONT_HUB, REAR_HUB, RADIUS = (0, 4.60, 5.92), (0, 5.55, -5.93), 9.14
WHEELS = [(1.55, 0.42, 2.10), (1.55, 0.36, -4.40)]
WELL = (1.72, 0.92, 1.60, 2.60)  # what the front wheels go up into: its outer side, its top, its back and front
HINGE, LEANS, OPENS, RAMP_HALF, RAMP_LONG = (0, 0.73, -4.72), 54.0, 50.4, 1.02, 2.94
GUNS = [((1.40, 1.62, 4.12), 90), ((-1.40, 1.62, 4.12), -90), ((0.62, 1.55, -4.55), 180)]
MUZZLE = 0.86
PILOT, COPILOT = (-0.56, 1.30, 5.80), (0.56, 1.30, 5.80)
STICK = (-0.56, 1.00, 6.30)
ROWS, ROW = [3.05 - i * 0.68 for i in range(10)], 0.68
BENCH_X, BENCH_Y = 0.90, 1.14

HALF, BELLY, SILL, SHOULDER, ROOF, ROOF_HALF = 1.35, 0.45, 1.80, 2.53, 2.95, 1.00
NOSE_BACK = 5.30  # where the cabin begins
TAIL = -7.10  # as far back as the ramp reaches while shut
FLOOR, CEILING, WALL = 0.75, 2.72, 1.14
EDGE = 1.04  # the opening for the ramp, half its width
LINED = TAIL - 0.05  # where the lining ends, clear of the edge of the shut ramp
DOOR = (3.66, 4.58, 1.45, 2.45)  # on both sides: the door on the right and a wide window on the left, each with a gun
PORTS = [(2.55 - i * 1.95 - 0.20, 2.55 - i * 1.95 + 0.20, 1.92, 2.32) for i in range(4)]

# The nose below the windows: (z, half its width, bottom, top)
NOSE = [(7.94, 0.30, 1.08, 1.36), (7.84, 0.56, 0.84, 1.58), (7.64, 0.80, 0.66, 1.73), (7.38, 0.97, 0.56, SILL), (6.60, 1.14, 0.49, SILL), (NOSE_BACK, HALF, BELLY, SILL)]
PANES = {
    "windscreen_left": [(0.80, 1.80, 7.10), (0.05, 1.80, 7.38), (0.05, 2.56, 6.74), (0.74, 2.54, 6.55)],
    "window_left": [(1.23, 1.80, 5.52), (0.87, 1.80, 7.00), (0.80, 2.50, 6.55), (1.12, 2.50, 5.52)]}
for left in list(PANES):
    PANES[left.replace("left", "right")] = [(-x, y, z) for x, y, z in (PANES[left][1], PANES[left][0], PANES[left][3], PANES[left][2])]


# --- Paint --------------------------------------------------------------------------------------

def paint() -> Sheet:
    s = Sheet(SEED, 1024)
    s.region("drab", 0, Y, 64, 64, DRAB, 0.03)
    s.region("dark_drab", 64, Y, 64, 64, DARK, 0.04)
    s.region("chassis", 128, Y, 64, 32, STEEL, 0.05, 2).rows([8, 24], 0.75)
    s.region("rubber", 128, Y + 32, 24, 24, "1f2121", 0.06)
    s.region("bright", 152, Y + 32, 16, 32, "a9adab", 0.05).cols((3, 11), 0.8)
    s.region("brass", 184, Y + 32, 8, 8, "b08a3c", 0.06)
    s.region("dark", 168, Y + 32, 16, 16, "0b0b0a", 0)
    s.region("lamp", 192, Y, 16, 16, "8b8d86", 0).radial([(1.0, "5a5c58"), (0.82, "e9e4c8"), (0.4, "fffbe8")])
    s.region("glass", 208, Y, 32, 32, "1c2529", 0.03).rect(4, 4, 10, 5, "35474f").rect(6, 11, 4, 3, "2a383e")
    s.region("tread", 192, Y + 32, 128, 24, "1f2121", 0.08).rows((6, 12, 18), 0.55)
    s.region("tyre", 320, Y, 48, 48, "1f2121", 0.05).radial([
        (1.0, "202122"), (0.93, "2b2c2d"), (0.66, "1a1b1b"), (0.58, "c4c6bd"), (0.46, "8d9088"), (0.18, STEEL)])
    s.region("rim", 368, Y, 40, 40, DARK, 0.05).radial([(1.0, "1b1c1c"), (0.92, "b4b7ae"), (0.6, "8d9088"), (0.24, STEEL)])
    blade = s.region("blade", 0, Y + 64, 320, 20, "2a2c29", 0.05, 1)
    blade.rect(0, 0, 320, 3, "6b6d64").rect(306, 0, 8, 20, "b99a34")
    for x in range(30, 300, 30):
        blade.tint(x, 3, 1, 17, 0.75)
    # The screens over the intakes, which keep out sand
    mesh = s.region("intake", 408, Y, 40, 40, "2e312a", 0.03)
    for i in range(0, 40, 4):
        mesh.rect(i, 0, 1, 40, "171916").rect(0, i, 40, 1, "171916")
    grille = s.region("grille", 448, Y, 32, 32, "161815", 0)
    for y in range(1, 32, 4):
        grille.rect(0, y, 32, 2, "343a2b")
    floor = s.region("floor", 480, Y, 96, 96, "44473f", 0.04, 1)
    for y in range(3, 96, 8):
        for x in range(3 + (y // 8 % 2) * 5, 96, 10):
            floor.rect(x, y, 4, 1, "62655c")
    # A plain lining, which can still be seen when the real one is too far away to be drawn
    s.region("lining", 576, Y, 96, 64, "4d5349", 0.04).cols((0, 24, 48, 72), 0.72).rows((20, 44), 0.86)
    web = s.region("web", 672, Y, 32, 32, "8a3a28", 0.05, 1)
    for i in range(0, 32, 6):
        web.rect(i, 0, 1, 32, "5c241a").rect(0, i, 32, 1, "6b2c1f")
    details(s)
    return s


def details(s: Sheet) -> None:
    LIVERY.paint(s, SEED, one_colour(np.random.default_rng(SEED), DRAB))
    spot, outline = LIVERY.spot, LIVERY.outline
    px = 1 / LIVERY.texels
    # Side: the frames of the cabin, long seams, rivets along them, the lower half of the door, steps, exhaust stains
    for z in (6.4, 5.3, 4.72, 3.52, 2.0, 0.05, -1.9, -3.9, -4.75, -5.9, -7.05):
        spot("side", z, 0.45, px, 2.5, 0.72)
        spot("side", z + px, 0.45, px, 2.5, 1.12)
    for y in (1.46, 2.50):
        spot("side", -7.0, y, 12.3, px, 0.74)
        for z in np.arange(-6.95, 5.2, 0.2):
            spot("side", z, y + 0.06, px, px, 0.55)
    outline("side", 3.60, 0.62, 1.04, 0.80)
    spot("side", 3.72, 0.98, 0.14, 0.05, colour="16181a")
    for z in (5.75, 6.05):
        spot("side", z, 1.10, 0.18, 0.07, colour="16181a")
    for z, w in ((-3.6, 1.1), (-2.3, 1.1), (-1.0, 1.1), (0.3, 1.1), (1.6, 0.0)):
        if w:
            outline("side", z, 0.68, w, 0.42)
            for k in (0.1, w - 0.14):
                spot("side", z + k, 1.02, 0.05, 0.03, colour="1e1f1d")
    spot("side", 0.62, 1.16, 0.14, 0.14, colour="1a1b1a")
    spot("side", 0.65, 1.19, 0.08, 0.08, colour="8d9088")
    # The tall fin behind: its doors, louvres and the soot of the engines
    outline("side", -7.2, 3.55, 0.9, 1.2)
    outline("side", -6.2, 4.30, 0.8, 0.62)
    outline("side", -5.3, 4.10, 0.6, 0.8)
    for i in range(6):
        spot("side", -7.05, 3.70 + i * 0.09, 0.55, 0.04, 0.6)
    for i in range(16):
        spot("side", -6.5 - i * 0.09, 3.05, 0.09, 0.62, 1 - 0.42 * (1 - i / 16))
    outline("side", 5.25, 3.20, 0.55, 0.75)
    outline("side", 5.95, 3.30, 0.5, 0.6)
    for i in range(4):
        spot("side", 6.05, 3.38 + i * 0.09, 0.3, 0.04, 0.6)
    # Top: walkways, hatches in the long cover over the shaft between the rotors
    for z in np.arange(-3.0, 4.6, 0.95):
        spot("top", z, -0.36, px, 0.72, 0.62)
        for x in (-0.30, 0.24):
            spot("top", z + 0.4, x, 0.06, 0.06, 0.55)
    for x in (0.55, -0.95):
        spot("top", -3.6, x, 8.0, 0.40, 0.88)
    for x in (0.42, -0.42 - px):
        spot("top", -7.0, x, 12.2, px, 0.66)
    outline("top", 1.0, 0.52, 0.6, 0.4)
    outline("top", -2.2, -0.92, 0.6, 0.4)
    for x in (1.05, -1.05 - px):
        spot("top", -7.0, x, 12.2, px, 0.62)
    outline("front", -0.42, 0.80, 0.84, 0.46)
    for x in (-1.2, 1.2 - px):
        spot("rear", x, 2.5, px, 0.5, 0.7)


# --- The outside --------------------------------------------------------------------------------

def section(half: float, low: float, high: float):
    """The left half of the nose at one place, bottom to top."""
    return [(half * 0.80, low), (half, low + (high - low) * 0.28), (half, high)]


def side_wall(put, z0: float, z1: float, y0: float, y1: float, holes) -> None:
    """A flat wall with openings, as rectangles given to ``put(za, zb, ya, yb)``."""
    edges = sorted({z0, z1, *(q for h in holes for q in h[:2])})
    for a, b in zip(edges, edges[1:]):
        hole = next((h for h in holes if h[0] <= a and h[1] >= b), None)
        for low, high in ((y0, y1),) if hole is None else ((y0, hole[2]), (hole[3], y1)):
            put(a, b, low, high)


def tower(hide: Hide, levels, bare: bool = False) -> None:
    """A pylon of eight sides through levels of (y, half width, back, front)."""
    def ring(y, half, back, front):
        c, nose, end = half * 0.62, min(half * 1.1, 0.7), min(half * 0.7, 0.4)
        left = [(c * 0.7, front), (half, front - nose), (half, back + end), (c * 0.6, back)]
        return [Vector((x, y, z)) for x, z in left] + [Vector((-x, y, z)) for x, z in reversed(left)]
    for a, b in zip(levels, levels[1:]):
        ra, rb = ring(*a), ring(*b)
        middle = sum(ra, Vector()) / 8
        for i in range(8):
            j = (i + 1) % 8
            out = (ra[i] + ra[j]) / 2 - middle
            hide.quad([ra[i], ra[j], rb[j], rb[i]], (out.x, 0, out.z))
    if not bare:
        top = ring(*levels[-1])
        for i in range(3):
            hide.quad([top[i], top[i + 1], top[6 - i], top[7 - i]], (0, 1, 0))


def body(s: Sheet, name: str = "chinook", burnt: bool = False) -> Part:
    p = Part(name, s)
    hide = Hide(p, LIVERY)
    # The nose, up to the windows
    for (z0, *a), (z1, *b) in zip(NOSE, NOSE[1:]):
        ra, rb = section(*a), section(*b)
        for k in (1, -1):
            for i in range(2):
                (xa, ya), (xb, yb), (xc, yc), (xd, yd) = ra[i], ra[i + 1], rb[i + 1], rb[i]
                hide.quad([(k * xa, ya, z0), (k * xb, yb, z0), (k * xc, yc, z1), (k * xd, yd, z1)], (k, -0.6 if i == 0 else 0, 0.1))
        hide.quad([(ra[0][0], ra[0][1], z0), (-ra[0][0], ra[0][1], z0), (-rb[0][0], rb[0][1], z1), (rb[0][0], rb[0][1], z1)], (0, -1, 0.1))
        if z0 > 7.4:
            hide.quad([(ra[2][0], ra[2][1], z0), (-ra[2][0], ra[2][1], z0), (-rb[2][0], rb[2][1], z1), (rb[2][0], rb[2][1], z1)], (0, 1, 0.3))
    tip = section(*NOSE[0][1:])
    for (xa, ya), (xb, yb) in zip(tip, tip[1:]):
        hide.quad([(xa, ya, NOSE[0][0]), (-xa, ya, NOSE[0][0]), (-xb, yb, NOSE[0][0]), (xb, yb, NOSE[0][0])], (0, 0, 1))
    # From the sill to the glass, and the roof over the pilots
    hide.quad([(0.97, SILL, 7.38), (-0.97, SILL, 7.38), (-0.87, SILL, 7.00), (0.87, SILL, 7.00)], (0, 1, 0))
    for k in (1, -1):
        hide.quad([(k * 0.97, SILL, 7.38), (k * 1.14, SILL, 6.60), (k * 0.97, SILL, 6.60), (k * 0.87, SILL, 7.00)], (0, 1, 0))
        hide.quad([(k * 1.14, SILL, 6.60), (k * HALF, SILL, NOSE_BACK), (k * 1.23, SILL, NOSE_BACK), (k * 0.97, SILL, 6.60)], (0, 1, 0))
        hide.quad([(k * HALF, SILL, NOSE_BACK), (k * HALF, SHOULDER, NOSE_BACK), (k * 1.12, 2.50, 5.52), (k * 1.23, SILL, 5.52)], (k, 0, 0.3))
        hide.quad([(k * HALF, SHOULDER, NOSE_BACK), (k * ROOF_HALF, ROOF, NOSE_BACK), (k * 0.84, 2.84, 5.52), (k * 1.12, 2.50, 5.52)], (k, 0.8, 0.2))
        hide.quad([(k * 1.12, 2.50, 5.52), (k * 0.84, 2.84, 5.52), (k * 0.62, 2.62, 6.55), (k * 0.80, 2.50, 6.55)], (k, 0.8, 0.1))
        quad(p, [(k * 0.80, 2.50, 6.55), (k * 0.62, 2.62, 6.55), (0, 2.64, 6.70), (k * 0.05, 2.56, 6.74)], "dark_drab", (0, 0.5, 1))
        # What closes the edge of the lining round the glass, above and behind it
        quad(p, [(k * 0.77, 2.47, 6.52), (0, 2.47, 6.52), (0, 2.57, 6.75), (k * 0.80, 2.545, 6.56)], "dark_drab", (0, -1, 0))
        quad(p, [(k * 1.09, 2.46, 5.54), (k * 0.77, 2.47, 6.52), (k * 0.81, 2.505, 6.56), (k * 1.13, 2.505, 5.51)], "dark_drab", (-k * 0.3, -1, 0))
        quad(p, [(k * 1.19, SILL, 5.54), (k * 1.09, 2.46, 5.54), (k * 1.13, 2.505, 5.52), (k * 1.24, SILL, 5.52)], "dark_drab", (0, 0, 1))
        # The posts between the panes, from outside and from inside
        post = [Vector(q) for q in ((k * 0.80, 2.50, 6.55), (k * 0.74, 2.54, 6.55), (k * 0.80, SILL, 7.10), (k * 0.87, SILL, 7.00))]
        quad(p, post, "dark_drab", (k, 0.2, 0.5))
        quad(p, [q - Vector((k * 0.010, 0, 0.012)) for q in post], "dark_drab", (-k, -0.2, -0.5))
    hide.quad([(ROOF_HALF, ROOF, NOSE_BACK), (-ROOF_HALF, ROOF, NOSE_BACK), (-0.84, 2.84, 5.52), (0.84, 2.84, 5.52)], (0, 1, 0))
    hide.quad([(0.84, 2.84, 5.52), (-0.84, 2.84, 5.52), (-0.62, 2.62, 6.55), (0.62, 2.62, 6.55)], (0, 1, 0))
    quad(p, [(0.05, 2.56, 6.74), (-0.05, 2.56, 6.74), (-0.05, SILL, 7.38), (0.05, SILL, 7.38)], "dark_drab", (0, 0.4, 1))
    quad(p, [(0.05, 2.56, 6.725), (-0.05, 2.56, 6.725), (-0.05, SILL, 7.365), (0.05, SILL, 7.365)], "dark_drab", (0, -0.4, -1))
    # The end of the floor, over which the ramp hangs
    quad(p, [(EDGE, BELLY, HINGE[2] + 0.004), (-EDGE, BELLY, HINGE[2] + 0.004), (-EDGE, FLOOR - 0.04, HINGE[2] + 0.004), (EDGE, FLOOR - 0.04, HINGE[2] + 0.004)], "dark_drab", (0, 0, -1))
    # The cabin
    low = [(HALF * 0.80, BELLY), (HALF, BELLY + (SILL - BELLY) * 0.28)]
    back = HINGE[2]
    hide.quad([(low[0][0], BELLY, NOSE_BACK), (-low[0][0], BELLY, NOSE_BACK), (-low[0][0], BELLY, back), (low[0][0], BELLY, back)], (0, -1, 0))
    for k in (1, -1):
        hide.quad([(k * low[0][0], BELLY, NOSE_BACK), (k * HALF, low[1][1], NOSE_BACK), (k * HALF, low[1][1], back), (k * low[0][0], BELLY, back)], (k, -0.7, 0))
        side_wall(lambda a, b, c, d: hide.quad([(k * HALF, c, a), (k * HALF, c, b), (k * HALF, d, b), (k * HALF, d, a)], (k, 0, 0)),
                  back, NOSE_BACK, low[1][1], SHOULDER, [DOOR, *PORTS])
        for a, b, half_a, half_b in ((NOSE_BACK, back, 1, 1), (back, TAIL, 1, 0.88)):
            hide.quad([(k * HALF * half_a, SHOULDER, a), (k * ROOF_HALF * half_a, ROOF, a), (k * ROOF_HALF * half_b, ROOF, b), (k * HALF * half_b, SHOULDER, b)], (k, 1, 0))
        # Beside the ramp, up to the tail
        hide.quad([(k * HALF, low[1][1], back), (k * HALF, SHOULDER, back), (k * HALF * 0.88, SHOULDER, TAIL), (k * HALF * 0.88, 2.36, TAIL)], (k, 0, 0))
        hide.quad([(k * low[0][0], BELLY, back), (k * HALF, low[1][1], back), (k * HALF * 0.88, 2.36, TAIL)], (k * 0.4, -1, -0.6))
        hide.quad([(k * EDGE, BELLY, back), (k * low[0][0], BELLY, back), (k * HALF * 0.88, 2.36, TAIL), (k * EDGE, 2.36, TAIL)], (0, -1, -0.6))
        end = -7.92
        hide.quad([(k * HALF * 0.88, 2.36, TAIL), (k * HALF * 0.88, SHOULDER, TAIL), (k * 0.86, SHOULDER, end), (k * 0.86, 2.46, end)], (k, 0, -0.3))
        hide.quad([(k * HALF * 0.88, SHOULDER, TAIL), (k * ROOF_HALF * 0.88, ROOF, TAIL), (k * 0.62, 2.88, end), (k * 0.86, SHOULDER, end)], (k, 1, -0.3))
        rounded(p, hide, k)
    # The windows are round, or as near as eight sides get
    for k in (1, -1):
        for za, zb, ya, yb in PORTS:
            for z, dz in ((za, 0.11), (zb, -0.11)):
                for y, dy in ((ya, 0.11), (yb, -0.11)):
                    x = k * HALF
                    hide.quad([(x, y, z), (x, y + dy, z), (x, y, z + dz)], (k, 0, 0))
                    x = k * (HALF - 0.004)
                    quad(p, [(x, y, z), (x, y + dy, z), (x, y, z + dz), (x, y, z)], "dark_drab", (-k, 0, 0))
    hide.quad([(ROOF_HALF, ROOF, NOSE_BACK), (-ROOF_HALF, ROOF, NOSE_BACK), (-ROOF_HALF, ROOF, back), (ROOF_HALF, ROOF, back)], (0, 1, 0))
    hide.quad([(ROOF_HALF, ROOF, back), (-ROOF_HALF, ROOF, back), (-0.88 * ROOF_HALF, ROOF, TAIL), (0.88 * ROOF_HALF, ROOF, TAIL)], (0, 1, 0))
    hide.quad([(0.88 * ROOF_HALF, ROOF, TAIL), (-0.88 * ROOF_HALF, ROOF, TAIL), (-0.62, 2.88, -7.92), (0.62, 2.88, -7.92)], (0, 1, 0))
    hide.quad([(HALF * 0.88, 2.36, TAIL), (-HALF * 0.88, 2.36, TAIL), (-0.86, 2.46, -7.92), (0.86, 2.46, -7.92)], (0, -1, 0))
    hide.quad([(0.86, 2.46, -7.92), (-0.86, 2.46, -7.92), (-0.86, SHOULDER, -7.92), (0.86, SHOULDER, -7.92)], (0, 0, -1))
    hide.quad([(0.86, SHOULDER, -7.92), (-0.86, SHOULDER, -7.92), (-0.62, 2.88, -7.92), (0.62, 2.88, -7.92)], (0, 0, -1))
    # The long cover over the shaft between the rotors, and the two pylons
    hide.box((-0.34, 2.90, -3.4), (0.34, 3.14, 4.7), "-y")
    tower(hide, [(2.60, 0.70, 4.30, 6.64), (3.20, 0.58, 4.55, 6.74), (4.12, 0.46, 5.00, 6.66), (4.34, 0.34, 5.25, 6.46)])
    tower(hide, [(2.85, 0.74, -7.86, -2.70), (3.50, 0.50, -7.92, -3.75), (4.70, 0.40, -7.86, -4.65), (5.12, 0.34, -7.60, -4.90), (5.26, 0.24, -7.10, -5.15)])
    engines(p, hide, burnt)
    fittings(p, burnt)
    tub(p)
    return p


def skin(y: float) -> float:
    """How far out the cabin's own side is at a height."""
    knee = BELLY + (SILL - BELLY) * 0.28
    return HALF if y >= knee else HALF * (0.80 + 0.20 * (y - BELLY) / (knee - BELLY))


def rounded(p: Part, hide: Hide, k: int) -> None:
    """The fuel tanks along one side. At both ends they run into the side of the cabin, before the rear wheel at the back."""
    profile = [(1.08, 0.47), (WELL[0], 0.52), (1.88, 0.74), (1.88, 1.16), (1.72, 1.32), (1.32, 1.42)]
    outs = [(0, -1, 0), (k * 0.8, -1, 0), (k, 0, 0), (k, 0.8, 0), (k * 0.4, 1, 0)]
    _, _, za, zb = WELL
    ends = [(3.75, 0.0), (3.45, 0.62), (3.05, 1.0), (zb, 1.0), (za, 1.0), (-3.30, 1.0), (-3.68, 0.62), (-3.96, 0.0)]
    for (z0, g0), (z1, g1) in zip(ends, ends[1:]):
        for i, ((xa, ya), (xb, yb)) in enumerate(zip(profile, profile[1:])):
            if i == 0 and z0 == zb:
                continue  # the front wheel goes up in here

            def at(x, y, z, g):
                inner = skin(y) - 0.03
                return k * (inner + (x - inner) * g), y, z
            hide.quad([at(xa, ya, z0, g0), at(xb, yb, z0, g0), at(xb, yb, z1, g1), at(xa, ya, z1, g1)], outs[i])
    x, top, za, zb = WELL
    inner = 1.06
    quad(p, [(k * inner, top, za), (k * x, top, za), (k * x, top, zb), (k * inner, top, zb)], "dark", (0, -1, 0))
    quad(p, [(k * x, 0.52, za), (k * x, 0.52, zb), (k * x, top, zb), (k * x, top, za)], "dark_drab", (-k, 0, 0))
    for z, out in ((za, 1), (zb, -1)):
        quad(p, [(k * inner, 0.47, z), (k * x, 0.52, z), (k * x, top, z), (k * inner, top, z)], "dark_drab", (0, 0, out))


def engines(p: Part, hide: Hide, burnt: bool) -> None:
    for k in (1, -1):
        x = k * 1.22
        tube(hide, x, 3.36, [(-4.50, 0.34, 0.34), (-4.72, 0.37, 0.38), (-5.95, 0.36, 0.37), (-6.42, 0.29, 0.30)], 12)
        # The drum in front, all mesh, through which the engine breathes
        p.lathe([("intake", [(0.35, -4.52), (0.42, -4.42), (0.42, -3.95)]), ("intake", [(0.42, -3.95), (0.39, -3.76), (0.26, -3.64), (0.0, -3.62)])], frame((x, 3.36, 0), "z"), 14, wraps=2)
        for z in (-4.44, -3.98):
            p.lathe([("dark_drab", [(0.42, z - 0.03), (0.435, z - 0.025), (0.435, z + 0.025), (0.42, z + 0.03)])], frame((x, 3.36, 0), "z"), 14)
        p.lathe([("chassis", [(0.30, 6.36), (0.27, 6.66), (0.24, 6.66), (0.24, 6.40)]), ("dark", [(0.24, 6.40), (0.0, 6.36)])], frame((x, 3.36, 0), "-z"), 12)
        a, b = span(k, 0.40, 1.05)
        hide.box((a, 3.22, -6.00), (b, 3.50, -4.72), "-x" if k > 0 else "+x")
        a, b = span(k, 0.85, 1.05)
        hide.box((a, 2.80, -5.75), (b, 3.10, -5.00), "+y -y")


def fittings(p: Part, burnt: bool) -> None:
    """Legs, masts, lamps, aerials, and the posts that the guns at the front swing on."""
    for (x, r, z), wide in zip(WHEELS, (0.14, 0.11)):
        for k in (1, -1):
            a, b = span(k, x - wide - 0.10, x - wide - 0.02)
            beam(p, (k * (x - wide - 0.06), 0.80, z + 0.10), (k * (x - wide - 0.06), r, z), 0.055, "chassis")
            p.box((a, r - 0.06, z - 0.06), (b, r + 0.06, z + 0.06), "chassis", "chassis")
            beam(p, (k * (x - wide - 0.06), 0.62, z - 0.34), (k * (x - wide - 0.06), r + 0.03, z), 0.030, "bright")
    for hub, top in ((FRONT_HUB, 4.30), (REAR_HUB, 5.24)):
        p.lathe([("chassis", [(0.24, top - 0.06), (0.17, top + 0.06), (0.13, hub[1])])], frame((hub[0], 0, hub[2]), "y"), 10)
    for k in (1, -1):
        p.lathe([("chassis", [(0.0, -0.08), (0.10, -0.07), (0.105, 0.0), (0.09, 0.0)])], frame((k * 0.42, 0.62, 6.72), "z"), 10)
        beam(p, (k * 0.42, 0.62, 6.66), (k * 0.42, 0.53, 6.60), 0.035, "chassis")
        p.disc("lamp", 0.090, -0.004, frame((k * 0.42, 0.62, 6.72), "z"), 10)
        # Chin windows, through which the real pilots see the ground. Too low to be of use from our seats, so they are only painted
        (z0, *a), (z1, *b) = NOSE[1], NOSE[2]
        (xa, ya), (xb, yb), (xc, yc), (xd, yd) = section(*a)[1], section(*a)[2], section(*b)[2], section(*b)[1]
        flat = [Vector((k * xa, ya, z0)), Vector((k * xb, yb, z0)), Vector((k * xc, yc, z1)), Vector((k * xd, yd, z1))]
        middle = sum(flat, Vector()) / 4
        out = (flat[2] - flat[0]).cross(flat[3] - flat[1]).normalized()
        out = out if out.x * k > 0 else -out
        quad(p, [middle + (q - middle) * 0.84 + out * 0.006 for q in flat], "glass", out)
        p.box((min(k * 1.88, k * 1.94), 1.06, 0.95), (max(k * 1.88, k * 1.94), 1.14, 1.05), "bright")
        # The bar that a gun swings on, across its opening, and the rails of that
        x0, x1 = span(k, 1.28, 1.41)
        p.box((x0, 1.42, 3.70), (x1, 1.47, 4.54), "chassis", "chassis")
        p.lathe([("chassis", [(0.035, 1.46), (0.035, 1.54), (0.05, 1.56), (0.0, 1.56)])], frame((k * 1.40, 0, 4.12), "y"), 8)
        # Aerials and the boxes that throw decoys
        beam(p, (k * 0.80, 2.98, 3.2), (k * 0.80, 3.22, 3.1), 0.012, "rubber")
        a, b = span(k, 1.20, 1.36)
        p.box((a, 2.58, -5.35), (b, 2.86, -4.95), "dark_drab", "dark_drab")
        for i in range(8):
            y, z = 2.63 + i % 2 * 0.11, -5.31 + i // 2 * 0.09
            quad(p, [(k * 1.367, y, z), (k * 1.367, y, z + 0.07), (k * 1.367, y + 0.09, z + 0.07), (k * 1.367, y + 0.09, z)], "dark", (k, 0, 0))
    p.box((-0.05, 1.20, 7.90), (0.05, 1.32, 8.00), "chassis")
    p.disc("lamp", 0.05, 0.0, frame((0, 3.40, -7.925), "-z"), 8, bulge=0.02)
    p.box((-0.06, 0.36, 0.50), (0.06, 0.46, 0.70), "dark_drab", "dark_drab")
    # Hooks under the belly for loads
    for z in (2.4, -0.4, -2.9):
        p.lathe([("chassis", [(0.0, 0.33), (0.05, 0.34), (0.07, 0.40), (0.07, 0.47)])], frame((0, 0, z), "y"), 8)
    if not burnt:
        bars(p, PANES, 0.024)


def tub(p: Part) -> None:
    """The room inside as it is seen from afar, when the real lining is not drawn. It lies a little further out everywhere, or the two would flicker."""
    bare = Part("", p.sheet)
    shell(bare, WALL, "lining", True)

    def out(v: Vector) -> Vector:
        ahead = min(1.0, max(0.0, (v.z - NOSE_BACK) / 0.24))  # there is less room round the pilots
        up = 0.030 - 0.015 * ahead
        y = v.y + (up if v.y > 2.42 or v.z < HINGE[2] - 0.2 and v.y > 2.3 else -0.03 if v.y < 0.8 else -0.01 if 1.7 < v.y < 1.85 else 0)
        return Vector((v.x * (1.045 - 0.025 * ahead), y, v.z + (0.03 if v.z > 7 else 0.012 if v.z > 6.5 and v.y > 2.4 else -0.03 if v.z < -7 else 0)))
    p.faces += [([out(Vector(v)) for v in pts], uvs) for pts, uvs in bare.faces]


def shell(p: Part, x: float, lining: str, plain: bool = False) -> None:
    """The walls of the room inside."""
    front, back = NOSE_BACK, HINGE[2]
    floor, top = FLOOR, CEILING
    ports, door = PORTS, DOOR
    for k in (1, -1):
        side_wall(lambda a, b, c, d: quad(p, [(k * x, c, a), (k * x, c, b), (k * x, d, b), (k * x, d, a)], lining, (-k, 0, 0)),
                  back, front, floor, top - 0.24, [door, *ports])
        quad(p, [(k * x, top - 0.24, back), (k * x, top - 0.24, front), (k * 0.86, top, front), (k * 0.86, top, back)], lining, (-k, -1, 0))
        # Beside the pilots up to the sill, beside the ramp, and what closes the walls at the back
        quad(p, [(k * x, floor, front), (k * 0.98, floor, 6.70), (k * 0.98, SILL - 0.02, 6.70), (k * x, SILL - 0.02, front)], lining, (-k, 0, 0))
        quad(p, [(k * 0.98, floor, 6.70), (k * 0.84, floor, 7.22), (k * 0.84, SILL - 0.02, 7.22), (k * 0.98, SILL - 0.02, 6.70)], lining, (-k, 0, 0))
        # The ledge under the side window
        quad(p, [(k * x, SILL - 0.02, front), (k * 1.27, SILL - 0.004, front), (k * 0.98, SILL - 0.004, 6.60), (k * 0.96, SILL - 0.02, 6.70)], lining, (0, 1, 0))
        side = 1.05
        quad(p, [(k * x, floor, back), (k * x, top - 0.24, back), (k * side, top - 0.24, back - 0.10), (k * side, floor, back - 0.10)], lining, (-k, 0, 0.2))
        quad(p, [(k * x, top - 0.24, back), (k * side, top - 0.24, back - 0.10), (k * 0.80, top, back), (k * 0.86, top, back)], lining, (-k, -1, 0.2))
        quad(p, [(k * x, floor - 0.004, back), (k * 1.02, floor - 0.004, back), (k * 1.02, floor - 0.03, back - 0.12), (k * x, floor - 0.03, back - 0.12)], lining, (0, 1, 0))
        quad(p, [(k * side, BELLY + 0.01, back), (k * side, top - 0.24, back - 0.10), (k * side, 2.50, LINED), (k * side, 2.37, LINED)], lining, (-k, 0, 0))
        quad(p, [(k * side, top - 0.24, back - 0.10), (k * 0.80, top, back), (k * 0.80, 2.62, LINED), (k * side, 2.50, LINED)], lining, (-k, -1, 0))
        if not plain:
            for za, zb, ya, yb in [door, *ports]:
                for pts, out in (([(x, ya, za), (HALF, ya, za), (HALF, ya, zb), (x, ya, zb)], (0, 1, 0)), ([(x, yb, za), (HALF, yb, za), (HALF, yb, zb), (x, yb, zb)], (0, -1, 0)),
                                 ([(x, ya, za), (HALF, ya, za), (HALF, yb, za), (x, yb, za)], (0, 0, 1)), ([(x, ya, zb), (HALF, ya, zb), (HALF, yb, zb), (x, yb, zb)], (0, 0, -1))):
                    quad(p, [(k * a, b, c) for a, b, c in pts], "edge", out)
    quad(p, [(0.86, top, back), (-0.86, top, back), (-0.86, top, front), (0.86, top, front)], lining, (0, -1, 0))
    quad(p, [(0.80, top, back), (-0.80, top, back), (-0.80, 2.62, LINED), (0.80, 2.62, LINED)], lining, (0, -1, 0))
    quad(p, [(1.05, 2.37, LINED), (-1.05, 2.37, LINED), (-1.05, 2.62, LINED), (1.05, 2.62, LINED)], lining, (0, 0, 1))
    steps = 6
    for i in range(steps):
        a, b = back + (front - back) * i / steps, back + (front - back) * (i + 1) / steps
        quad(p, [(x, floor, a), (-x, floor, a), (-x, floor, b), (x, floor, b)], "floor", (0, 1, 0))
    quad(p, [(x, floor, front), (-x, floor, front), (-0.98, floor, 6.70), (0.98, floor, 6.70)], "floor", (0, 1, 0))
    quad(p, [(0.98, floor, 6.70), (-0.98, floor, 6.70), (-0.84, floor, 7.22), (0.84, floor, 7.22)], "floor", (0, 1, 0))
    quad(p, [(0.84, floor, 7.22), (-0.84, floor, 7.22), (-0.84, SILL - 0.02, 7.22), (0.84, SILL - 0.02, 7.22)], lining, (0, 0, -1))
    # From the higher ceiling of the cabin down to the roof over the pilots
    for k in (1, -1):
        quad(p, [(k * x, SILL, front), (k * x, top - 0.24, front), (k * 1.09, 2.46, 5.54), (k * 1.19, SILL, 5.54)], lining, (-k, 0, 0))
        quad(p, [(k * x, top - 0.24, front), (k * 0.86, top, front), (k * 0.80, 2.74, 5.54), (k * 1.09, 2.46, 5.54)], lining, (-k, -1, 0))
        quad(p, [(k * 1.09, 2.46, 5.54), (k * 0.80, 2.74, 5.54), (k * 0.58, 2.57, 6.52), (k * 0.77, 2.47, 6.52)], lining, (-k, -1, 0))
    quad(p, [(0.86, top, front), (-0.86, top, front), (-0.80, 2.74, 5.54), (0.80, 2.74, 5.54)], lining, (0, -1, 0))
    quad(p, [(0.80, 2.74, 5.54), (-0.80, 2.74, 5.54), (-0.58, 2.57, 6.52), (0.58, 2.57, 6.52)], lining, (0, -1, 0))
    quad(p, [(0.77, 2.47, 6.52), (-0.77, 2.47, 6.52), (-0.58, 2.57, 6.52), (0.58, 2.57, 6.52)], lining, (0, 0, -1))
    quad(p, [(0.84, SILL - 0.02, 7.22), (-0.84, SILL - 0.02, 7.22), (-0.84, SILL - 0.02, 6.78), (0.84, SILL - 0.02, 6.78)], "rubber", (0, 1, 0))


def ramp(s: Sheet) -> Part:
    """The door at the back, about its hinge, as it is while shut: the outside faces down and the floor of it up and forwards."""
    p = Part("chinook_ramp", s)
    lie = Matrix.Rotation(math.radians(-LEANS), 4, "X")
    at = lie @ Matrix.Translation((0, 0, 0))
    long, half = RAMP_LONG, RAMP_HALF
    p.box((-half, 0.0, -0.13), (half, long, -0.02), "drab", "dark_drab", at=at)
    for i in range(3):
        a, b = long * i / 3, long * (i + 1) / 3
        quad_at(p, [(-half, a, 0.0), (half, a, 0.0), (half, b, 0.0), (-half, b, 0.0)], "floor", at)
    for k in (1, -1):
        x0, x1 = span(k, half - 0.05, half)
        p.box((x0, 0.02, -0.02), (x1, long, 0.03), "dark_drab", "dark_drab", at=at)
    for y in (0.7, 1.4, 2.1):
        p.box((-half, y - 0.02, -0.16), (half, y + 0.02, -0.13), "dark_drab", "dark_drab", at=at)
    for x in (0.62, 0.0, -0.62):
        p.box((x - 0.17, long - 0.02, -0.10), (x + 0.17, long + 0.10, -0.04), "chassis", "chassis", at=at)
    return p


def quad_at(p: Part, points, region: str, at: Matrix) -> None:
    p.face(points, [(0, 1), (1, 1), (1, 0), (0, 0)], region, at)


def door_gun(s: Sheet) -> Part:
    """A 7.62 mm machine gun with spade grips, a box of belts and a bag for the empty cases, about where it swings. Looks along +Z."""
    p = Part("chinook_door_gun", s)
    p.box((-0.032, -0.045, -0.30), (0.032, 0.045, 0.14), "chassis", "chassis", 0.008)
    p.box((-0.036, 0.045, -0.22), (0.036, 0.068, 0.06), "rubber", "rubber", 0.006)
    p.lathe([("chassis", [(0.0, 0.14), (0.017, 0.14), (0.015, MUZZLE - 0.13)]), ("rubber", [(0.015, MUZZLE - 0.13), (0.024, MUZZLE - 0.12), (0.022, MUZZLE), (0.010, MUZZLE), (0.010, MUZZLE - 0.05), (0.0, MUZZLE - 0.05)])],
            frame((0, 0.012, 0), "z"), 8)
    p.lathe([("rubber", [(0.0, 0.14), (0.014, 0.14), (0.014, 0.52), (0.0, 0.53)])], frame((0, -0.026, 0), "z"), 6)
    p.box((-0.008, 0.02, MUZZLE - 0.20), (0.008, 0.075, MUZZLE - 0.17), "chassis")
    p.box((-0.010, 0.068, -0.18), (0.010, 0.10, -0.15), "chassis")
    beam(p, (0, 0.03, 0.22), (0.05, 0.085, 0.24), 0.010, "rubber")
    # The grips and the thumb pieces between them
    p.box((-0.075, 0.030, -0.35), (0.075, 0.046, -0.30), "chassis", "chassis")
    p.box((-0.075, -0.075, -0.35), (0.075, -0.060, -0.30), "chassis", "chassis")
    for k in (1, -1):
        p.lathe([("rubber", [(0.0, -0.062), (0.015, -0.060), (0.018, -0.015), (0.015, 0.030), (0.0, 0.032)])], frame((k * 0.060, 0, -0.335), "y"), 8)
    # The belt from its box on the left, and the cradle
    p.box((0.055, -0.13, -0.12), (0.155, 0.02, 0.08), "drab", "dark_drab", 0.008)
    for i in range(5):
        p.box((0.036 + i * 0.012, 0.022 - i * 0.003, -0.045), (0.045 + i * 0.012, 0.034 - i * 0.003, 0.035), "brass", "brass")
    p.box((-0.125, -0.17, -0.10), (-0.045, 0.01, 0.06), "dark_drab", "dark_drab", 0.02)
    p.box((-0.045, -0.062, -0.09), (0.055, -0.045, 0.11), "chassis", "chassis")
    p.lathe([("chassis", [(0.0, -0.075), (0.030, -0.070), (0.030, -0.045), (0.0, -0.045)])], frame((0, 0, 0), "y"), 8)
    return p


def bench(s: Sheet) -> Part:
    """One seat along the left wall, about where somebody sits along it: a frame of tubes with red webbing. It folds up for cargo."""
    p = Part("chinook_bench", s)
    y, half = BENCH_Y - 0.06, ROW / 2
    p.box((0.62, y - 0.02, 0.02 - half), (1.10, y, half - 0.02), "web", "web")
    p.box((1.085, y + 0.06, 0.03 - half), (1.10, y + 0.72, half - 0.03), "web", "web")
    for z in (-half + 0.01, half - 0.03):
        p.box((0.60, y - 0.03, z), (1.12, y - 0.005, z + 0.02), "bright", "bright")
    p.box((0.595, y - 0.035, -half), (0.625, y - 0.005, half), "bright", "bright")
    beam(p, (0.62, y - 0.03, 0), (0.78, FLOOR, 0), 0.012, "bright")
    for z in (-0.09, 0.06):
        p.box((1.075, y + 0.02, z), (1.086, y + 0.66, z + 0.03), "dark_drab", "dark_drab")
    p.box((0.80, y, -0.03), (0.86, y + 0.012, 0.03), "bright", "bright")
    return p


def rotor(s: Sheet) -> list[Part]:
    """The middle of a rotor, one blade reaching along +X, and what is left of one when it breaks. Both rotors use them."""
    hub = Part("chinook_rotor_hub", s)
    hub.lathe([("chassis", [(0.0, -0.16), (0.24, -0.14), (0.30, -0.05), (0.30, 0.06), (0.20, 0.13), (0.0, 0.15)])], frame((0, 0, 0), "y"), 12)
    for i in range(3):
        turn = Matrix.Rotation(i * math.tau / 3, 4, "Y")
        hub.box((0.22, -0.075, -0.10), (1.06, 0.065, 0.10), "chassis", "chassis", at=turn)
        hub.lathe([("bright", [(0.05, -0.13), (0.05, 0.11), (0.0, 0.12)])], turn @ frame((0.52, 0, 0), "y"), 8)
        hub.lathe([("bright", [(0.032, -0.30), (0.032, 0.04), (0.0, 0.05)])], turn @ frame((0.60, 0, 0.20), "y"), 6)

    def blade(name: str, reach: float) -> Part:
        p = Part(name, s)
        t, front, back = 0.045, 0.22, -0.55
        steps = [(0.95, 0.36), (1.90, 1.0), (reach, 1.0)]
        for (x0, w0), (x1, w1) in zip(steps, steps[1:]):
            # Twisted: it bites most near the middle
            lean0, lean1 = (math.radians(-11 + 9 * x / RADIUS) for x in (x0, x1))

            def at(x, y, z, lean):
                return x, y * math.cos(lean) - z * math.sin(lean), y * math.sin(lean) + z * math.cos(lean)
            for up in (1, -1):
                ends = [[at(x, 0, front * w, q), at(x, up * t * w, 0.02 * w, q), at(x, 0, back * w, q)] for x, w, q in ((x0, w0, lean0), (x1, w1, lean1))]
                u0, u1 = x0 / RADIUS, x1 / RADIUS
                for i, (v0, v1) in enumerate(((0.0, 0.28), (0.28, 1.0))):
                    pts, uv = [ends[0][i], ends[1][i], ends[1][i + 1], ends[0][i + 1]], [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
                    p.face(pts[::up], uv[::up], "blade", FLAT)
        p.box((0.90, -0.045, -0.10), (1.45, 0.045, 0.10), "chassis", "chassis")
        return p
    return [hub, blade("chinook_rotor_blade", RADIUS), blade("chinook_rotor_stub", 2.6)]


def stick(s: Sheet) -> Part:
    """The pilot's stick, which tips about its foot."""
    p = Part("chinook_steering", s)
    stick_at(p, FLAT)
    return p


def stick_at(p: Part, at: Matrix) -> None:
    p.lathe([("rubber", [(0.05, -0.02), (0.045, 0.05), (0.018, 0.09)]), ("chassis", [(0.016, 0.09), (0.014, 0.42)])], at, 8)
    top = at @ Matrix.Translation((0, 0.42, 0)) @ Matrix.Rotation(math.radians(-14), 4, "X")
    p.lathe([("rubber", [(0.018, 0.0), (0.024, 0.03), (0.020, 0.10), (0.028, 0.14), (0.0, 0.16)])], top, 8)
    p.box((-0.010, 0.145, -0.03), (0.010, 0.165, -0.01), "bright", at=top)


# --- The inside ---------------------------------------------------------------------------------

def inside(panels: list[dict]) -> tuple[Sheet, Part]:
    s = inside_sheet(4700, panels, white="4a4d48", lining="6d7565", pale="3f433e", cloth="3b4034",
                     notes=(("BLADES", "KEEP CLEAR"), ("RAMP", "STAND CLEAR"), ("NO STEP", "ON SILL"), ("PULL TO", "OPEN")))
    p = Part("chinook_inside", s)
    shell(p, WALL, "lining")
    back = HINGE[2]
    # Ribs across the walls and the ceiling, between the windows, with pipes and wiring along the top
    for z in (3.42, 1.60, -0.35, -2.30, -4.10):
        for k in (1, -1):
            a, b = span(k, WALL - 0.045, WALL + 0.01)
            p.box((a, FLOOR, z - 0.035), (b, CEILING - 0.24, z + 0.035), "edge", "edge")
            beam(p, (k * (WALL - 0.015), CEILING - 0.26, z), (k * 0.84, CEILING - 0.015, z), 0.028, "edge")
        p.box((-0.86, CEILING - 0.045, z - 0.035), (0.86, CEILING + 0.01, z + 0.035), "edge", "edge")
    for k in (1, -1):
        for i, (x, region) in enumerate(((0.62, "hose"), (0.55, "cable"), (0.50, "hose"))):
            p.box((min(k * x, k * (x + 0.035)), CEILING - 0.085, back + 0.1), (max(k * x, k * (x + 0.035)), CEILING - 0.05, 5.0), region, region)
        # A rail with loops for hands, and red lamps for the night
        cable(p, [(k * 0.72, CEILING - 0.14, 3.2), (k * 0.72, CEILING - 0.14, -3.8)], 0.012, "bright", 6)
        for z in (2.4, 0.4, -1.6, -3.6):
            p.box((min(k * 0.71, k * 0.73), CEILING - 0.14, z - 0.01), (max(k * 0.71, k * 0.73), CEILING, z + 0.01), "chassis")
        lamp(p, (k * 0.30, CEILING, 0.7), "-y", 0.06)
        lamp(p, (k * 0.30, CEILING, -2.9), "-y", 0.06)
        # Rings in the floor to tie things down to
        for z in np.arange(-4.2, 3.3, 0.93):
            p.lathe([("bright", [(0.030, 0.0), (0.026, 0.006), (0.0, 0.007)])], frame((k * 0.40, FLOOR, z), "y"), 8)
    extinguisher(p, (1.03, FLOOR, 4.86), 0.34)
    note(p, 0, (1.133, 2.18, -3.98), (0, 0, 1), (0, 1, 0), 0.22)
    note(p, 1, (-1.133, 2.18, -3.98), (0, 0, -1), (0, 1, 0), 0.22)
    # Boxes on the wall behind the pilots, on both sides of the way through
    for k in (1, -1):
        a, b = span(k, 0.80, WALL)
        p.box((a, FLOOR, 5.02), (b, 1.70, 5.28), "can", "fuses" if k > 0 else "radio")
        quad(p, [(k * 0.82, 1.02, 5.015), (k * 1.12, 1.02, 5.015), (k * 1.12, 1.36, 5.015), (k * 0.82, 1.36, 5.015)], "fuses" if k > 0 else "radio", (0, 0, -1))
        handle(p, (k * 0.92, 2.62, 5.36), (k * 0.92, 2.62, 5.72), (0, -0.05, 0))
        for z in (6.62, 6.55):
            p.box((k * 0.56 - 0.16 if z > 6.6 else k * 0.56 + 0.06, 0.92, z), (k * 0.56 - 0.06 if z > 6.6 else k * 0.56 + 0.16, 1.04, z + 0.03), "rubber", "rubber")
    # A folding seat for each gunner, on one leg
    for (x, y, z), turn in (((0.62, 1.20, 4.12), 90), ((-0.62, 1.20, 4.12), -90), ((0.62, 1.16, -3.92), 180)):
        p.box((x - 0.17, y - 0.10, z - 0.17), (x + 0.17, y - 0.03, z + 0.17), "seat", "seat", 0.03)
        p.lathe([("chassis", [(0.09, FLOOR), (0.09, FLOOR + 0.02), (0.022, FLOOR + 0.03), (0.022, y - 0.10)])], frame((x, 0, z), "y"), 8)
    # The post of the gun over the ramp, at the edge of the floor
    x, y, z = GUNS[2][0]
    p.lathe([("chassis", [(0.07, FLOOR), (0.06, FLOOR + 0.03), (0.026, FLOOR + 0.05), (0.026, y - 0.11), (0.04, y - 0.075), (0.0, y - 0.075)])], frame((x, 0, z), "y"), 8)
    beam(p, (x, FLOOR + 0.42, z), (x + 0.30, FLOOR + 0.02, z + 0.20), 0.016, "chassis")
    armchair(p, *PILOT)
    armchair(p, *COPILOT)
    stick_at(p, Matrix.Translation((-STICK[0], STICK[1], STICK[2])))
    for k in (1, -1):
        p.box((k * 0.56 - 0.04, FLOOR, 6.24), (k * 0.56 + 0.04, 1.0, 6.36), "chassis", "chassis")
    # Between the two: throttles and radios
    p.box((-0.15, FLOOR, 5.95), (0.15, 1.24, 6.72), "can", "radio")
    p.box((-0.17, 1.24, 6.45), (0.17, 1.62, 6.74), "can", "can")
    quad(p, [(0.15, 1.28, 6.445), (-0.15, 1.28, 6.445), (-0.15, 1.58, 6.445), (0.15, 1.58, 6.445)], "radio", (0, 0, -1))
    p.box((-0.98, 1.745, 6.62), (0.98, 1.765, 6.86), "rubber", "rubber")
    # Switches over their heads
    p.box((-0.22, 2.603, 5.75), (0.22, 2.69, 6.25), "can", "can")
    quad(p, [(0.20, 2.597, 6.22), (-0.20, 2.597, 6.22), (-0.20, 2.597, 5.78), (0.20, 2.597, 5.78)], "fuses", (0, -1, 0))
    for panel in panels:
        panel_mesh(p, panel, 0.12 if panel["id"] in ("pilot", "copilot") else 0.04)
        x, y, z = panel["at"]
        if panel["yaw"] == 0:
            p.box((x - 0.20, FLOOR, z + 0.04), (x + 0.20, y - 0.14, z + 0.14), "pale", "edge")
    return s, p


# --- The rest -----------------------------------------------------------------------------------

def swung(part: Part, turn: float, at) -> list:
    m = Matrix.Translation(at) @ Matrix.Rotation(math.radians(turn), 4, "Y")
    return [([m @ v for v in pts], uvs) for pts, uvs in part.faces]


def wreck(s: Sheet) -> Part:
    """On its belly with its back broken behind the cockpit, the rear pylon fallen in, blades bent round it."""
    burnt = burn(s)
    p = body(burnt, "chinook_wreck", True)
    add(p, ramp(burnt), Matrix.Translation(HINGE) @ Matrix.Rotation(math.radians(-OPENS * 0.7), 4, "X"))
    hub, blade, stub = rotor(burnt)
    for at, start, whole in ((FRONT_HUB, 25, 1), (REAR_HUB, 80, 2)):
        for i in range(3):
            piece = blade if i == whole else stub
            turn = Matrix.Translation(at) @ Matrix.Rotation(math.radians(start + 120 * i), 4, "Y") @ Matrix.Rotation(math.radians(-22 if piece is blade else -6), 4, "Z")
            p.faces += [([turn @ v for v in pts], uvs) for pts, uvs in piece.faces]
        p.faces += [([v + Vector(at) for v in pts], uvs) for pts, uvs in hub.faces]
    bare = Part("", burnt)
    for x, y, z in (PILOT, COPILOT):
        bare.box((x - 0.22, y - 0.12, z - 0.24), (x + 0.22, y - 0.06, z + 0.22), "chassis", "chassis")
        bare.box((x - 0.22, y - 0.12, z - 0.32), (x + 0.22, y + 0.62, z - 0.26), "chassis", "chassis")
    p.faces += bare.faces

    def sag(v: Vector) -> None:
        if v.z > 4.2:
            v.y -= (v.z - 4.2) * 0.10
            v.x += (v.z - 4.2) * 0.05
        if v.y > 2.9 and v.z < -2.5:
            v.x += (v.y - 2.9) * 0.34
            v.y -= (v.y - 2.9) * 0.22
        v.y = max(v.y - 0.44, 0.02)
    buckle(p, 47, sag)
    return p


def main() -> None:
    entity, textures = ASSETS / "models" / "entity", ASSETS / "textures" / "entity"
    s = paint()
    panels, levers = read_layout("chinook")
    hull, spinning, yoke, door, gun, seat = body(s), rotor(s), stick(s), ramp(s), door_gun(s), bench(s)
    lined, cabin = inside(panels)
    tyre = smooth_wheel(s, "chinook_wheel", WHEELS[0][1], 0.13)
    bare = rim(s, "chinook_rim", WHEELS[0][1], 0.09)
    ruin = wreck(s)
    panes = dict(PANES)
    x = HALF - 0.03  # behind the painted corners that make them round
    for i, (za, zb, ya, yb) in enumerate(PORTS):
        panes[f"cabin_left_{i + 1}"] = [(x, ya, za), (x, ya, zb), (x, yb, zb), (x, yb, za)]
        panes[f"cabin_right_{i + 1}"] = [(-x, ya, zb), (-x, ya, za), (-x, yb, za), (-x, yb, zb)]
    glass = window_panes("chinook", panes)
    for part in [hull, *spinning, yoke, door, gun, seat, cabin, tyre, bare, ruin, *glass]:
        part.export(entity / f"{part.name}.obj")
    painted = s.save(textures / "chinook.png")
    finishes("chinook", paint, swap={DRAB: 1.0, DARK: 0.75}, broad=1.5)
    inner = lined.save(textures / "chinook_inside.png")
    black = ruin.sheet.save(textures / "chinook_wreck.png")
    if "preview" not in sys.argv:
        return
    new_scene()
    painted, inner, black = (bpy.data.images.load(str(textures / f"{n}.png")) for n in ("chinook", "chinook_inside", "chinook_wreck"))
    paintwork, lining = material(painted), material(inner)
    place(hull, paintwork)
    place(cabin, lining)
    place(yoke, paintwork, Matrix.Translation(STICK))
    place(door, paintwork, Matrix.Translation(HINGE) @ Matrix.Rotation(math.radians(-OPENS), 4, "X"))
    for at, turn in GUNS:
        place(gun, paintwork, Matrix.Translation(at) @ Matrix.Rotation(math.radians(turn), 4, "Y"))
    for z in ROWS:
        place(seat, paintwork, Matrix.Translation((0, 0, z)))
        place(seat, paintwork, Matrix.Translation((0, 0, z)) @ Matrix.Rotation(math.pi, 4, "Y"))
    hub, blade, _ = spinning
    for at, start in ((FRONT_HUB, 30), (REAR_HUB, 90)):
        place(hub, paintwork, Matrix.Translation(at) @ Matrix.Rotation(math.radians(start), 4, "Y"))
        for i in range(3):
            place(blade, paintwork, Matrix.Translation(at) @ Matrix.Rotation(math.radians(start + 120 * i), 4, "Y") @ Matrix.Rotation(math.radians(-4), 4, "Z"))
    for x, r, z in WHEELS:
        for side in (1, -1):
            place(tyre, paintwork, Matrix.Translation((side * x, r, z)) @ Matrix.Rotation(0 if side > 0 else math.pi, 4, "Y") @ Matrix.Scale(r / WHEELS[0][1], 4))
    _, movers = moving_parts()
    small_parts = material(bpy.data.images.load(str(textures / "cockpit.png")))
    for part, at in place_moving(movers, panels, levers, Matrix.Identity(4), Matrix.Identity(4)):
        place(part, small_parts, at)
    place(ruin, material(black), Matrix.Translation((26, 0, 0)))
    render("chinook", [((13, 5, 15), (0, 2.2, 0), 32), ((-17, 3.0, -1), (0, 2.6, -0.5), 28), ((9, 6, -16), (0, 2.2, -2), 32),
                       ((3.4, 2.6, 11.5), (0, 2.0, 6.5), 40), ((-0.56, 2.20, 5.92), (-0.4, 1.95, 7.4), 16), ((0, 2.37, -3.9), (0, 1.7, 4), 16),
                       ((0, 2.37, 4.6), (0, 1.5, -5), 16), ((-0.70, 2.08, 4.12), (-2, 1.7, 4.12), 16), ((0.5, 2.0, -8.6), (0, 1.5, -3), 24),
                       ((40, 7, 12), (26, 1.8, 0), 32), ((5, 1.9, 6.5), (1.3, 1.6, 4.1), 45), ((3.6, 0.7, -7.4), (1.3, 0.9, -4.3), 34), ((1.9, 0.5, -6.6), (1.1, 0.7, -4.6), 26), ((3.4, 0.55, 4.6), (1.5, 0.7, 2.2), 34), ((3.4, 1.4, 5.6), (1.4, 1.0, 3.2), 34), ((0.62, 2.02, -4.00), (0.5, 1.2, -7), 16)])


main()
