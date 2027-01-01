"""
Builds the Panzerhaubitze 2000: hull, turret, what is inside them, the 155 mm howitzer with its shell, and the running gear.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_pzh.py [-- preview]

Faces +Z, +X is its left, origin on the ground below the middle. Everything here must match PZH in
core/vehicle/Vehicles.java. The driver sits exactly where the Leopard's does, so that compartment comes from
build_leopard.py. What is inside is a mesh of its own with its own, finer texture (pzh_inside and pzh_turret_inside), and its
panels come from core/src/main/resources/cockpits/pzh.txt; the wreck keeps a plainer inside. The gun tips further than a tank's, so it needs a slot in the turret's front and roof, which a drum
turning with the gun fills. Below the roof of the hull, whatever turns with the turret must stay inside BASKET.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bpy  # noqa: E402, F401
from mathutils import Matrix, Vector  # noqa: E402

from build_leopard import DRIVER_SEES, DRIVERS, STEERING, STEERING_TILT, drivers_fittings, drivers_place, slope  # noqa: E402
from cockpit_kit import (NOTES, cable, export_moving, extinguisher, handle, handwheel, headset, inside_sheet, lamp, note, panel_mesh,  # noqa: E402
                         periscope, place_moving, plate, read_layout)
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import (finishes, FLAT, Hide, Livery, add, around, buckle, burn, icon, link, materials, quad, seat, span,  # noqa: E402
                         sprocket, track_loop, turned, wall, window_panes, yoke)

TRACK, WHEELS, WHEEL = 1.39, (2.40, 1.58, 0.76, -0.06, -0.88, -1.70, -2.52), 0.35
SPROCKET, IDLER, SHOE = (3.24, 0.78, 0.31), (-3.24, 0.74, 0.28), 0.06
ROLLERS = ((1.99, 1.02, 0.08), (0.35, 1.02, 0.08), (-1.29, 1.02, 0.08))
LINKS = 82
TURRET = (0.0, 1.80, -1.45)
GUN_Y, GUN_Z = 0.60, 1.60  # what the gun tips about, from the ring
BREECH, MUZZLE = -0.70, 7.70  # along Z, with the turret facing forwards
GUNNER, COMMANDER = (-0.60, 1.36, -0.95), (-0.70, 2.04, -2.05)
LOADERS = {"loader": (0.66, 1.36, -1.05), "loader_b": (0.62, 1.36, -1.98)}
CUPOLA, SEES, PERISCOPE = (-0.70, -1.95), (3.05, 3.16), 0.15  # x and z, y and y, half its width
BASKET = 0.97  # from the middle of the ring to each of its eight sides
DECK, ROOF, BACK, FRONT, WIDE, CEILING, FLOOR = 1.80, 3.02, -2.75, -0.05, 1.35, 2.92, 0.72
# What the others look out through: narrow periscopes, each at the height of the eyes behind it (SeatSpec)
LOOK, GUNNERS = (2.36, 2.47), (-0.80, -0.42)  # y and y, x and x
LOADERS_SEE, LOADER_WIDE = {"loader": -0.90, "loader_b": -1.90}, 0.20  # z of the middle, half its width
SLOT, WELL = 0.32, (2.00, -0.045)  # half its width; how low and how far back it goes
DRUM = 0.43

LIVERY = Livery((-4.0, 4.0), (0.4, 3.4), 1.9, {"side": (0, 0), "top": (0, 120), "front": (320, 0), "rear": (320, 120)})
Y = 272


def paint() -> Sheet:
    s = Sheet(2000, 512)
    materials(s, Y)
    s.region("shell", 0, Y + 124, 48, 32, "4d5638", 0.03).rows((25, 26, 27), 1.0)
    s.region("copper", 48, Y + 124, 16, 16, "a8693c", 0.04)
    s.region("charge", 64, Y + 124, 48, 32, "cfc5a2", 0.03).rows((10, 21), 0.72)
    s.region("base", 112, Y + 124, 24, 24, "57604a", 0.03).radial([(1.0, "3d4433"), (0.86, "59624b"), (0.30, "424937")])
    s.region("ends", 136, Y + 124, 24, 24, "cfc5a2", 0.03).radial([(1.0, "9c9379"), (0.86, "d2c8a6"), (0.30, "a89f82")])
    s.region("white", 160, Y + 124, 32, 32, "c9ccc2", 0.03).panel(2, 2, 28, 28, 0.97, 0.8)
    # Rubber mats with rows of studs, against bomblets
    mat = s.region("mat", 192, Y + 124, 64, 32, "363b30", 0.04)
    for y in range(2, 32, 4):
        for x in range(2 + y % 8 // 4 * 2, 64, 4):
            mat.rect(x, y, 2, 2, "474d3f").rect(x, y, 1, 1, "596050")
    s.region("yellow", 48, Y + 140, 16, 16, "c9a62e", 0.02)
    # Incendiary: light red, with a yellow band
    s.region("pale", 0, Y + 160, 48, 32, "b8675a", 0.03).rows((25, 26, 27), 1.0)
    # Mines: sand, with yellow triangles
    sand = s.region("sand", 48, Y + 160, 48, 32, "a08c5c", 0.03).rows((25, 26, 27), 1.0)
    for x in range(2, 48, 9):
        for row in range(4):
            sand.rect(x + 3 - row, 12 + row, 1 + 2 * row, 1, "d9bd3c")
    # Smoke: light green. Illumination: white, with a black band
    s.region("green_shell", 96, Y + 160, 48, 32, "8fa878", 0.03).rows((25, 26, 27), 1.0).rect(0, 12, 48, 2, "3a3f36")
    s.region("white_shell", 144, Y + 160, 48, 32, "d3d4cb", 0.02).rows((25, 26, 27), 1.0).rect(0, 12, 48, 2, "2b2d2b")
    camouflage(s)
    return s


def camouflage(s: Sheet) -> None:
    LIVERY.paint(s, 11)
    spot, outline = LIVERY.spot, LIVERY.outline
    for i in range(7):
        outline("side", -3.60 + i * 0.98, 0.76, 0.96, 0.50, 0.7)
        spot("side", -3.60 + i * 0.98 + 0.44, 1.16, 0.08, 0.04, 0.5)
    outline("side", -3.7, 1.32, 1.4, 0.42, 0.72)
    outline("side", -0.4, 1.32, 1.3, 0.42, 0.72)
    # The turret's sides: a big hatch, and panels in front of and behind it
    outline("side", -1.55, 1.98, 0.92, 0.92, 0.6)
    outline("side", -3.15, 1.98, 1.45, 0.92, 0.7)
    outline("side", -0.52, 1.98, 0.36, 0.92, 0.72)
    spot("side", -0.80, 2.40, 0.06, 0.16, 0.4)
    # The engine's cover, in front on the left, and a cover over the driver's side
    outline("top", 0.55, 0.12, 1.7, 1.45, 0.65)
    outline("top", 0.10, -1.6, 1.2, 1.5, 0.75)
    outline("top", -3.30, 0.30, 0.95, 0.95, 0.65)
    outline("rear", -0.48, 0.92, 0.96, 0.82, 0.5)
    outline("rear", -1.06, 1.98, 0.98, 0.92, 0.65)
    outline("rear", 0.08, 1.98, 0.98, 0.92, 0.65)
    spot("front", 1.05, 1.26, 0.30, 0.09, colour="1f231a")
    spot("rear", -1.40, 1.62, 0.30, 0.09, colour="1f231a")


# --- The hull -----------------------------------------------------------------------------------

def hull(s: Sheet, name: str = "pzh", burnt: bool = False) -> Part:
    p = Part(name, s)
    hide = Hide(p, LIVERY)
    sides(p, hide)
    front(p, hide)
    back(p, hide)
    if burnt:
        drivers_place(p, burnt, rounds=False)
    return p


def sides(p: Part, hide: Hide) -> None:
    for side in (1, -1):
        out = (side, 0, 0)
        x, wide = side * 1.05, side * 1.74
        hide.quad([(x, 0.52, -3.70), (x, 0.52, 3.00), (x, 1.22, 3.96), (x, 1.22, -3.96)], out)
        hide.quad([(x, 1.22, -3.96), (wide, 1.22, -3.96), (wide, 1.22, 3.96), (x, 1.22, 3.96)], (0, -1, 0))
        hide.quad([(wide, 1.22, -3.96), (wide, 1.22, 2.35), (wide, DECK, 2.35), (wide, DECK, -3.96)], out)
        hide.quad([(wide, 1.22, 2.35), (wide, 1.22, 3.60), (wide, 1.38, 3.60), (wide, DECK, 2.35)], out)
        hide.quad([(wide, 1.22, 3.60), (wide, 1.22, 3.96), (wide, 1.38, 3.60)], out)
        a, b = span(side, 1.745, 1.78)
        hide.plate([(-3.62, 0.84), (-3.42, 0.76), (3.02, 0.76), (3.30, 0.94), (3.30, 1.28), (-3.62, 1.28)], a, b)
        p.box((a, 0.64, -3.38), (b, 0.76, 2.98), "rubber")
        a, b = span(side, 1.08, 1.73)
        p.box((a, 0.62, -4.01), (b, 1.22, -3.97), "rubber")
        p.lathe([("rubber", [(0.018, 0.1), (0.018, 2.1)])], frame((side * 1.66, DECK + 0.025, 0), "z"), 6)
        for z in (0.3, 1.1, 1.9):
            p.box((side * 1.66 - 0.035, DECK, z), (side * 1.66 + 0.035, DECK + 0.05, z + 0.04), "edge")
        # Bins along the hull, under the turret
        a, b = span(side, 1.74, 1.79)
        hide.box((a, 1.34, -3.70), (b, 1.72, -2.32))
    hide.quad([(-1.05, 0.52, -3.70), (1.05, 0.52, -3.70), (1.05, 0.52, 3.00), (-1.05, 0.52, 3.00)], (0, -1, 0))
    # The hole that the turret's basket hangs through, hidden by the ring
    hole = [(1.08 * math.sin(i / 16 * math.tau), TURRET[2] + 1.08 * math.cos(i / 16 * math.tau)) for i in range(16)]
    hide.lid([(-1.74, -3.96), (1.74, -3.96), (1.74, 2.35), (-1.74, 2.35)], hole, DECK)
    # The exhaust comes out of the left side
    p.box((1.74, 1.40, 1.30), (1.80, 1.70, 2.10), "edge")
    quad(p, [(1.803, 1.43, 1.34), (1.803, 1.43, 2.06), (1.803, 1.67, 2.06), (1.803, 1.67, 1.34)], "grille", (1, 0, 0))


def front(p: Part, hide: Hide) -> None:
    hide.quad([(-1.74, DECK, 2.35), (1.74, DECK, 2.35), (1.74, 1.38, 3.60), (-1.74, 1.38, 3.60)], (0, 1, 0.3))
    hide.quad([(-1.74, 1.38, 3.60), (1.74, 1.38, 3.60), (1.74, 1.22, 3.96), (-1.74, 1.22, 3.96)], (0, 1, 1))
    hide.quad([(-1.05, 0.52, 3.00), (1.05, 0.52, 3.00), (1.05, 1.22, 3.96), (-1.05, 1.22, 3.96)], (0, -1, 1))
    for side in (1, -1):
        x = side * 1.30
        p.box((x - 0.15, slope(3.2) - 0.06, 3.16), (x + 0.15, 1.62, 3.35), "edge")
        p.disc("lamp", 0.085, 0.003, frame((x, 1.50, 3.35), "z"), 12, bulge=0.012)
        p.box((side * 1.62 - 0.02, slope(2.8) - 0.02, 2.78), (side * 1.62 + 0.02, 1.98, 2.81), "chassis")
        p.box((side * 1.62 - 0.09, 1.86, 2.75), (side * 1.62 + 0.09, 2.06, 2.78), "edge")
        p.box((side * 0.86 - 0.06, 0.74, 3.28), (side * 0.86 + 0.06, 0.98, 3.56), "rubber")
    tilt = Matrix.Translation((0, slope(2.40), 2.40)) @ Matrix.Rotation(math.atan2(0.42, 1.25), 4, "X")
    # The clamp that holds the barrel on the road, folded down on the plate
    for side in (1, -1):
        p.box((side * 0.34 + 0.30 - 0.035, 0.0, 0.18), (side * 0.34 + 0.30 + 0.035, 0.07, 1.02), "edge", at=tilt)
    p.box((-0.10, 0.0, 0.10), (0.70, 0.08, 0.20), "chassis", at=tilt)
    p.box((0.14, 0.0, 0.92), (0.46, 0.13, 1.12), "edge", "edge", at=tilt)
    # Air for the radiator goes in through the top of the engine's cover
    for z0, z1 in ((0.70, 1.34), (1.46, 2.10)):
        quad(p, [(0.28, DECK + 0.026, z0), (1.42, DECK + 0.026, z0), (1.42, DECK + 0.026, z1), (0.28, DECK + 0.026, z1)], "grille", (0, 1, 0))
        for lo, hi in (((0.24, z0 - 0.04), (1.46, z0)), ((0.24, z1), (1.46, z1 + 0.04)), ((0.24, z0), (0.28, z1)), ((1.42, z0), (1.46, z1))):
            p.box((lo[0], DECK, lo[1]), (hi[0], DECK + 0.05, hi[1]), "edge")
    # The driver's hatch, with three periscopes in front of it
    hide.box((-0.88, DECK, 1.80), (-0.22, DECK + 0.05, 2.30), "-y")
    for x in (-0.87, -0.55, -0.23):
        turn = Matrix.Translation((x, slope(2.45) - 0.02, 2.44 - abs(x + 0.55) * 0.25)) @ Matrix.Rotation((x + 0.55) * 0.9, 4, "Y")
        p.box((-0.12, 0.0, -0.07), (0.12, 0.13, 0.07), "edge", at=turn)
        p.face([(-0.10, 0.035, 0.072), (0.10, 0.035, 0.072), (0.10, 0.11, 0.072), (-0.10, 0.11, 0.072)],
               [(0, 1), (1, 1), (1, 0), (0, 0)], "glass", turn)


def back(p: Part, hide: Hide) -> None:
    hide.quad([(-1.74, 1.22, -3.96), (1.74, 1.22, -3.96), (1.74, DECK, -3.96), (-1.74, DECK, -3.96)], (0, 0, -1))
    hide.quad([(-1.05, 0.90, -3.96), (1.05, 0.90, -3.96), (1.05, 1.22, -3.96), (-1.05, 1.22, -3.96)], (0, 0, -1))
    hide.quad([(-1.05, 0.52, -3.70), (1.05, 0.52, -3.70), (1.05, 0.90, -3.96), (-1.05, 0.90, -3.96)], (0, -1, -1))
    # The door that shells are passed in through
    for y in (1.02, 1.56):
        p.box((0.44, y, -4.00), (0.54, y + 0.10, -3.96), "chassis")
    p.box((-0.40, 1.28, -4.01), (-0.22, 1.33, -3.96), "bright")
    p.box((-0.40, 0.84, -4.08), (0.40, 0.88, -3.92), "edge")
    for side in (1, -1):
        p.disc("tail", 0.055, 0.004, frame((side * 1.52, 1.48, -3.96), "-z"), 10, bulge=0.015)
        p.box((side * 0.86 - 0.06, 0.74, -4.03), (side * 0.86 + 0.06, 0.98, -3.83), "rubber")
        a, b = span(side, 0.62, 1.02)
        p.box((a, 1.30, -4.10), (b, 1.72, -3.96), "can", "can", 0.02)


# --- The turret ---------------------------------------------------------------------------------

LOWER = [(-0.98, 0.75), (0.98, 0.75), (1.62, 0.20), (1.62, -3.32), (1.30, -3.80), (-1.30, -3.80), (-1.62, -3.32), (-1.62, 0.20)]
UPPER = [(-0.90, 0.35), (0.90, 0.35), (1.52, -0.15), (1.52, -3.27), (1.22, -3.74), (-1.22, -3.74), (-1.52, -3.27), (-1.52, -0.15)]


def turret_parts(s: Sheet, burnt: bool = False) -> list[Part]:
    """The turret, which turns; the gun's mount, which tips in it; and the barrel, which also kicks back."""
    end = "_wreck" if burnt else ""
    p, mount, barrel = (Part(f"pzh_{name}{end}", s) for name in ("turret", "mount", "barrel"))
    turret(p, Hide(p, LIVERY), burnt)
    gun(mount, barrel)
    if burnt:
        for part in (p, mount, barrel):
            buckle(part, 24, lambda v: None)
    x, y, z = TURRET
    return [around(p, x, y, z), around(mount, x, y + GUN_Y, z + GUN_Z), around(barrel, x, y + GUN_Y, z + GUN_Z)]


def turret_at(parts, turn: float = 0.0, up: float = 0.0):
    ring = Matrix.Translation(TURRET) @ Matrix.Rotation(math.radians(turn), 4, "Y")
    tipped = ring @ Matrix.Translation((0, GUN_Y, GUN_Z)) @ Matrix.Rotation(math.radians(-up), 4, "X")
    return zip(parts, (ring, tipped, tipped, tipped))


def turret(p: Part, hide: Hide, burnt: bool) -> None:
    lo, hi = DECK + 0.08, ROOF
    p.lathe([("chassis", [(1.10, 0.0), (1.10, 0.08)])], frame((0, DECK, TURRET[2]), "y"), 28)
    n = len(LOWER)
    for i in range(1, n):
        a, b, c, d = LOWER[i], LOWER[(i + 1) % n], UPPER[(i + 1) % n], UPPER[i]
        out = ((a[0] + b[0]) / 2, 0.25, (a[1] + b[1]) / 2 + 1.5)
        hide.quad([(a[0], lo, a[1]), (b[0], lo, b[1]), (c[0], hi, c[1]), (d[0], hi, d[1])], out)
    for i in range(1, n - 1, 2):
        hide.quad([(q[0], lo, q[1]) for q in [LOWER[0], LOWER[i], LOWER[i + 1]] + ([LOWER[i + 2]] if i + 2 < n else [])], (0, -1, 0))
    # The front, on both sides of the slot and below it
    low, far = WELL

    def at(y: float) -> tuple[float, float]:
        """How wide the front plate is at this height, and where it is along Z."""
        share = (y - lo) / (hi - lo)
        return 0.98 - 0.08 * share, 0.75 - 0.40 * share
    for side in (1, -1):
        hide.quad([(side * SLOT, lo, at(lo)[1]), (side * at(lo)[0], lo, at(lo)[1]), (side * at(hi)[0], hi, at(hi)[1]), (side * SLOT, hi, at(hi)[1])], (0, 0.3, 1))
        quad(p, [(side * SLOT, low, at(low)[1]), (side * SLOT, hi, at(hi)[1]), (side * SLOT, hi, far), (side * SLOT, low, far)], "edge", (-side, 0, 0))
        hide.quad([(side * SLOT, hi, 0.35), (side * 0.90, hi, 0.35), (side * 1.384, hi, far), (side * SLOT, hi, far)], (0, 1, 0))
    hide.quad([(-SLOT, lo, at(lo)[1]), (SLOT, lo, at(lo)[1]), (SLOT, low, at(low)[1]), (-SLOT, low, at(low)[1])], (0, 0.3, 1))
    quad(p, [(-SLOT, low, far), (SLOT, low, far), (SLOT, low, at(low)[1]), (-SLOT, low, at(low)[1])], "edge", (0, 1, 0))
    quad(p, [(-SLOT, low, far), (SLOT, low, far), (SLOT, hi, far), (-SLOT, hi, far)], "edge", (0, 0, 1))
    x, z = CUPOLA
    hide.lid([(-1.384, far), (1.384, far)] + UPPER[2:], [(x - 0.31, z - 0.31), (x + 0.31, z - 0.31), (x + 0.31, z + 0.31), (x - 0.31, z + 0.31)], hi)
    on_the_roof(p, hide, burnt)
    for side in (1, -1):
        for i in range(4):
            foot = (side * (1.22 + 0.10 * i), 2.62, 0.62 - 0.12 * i)
            p.box((foot[0] - 0.02, 2.54, foot[2] - 0.30), (foot[0] + 0.02, 2.58, foot[2]), "chassis")
            way = Matrix.Translation(foot) @ Matrix.Rotation(math.radians(side * (8 + 14 * i)), 4, "Y") @ Matrix.Rotation(math.radians(62), 4, "X")
            p.lathe([("edge", [(0.0, -0.04), (0.046, -0.04), (0.046, 0.22)]), ("dark", [(0.037, 0.22), (0.037, 0.12), (0.0, 0.12)])], way, 8)
        # Rails to climb by, and spare links on the slanting front corners
        rail = side * 1.62
        for z in (-3.05, -2.45, -1.85):
            p.box((rail - 0.05, 1.98, z), (rail + 0.05, 2.02, z + 0.04), "chassis")
    for a, b in ((-1.12, -0.08), (0.08, 1.12)):
        p.box((a, 2.02, -4.02), (b, 2.56, -3.78), "can", "can", 0.02)
        p.box(((a + b) / 2 - 0.05, 2.44, -4.04), ((a + b) / 2 + 0.05, 2.50, -4.02), "chassis")
    if burnt:
        inside_turret(p)


def on_the_roof(p: Part, hide: Hide, burnt: bool) -> None:
    hi = ROOF
    # The gunner's sight for shooting at what can be seen
    hide.box((-0.94, hi - 0.02, -0.76), (-0.46, hi + 0.15, -0.16), "-y")
    p.face([(-0.89, hi + 0.03, -0.158), (-0.51, hi + 0.03, -0.158), (-0.51, hi + 0.12, -0.158), (-0.89, hi + 0.12, -0.158)],
           [(0, 1), (1, 1), (1, 0), (0, 0)], "glass", FLAT)
    x, z = CUPOLA
    at = frame((x, 0, z), "y")
    p.lathe([("plain", [(0.46, hi - 0.02), (0.46, 3.30), (0.40, 3.34), (0.0, 3.35)])], at, 8)
    p.box((x - 0.20, 3.345, z - 0.24), (x + 0.20, 3.365, z + 0.16), "edge")
    for name in blocks():
        block(p, name)
    for turn in (45, 135, 225, 315):
        aside = Matrix.Translation((x, 0, z)) @ Matrix.Rotation(math.radians(turn), 4, "Y")
        quad(p, [aside @ Vector((q, y, 0.429)) for q, y in ((-0.12, 3.09), (0.12, 3.09), (0.12, 3.17), (-0.12, 3.17))],
             "glass", aside.to_3x3() @ Vector((0, 0, 1)))
    # The commander's own sight, on its mast
    p.lathe([("edge", [(0.13, hi), (0.13, hi + 0.10)]), ("plain", [(0.115, hi + 0.10), (0.115, hi + 0.36), (0.08, hi + 0.39), (0.0, hi + 0.39)])],
            frame((-0.16, 0, -1.10), "y"), 10)
    quad(p, [(-0.225, hi + 0.17, -0.978), (-0.095, hi + 0.17, -0.978), (-0.095, hi + 0.30, -0.978), (-0.225, hi + 0.30, -0.978)], "glass", (0, 0, 1))
    # The loaders' hatch, and studded mats over the rest
    p.lathe([("edge", [(0.40, 0), (0.40, 0.06), (0.35, 0.09)]), ("plain", [(0.35, 0.09), (0.0, 0.11)])], frame((0.72, hi, -1.35), "y"), 14)
    for x0, z0, x1, z1 in ((0.42, -0.86, 1.40, -0.22), (0.10, -2.92, 1.40, -1.86), (-1.40, -3.16, 0.04, -2.50), (-1.40, -1.40, -0.34, -0.84),
                           (0.10, -3.60, 1.10, -3.00), (-1.10, -3.60, 0.04, -3.22)):
        p.box((x0, hi, z0), (x1, hi + 0.045, z1), "edge", "mat")
    # The radar that measures how fast each shell leaves, over the gun
    p.box((-0.16, hi, -0.52), (0.16, hi + 0.16, -0.10), "edge", "edge", 0.02)
    p.box((-0.12, hi + 0.03, -0.10), (0.12, hi + 0.13, -0.085), "dark")
    tall = 0.5 if burnt else 1.9
    for q in (-1.05, 1.30):
        p.lathe([("rubber", [(0.05, hi), (0.035, hi + 0.12), (0.010, hi + 0.16), (0.006, hi + tall), (0.0, hi + tall)])], frame((q, 0, -3.42 if q < 0 else -3.20), "y"), 6)


def gun(mount: Part, barrel: Part) -> None:
    """The 155 mm gun, 52 times as long as it is wide, and the breech between the crew."""
    y, z = TURRET[1] + GUN_Y, TURRET[2] + GUN_Z
    # A drum that fills the slot whichever way the gun points, and the collar on it
    drum = frame((0, y, z), "x")
    half = SLOT - 0.01
    mount.lathe([("plain", [(0.0, -half), (DRUM, -half), (DRUM, half), (0.0, half)])], drum, 20)
    mount.lathe([("edge", [(0.27, z + 0.30), (0.27, z + 0.62)]), ("plain", [(0.27, z + 0.62), (0.22, z + 1.10), (0.18, z + 1.14)])], frame((0, y, 0), "z"), 16)
    for x in (-0.17, 0.17):  # the cylinders that take up the kick
        mount.lathe([("chassis", [(0.055, z + 0.35), (0.055, z + 1.30), (0.03, z + 1.32), (0.0, z + 1.32)])], frame((x, y + 0.17, 0), "z"), 10)
    # The guard that keeps the crew clear of the breech
    for side in (1, -1):
        a, b = span(side, 0.24, 0.27)
        mount.box((a, y - 0.24, -1.06), (b, y - 0.08, z - 0.36), "edge", "edge")
    mount.box((-0.27, y - 0.27, -1.06), (0.27, y - 0.24, z - 0.36), "edge", "edge")
    # The breech ring, open at the back
    ahead = z - 0.30
    for lo, hi in (((-0.20, y + 0.10, BREECH), (0.20, y + 0.22, ahead)), ((-0.20, y - 0.23, BREECH), (0.20, y - 0.10, ahead)),
                   ((-0.20, y - 0.10, BREECH), (-0.10, y + 0.10, ahead)), ((0.10, y - 0.10, BREECH), (0.20, y + 0.10, ahead))):
        barrel.box(lo, hi, "bright" if lo[1] > y else "chassis", "chassis")
    bore = [(-0.10, y - 0.10), (0.10, y - 0.10), (0.10, y + 0.10), (-0.10, y + 0.10)]
    for (xa, ya), (xb, yb) in zip(bore, bore[1:] + bore[:1]):
        quad(barrel, [(xa, ya, BREECH), (xb, yb, BREECH), (xb, yb, ahead), (xa, ya, ahead)], "dark", (-(xa + xb), 2 * y - ya - yb, 0))
    quad(barrel, [(q[0], q[1], ahead) for q in bore], "dark", (0, 0, -1))
    # The tube, with the bulge that draws the smoke out and a long brake full of slots
    brake = MUZZLE - 0.95
    barrel.lathe([("plain", [(0.165, z + 0.80), (0.150, 2.60), (0.142, 3.30)]), ("edge", [(0.142, 3.30), (0.195, 3.38), (0.195, 4.20), (0.138, 4.32)]),
                  ("plain", [(0.138, 4.32), (0.115, brake)]), ("edge", [(0.150, brake), (0.150, brake + 0.06), (0.128, brake + 0.07)])],
                 frame((0, y, 0), "z"), 16)
    for i in range(5):
        a = brake + 0.07 + i * 0.165
        barrel.lathe([("dark", [(0.112, a), (0.112, a + 0.075)]), ("edge", [(0.112, a + 0.075), (0.140, a + 0.075), (0.140, a + 0.165), (0.112, a + 0.165)])],
                     frame((0, y, 0), "z"), 16)
    barrel.lathe([("edge", [(0.150, MUZZLE - 0.055), (0.150, MUZZLE), (0.078, MUZZLE)]), ("dark", [(0.078, MUZZLE), (0.078, MUZZLE - 0.3), (0.0, MUZZLE - 0.3)])],
                 frame((0, y, 0), "z"), 16)


def octagon(half: float) -> list[tuple[float, float]]:
    """The turret's basket from above: x and z of its corners, about the ring."""
    r = half / math.cos(math.pi / 8)
    return [(r * math.sin((i + 0.5) / 8 * math.tau), TURRET[2] + r * math.cos((i + 0.5) / 8 * math.tau)) for i in range(8)]


def inside_turret(p: Part) -> None:
    """What is left of it in a wreck."""
    top = CEILING
    wall(p, "z", FRONT, (-WIDE, WIDE), (DECK, top), [(GUNNERS, LOOK)], -1, "pale")
    wall(p, "x", WIDE, (BACK, FRONT), (DECK, top), [((z - LOADER_WIDE, z + LOADER_WIDE), LOOK) for z in sorted(LOADERS_SEE.values())], -1, "white")
    quad(p, [(-WIDE, DECK, BACK), (-WIDE, DECK, FRONT), (-WIDE, top, FRONT), (-WIDE, top, BACK)], "white", (1, 0, 0))
    quad(p, [(-WIDE, DECK, BACK), (WIDE, DECK, BACK), (WIDE, top, BACK), (-WIDE, top, BACK)], "white", (0, 0, 1))
    ring = octagon(BASKET)
    shelf = DECK + 0.012  # just clear of the hull's own deck
    for i in range(8):
        a, b = ring[i], ring[(i + 1) % 8]
        quad(p, [(a[0], FLOOR, a[1]), (b[0], FLOOR, b[1]), (b[0], shelf, b[1]), (a[0], shelf, a[1])], "white", (-(a[0] + b[0]), 0, 2 * TURRET[2] - a[1] - b[1]))
    for i in range(1, 7, 2):
        quad(p, [(q[0], FLOOR, q[1]) for q in (ring[0], ring[i], ring[i + 1], ring[(i + 2) % 8])], "floor", (0, 1, 0))
    # The shelf round the basket: a frame from its box to the walls, and a triangle in each corner of the box
    x0, x1, z0, z1 = -BASKET, BASKET, TURRET[2] - BASKET, TURRET[2] + BASKET
    for a, b, c, d in ((-WIDE, WIDE, BACK, z0), (-WIDE, WIDE, z1, FRONT), (-WIDE, x0, z0, z1), (x1, WIDE, z0, z1)):
        quad(p, [(a, shelf, c), (b, shelf, c), (b, shelf, d), (a, shelf, d)], "edge", (0, 1, 0))
    cut = BASKET * math.tan(math.pi / 8)
    for sx, sz in ((1, 1), (1, -1), (-1, 1), (-1, -1)):
        cx, cz = sx * BASKET, TURRET[2] + sz * BASKET
        quad(p, [(cx, shelf, cz), (sx * cut, shelf, cz), (cx, shelf, TURRET[2] + sz * cut)], "edge", (0, 1, 0))
    # The ceiling, with a hole under the cupola
    x, z = CUPOLA
    r, crown = 0.31, 3.30
    for a, b, c, d in ((-WIDE, x - r, BACK, FRONT), (x + r, WIDE, BACK, FRONT), (x - r, x + r, BACK, z - r), (x - r, x + r, z + r, FRONT)):
        quad(p, [(a, top, c), (b, top, c), (b, top, d), (a, top, d)], "white", (0, -1, 0))
    for axis, at, inward in (("z", z + r, -1), ("z", z - r, 1), ("x", x + r, -1), ("x", x - r, 1)):
        middle = x if axis == "z" else z
        wall(p, axis, at, (middle - r, middle + r), (top, crown), [((middle - PERISCOPE, middle + PERISCOPE), SEES)], inward, "pale")
    quad(p, [(x - r, crown, z - r), (x + r, crown, z - r), (x + r, crown, z + r), (x - r, crown, z + r)], "pale", (0, -1, 0))
    # The gunner's place: a screen, a keyboard, hand grips and the eyepiece of the sight
    gx = GUNNER[0]
    p.box((gx - 0.28, 1.84, -0.34), (gx + 0.24, 2.18, -0.24), "edge", "edge")
    p.face([(gx + 0.22, 1.86, -0.342), (gx - 0.26, 1.86, -0.342), (gx - 0.26, 2.16, -0.342), (gx + 0.22, 2.16, -0.342)],
           [(1, 1), (0, 1), (0, 0), (1, 0)], "panel", FLAT)
    p.box((gx - 0.20, 1.76, -0.50), (gx + 0.18, 1.81, -0.24), "chassis")
    for i in range(6):
        p.box((gx - 0.17 + i * 0.055, 1.81, -0.46), (gx - 0.13 + i * 0.055, 1.82, -0.32), "bright" if i % 3 else "rubber")
    p.box((gx - 0.10, 2.62, -0.40), (gx + 0.10, 2.92, -0.10), "edge", "edge")
    # The commander's: a radio on the wall
    p.box((-WIDE, 2.30, -2.10), (-WIDE + 0.16, 2.74, -1.50), "can", "edge")
    for i in range(3):
        p.box((-WIDE + 0.16, 2.40 + i * 0.10, -2.04), (-WIDE + 0.17, 2.44 + i * 0.10, -1.94), ("glow", "tail", "bright")[i])
        p.box((-WIDE + 0.16, 2.40 + i * 0.10, -1.86), (-WIDE + 0.17, 2.45 + i * 0.10, -1.58), "dark")
    # The charges stand in their racks across the back, ends outwards
    for row in range(5):
        for i in range(12):
            q = -1.20 + i * 0.218
            at = frame((q, 1.95 + row * 0.205, BACK), "z")
            p.lathe([("edge", [(0.094, 0.0), (0.094, 0.05), (0.082, 0.05)])], at, 10)
            p.disc("dark", 0.082, 0.004, at, 10)
    # The lift that brings shells up from the hull, beside the breech
    p.box((0.24, FLOOR, -1.62), (0.44, 1.62, -1.36), "chassis", "chassis")
    p.box((0.22, 1.62, -2.20), (0.46, 1.68, -1.10), "edge", "edge")
    for q in (0.22, 0.43):
        p.box((q, 1.68, -2.20), (q + 0.03, 1.76, -1.10), "chassis")
    p.box((WIDE - 0.14, 1.90, -0.50), (WIDE, 2.24, -0.16), "can", "can")
    for name, (x, y, z) in (("gunner", GUNNER), ("commander", COMMANDER), *LOADERS.items()):
        seat(p, (x, y, z), True)
        p.box((x - 0.04, FLOOR, z - 0.04), (x + 0.04, y - 0.12, z + 0.04), "chassis")
    for q, z in ((0.10, -0.75), (0.10, -2.20), (-0.95, -1.00)):
        p.box((q, top - 0.04, z), (q + 0.20, top, z + 0.20), "glow")


def bays(low: float, high: float, count: int):
    """Even pieces of a wall, so that the paint on each is as fine as the next."""
    for i in range(count):
        yield low + (high - low) * i / count, low + (high - low) * (i + 1) / count


def drivers_wall(p: Part) -> None:
    """On the driver's left there is the engine instead of a tank's ammunition."""
    x = -0.04
    note(p, 4, (x - 0.004, 1.42, 1.80), (0, 0, 1), (0, 1, 0), 0.20)
    p.box((x - 0.09, 0.80, 1.62), (x, 1.20, 2.02), "can", "edge")
    handle(p, (x - 0.09, 0.90, 1.70), (x - 0.09, 1.10, 1.70), (-0.03, 0, 0), "bright")
    for i, region in enumerate(("hose", "cable", "wire")):
        cable(p, [(x - 0.03, 1.20, 1.74 + i * 0.09), (x - 0.025, 1.28, 1.76 + i * 0.09), (x - 0.02, 1.30 + i * 0.03, 1.95 + i * 0.05), (x - 0.02, 1.28 + i * 0.03, 2.43)], 0.011, region)
    p.box((x - 0.12, 0.62, 2.10), (x, 0.90, 2.40), "canvas", "canvas", 0.02)


def crew_compartment(p: Part, panels: list[dict]) -> None:
    """The big room in the turret: gunner and commander on the right, two loaders on the left, charges across the back."""
    top, middle, shelf = CEILING, TURRET[2], DECK + 0.012
    # The front, with the gun between the gunner's side and the loaders'
    wall(p, "z", FRONT, (-WIDE, -SLOT), (DECK, top), [(GUNNERS, LOOK)], -1, "pale")
    for a, b in ((-SLOT, SLOT), (SLOT, WIDE)):
        quad(p, [(a, DECK, FRONT), (b, DECK, FRONT), (b, top, FRONT), (a, top, FRONT)], "pale", (0, 0, -1))
    for (a, b), z in zip(bays(BACK, FRONT, 2), sorted(LOADERS_SEE.values())):
        hole = (z - LOADER_WIDE, z + LOADER_WIDE)
        wall(p, "x", WIDE, (a, b), (DECK, top), [(hole, LOOK)], -1, "white")
        periscope(p, "x", WIDE, hole, LOOK, -1)
        quad(p, [(-WIDE, DECK, a), (-WIDE, DECK, b), (-WIDE, top, b), (-WIDE, top, a)], "white", (1, 0, 0))
    periscope(p, "z", FRONT, GUNNERS, LOOK, -1)
    for a, b in bays(-WIDE, WIDE, 2):
        quad(p, [(a, DECK, BACK), (b, DECK, BACK), (b, top, BACK), (a, top, BACK)], "edge", (0, 0, 1))
    # The basket down in the hull, and the shelf round it
    ring = octagon(BASKET)
    for i in range(8):
        a, b = ring[i], ring[(i + 1) % 8]
        quad(p, [(a[0], FLOOR, a[1]), (b[0], FLOOR, b[1]), (b[0], shelf, b[1]), (a[0], shelf, a[1])], "lining", (-(a[0] + b[0]), 0, 2 * middle - a[1] - b[1]))
    for i in range(1, 7, 2):
        quad(p, [(q[0], FLOOR, q[1]) for q in (ring[0], ring[i], ring[i + 1], ring[(i + 2) % 8])], "floor", (0, 1, 0))
    x0, x1, z0, z1 = -BASKET, BASKET, middle - BASKET, middle + BASKET
    for a, b, c, d in ((-WIDE, WIDE, BACK, z0), (-WIDE, WIDE, z1, FRONT), (-WIDE, x0, z0, z1), (x1, WIDE, z0, z1)):
        quad(p, [(a, shelf, c), (b, shelf, c), (b, shelf, d), (a, shelf, d)], "edge", (0, 1, 0))
    cut = BASKET * math.tan(math.pi / 8)
    for sx, sz in ((1, 1), (1, -1), (-1, 1), (-1, -1)):
        cx, cz = sx * BASKET, middle + sz * BASKET
        quad(p, [(cx, shelf, cz), (sx * cut, shelf, cz), (cx, shelf, middle + sz * cut)], "edge", (0, 1, 0))
    # The dark opening that the breech sinks into when the gun points high
    quad(p, [(-0.32, shelf + 0.003, z1), (0.32, shelf + 0.003, z1), (0.32, shelf + 0.003, FRONT), (-0.32, shelf + 0.003, FRONT)], "dark", (0, 1, 0))
    quad(p, [(-0.32, 1.00, z1 - 0.003), (0.32, 1.00, z1 - 0.003), (0.32, shelf + 0.003, z1 - 0.003), (-0.32, shelf + 0.003, z1 - 0.003)], "dark", (0, 0, -1))
    for side in (1, -1):
        a, b = span(side, 0.32, 0.35)
        p.box((a, shelf, z1), (b, shelf + 0.03, FRONT), "chassis", "chassis")
        p.box((a, 1.00, z1 - 0.02), (b, shelf + 0.03, z1), "chassis", "chassis")
    # The ceiling, with a hole under the cupola
    x, z = CUPOLA
    r, crown = 0.31, 3.30
    for a, b, c, d in ((-WIDE, x - r, BACK, middle), (-WIDE, x - r, middle, FRONT), (x + r, 0.48, BACK, middle), (x + r, 0.48, middle, FRONT),
                       (0.48, WIDE, BACK, middle), (0.48, WIDE, middle, FRONT), (x - r, x + r, BACK, z - r), (x - r, x + r, z + r, FRONT)):
        quad(p, [(a, top, c), (b, top, c), (b, top, d), (a, top, d)], "white", (0, -1, 0))
    for axis, at, inward in (("z", z + r, -1), ("z", z - r, 1), ("x", x + r, -1), ("x", x - r, 1)):
        about = x if axis == "z" else z
        hole = (about - PERISCOPE, about + PERISCOPE)
        wall(p, axis, at, (about - r, about + r), (top, crown), [(hole, SEES)], inward, "pale")
        periscope(p, axis, at, hole, SEES, inward)
    quad(p, [(x - r, crown, z - r), (x + r, crown, z - r), (x + r, crown, z + r), (x - r, crown, z + r)], "pale", (0, -1, 0))
    for panel in panels:
        if panel["place"] == "turret":
            panel_mesh(p, panel)
    for x, y, z in (GUNNER, COMMANDER, *LOADERS.values()):
        seat(p, (x, y, z), False)
        p.lathe([("chassis", [(0.045, 0.0), (0.040, y - FLOOR - 0.15)])], frame((x, FLOOR, z), "y"), 8)
    # Bolts round the ring that the turret turns on
    for i in range(24):
        a = (i + 0.5) / 24 * math.tau
        x, z = 1.07 * math.sin(a), middle + 1.07 * math.cos(a)
        if abs(x) > 0.36 and max(abs(math.sin(a)), abs(math.cos(a))) < 0.93:
            p.lathe([("bright", [(0.013, 0.0), (0.013, 0.010), (0.0, 0.012)])], frame((x, shelf, z), "y"), 6)
    gunners_things(p, shelf)
    commanders_things(p)
    loaders_things(p, shelf)
    charges(p)
    for q, z in ((0.10, -1.05), (0.10, -2.30), (-1.05, -0.90)):
        lamp(p, (q, top - 0.002, z), "-y")


def gunners_things(p: Part, shelf: float) -> None:
    """The console that carries the screen and the grips, the eyepieces, the fuses, and a handwheel for when the power fails."""
    gx = -0.66
    p.box((gx - 0.24, shelf, -0.42), (gx + 0.22, 2.06, FRONT), "edge", "edge")
    p.lathe([("chassis", [(0.022, 0.0), (0.018, 0.06)])], frame((gx, shelf, -0.61), "y"), 8)
    p.box((gx - 0.13, 2.60, -0.42), (gx + 0.13, CEILING, FRONT), "can", "edge", 0.02)
    for side in (1, -1):
        p.lathe([("chassis", [(0.030, 0.0), (0.030, 0.05)]), ("cushion", [(0.030, 0.05), (0.040, 0.075), (0.028, 0.08)]), ("dark", [(0.028, 0.08), (0.0, 0.05)])],
                frame((gx + side * 0.045, 2.665, -0.42), "-z"), 12)
    p.box((gx - 0.09, 2.705, -0.49), (gx + 0.09, 2.735, -0.42), "cushion", "cushion", 0.01)
    p.box((-1.24, shelf, -0.40), (-1.06, 2.04, FRONT), "edge", "edge")
    handwheel(p, frame((-1.15, 1.95, -0.40), "-z"))
    plate(p, "fuses", (2.12, -0.95), (2.44, -0.45), "x", (-WIDE, -WIDE + 0.07))
    note(p, 0, (-WIDE + 0.004, 2.56, -0.70), (0, 0, -1), (0, 1, 0), 0.24)
    for i, region in enumerate(("cable", "wire", "hose")):
        cable(p, [(-WIDE + 0.035, 2.12, -0.55 - i * 0.08), (-WIDE + 0.03, 2.02 - i * 0.02, -0.48 - i * 0.06), (-WIDE + 0.03, 1.96 - i * 0.03, -0.30), (-1.20, 1.93 - i * 0.03, -0.10)], 0.010, region)


def commanders_things(p: Part) -> None:
    """Two radios on the wall, an arm that holds the screen, and wires along the roof."""
    plate(p, "radio", (2.30, -2.24), (2.74, -1.70), "x", (-WIDE, -WIDE + 0.17))
    for y in (2.42, 2.62):
        handle(p, (-WIDE + 0.172, y, -2.28), (-WIDE + 0.172, y + 0.08, -2.28), (0.03, 0, 0), "bright")
    p.box((-WIDE, 2.55, -1.54), (-0.93, 2.59, -1.50), "chassis", "chassis")
    p.box((-0.85, 2.50, -1.56), (-0.65, 2.62, -1.48), "chassis", "chassis")
    for i, region in enumerate(("cable", "wire", "hose")):
        cable(p, [(-WIDE + 0.08, 2.74, -2.12 + i * 0.12), (-WIDE + 0.05, 2.80, -2.10 + i * 0.12), (-WIDE + 0.025, 2.83 + i * 0.026, -1.90 + i * 0.1),
                  (-WIDE + 0.022, 2.83 + i * 0.026, -1.0), (-WIDE + 0.022, 2.83 + i * 0.026, FRONT - 0.02)], 0.010, region)
    cable(p, [(-0.93, 2.60, -1.50), (-1.10, 2.52, -1.46), (-1.25, 2.62, -1.44), (-WIDE + 0.02, 2.80, -1.44)], 0.007)
    plate(p, "aid", (2.20, -1.52), (2.42, -1.30), "x", (-WIDE, -WIDE + 0.06))
    p.box((-WIDE, 1.812, -2.70), (-WIDE + 0.30, 2.10, -2.36), "canvas", "canvas", 0.02)


def loaders_things(p: Part, shelf: float) -> None:
    """The lift that brings shells up from the hull to a tray beside the breech, and what the loaders keep by them."""
    p.box((0.25, FLOOR, -1.80), (0.43, 1.66, -1.50), "can", "edge")
    p.box((0.22, FLOOR, -1.84), (0.46, FLOOR + 0.05, -1.46), "chassis", "chassis")
    p.lathe([("bright", [(0.032, 0.0), (0.032, 0.16)])], frame((0.34, 1.62, -1.65), "y"), 10)
    note(p, 3, (0.432, 1.40, -1.65), (0, 0, 1), (0, 1, 0), 0.16)
    for q in (0.225, 0.435):
        p.box((q, 1.745, -2.24), (q + 0.02, 1.835, -1.06), "edge", "edge")
    for i in range(7):
        p.lathe([("bright", [(0.0, 0.0), (0.022, 0.0), (0.022, 0.19), (0.0, 0.19)])], frame((0.245, 1.79, -2.18 + i * 0.18), "x"), 8)
    p.box((0.24, 1.72, -2.24), (0.44, 1.75, -1.06), "chassis", "chassis")
    cable(p, [(0.34, 1.10, -1.50), (0.34, 1.02, -1.40), (0.36, 0.90, -1.20), (0.40, 0.76, -1.10)], 0.018, "hose", 6)
    # Hand things: a headset, bags, bottles and something to hold on to
    headset(p, (0.52, 2.74, FRONT))
    p.box((0.62, shelf, -0.36), (0.92, 2.04, FRONT), "can", "edge")
    handle(p, (0.70, 2.04, -0.20), (0.84, 2.04, -0.20), (0, 0.035, 0), "bright")
    p.box((1.02, shelf, -0.40), (WIDE, 2.08, -0.10), "canvas", "canvas", 0.02)
    for z in (-1.12, -2.26):
        extinguisher(p, (WIDE - 0.08, shelf, z), 0.28)
    p.box((WIDE - 0.14, shelf, -2.00), (WIDE, 2.10, -1.66), "canvas", "canvas", 0.02)
    p.box((WIDE - 0.146, 1.95, -1.87), (WIDE - 0.138, 2.02, -1.80), "bright")
    p.lathe([("can", [(0.36, 0.0), (0.36, 0.016), (0.0, 0.016)])], frame((0.72, CEILING, -1.45), "-y"), 18)
    handle(p, (0.62, CEILING - 0.016, -1.62), (0.82, CEILING - 0.016, -1.62), (0, -0.045, 0), "bright")
    handle(p, (0.62, CEILING, -0.60), (0.94, CEILING, -0.60), (0, -0.05, 0))
    handle(p, (0.62, CEILING, -2.25), (0.94, CEILING, -2.25), (0, -0.05, 0))
    for i, region in enumerate(("hose", "cable")):
        cable(p, [(WIDE - 0.02, 2.84 + i * 0.03, BACK + 0.20), (WIDE - 0.02, 2.84 + i * 0.03, -1.4), (WIDE - 0.02, 2.84 + i * 0.03, -0.12), (1.20, 2.84 + i * 0.03, FRONT - 0.02), (0.95, 2.70, FRONT - 0.02), (0.92, 2.46, FRONT - 0.02)], 0.010, region)
    note(p, 1, (0.77, 2.66, FRONT - 0.004), (-1, 0, 0), (0, 1, 0), 0.22)


def charges(p: Part) -> None:
    """They stand in their racks across the back, ends outwards, with a few gone."""
    for row in range(5):
        for i in range(12):
            at = frame((-1.20 + i * 0.218, 1.95 + row * 0.205, BACK), "z")
            p.lathe([("chassis", [(0.096, 0.0), (0.096, 0.07), (0.084, 0.07)])], at, 10)
            if (row * 5 + i * 7) % 11:
                p.disc("base", 0.083, 0.055, at, 10)
            else:
                p.disc("dark", 0.083, 0.004, at, 10)
    for i in range(5):
        q = -1.20 + (i * 3 - 0.5) * 0.218
        p.box((q - 0.014, 1.84, BACK), (q + 0.014, 2.87, BACK + 0.085), "edge", "edge")
    for y in (1.815, 2.862):
        p.box((-1.32, y, BACK), (1.32, y + 0.028, BACK + 0.09), "edge", "edge")
    for a, b in bays(-0.60, 0.60, 4):
        quad(p, [(a, 1.818, BACK + 0.092), (b, 1.818, BACK + 0.092), (b, 1.841, BACK + 0.092), (a, 1.841, BACK + 0.092)], "hazard", (0, 0, 1))


def insides() -> tuple[Sheet, list[Part]]:
    """The driver's compartment, which is the Leopard's, and the inside of the turret about its ring."""
    panels, _ = read_layout("pzh")
    s = inside_sheet(91, panels, notes=(*NOTES[:3], ("SHELL", "LIFT"), ("ENGINE", "BEHIND")))
    below, above = Part("pzh_inside", s), Part("pzh_turret_inside", s)
    drivers_place(below, False, rounds=False, plain=False)
    drivers_fittings(below, panels, rounds=False)
    drivers_wall(below)
    crew_compartment(above, panels)
    return s, [below, around(above, *TURRET)]


# --- Shells -------------------------------------------------------------------------------------

def a_shell(p: Part, start: float, big: float = 1.0, body: str = "shell") -> None:
    """A 155 mm shell along +Z, from its base."""
    def points(*at):
        return [(r * big, start + z * big) for r, z in at]
    p.disc("base", 0.070 * big, 0.0, frame((0, 0, start), "-z"), 14)
    p.lathe([(body, points((0.070, 0.0), (0.077, 0.05))), ("copper", points((0.080, 0.05), (0.080, 0.09))), (body, points((0.077, 0.09), (0.077, 0.36))),
             ("yellow", points((0.077, 0.36), (0.075, 0.40))), (body, points((0.075, 0.40), (0.052, 0.58), (0.031, 0.68))),
             ("bright", points((0.031, 0.68), (0.026, 0.74), (0.0, 0.77)))], frame((0, 0, 0), "z"), 14)


def loading_parts(s: Sheet) -> list[Part]:
    """What shuts the breech, about where shells go in; a shell with its charge behind it, about the middle of the base; and a shell in flight."""
    wedge = Part("pzh_breech", s)
    wedge.box((-0.098, -0.098, 0.03), (0.098, 0.098, 0.16), "bright", "chassis")
    wedge.box((-0.05, -0.03, 0.022), (0.05, 0.03, 0.03), "chassis")
    turn = Matrix.Rotation(math.pi, 4, "Y") @ Matrix.Translation((0, 0, -0.55))  # things that fly point along -Z
    parts = [wedge]
    for loaded, name, body in (("howitzer", "howitzer_shell", "shell"), ("thermite", "howitzer_incendiary_shell", "pale"), ("mines", "howitzer_mine_shell", "sand"),
                               ("smoke", "howitzer_smoke_shell", "green_shell"), ("illumination", "howitzer_illumination_shell", "white_shell")):
        ready, flying = Part(f"pzh_round_{loaded}", s), Part(name, s)
        ready.disc("ends", 0.072, 0.0, frame((0, 0, 0), "-z"), 12)
        ready.lathe([("charge", [(0.072, 0.0), (0.072, 0.34), (0.0, 0.34)])], frame((0, 0, 0), "z"), 12)
        a_shell(ready, 0.34, body=body)
        a_shell(flying, 0.0, 1.5, body)
        flying.faces = [([turn @ v for v in pts], uvs) for pts, uvs in flying.faces]
        parts += [ready, flying]
    return parts


# --- Windows ------------------------------------------------------------------------------------

def shutters(s: Sheet) -> list[Part]:
    """Steel plates that slide down over the holes, one part for each window of PZH."""
    x, z = CUPOLA
    r, h, (low, high) = 0.31, PERISCOPE, SEES
    plates = {"driver": [((a, DRIVER_SEES[0], 2.42), (b, DRIVER_SEES[1], 2.44)) for a, b in DRIVERS],
              "gunner": [((GUNNERS[0], LOOK[0], -0.08), (GUNNERS[1], LOOK[1], -0.06))],
              "commander": [((x - h, low, z + r - 0.03), (x + h, high, z + r - 0.01)), ((x - r + 0.01, low, z - h), (x - r + 0.03, high, z + h)),
                            ((x + r - 0.03, low, z - h), (x + r - 0.01, high, z + h)), ((x - h, low, z - r + 0.01), (x + h, high, z - r + 0.03))]}
    for name, at in LOADERS_SEE.items():
        plates[name] = [((1.32, LOOK[0], at - LOADER_WIDE), (1.34, LOOK[1], at + LOADER_WIDE))]
    parts = []
    for name, boxes in plates.items():
        p = Part(f"pzh_shutter_{name}", s)
        for lo, hi in boxes:
            p.box(lo, hi, "chassis", "chassis")
        parts.append(p)
    return parts


def blocks() -> dict:
    """The small windows as they look from outside: for each, its four corners and which way it faces."""
    x, z = CUPOLA
    out = {}
    r, w = 0.429, 0.15
    for name, (dx, dz) in {"commander": (0, 1), "commander_2": (-1, 0), "commander_3": (1, 0), "commander_4": (0, -1)}.items():
        out[name] = [Vector((x + dx * r + dz * q, y, z + dz * r + dx * q)) for q, y in ((-w, 3.08), (w, 3.08), (w, 3.19), (-w, 3.19))], (dx, 0, dz)

    def aside(z, y):
        share = (y - DECK - 0.08) / (ROOF - DECK - 0.08)
        return Vector((1.62 - 0.10 * share + 0.012, y, z))
    for name, at in LOADERS_SEE.items():
        out[name] = [aside(at - 0.18, 2.52), aside(at + 0.18, 2.52), aside(at + 0.18, 2.66), aside(at - 0.18, 2.66)], (1, 0.1, 0)
    return out


def block(p: Part, name: str) -> None:
    """What is behind the glass of one: a black rim, and the dark inside."""
    corners, out = blocks()[name]
    middle = sum(corners, Vector()) / 4
    away = Vector(out).normalized()
    quad(p, [middle + (c - middle) * 1.12 - away * 0.007 for c in corners], "rubber", out)
    quad(p, [c - away * 0.003 for c in corners], "glass", out)


def glass() -> list[Part]:
    """A pane behind each shutter. Which corner comes first does not matter: they are drawn from both sides."""
    def facing(x0, x1, y0, y1, z):
        return [(x0, y0, z), (x1, y0, z), (x1, y1, z), (x0, y1, z)]

    def beside(x, y0, y1, z0, z1):
        return [(x, y0, z0), (x, y0, z1), (x, y1, z1), (x, y1, z0)]

    x, z = CUPOLA
    r, h = 0.305, PERISCOPE
    panes = {"driver": facing(DRIVERS[0][0], DRIVERS[-1][1], *DRIVER_SEES, 2.445), "gunner": facing(*GUNNERS, *LOOK, -0.055),
             "commander": facing(x - h, x + h, *SEES, z + r), "commander_2": beside(x - r, *SEES, z - h, z + h),
             "commander_3": beside(x + r, *SEES, z - h, z + h), "commander_4": facing(x - h, x + h, *SEES, z - r)}
    for name, at in LOADERS_SEE.items():
        panes[name] = beside(1.345, *LOOK, at - LOADER_WIDE, at + LOADER_WIDE)
    parts = window_panes("pzh", {f"glass_{name}": [Vector(c) for c in corners] for name, corners in panes.items()})
    outside_too = blocks()
    for p in parts:
        name = p.name.removeprefix("pzh_glass_")
        if name in outside_too:
            quad(p, outside_too[name][0], "glass", outside_too[name][1])
    return parts


# --- Running gear -------------------------------------------------------------------------------

def loop():
    return track_loop((SPROCKET, *ROLLERS, IDLER), WHEELS, WHEEL, SHOE, LINKS)


def running_gear(s: Sheet) -> dict[str, Part]:
    return {"wheel": turned(s, "pzh_wheel", WHEEL, "wheel", 0.27), "front": sprocket(s, "pzh_roller_front", SPROCKET[2] - 0.04, 0.25),
            "rear": turned(s, "pzh_roller_rear", IDLER[2], "hub", 0.24), "link": link(s, "pzh_link", SHOE, 0.275, 0.076)}


def wheels_at(gear: dict[str, Part]):
    for side in (1, -1):
        turn = Matrix.Identity(4) if side > 0 else Matrix.Rotation(math.pi, 4, "Y")
        for part, z, y in [("wheel", z, WHEEL + SHOE) for z in WHEELS] + [("front", *SPROCKET[:2]), ("rear", *IDLER[:2])]:
            yield gear[part], Matrix.Translation((side * TRACK, y, z)) @ turn


def wreck(s: Sheet) -> Part:
    """What a fire leaves of the hull, in one piece, with the left track run off."""
    p = hull(s, "pzh_wreck", burnt=True)

    def sag(v: Vector) -> None:
        if v.y > 1.7:
            v.y -= 0.04 + 0.03 * math.sin(v.x * 4 + v.z * 2)
    buckle(p, 26, sag)
    gear = running_gear(s)
    for part, at in wheels_at(gear):
        add(p, part, at)
    for at in loop():
        add(p, gear["link"], Matrix.Translation((-TRACK, 0, 0)) @ at)
    for i in range(30):  # lying where it came off
        add(p, gear["link"], Matrix.Translation((TRACK + 0.55 + 0.10 * math.sin(i * 0.4), SHOE / 2, 2.2 - i * 0.178)) @ Matrix.Rotation(
            0.22 * math.cos(i * 0.4), 4, "Y"))
    return p


# --- Pictures -----------------------------------------------------------------------------------

def save_pictures() -> None:
    picture = ["................", ".......b........", "......bbb.......", "......bbc.......", "......dee.......", ".....ddeef......",
               ".....ddeef......", "....dddeeef.....", "....yyyyyyz.....", "....dddeeef.....", "....dddeeef.....", "....dddeeef.....",
               "....dddeeef.....", "....pppppqq.....", "....ddeeeff.....", "................"]
    same = {"b": "c4c8c5", "c": "8d918e", "y": "d6b232", "z": "97791c", "p": "b9763f", "q": "7f4d27"}
    icon("howitzer_shell", picture, same | {"d": "6a7550", "e": "4d5638", "f": "363d27"})
    icon("howitzer_incendiary_shell", picture, same | {"d": "d08a7c", "e": "b8675a", "f": "83443a"})
    icon("howitzer_mine_shell", picture, same | {"d": "b8a470", "e": "a08c5c", "f": "6f6040"})
    icon("howitzer_smoke_shell", picture, same | {"d": "a5bd8d", "e": "8fa878", "f": "64784f", "y": "3a3f36", "z": "262a23"})
    icon("howitzer_illumination_shell", picture, same | {"d": "e6e7df", "e": "cfd0c6", "f": "97988f", "y": "3a3d3a", "z": "262826"})
    # A heap of silvery filings, with rust-red grains in it
    icon("magnesium_thermite", ["................", "................", "................", "................", ".......l........", "......lmr.......",
                                ".....lmmmd......", ".....mrmlmd.....", "....lmmmmrd.....", "...lmmlrmmmd....", "...mrmmmmlmrd...", "..lmmmrmmmmmdd..",
                                ".lmlmmmmlrmmmrd.", ".dmmrmmmmmmddmd.", "..dddddddddddd..", "................"],
         {"l": "e3e6e6", "m": "a9afb0", "d": "6c7273", "r": "a8513a"})


def main() -> None:
    sheet = paint()
    burnt = burn(sheet)
    whole, steer, gear, wrecked = hull(sheet), yoke(sheet, "pzh_steering"), running_gear(sheet), wreck(burnt)
    top, scorched_top, rounds = turret_parts(sheet), turret_parts(burnt, True), loading_parts(sheet)
    for part in [whole, steer, *gear.values(), wrecked, *top, *scorched_top, *rounds, *shutters(sheet), *glass()]:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    lined, (below, above) = insides()
    for part in (below, above):
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    if "preview" in sys.argv:
        new_scene()
    save_pictures()
    image = sheet.save(ASSETS / "textures" / "entity" / "pzh.png")
    finishes("pzh", paint)
    scorched = burnt.save(ASSETS / "textures" / "entity" / "pzh_wreck.png")
    lining = lined.save(ASSETS / "textures" / "entity" / "pzh_inside.png")
    fitted, moving = export_moving()
    if "preview" not in sys.argv:
        return
    mat, soft, small = material(image), material(lining), material(fitted)
    panels, levers = read_layout("pzh")

    def pzh(at: Matrix, turn: float = 0.0, up: float = 0.0) -> None:
        place(whole, mat, at)
        for part, there in turret_at([*top, around(Part("shut", sheet), 0, 0, 0)], turn, up):
            place(part, mat, at @ there)
        ring, tipped = [m for _, m in turret_at(top, turn, up)][:2]
        place(below, soft, at)
        place(above, soft, at @ ring)
        for part, there in place_moving(moving, panels, levers, tipped, ring @ Matrix.Translation(-Vector(TURRET))):
            place(part, small, at @ there)
        breech = [m for _, m in turret_at(top, turn, up)][2] @ Matrix.Translation((0, 0, BREECH - TURRET[2] - GUN_Z))
        place(rounds[0], mat, at @ breech @ Matrix.Translation((0, -0.2, 0)))
        place(rounds[1], mat, at @ breech @ Matrix.Translation((0, 0, -0.55)))
        place(steer, mat, at @ Matrix.Translation(STEERING) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X"))
        for part, there in wheels_at(gear):
            place(part, mat, at @ there)
        belt = Part("belt", sheet)
        for there in loop():
            add(belt, gear["link"], there)
        for side in (1, -1):
            place(belt, mat, at @ Matrix.Translation((side * TRACK, 0, 0)))

    pzh(Matrix.Identity(4))
    pzh(Matrix.Translation((14, 0, 0)), 40, 60)
    place(rounds[2], mat, Matrix.Translation((3.2, 1.4, 6.0)) @ Matrix.Rotation(math.radians(110), 4, "Y"))
    ruined = material(scorched)
    place(wrecked, ruined, Matrix.Translation((-14, 0, 0)))
    for part, there in turret_at(scorched_top, -30, -2.5):
        place(part, ruined, Matrix.Translation((-14, -0.06, 0)) @ there)
    render("pzh", [
        ((7.4, 3.6, 9.6), (0, 1.3, 1.4), 36), ((-6.8, 4.6, -8.0), (0, 1.4, -0.4), 38), ((13.0, 1.8, 1.8), (0, 1.5, 1.8), 34), ((0.5, 11.0, -3.0), (0, 1.6, 1.0), 32),
        ((19.6, 4.4, 9.6), (14, 2.4, 0.0), 34), ((-7.0, 3.6, 8.6), (-14, 1.3, 0.8), 36),
        ((-0.55, 1.50, 2.05), (-0.55, 1.36, 3.05), 18), ((-0.55, 1.50, 2.05), (-0.04, 1.10, 1.95), 18), ((-0.60, 2.42, -0.85), (-0.60, 2.34, 0.15), 18), ((-0.60, 2.42, -0.85), (-0.64, 2.05, -0.50), 18),
        ((-0.60, 2.42, -0.85), (-1.35, 2.25, -0.60), 18), ((-0.60, 2.42, -0.85), (0.4, 2.12, -1.3), 18), ((-0.70, 3.06, -1.95), (-0.70, 3.08, -0.95), 18),
        ((-0.70, 3.08, -1.95), (-0.75, 2.67, -1.58), 18), ((-0.70, 2.70, -1.70), (-1.35, 2.5, -1.95), 18), ((0.66, 2.42, -1.00), (-0.10, 2.10, -0.6), 18),
        ((0.66, 2.42, -1.00), (0.86, 2.30, -0.10), 18), ((0.62, 2.42, -1.93), (0.30, 2.22, -2.9), 18), ((0.62, 2.42, -1.93), (1.30, 2.35, -1.40), 18),
        ((0.62, 2.42, -1.93), (0.10, 1.75, -1.2), 18), ((13.4, 2.42, -0.85), (14.2, 2.0, -1.0), 18),
        ((3.9, 1.9, 7.6), (3.2, 1.4, 6.0), 40)])


if __name__ == "__main__":
    main()
