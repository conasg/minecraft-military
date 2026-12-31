"""
Builds the Leopard 2A4: hull, turret, what is inside them, the 120 mm gun with its rounds, and the running gear.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_leopard.py [-- preview]

Faces +Z, +X is its left, origin on the ground below the middle. Everything here must match LEOPARD in
core/vehicle/Vehicles.java. As in the Bradley, the crew look out through openings in the lining, and the armour outside
is only drawn from its outer side. What is inside is a mesh of its own with its own, finer texture (leopard_inside and
leopard_turret_inside), and its panels come from core/src/main/resources/cockpits/leopard.txt. Below the roof of the hull, whatever turns with the turret must stay inside BASKET.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bpy  # noqa: E402, F401
from mathutils import Matrix, Vector  # noqa: E402

from cockpit_kit import (cable, export_moving, extinguisher, handle, handwheel, headset, inside_sheet, lamp, note, panel_mesh, periscope,  # noqa: E402
                         place_moving, plate, read_layout)
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import (finishes, FLAT, Hide, Livery, add, around, buckle, burn, icon, link, materials, quad, room, seat, span,  # noqa: E402
                         sprocket, track_loop, turned, wall, window_panes, yoke)

TRACK, WHEELS, WHEEL = 1.39, (2.36, 1.54, 0.72, -0.10, -0.92, -1.74, -2.56), 0.35
IDLER, SPROCKET, SHOE = (3.16, 0.74, 0.28), (-3.30, 0.74, 0.31), 0.06
ROLLERS = ((1.95, 1.02, 0.08), (0.31, 1.02, 0.08), (-1.33, 1.02, 0.08))
LINKS = 82
TURRET = (0.0, 1.80, 0.35)
GUN_Y, GUN_Z = 0.42, 1.25  # what the gun tips about, from the ring
BREECH, MUZZLE = 0.85, 5.85  # along Z, with the turret facing forwards
STEERING = (-0.55, 0.98, 2.44)
STEERING_TILT = 50.0
DASH = (-1.02, -0.04, 0.92, 1.204, 2.60)  # x, x, y, y, z
DRIVER, GUNNER, LOADER = (-0.55, 0.60, 1.95), (-0.55, 1.20, 0.70), (0.66, 1.20, 0.05)
COMMANDER = (-0.55, 1.70, -0.25)
# What the crew look out through: narrow periscopes, each at the height of the eyes behind it (SeatSpec)
CUPOLA, SEES, PERISCOPE = (-0.55, -0.15), (2.70, 2.80), 0.15  # x and z, y and y, half its width
DRIVERS = ((-0.98, -0.78), (-0.70, -0.40), (-0.32, -0.12))
DRIVER_SEES = (1.43, 1.55)
GUNNERS, LOADERS = (-0.70, -0.40), (-0.05, 0.25)  # x and x, z and z
BASKET = 0.97  # from the middle of the ring to each of its eight sides
DECK, ROOF, BACK, FRONT = 1.80, 2.66, -0.62, 1.45
LOOK = (2.20, 2.31)

LIVERY = Livery((-4.0, 4.0), (0.4, 3.0), 1.9,
                {"side": (0, 0), "top": (0, 104), "front": (320, 0), "rear": (320, 104)})
Y = 256


def paint() -> Sheet:
    s = Sheet(2804, 512)
    materials(s, Y)
    s.region("case", 0, Y + 124, 48, 32, "b08d57", 0.03).rows((3, 28), 0.7).rows((15,), 0.88)
    s.region("tip", 48, Y + 124, 32, 32, "23262a", 0.03).rows((8,), 1.8)
    s.region("heat", 80, Y + 124, 32, 32, "20231f", 0.03).rows((6, 7), 6.5)
    s.region("base", 112, Y + 124, 24, 24, "8d8a80", 0.03).radial([(1.0, "57554e"), (0.88, "a09c90"), (0.30, "6d6a61"), (0.18, "b9a45a")])
    s.region("white", 136, Y + 124, 32, 32, "c9ccc2", 0.03).panel(2, 2, 28, 28, 0.97, 0.8)
    camouflage(s)
    return s


def camouflage(s: Sheet) -> None:
    LIVERY.paint(s, 2)
    spot, outline = LIVERY.spot, LIVERY.outline
    # Skirts: two heavy blocks at the front, thin sheets behind them
    for z, w in ((1.42, 0.94), (2.38, 0.94)):
        outline("side", z, 0.72, w, 0.56)
        for x in (0.10, w - 0.15):
            spot("side", z + x, 0.94, 0.06, 0.10, 0.45)
    for i in range(5):
        outline("side", -3.56 + i * 0.99, 0.76, 0.97, 0.50, 0.7)
        spot("side", -3.56 + i * 0.99 + 0.44, 1.16, 0.08, 0.04, 0.5)
    outline("side", -2.2, 1.30, 1.1, 0.42, 0.72)
    outline("side", -0.9, 1.30, 1.5, 0.42, 0.72)
    # The turret's side: the ammunition hatch on the left shows on both, as the two share a picture
    outline("side", -1.72, 1.98, 0.62, 0.54, 0.62)
    outline("side", 0.55, 1.94, 1.0, 0.64, 0.7)
    # Engine deck: panels round the fans, and the panels over the ammunition that blow out
    outline("top", -3.62, -1.55, 2.05, 3.1, 0.65)
    outline("top", -2.28, -1.55, 0.7, 3.1, 0.7)
    for x in (-0.95, 0.10):
        outline("top", -1.70, x, 0.85, 0.82, 0.62)
    outline("front", -0.95, 2.02, 0.42, 0.50, 0.75)
    outline("front", 0.53, 2.02, 0.42, 0.50, 0.75)
    spot("front", 1.05, 1.26, 0.30, 0.09, colour="1f231a")
    spot("rear", -1.40, 1.62, 0.30, 0.09, colour="1f231a")


# --- The hull -----------------------------------------------------------------------------------

def slope(z: float) -> float:
    """The top of the front plate."""
    return DECK - (z - 2.35) * (0.42 / 1.25)


def hull(s: Sheet, name: str = "leopard", burnt: bool = False) -> Part:
    p = Part(name, s)
    hide = Hide(p, LIVERY)
    sides(p, hide)
    front(p, hide)
    engine_deck(p, hide)
    back(p, hide)
    if burnt:
        drivers_place(p, burnt)
    return p


def sides(p: Part, hide: Hide) -> None:
    for side in (1, -1):
        out = (side, 0, 0)
        x, wide = side * 1.05, side * 1.75
        hide.quad([(x, 0.52, -3.60), (x, 0.52, 2.90), (x, 1.22, 3.85), (x, 1.22, -3.85)], out)
        hide.quad([(x, 1.22, -3.85), (wide, 1.22, -3.85), (wide, 1.22, 3.85), (x, 1.22, 3.85)], (0, -1, 0))
        hide.quad([(wide, 1.22, -3.85), (wide, 1.22, 2.35), (wide, DECK, 2.35), (wide, DECK, -3.85)], out)
        hide.quad([(wide, 1.22, 2.35), (wide, 1.22, 3.60), (wide, 1.38, 3.60), (wide, DECK, 2.35)], out)
        hide.quad([(wide, 1.22, 3.60), (wide, 1.22, 3.85), (wide, 1.38, 3.60)], out)
        # Thin skirts, then the heavy ones at the front, and rubber along the bottom
        a, b = span(side, 1.755, 1.79)
        hide.plate([(-3.56, 0.80), (-3.40, 0.74), (1.40, 0.74), (1.40, 1.27), (-3.56, 1.27)], a, b)
        p.box((a, 0.64, -3.36), (b, 0.74, 1.40), "rubber")
        a, b = span(side, 1.755, 1.87)
        hide.box((a, 0.70, 1.42), (b, 1.30, 2.36))
        hide.plate([(2.38, 0.70), (3.10, 0.70), (3.34, 0.92), (3.34, 1.30), (2.38, 1.30)], a, b)
        # Mud flaps
        a, b = span(side, 1.08, 1.74)
        p.box((a, 0.62, -3.90), (b, 1.22, -3.86), "rubber")
        # Tools and a tow cable along the edge of the deck
        p.lathe([("rubber", [(0.018, -2.2), (0.018, 1.2)])], frame((side * 1.66, DECK + 0.025, 0), "z"), 6)
        for z in (-1.9, -0.6, 0.9):
            p.box((side * 1.66 - 0.035, DECK, z), (side * 1.66 + 0.035, DECK + 0.05, z + 0.04), "edge")
    p.box((1.44, DECK, -1.25), (1.56, DECK + 0.05, 0.1), "case")
    p.box((1.40, DECK, 0.1), (1.60, DECK + 0.05, 0.32), "chassis")
    p.box((-1.60, DECK, -2.6), (-1.44, DECK + 0.10, -1.5), "can", "can")
    hide.quad([(-1.05, 0.52, -3.60), (1.05, 0.52, -3.60), (1.05, 0.52, 2.90), (-1.05, 0.52, 2.90)], (0, -1, 0))
    # The hole that the turret's basket hangs through, hidden by the ring
    hole = [(1.08 * math.sin(i / 16 * math.tau), TURRET[2] + 1.08 * math.cos(i / 16 * math.tau)) for i in range(16)]
    hide.lid([(-1.75, -3.85), (1.75, -3.85), (1.75, 2.35), (-1.75, 2.35)], hole, DECK)


def front(p: Part, hide: Hide) -> None:
    hide.quad([(-1.75, DECK, 2.35), (1.75, DECK, 2.35), (1.75, 1.38, 3.60), (-1.75, 1.38, 3.60)], (0, 1, 0.3))
    hide.quad([(-1.75, 1.38, 3.60), (1.75, 1.38, 3.60), (1.75, 1.22, 3.85), (-1.75, 1.22, 3.85)], (0, 1, 1))
    hide.quad([(-1.05, 0.52, 2.90), (1.05, 0.52, 2.90), (1.05, 1.22, 3.85), (-1.05, 1.22, 3.85)], (0, -1, 1))
    # Spare links across the lower plate
    lean = math.atan2(0.95, 0.70)
    row = Matrix.Translation((0, 0.96, 3.50)) @ Matrix.Rotation(lean, 4, "X")
    for i in range(4):
        x = -0.72 + i * 0.37
        p.box((x, -0.14, 0.0), (x + 0.33, 0.14, 0.055), "link", "link", at=row)
        for dx in (0.02, 0.18):
            p.box((x + dx, -0.10, 0.055), (x + dx + 0.13, 0.10, 0.075), "pad", "pad", at=row)
    for side in (1, -1):
        # Lamps in their housings, with a guard, and a mirror
        x = side * 1.30
        p.box((x - 0.15, slope(3.2) - 0.06, 3.16), (x + 0.15, 1.62, 3.35), "edge")
        p.disc("lamp", 0.085, 0.003, frame((x, 1.50, 3.35), "z"), 12, bulge=0.012)
        p.box((side * 1.56 - 0.04, slope(3.2) - 0.06, 3.22), (side * 1.56 + 0.04, 1.58, 3.30), "chassis")
        p.box((side * 1.62 - 0.02, slope(2.8) - 0.02, 2.78), (side * 1.62 + 0.02, 1.98, 2.81), "chassis")
        p.box((side * 1.62 - 0.09, 1.86, 2.75), (side * 1.62 + 0.09, 2.06, 2.78), "edge")
        # Tow hooks
        p.box((side * 0.86 - 0.06, 0.70, 3.18), (side * 0.86 + 0.06, 0.94, 3.46), "rubber")
    # A splash board, clear of what the driver sees
    tilt = Matrix.Translation((0, slope(2.62), 2.62)) @ Matrix.Rotation(math.atan2(0.42, 1.25), 4, "X")
    p.box((0.10, 0.0, 0.0), (1.50, 0.07, 0.03), "edge", at=tilt)
    # The driver's hatch slides aside; three periscopes in front of it
    hide.box((-0.88, DECK, 1.80), (-0.22, DECK + 0.05, 2.30), "-y")
    for x in (-0.87, -0.55, -0.23):
        turn = Matrix.Translation((x, slope(2.45) - 0.02, 2.44 - abs(x + 0.55) * 0.25)) @ Matrix.Rotation((x + 0.55) * 0.9, 4, "Y")
        p.box((-0.12, 0.0, -0.07), (0.12, 0.13, 0.07), "edge", at=turn)
        p.face([(-0.10, 0.035, 0.072), (0.10, 0.035, 0.072), (0.10, 0.11, 0.072), (-0.10, 0.11, 0.072)],
               [(0, 1), (1, 1), (1, 0), (0, 0)], "glass", turn)


def engine_deck(p: Part, hide: Hide) -> None:
    hide.box((-1.36, DECK, -3.70), (1.36, DECK + 0.04, -1.75), "-y")
    for side in (1, -1):
        # The fans that cool the engine, under round grilles
        at = frame((side * 0.70, DECK + 0.04, -3.02), "y")
        p.lathe([("edge", [(0.55, 0.0), (0.55, 0.05), (0.49, 0.05), (0.49, 0.015)])], at, 20)
        p.disc("hub", 0.49, 0.012, at, 20)
        for i in range(12):
            turn = at @ Matrix.Rotation(i / 12 * math.tau, 4, "Y")
            p.box((-0.012, 0.03, 0.10), (0.012, 0.05, 0.50), "chassis", at=turn)
        p.lathe([("edge", [(0.12, 0.02), (0.12, 0.06), (0.0, 0.07)])], at, 10)
        # Air intakes ahead of them
        a, b = span(side, 0.22, 1.24)
        quad(p, [(a, DECK + 0.046, -2.34), (b, DECK + 0.046, -2.34), (b, DECK + 0.046, -1.86), (a, DECK + 0.046, -1.86)], "grille", (0, 1, 0))
        for x in (a - 0.03, b):
            p.box((x, DECK + 0.04, -2.37), (x + 0.03, DECK + 0.07, -1.83), "edge")
    for x in (-0.16, 0.10):
        p.box((x, DECK + 0.04, -2.6), (x + 0.06, DECK + 0.10, -2.5), "edge")


def back(p: Part, hide: Hide) -> None:
    hide.quad([(-1.75, 1.22, -3.85), (1.75, 1.22, -3.85), (1.75, DECK, -3.85), (-1.75, DECK, -3.85)], (0, 0, -1))
    hide.quad([(-1.05, 0.90, -3.85), (1.05, 0.90, -3.85), (1.05, 1.22, -3.85), (-1.05, 1.22, -3.85)], (0, 0, -1))
    hide.quad([(-1.05, 0.52, -3.60), (1.05, 0.52, -3.60), (1.05, 0.90, -3.85), (-1.05, 0.90, -3.85)], (0, -1, -1))
    for side in (1, -1):
        # Hot air comes out of the long grilles, exhaust from the round ones
        a, b = span(side, 0.42, 1.22)
        quad(p, [(a, 1.40, -3.856), (b, 1.40, -3.856), (b, 1.70, -3.856), (a, 1.70, -3.856)], "grille", (0, 0, -1))
        for lo, hi in (((a - 0.04, 1.36, -3.88), (b + 0.04, 1.40, -3.85)), ((a - 0.04, 1.70, -3.88), (b + 0.04, 1.74, -3.85))):
            p.box(lo, hi, "edge")
        p.lathe([("edge", [(0.17, 0.0), (0.17, 0.07), (0.13, 0.07)]), ("dark", [(0.13, 0.07), (0.13, 0.01), (0.0, 0.01)])],
                frame((side * 0.62, 1.12, -3.85), "-z"), 12)
        p.disc("tail", 0.055, 0.004, frame((side * 1.52, 1.48, -3.85), "-z"), 10, bulge=0.015)
        p.box((side * 0.86 - 0.06, 0.74, -3.92), (side * 0.86 + 0.06, 0.98, -3.72), "rubber")
    p.box((-0.12, 0.96, -3.98), (0.12, 1.14, -3.85), "chassis")
    p.box((-0.22, 1.42, -3.95), (0.22, 1.72, -3.85), "can", "can")


# --- Inside the hull ----------------------------------------------------------------------------

def drivers_place(p: Part, burnt: bool, rounds: bool = True, plain: bool = True) -> None:
    """Without ``plain``, only the room, for drivers_fittings to fill. The driver's compartment. build_pzh.py uses it too, without the ammunition beside it."""
    a, b, c, d, z = DASH
    x0, x1, z0, y0 = a, b, 1.42, 0.54
    room(p, (x0, y0, z0), (x1, 1.74, 2.45), skip="+z")
    if plain:
        wall(p, "z", 2.45, (x0, x1), (1.30, 1.74), [((-0.98, -0.78), (1.42, 1.62)), ((-0.72, -0.38), (1.42, 1.62)),
                                                    ((-0.32, -0.12), (1.42, 1.62))], -1, "pale")
    else:
        wall(p, "z", 2.45, (x0, x1), (1.30, 1.74), [(u, DRIVER_SEES) for u in DRIVERS], -1, "pale")
    # Below the windows the dashboard sits further forward, and the pedals further still
    room(p, (x0, 0.86, 2.45), (x1, 1.30, z + 0.005), skip="-y -z +z")
    if plain:
        p.face([(b, c, z), (a, c, z), (a, d, z), (b, d, z)], [(1, 1), (0.5, 1), (0.5, 0), (1, 0)], "dash", FLAT)
    quad(p, [(a, d, z), (b, d, z), (b, 1.30, z), (a, 1.30, z)], "pale", (0, 0, -1))
    quad(p, [(a, 0.86, z), (b, 0.86, z), (b, c, z), (a, c, z)], "pale", (0, 0, -1))
    room(p, (x0, y0, 2.45), (x1, 0.86, 3.0), skip="-z +y")
    quad(p, [(a, 0.86, z), (b, 0.86, z), (b, 0.86, 3.0), (a, 0.86, 3.0)], "lining", (0, -1, 0))
    tilt = Matrix.Translation(STEERING) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X")
    p.lathe([("rubber", [(0.03, 0.02), (0.03, 0.16)])], tilt @ frame((0, 0, 0), "z"), 8)
    for x in (-0.70, -0.42) if plain else ():
        p.box((x - 0.05, 0.58, 2.78), (x + 0.05, 0.76, 2.82), "rubber")
    # The hull's ammunition, base outwards, in its rack to the driver's left
    for row in range(3 if rounds else 0):
        for i in range(4):
            at = frame((x1, 0.76 + row * 0.24, 1.60 + i * 0.21 + (row % 2) * 0.05), "-x")
            p.lathe([("edge", [(0.095, 0.0), (0.095, 0.02), (0.082, 0.02)])], at, 12)
            if not burnt:
                p.disc("base", 0.082, 0.012, at, 12)
    if not plain:
        seat(p, (DRIVER[0], DRIVER[1] - 0.06, DRIVER[2]), burnt)
        return
    p.box((x0, 1.10, 1.70), (x0 + 0.10, 1.34, 2.10), "edge", "edge")
    for i, colour in enumerate(("tail", "lamp", "glow")):
        p.box((x0 + 0.10, 1.18, 1.76 + i * 0.10), (x0 + 0.11, 1.22, 1.80 + i * 0.10), colour)
    seat(p, (DRIVER[0], DRIVER[1] - 0.06, DRIVER[2]), burnt)
    p.box((-0.65, 1.70, 1.52), (-0.45, 1.74, 1.58), "glow")


def drivers_fittings(p: Part, panels: list[dict], rounds: bool = True) -> None:
    """What fills the driver's compartment."""
    x0, x1 = DASH[0], DASH[1]
    for panel in panels:
        if panel["place"] == "hull":
            panel_mesh(p, panel, 0.0)
    for u in DRIVERS:
        periscope(p, "z", 2.45, u, DRIVER_SEES, -1)
    # A lip over the dashboard keeps the sun off it, and looms run from under it to the fuses on the wall
    p.box((x0, 1.245, 2.54), (x1, 1.262, 2.60), "edge", "edge")
    plate(p, "fuses", (1.02, 1.62), (1.36, 2.18), "x", (x0, x0 + 0.07))
    for i in range(3):
        cable(p, [(x0 + 0.035, 1.02, 2.06 - i * 0.05), (x0 + 0.03, 0.93 - i * 0.012, 2.2), (x0 + 0.03, 0.91 - i * 0.014, 2.42), (x0 + 0.14 + i * 0.05, 0.90, 2.56)], 0.009, ("cable", "wire", "hose")[i])
    cable(p, [(x0 + 0.02, 1.66, 1.46), (x0 + 0.02, 1.67, 1.9), (x0 + 0.02, 1.66, 2.43)], 0.012, "hose")
    cable(p, [(x0 + 0.02, 1.36, 1.72), (x0 + 0.02, 1.5, 1.70), (x0 + 0.02, 1.66, 1.66)], 0.008)
    # The gear lever's box, with its slot
    p.box((x0, 0.54, 1.98), (x0 + 0.20, 0.84, 2.38), "can", "edge")
    p.box((x0 + 0.075, 0.84, 2.08), (x0 + 0.125, 0.846, 2.28), "rubber", "rubber")
    note(p, 2, (x0 + 0.202, 0.74, 2.18), (0, 0, -1), (0, 1, 0), 0.16)
    # What the pedals hang from, a rest for the left foot and the bolts of the floor hatch
    p.box((-0.80, 0.795, 2.80), (-0.32, 0.825, 2.88), "chassis", "chassis")
    p.box((-0.24, 0.54, 2.70), (-0.10, 0.60, 2.92), "edge", "floor")
    p.lathe([("edge", [(0.20, 0.0), (0.20, 0.012), (0.18, 0.016), (0.0, 0.016)])], frame((-0.40, 0.54, 2.42), "y"), 16)
    handle(p, (-0.48, 0.556, 2.42), (-0.32, 0.556, 2.42), (0, 0.035, 0), "bright")
    # Straps over the ammunition, and the hatch above with its lever
    for y in (0.88, 1.12) if rounds else ():
        p.box((x1 - 0.03, y - 0.008, 1.50), (x1 - 0.022, y + 0.008, 2.40), "canvas")
    for z in (1.51, 2.38) if rounds else ():
        p.box((x1 - 0.03, 0.62, z - 0.012), (x1, 1.30, z + 0.012), "chassis", "chassis")
    p.box((-0.88, 1.725, 1.62), (-0.22, 1.74, 2.30), "can", "can")
    handle(p, (-0.66, 1.725, 1.80), (-0.44, 1.725, 1.80), (0, -0.05, 0), "bright")
    note(p, 1, (-0.55, 1.722, 1.90), (-1, 0, 0), (0, 0, -1), 0.18)
    lamp(p, (-0.18, 1.735, 1.62), "-y", 0.04)
    extinguisher(p, (x1 - 0.09, 0.54, 1.47), 0.26)
    p.box((x0, 0.62, 1.50), (x0 + 0.05, 0.92, 1.84), "canvas", "canvas", 0.01)


# --- The turret ---------------------------------------------------------------------------------

LOWER = [(-1.20, 1.95), (1.20, 1.95), (1.38, 1.40), (1.38, -1.30), (1.12, -1.95), (-1.12, -1.95), (-1.38, -1.30), (-1.38, 1.40)]
UPPER = [(-1.12, 1.74), (1.12, 1.74), (1.29, 1.26), (1.29, -1.28), (1.05, -1.90), (-1.05, -1.90), (-1.29, -1.28), (-1.29, 1.26)]


def turret_parts(s: Sheet, burnt: bool = False) -> list[Part]:
    """The turret, which turns; the gun's mount, which tips in it; and the barrel, which also kicks back."""
    end = "_wreck" if burnt else ""
    p, mount, barrel = (Part(f"leopard_{name}{end}", s) for name in ("turret", "mount", "barrel"))
    turret(p, Hide(p, LIVERY), burnt)
    gun(mount, barrel, Hide(mount, LIVERY))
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
    for i in range(n):
        a, b, c, d = LOWER[i], LOWER[(i + 1) % n], UPPER[(i + 1) % n], UPPER[i]
        out = ((a[0] + b[0]) / 2, 0.25, (a[1] + b[1]) / 2)
        hide.quad([(a[0], lo, a[1]), (b[0], lo, b[1]), (c[0], hi, c[1]), (d[0], hi, d[1])], out)
    for i in range(1, n - 1, 2):
        hide.quad([(q[0], lo, q[1]) for q in [LOWER[0], LOWER[i], LOWER[i + 1]] + ([LOWER[i + 2]] if i + 2 < n else [])], (0, -1, 0))
    x, z = CUPOLA
    hide.lid(UPPER, [(x - 0.31, z - 0.31), (x + 0.31, z - 0.31), (x + 0.31, z + 0.31), (x - 0.31, z + 0.31)], hi)
    on_the_roof(p, hide, burnt)
    # Smoke grenade tubes in two rows on each side
    for side in (1, -1):
        for i in range(8):
            foot = (side * 1.46, 2.16 + 0.16 * (i % 2), -0.55 - 0.15 * (i // 2))
            p.box((min(side * 1.30, side * 1.44), foot[1] - 0.02, foot[2] - 0.02), (max(side * 1.30, side * 1.44), foot[1] + 0.02, foot[2] + 0.02), "chassis")
            way = Matrix.Translation(foot) @ Matrix.Rotation(math.radians(side * (6 + 7 * i)), 4, "Y") @ Matrix.Rotation(
                math.radians(62), 4, "X")
            p.lathe([("edge", [(0.0, -0.04), (0.046, -0.04), (0.046, 0.22)]), ("dark", [(0.037, 0.22), (0.037, 0.12), (0.0, 0.12)])], way, 8)
    # Bins on the back
    for a, b in ((-1.04, -0.36), (-0.32, 0.32), (0.36, 1.04)):
        p.box((a, 1.98, -2.26), (b, 2.48, -1.93), "can", "can", 0.02)
        p.box(((a + b) / 2 - 0.05, 2.36, -2.28), ((a + b) / 2 + 0.05, 2.42, -2.26), "chassis")
    if burnt:
        inside_turret(p, burnt)


def on_the_roof(p: Part, hide: Hide, burnt: bool) -> None:
    hi = ROOF
    # The gunner's sight, in its armoured box behind two doors
    hide.box((-0.92, hi - 0.06, 0.92), (-0.44, hi + 0.12, 1.50), "-y")
    p.face([(-0.87, hi, 1.502), (-0.49, hi, 1.502), (-0.49, hi + 0.09, 1.502), (-0.87, hi + 0.09, 1.502)],
           [(0, 1), (1, 1), (1, 0), (0, 0)], "glass", FLAT)
    for x in (-0.94, -0.44):
        p.box((x, hi - 0.02, 1.44), (x + 0.02, hi + 0.12, 1.60), "edge")
    # The commander's cupola: eight sides, with a periscope in each. Four of those have the windows behind them
    x, z = CUPOLA
    at = frame((x, 0, z), "y")
    p.lathe([("plain", [(0.46, hi - 0.02), (0.46, 2.90), (0.40, 2.94), (0.0, 2.95)])], at, 8)
    p.box((x - 0.20, 2.945, z - 0.24), (x + 0.20, 2.965, z + 0.16), "edge")
    p.box((x - 0.08, 2.94, z - 0.36), (x + 0.08, 3.0, z - 0.26), "chassis")
    for name in ("commander", "commander_2", "commander_3", "commander_4"):
        block(p, name)
    for turn in (45, 135, 225, 315):
        aside = Matrix.Translation((x, 0, z)) @ Matrix.Rotation(math.radians(turn), 4, "Y")
        quad(p, [aside @ Vector((q, y, 0.429)) for q, y in ((-0.12, 2.68), (0.12, 2.68), (0.12, 2.77), (-0.12, 2.77))],
             "glass", aside.to_3x3() @ Vector((0, 0, 1)))
    # The commander's own sight, on its mast
    p.lathe([("edge", [(0.13, hi), (0.13, hi + 0.10)]), ("plain", [(0.115, hi + 0.10), (0.115, hi + 0.34), (0.08, hi + 0.37), (0.0, hi + 0.37)])],
            frame((-0.16, 0, 0.44), "y"), 10)
    p.box((-0.24, hi + 0.14, 0.52), (-0.08, hi + 0.30, 0.565), "edge")
    quad(p, [(-0.225, hi + 0.155, 0.567), (-0.095, hi + 0.155, 0.567), (-0.095, hi + 0.285, 0.567), (-0.225, hi + 0.285, 0.567)], "glass", (0, 0, 1))
    # The loader's hatch
    p.lathe([("edge", [(0.36, 0), (0.36, 0.06), (0.31, 0.09)]), ("plain", [(0.31, 0.09), (0.0, 0.11)])], frame((0.62, hi, -0.10), "y"), 14)
    p.box((0.54, hi + 0.06, -0.52), (0.70, hi + 0.12, -0.42), "chassis")
    # The heads of the gunner's and the loader's periscopes
    p.box((-0.32, hi, 1.24), (-0.10, hi + 0.09, 1.36), "edge")
    quad(p, [(-0.30, hi + 0.02, 1.362), (-0.12, hi + 0.02, 1.362), (-0.12, hi + 0.075, 1.362), (-0.30, hi + 0.075, 1.362)], "glass", (0, 0, 1))
    p.box((1.02, hi, 0.0), (1.14, hi + 0.09, 0.22), "edge")
    quad(p, [(1.142, hi + 0.02, 0.02), (1.142, hi + 0.02, 0.20), (1.142, hi + 0.075, 0.20), (1.142, hi + 0.075, 0.02)], "glass", (1, 0, 0))
    # Lifting eyes, the wind gauge and two aerials
    for q in (-1.06, 1.0):
        for z in (1.30, -1.10):
            p.box((q, hi, z), (q + 0.06, hi + 0.08, z + 0.14), "edge")
    p.lathe([("chassis", [(0.03, hi), (0.02, hi + 0.34)]), ("edge", [(0.045, hi + 0.34), (0.045, hi + 0.44), (0.0, hi + 0.45)])],
            frame((0, 0, -1.78), "y"), 8)
    for q in (-0.92, 0.92):
        p.lathe([("rubber", [(0.05, hi), (0.035, hi + 0.12), (0.010, hi + 0.16), (0.006, hi + (0.5 if burnt else 1.9)), (0.0, hi + (0.5 if burnt else 1.9))])],
                frame((q, 0, -1.70), "y"), 6)


def gun(mount: Part, barrel: Part, hide: Hide) -> None:
    """The 120 mm gun, the machine gun beside it, and the breech between the crew."""
    y, z = TURRET[1] + GUN_Y, TURRET[2] + GUN_Z
    hide.box((-0.46, y - 0.28, z + 0.05), (0.46, y + 0.30, z + 0.54), "-z")
    mount.lathe([("plain", [(0.23, z + 0.54), (0.19, z + 0.72), (0.14, z + 0.74)])], frame((0, y, 0), "z"), 16)
    mount.lathe([("edge", [(0.050, z + 0.52), (0.050, z + 0.56), (0.020, z + 0.57), (0.020, z + 0.62), (0.013, z + 0.62)]), ("dark", [(0.013, z + 0.62), (0.0, z + 0.60)])],
                frame((0.24, y + 0.02, 0), "z"), 8)
    # The cradle, and the guard that keeps the crew clear of the breech when it flies back
    for side in (1, -1):
        a, b = span(side, 0.24, 0.27)
        mount.box((a, y - 0.24, 0.42), (b, y - 0.08, z - 0.18), "edge", "edge")
    mount.box((-0.27, y - 0.27, 0.42), (0.27, y - 0.24, z - 0.18), "edge", "edge")
    mount.box((0.18, y - 0.03, 1.02), (0.32, y + 0.09, z - 0.02), "chassis", "chassis")
    # The breech ring, open at the back
    for lo, hi in (((-0.19, y + 0.09, BREECH), (0.19, y + 0.20, 1.42)), ((-0.19, y - 0.21, BREECH), (0.19, y - 0.09, 1.42)),
                   ((-0.19, y - 0.09, BREECH), (-0.09, y + 0.09, 1.42)), ((0.09, y - 0.09, BREECH), (0.19, y + 0.09, 1.42))):
        barrel.box(lo, hi, "bright" if lo[1] > y else "chassis", "chassis")
    bore = [(-0.09, y - 0.09), (0.09, y - 0.09), (0.09, y + 0.09), (-0.09, y + 0.09)]
    for (xa, ya), (xb, yb) in zip(bore, bore[1:] + bore[:1]):
        quad(barrel, [(xa, ya, BREECH), (xb, yb, BREECH), (xb, yb, 1.40), (xa, ya, 1.40)], "dark", (-(xa + xb), 2 * y - ya - yb, 0))
    quad(barrel, [(q[0], q[1], 1.40) for q in bore], "dark", (0, 0, -1))
    # The tube: a sleeve that keeps it straight in the sun, and halfway along the bulge that draws the smoke out
    barrel.lathe([("plain", [(0.125, z + 0.40), (0.125, z + 0.95), (0.108, z + 0.97), (0.106, 3.60)]), ("edge", [(0.106, 3.60), (0.142, 3.66), (0.142, 4.30), (0.104, 4.38)]),
                  ("plain", [(0.104, 4.38), (0.092, MUZZLE - 0.16)]), ("edge", [(0.100, MUZZLE - 0.16), (0.100, MUZZLE), (0.062, MUZZLE)]),
                  ("dark", [(0.062, MUZZLE), (0.062, MUZZLE - 0.3), (0.0, MUZZLE - 0.3)])], frame((0, y, 0), "z"), 16)
    for at in (3.02, 5.05):
        barrel.lathe([("edge", [(0.112, at), (0.112, at + 0.05)])], frame((0, y, 0), "z"), 16)
    barrel.box((-0.03, y + 0.09, MUZZLE - 0.12), (0.03, y + 0.15, MUZZLE - 0.02), "edge")


def octagon(half: float) -> list[tuple[float, float]]:
    """The turret's basket from above: x and z of its corners, about the ring."""
    r = half / math.cos(math.pi / 8)
    return [(r * math.sin((i + 0.5) / 8 * math.tau), TURRET[2] + r * math.cos((i + 0.5) / 8 * math.tau)) for i in range(8)]


def inside_turret(p: Part, burnt: bool, plain: bool = True) -> None:
    """Without ``plain``, only the walls and seats, for turret_fittings to fill."""
    wide, floor, top = 1.15, 0.95, 2.58
    # Up in the turret: four walls, and the shelf round the hole down to the basket
    wall(p, "z", FRONT, (-wide, wide), (DECK, top), [(GUNNERS, LOOK)], -1, "pale")
    wall(p, "x", wide, (BACK, FRONT), (DECK, top), [(LOADERS, LOOK)], -1, "white")
    quad(p, [(-wide, DECK, BACK), (-wide, DECK, FRONT), (-wide, top, FRONT), (-wide, top, BACK)], "white", (1, 0, 0))
    quad(p, [(-wide, DECK, BACK), (wide, DECK, BACK), (wide, top, BACK), (-wide, top, BACK)], "white", (0, 0, 1))
    ring = octagon(BASKET)
    shelf = DECK + 0.012  # just clear of the hull's own deck
    for i in range(8):
        a, b = ring[i], ring[(i + 1) % 8]
        inward = (-(a[0] + b[0]), 0, 2 * TURRET[2] - a[1] - b[1])
        quad(p, [(a[0], floor, a[1]), (b[0], floor, b[1]), (b[0], shelf, b[1]), (a[0], shelf, a[1])], "white", inward)

        def outwards(q):
            far = 3 * (q[0] / BASKET), TURRET[2] + 3 * ((q[1] - TURRET[2]) / BASKET)
            return min(max(far[0], -wide), wide), min(max(far[1], BACK), FRONT)
        c, d = outwards(a), outwards(b)
        if abs(a[1] - BACK) + abs(b[1] - BACK) > 1e-6:  # at the back it reaches the wall
            quad(p, [(a[0], shelf, a[1]), (b[0], shelf, b[1]), (d[0], shelf, d[1]), (c[0], shelf, c[1])], "edge", (0, 1, 0))
    for i in range(1, 7, 2):
        quad(p, [(q[0], floor, q[1]) for q in (ring[0], ring[i], ring[i + 1], ring[(i + 2) % 8])], "floor", (0, 1, 0))
    # The ceiling, with a hole under the cupola
    x, z = CUPOLA
    r, crown = 0.31, 2.90
    for x0, x1, z0, z1 in ((-wide, x - r, BACK, FRONT), (x + r, wide, BACK, FRONT), (x - r, x + r, BACK, z - r), (x - r, x + r, z + r, FRONT)):
        quad(p, [(x0, top, z0), (x1, top, z0), (x1, top, z1), (x0, top, z1)], "white", (0, -1, 0))
    for axis, at, inward in (("z", z + r, -1), ("z", z - r, 1), ("x", x + r, -1), ("x", x - r, 1)):
        middle = x if axis == "z" else z
        wall(p, axis, at, (middle - r, middle + r), (top, crown), [((middle - PERISCOPE, middle + PERISCOPE), SEES)], inward, "pale")
    quad(p, [(x - r, crown, z - r), (x + r, crown, z - r), (x + r, crown, z + r), (x - r, crown, z + r)], "pale", (0, -1, 0))
    for name, x, y, z, foot in (("gunner", *GUNNER, floor), ("commander", *COMMANDER, floor), ("loader", *LOADER, floor)):
        seat(p, (x, y, z), burnt)
        p.box((x - 0.04, foot, z - 0.04), (x + 0.04, y - 0.12, z + 0.04), "chassis")
    if not plain:
        return
    # The gunner's place: a screen, hand grips and the eyepiece of the sight
    gx = GUNNER[0]
    p.box((gx - 0.24, 1.72, 1.10), (gx + 0.24, 2.04, 1.20), "edge", "edge")
    p.face([(gx + 0.22, 1.74, 1.098), (gx - 0.22, 1.74, 1.098), (gx - 0.22, 2.03, 1.098), (gx + 0.22, 2.03, 1.098)],
           [(1, 1), (0, 1), (0, 0), (1, 0)], "panel", FLAT)
    p.box((gx - 0.16, 1.60, 1.00), (gx + 0.16, 1.65, 1.20), "chassis")
    for dx in (-0.15, 0.11):
        p.box((gx + dx, 1.58, 0.96), (gx + dx + 0.04, 1.76, 1.01), "rubber")
    p.box((gx - 0.10, 2.42, 1.10), (gx + 0.10, 2.58, 1.44), "edge", "edge")
    # The commander's: a radio on the wall and a small panel
    p.box((-wide, 1.98, -0.40), (-wide + 0.16, 2.40, 0.10), "can", "edge")
    for i in range(3):
        p.box((-wide + 0.16, 2.08 + i * 0.10, -0.34), (-wide + 0.17, 2.12 + i * 0.10, -0.24), ("glow", "tail", "bright")[i])
        p.box((-wide + 0.16, 2.08 + i * 0.10, -0.18), (-wide + 0.17, 2.13 + i * 0.10, 0.04), "dark")
    # Behind the loader's shoulder, the door to the ammunition
    p.box((0.18, 1.90, BACK), (0.94, 2.50, BACK + 0.04), "can", "edge")
    p.box((0.22, 2.16, BACK + 0.04), (0.28, 2.32, BACK + 0.08), "bright")
    for x0 in (0.14, 0.94):
        p.box((x0, 1.86, BACK), (x0 + 0.04, 2.54, BACK + 0.06), "chassis")
    p.box((-0.20, 1.86, BACK), (0.10, 2.20, BACK + 0.14), "edge", "edge")
    # A belt box for the machine gun, in reach of the loader
    p.box((0.36, 1.92, 1.10), (0.62, 2.12, 1.40), "can", "can")
    p.box((0.10, 2.54, -0.30), (0.30, 2.58, -0.10), "glow")
    p.box((-0.90, 2.54, 0.60), (-0.76, 2.58, 0.74), "glow")


def turret_fittings(p: Part, panels: list[dict]) -> None:
    """What fills the turret."""
    wide, top, gx = 1.15, 2.58, GUNNER[0]
    for panel in panels:
        if panel["place"] == "turret":
            panel_mesh(p, panel, 0.10 if panel["id"] == "gunner" else 0.05)
    periscope(p, "z", FRONT, GUNNERS, LOOK, -1)
    periscope(p, "x", wide, LOADERS, LOOK, -1)
    x, z = CUPOLA
    for axis, at, inward in (("z", z + 0.31, -1), ("z", z - 0.31, 1), ("x", x + 0.31, -1), ("x", x - 0.31, 1)):
        middle = x if axis == "z" else z
        periscope(p, axis, at, (middle - PERISCOPE, middle + PERISCOPE), SEES, inward)
    # The gunner's: what holds the console and the grips, the eyepieces, and the handwheel for when the power fails
    p.box((gx - 0.20, 1.60, 1.13), (gx + 0.20, 1.80, 1.45), "edge", "edge")
    p.lathe([("chassis", [(0.022, 0.0), (0.018, 0.16)])], frame((gx, 1.62, 1.04), "y"), 8)
    p.box((gx - 0.13, 2.44, 1.14), (gx + 0.13, 2.58, 1.44), "can", "edge", 0.02)
    for side in (1, -1):
        p.lathe([("chassis", [(0.030, 0.0), (0.030, 0.05)]), ("cushion", [(0.030, 0.05), (0.040, 0.075), (0.028, 0.08)]), ("dark", [(0.028, 0.08), (0.0, 0.05)])],
                frame((gx + side * 0.045, 2.495, 1.14), "-z"), 12)
    p.box((gx - 0.09, 2.535, 1.07), (gx + 0.09, 2.565, 1.14), "cushion", "cushion", 0.01)
    handwheel(p, frame((-0.98, 1.86, 1.12), "-z"))
    p.box((-1.04, 1.80, 1.12), (-0.92, 1.92, 1.45), "edge", "edge")
    plate(p, "fuses", (2.00, 0.52), (2.30, 1.00), "x", (-wide, -wide + 0.07))
    note(p, 0, (-wide + 0.004, 2.40, 0.62), (0, 0, -1), (0, 1, 0), 0.24)
    # The commander's: two radios on the wall, and an arm that holds the screen
    plate(p, "radio", (1.98, -0.46), (2.42, 0.08), "x", (-wide, -wide + 0.17))
    for y in (2.10, 2.30):
        handle(p, (-wide + 0.172, y, -0.50), (-wide + 0.172, y + 0.08, -0.50), (0.03, 0, 0), "bright")
    p.box((-wide, 2.21, 0.26), (-0.78, 2.25, 0.30), "chassis", "chassis")
    p.box((-0.70, 2.16, 0.24), (-0.50, 2.28, 0.32), "chassis", "chassis")
    for i, region in enumerate(("cable", "wire", "hose")):
        cable(p, [(-wide + 0.08, 2.42, -0.36 + i * 0.12), (-wide + 0.05, 2.49, -0.34 + i * 0.12), (-wide + 0.025, 2.50 + i * 0.024, -0.1 + i * 0.1),
                  (-wide + 0.022, 2.50 + i * 0.024, 0.7), (-wide + 0.022, 2.50 + i * 0.024, 1.40)], 0.010, region)
    cable(p, [(-wide + 0.05, 2.30, 0.93), (-wide + 0.03, 2.40, 0.95), (-wide + 0.022, 2.50, 1.02)], 0.009)
    cable(p, [(-wide + 0.05, 2.00, 0.90), (-1.04, 1.93, 0.98), (-0.92, 1.88, 1.14), (-0.80, 1.86, 1.20)], 0.011)
    cable(p, [(-0.72, 2.20, 0.30), (-0.86, 2.12, 0.34), (-1.02, 2.20, 0.36), (-wide + 0.02, 2.34, 0.34), (-wide + 0.02, 2.50, 0.34)], 0.007)
    plate(p, "aid", (2.24, -0.60), (2.46, -0.49), "x", (-wide, -wide + 0.06))
    # Behind the loader's shoulder, the sliding door to the ammunition
    p.box((0.18, 1.90, BACK), (0.94, 2.50, BACK + 0.035), "can", "edge")
    for x in (0.32, 0.50, 0.68, 0.86):
        p.box((x - 0.012, 1.94, BACK + 0.035), (x + 0.012, 2.46, BACK + 0.05), "edge", "edge")
    for y in (1.865, 2.505):
        p.box((0.10, y, BACK), (1.02, y + 0.03, BACK + 0.06), "chassis", "chassis")
    quad(p, [(0.20, 1.905, BACK + 0.037), (0.92, 1.905, BACK + 0.037), (0.92, 1.94, BACK + 0.037), (0.20, 1.94, BACK + 0.037)], "hazard", (0, 0, 1))
    handle(p, (0.24, 2.12, BACK + 0.035), (0.24, 2.32, BACK + 0.035), (0, 0, 0.05), "bright")
    note(p, 3, (0.41, 2.34, BACK + 0.038), (1, 0, 0), (0, 1, 0), 0.13)
    p.box((-0.24, 1.86, BACK), (0.08, 2.20, BACK + 0.13), "can", "edge", 0.01)
    cable(p, [(-0.10, 2.20, BACK + 0.06), (-0.10, 2.34, BACK + 0.04), (-0.02, 2.50, BACK + 0.03), (0.10, 2.555, BACK + 0.04)], 0.011, "hose")
    # The loader's: the belt for the machine gun, a headset, kit on the wall, and something to hold on to
    p.box((0.36, 1.92, 1.10), (0.62, 2.12, 1.40), "can", "edge")
    handle(p, (0.42, 2.12, 1.25), (0.56, 2.12, 1.25), (0, 0.035, 0), "bright")
    cable(p, [(0.40, 2.10, 1.24), (0.36, 2.18, 1.24), (0.31, 2.20, 1.26), (0.29, 2.23, 1.28)], 0.016, "base", 4)
    headset(p, (1.03, 2.085, 1.45))
    p.box((wide - 0.13, 1.90, 0.62), (wide, 2.18, 0.92), "canvas", "canvas", 0.02)
    p.box((wide - 0.10, 1.90, 0.96), (wide, 2.10, 1.14), "canvas", "canvas", 0.02)
    p.box((wide - 0.136, 2.02, 0.74), (wide - 0.128, 2.08, 0.80), "bright")
    extinguisher(p, (wide - 0.07, 1.815, -0.50))
    p.lathe([("canvas", [(0.0, 0.0), (0.045, 0.006), (0.045, 0.15), (0.02, 0.18)]), ("chassis", [(0.02, 0.18), (0.02, 0.205), (0.0, 0.205)])], frame((wide - 0.06, 1.815, -0.30), "y"), 10)
    handle(p, (0.50, top, 0.62), (0.82, top, 0.62), (0, -0.05, 0))
    handle(p, (wide, 2.44, -0.10), (wide, 2.44, 0.30), (-0.045, 0, 0))
    for i, region in enumerate(("hose", "cable")):
        cable(p, [(wide - 0.02, 2.50 + i * 0.03, BACK + 0.02), (wide - 0.02, 2.50 + i * 0.03, 0.4), (wide - 0.02, 2.50 + i * 0.03, 1.36), (1.02, 2.50 + i * 0.03, 1.43), (0.86, 2.46, 1.43), (0.84, 2.40, 1.43)], 0.010, region)
    note(p, 0, (0.60, 2.50, 1.446), (-1, 0, 0), (0, 1, 0), 0.22)
    lamp(p, (0.30, 2.578, -0.30), "-y")
    lamp(p, (-0.86, 2.578, 0.66), "-y")
    # Bolts round the ring that the turret turns on
    for i in range(24):
        a = (i + 0.5) / 24 * math.tau
        x, z = 1.03 * math.sin(a), TURRET[2] + 1.03 * math.cos(a)
        if z > BACK + 0.03 and max(abs(math.sin(a)), abs(math.cos(a))) < 0.93:
            p.lathe([("bright", [(0.013, 0.0), (0.013, 0.010), (0.0, 0.012)])], frame((x * 1.04, DECK + 0.012, TURRET[2] + (z - TURRET[2]) * 1.04), "y"), 6)


def insides() -> tuple[Sheet, list[Part]]:
    """The driver's compartment, and the inside of the turret about its ring."""
    panels, _ = read_layout("leopard")
    s = inside_sheet(77, panels)
    below, above = Part("leopard_inside", s), Part("leopard_turret_inside", s)
    drivers_place(below, False, plain=False)
    drivers_fittings(below, panels)
    inside_turret(above, False, plain=False)
    turret_fittings(above, panels)
    return s, [below, around(above, *TURRET)]

# --- Rounds -------------------------------------------------------------------------------------

def loading_parts(s: Sheet) -> list[Part]:
    """The wedge that shuts the breech, about where rounds go in; and both rounds, about the middle of their base, facing +Z."""
    wedge = Part("leopard_breech", s)
    wedge.box((-0.088, -0.088, 0.03), (0.088, 0.088, 0.16), "bright", "chassis")
    wedge.box((-0.05, -0.03, 0.022), (0.05, 0.03, 0.03), "chassis")
    dart, heat = Part("leopard_round_sabot", s), Part("leopard_round_heat", s)
    along = frame((0, 0, 0), "z")
    for p in (dart, heat):
        p.disc("base", 0.080, 0.0, frame((0, 0, 0), "-z"), 14)
        p.lathe([("bright", [(0.080, 0.0), (0.080, 0.07)]), ("case", [(0.078, 0.07), (0.078, 0.54), (0.062, 0.60)])], along, 14)
    dart.lathe([("tip", [(0.061, 0.60), (0.061, 0.74), (0.030, 0.75)]), ("bright", [(0.020, 0.75), (0.016, 0.88), (0.0, 0.96)])], along, 12)
    heat.lathe([("heat", [(0.061, 0.60), (0.061, 0.78), (0.022, 0.86)]), ("bright", [(0.022, 0.86), (0.022, 0.98), (0.0, 0.99)])], along, 12)
    return [wedge, dart, heat]


# --- Windows ------------------------------------------------------------------------------------

def shutters(s: Sheet) -> list[Part]:
    """Steel plates that slide down over the holes, one part for each window of LEOPARD."""
    x, z = CUPOLA
    r, h, (low, high) = 0.31, PERISCOPE, SEES
    plates = {"driver": [((a, DRIVER_SEES[0], 2.42), (b, DRIVER_SEES[1], 2.44)) for a, b in DRIVERS],
              "gunner": [((GUNNERS[0], LOOK[0], 1.42), (GUNNERS[1], LOOK[1], 1.44))],
              "commander": [((x - h, low, z + r - 0.03), (x + h, high, z + r - 0.01)), ((x - r + 0.01, low, z - h), (x - r + 0.03, high, z + h)),
                            ((x + r - 0.03, low, z - h), (x + r - 0.01, high, z + h)), ((x - h, low, z - r + 0.01), (x + h, high, z - r + 0.03))],
              "loader": [((1.12, LOOK[0], LOADERS[0]), (1.14, LOOK[1], LOADERS[1]))]}
    parts = []
    for name, boxes in plates.items():
        p = Part(f"leopard_shutter_{name}", s)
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
        out[name] = [Vector((x + dx * r + dz * q, y, z + dz * r + dx * q)) for q, y in ((-w, 2.67), (w, 2.67), (w, 2.78), (-w, 2.78))], (dx, 0, dz)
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
    panes = {"driver": facing(DRIVERS[0][0], DRIVERS[-1][1], *DRIVER_SEES, 2.445), "gunner": facing(*GUNNERS, *LOOK, 1.445),
             "commander": facing(x - h, x + h, *SEES, z + r), "commander_2": beside(x - r, *SEES, z - h, z + h),
             "commander_3": beside(x + r, *SEES, z - h, z + h), "commander_4": facing(x - h, x + h, *SEES, z - r),
             "loader": beside(1.145, *LOOK, *LOADERS)}
    parts = window_panes("leopard", {f"glass_{name}": [Vector(c) for c in corners] for name, corners in panes.items()})
    outside_too = blocks()
    for p in parts:
        name = p.name.removeprefix("leopard_glass_")
        if name in outside_too:
            quad(p, outside_too[name][0], "glass", outside_too[name][1])
    return parts


# --- Running gear -------------------------------------------------------------------------------

def loop():
    return track_loop((IDLER, *ROLLERS, SPROCKET), WHEELS, WHEEL, SHOE, LINKS)


def running_gear(s: Sheet) -> dict[str, Part]:
    return {"wheel": turned(s, "leopard_wheel", WHEEL, "wheel", 0.27), "front": turned(s, "leopard_roller_front", IDLER[2], "hub", 0.24),
            "rear": sprocket(s, "leopard_roller_rear", SPROCKET[2] - 0.04, 0.25), "link": link(s, "leopard_link", SHOE, 0.315, 0.076)}


def wheels_at(gear: dict[str, Part]):
    for side in (1, -1):
        turn = Matrix.Identity(4) if side > 0 else Matrix.Rotation(math.pi, 4, "Y")
        for part, z, y in [("wheel", z, WHEEL + SHOE) for z in WHEELS] + [("front", *IDLER[:2]), ("rear", *SPROCKET[:2])]:
            yield gear[part], Matrix.Translation((side * TRACK, y, z)) @ turn


def wreck(s: Sheet) -> Part:
    """What a fire leaves of the hull, in one piece, with the right track run off."""
    p = hull(s, "leopard_wreck", burnt=True)

    def sag(v: Vector) -> None:
        if v.y > 1.7:
            v.y -= 0.04 + 0.03 * math.sin(v.x * 4 + v.z * 2)
    buckle(p, 26, sag)
    gear = running_gear(s)
    for part, at in wheels_at(gear):
        add(p, part, at)
    for at in loop():
        add(p, gear["link"], Matrix.Translation((TRACK, 0, 0)) @ at)
    for i in range(30):  # lying where it came off
        add(p, gear["link"], Matrix.Translation((-TRACK - 0.55 - 0.10 * math.sin(i * 0.4), SHOE / 2, 2.2 - i * 0.178)) @ Matrix.Rotation(
            -0.22 * math.cos(i * 0.4), 4, "Y"))
    return p


# --- Pictures -----------------------------------------------------------------------------------

def save_pictures() -> None:
    """Both rounds, standing on their bases: a dart in its thin sleeve, and the blunt one with a probe on its nose."""
    dart = ["................", ".......b........", ".......b........", ".......b........", "......bbb.......", "......abb.......",
            "......aac.......", "......aac.......", ".....deeef......", ".....deeef......", ".....deeef......", ".....dgggf......", ".....deeef......",
            ".....deeef......", ".....hiiij......", "................"]
    heat = ["................", ".......b........", ".......b........", "......abc.......", ".....aaacc......", ".....akkcc......",
            ".....aaacc......", ".....aaacc......", ".....deeef......", ".....deeef......", ".....deeef......", ".....dgggf......", ".....deeef......",
            ".....deeef......", ".....hiiij......", "................"]
    colours = {"a": "3a3f45", "b": "b9bdbb", "c": "1f2224", "d": "c9a56a", "e": "b08d57", "f": "80643a", "g": "8f7245", "h": "c4c2b8", "i": "9a978b",
               "j": "66645b", "k": "e3c22e"}
    icon("sabot_round", dart, colours)
    icon("heat_round", heat, colours)


def main() -> None:
    sheet = paint()
    burnt = burn(sheet)
    whole, steer, gear, wrecked = hull(sheet), yoke(sheet, "leopard_steering"), running_gear(sheet), wreck(burnt)
    top, scorched_top, rounds = turret_parts(sheet), turret_parts(burnt, True), loading_parts(sheet)
    for part in [whole, steer, *gear.values(), wrecked, *top, *scorched_top, *rounds, *shutters(sheet), *glass()]:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    lined, (below, above) = insides()
    for part in (below, above):
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    if "preview" in sys.argv:
        new_scene()
    save_pictures()
    image = sheet.save(ASSETS / "textures" / "entity" / "leopard.png")
    finishes("leopard", paint)
    scorched = burnt.save(ASSETS / "textures" / "entity" / "leopard_wreck.png")
    lining = lined.save(ASSETS / "textures" / "entity" / "leopard_inside.png")
    fitted, moving = export_moving()
    if "preview" not in sys.argv:
        return
    mat, soft, small = material(image), material(lining), material(fitted)
    panels, levers = read_layout("leopard")

    def leopard(at: Matrix, turn: float = 0.0, up: float = 0.0) -> None:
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
        place(rounds[2], mat, at @ breech @ Matrix.Translation((0, 0, -0.55)))
        place(steer, mat, at @ Matrix.Translation(STEERING) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X"))
        for part, there in wheels_at(gear):
            place(part, mat, at @ there)
        belt = Part("belt", sheet)
        for there in loop():
            add(belt, gear["link"], there)
        for side in (1, -1):
            place(belt, mat, at @ Matrix.Translation((side * TRACK, 0, 0)))

    leopard(Matrix.Identity(4))
    leopard(Matrix.Translation((12, 0, 0)), 65, 12)
    ruined = material(scorched)
    place(wrecked, ruined, Matrix.Translation((-12, 0, 0)))
    for part, there in turret_at(scorched_top, -30, -8):
        place(part, ruined, Matrix.Translation((-12, -0.06, 0)) @ there)
    render("leopard", [
        ((6.6, 3.0, 8.6), (0, 1.3, 0.8), 38), ((-6.6, 4.4, -7.4), (0, 1.3, -0.4), 38), ((11.0, 1.6, 1.0), (0, 1.3, 1.0), 36), ((0.5, 9.5, -3.0), (0, 1.6, 0.4), 34),
        ((-0.55, 1.50, 2.05), (-0.55, 1.36, 3.05), 18), ((-0.55, 1.50, 2.05), (-0.55, 1.02, 2.62), 18), ((-0.55, 1.50, 2.05), (-1.02, 1.05, 2.15), 18),
        ((-0.55, 1.50, 2.05), (-0.04, 1.10, 1.95), 18), ((-0.55, 2.26, 0.80), (-0.55, 2.10, 1.5), 18), ((-0.55, 2.26, 0.80), (-0.55, 1.85, 1.12), 18),
        ((-0.55, 2.26, 0.80), (-1.15, 2.10, 0.70), 18), ((-0.55, 2.26, 0.80), (0.45, 2.10, 0.8), 18), ((-0.55, 2.70, -0.15), (-0.60, 2.36, 0.22), 18),
        ((-0.55, 2.70, -0.15), (-1.10, 2.25, -0.10), 18), ((0.66, 2.26, 0.10), (0.60, 2.20, 1.45), 18), ((0.66, 2.26, 0.10), (-0.10, 2.05, 0.75), 18),
        ((0.66, 2.26, 0.10), (0.55, 2.16, -0.9), 18), ((0.66, 2.26, 0.10), (1.15, 2.10, 0.70), 18),
        ((-5.4, 3.4, 8.0), (-12, 1.2, 0.8), 38), ((18.4, 4.2, 5.4), (12.4, 1.6, 0), 36)])


if __name__ == "__main__":
    main()
