"""
Builds the Flakpanzer Gepard: the hull of a Leopard 1, a turret with a 35 mm gun on either side, its two radars, what is
inside, and the running gear.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_gepard.py [-- preview]

Faces +Z, +X is its left, origin on the ground below the middle. Everything here must match GEPARD in
core/vehicle/Vehicles.java. The driver has the Leopard 2's compartment, set further back. As in that, the crew look out
through openings in the lining, and the armour outside is only drawn from its outer side: the tracking radar in front of
the turret leaves out every face that looks back at them. The panels come from core/src/main/resources/cockpits/gepard.txt.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bpy  # noqa: E402, F401
from mathutils import Matrix, Vector  # noqa: E402

from build_leopard import drivers_fittings, drivers_place  # noqa: E402
from cockpit_kit import (cable, export_moving, extinguisher, handle, headset, inside_sheet, lamp, note, panel_mesh, periscope,  # noqa: E402
                         place_moving, plate, read_layout)
from mesh_kit import ASSETS, Part, Sheet, face_normal, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import (finishes, FLAT, Hide, Livery, add, around, buckle, burn, icon, link, materials, quad, seat, span, sprocket,  # noqa: E402
                         track_loop, turned, wall, window_panes, yoke)

TRACK, WHEELS, WHEEL = 1.35, (2.02, 1.32, 0.62, -0.16, -0.86, -1.56, -2.26), 0.33
IDLER, SPROCKET, SHOE = (2.74, 0.79, 0.27), (-2.84, 0.75, 0.27), 0.06
ROLLERS = ((1.67, 0.98, 0.07), (0.24, 0.98, 0.07), (-1.22, 0.98, 0.07))
LINKS = 84
TURRET = (0.0, 1.80, 0.25)
GUN_Y, GUN_Z, APART = 0.66, -0.70, 1.22  # what the guns tip about, from the ring, and how far each is from the middle
MUZZLE = 4.50
RADAR, ARM = (0.0, 1.02, -1.30), 0.75  # what its arm folds about, from the ring, and how long that is
FOLDED = 104
STEERING, STEERING_TILT = (-0.55, 0.98, 2.24), 50.0
BACK_BY = 0.20  # the driver sits this much further back than a Leopard 2's
DRIVERS, DRIVER_SEES = ((-0.98, -0.78), (-0.70, -0.40), (-0.32, -0.12)), (1.43, 1.55)
CREW = (-0.36, 0.36)  # gunner and commander
SEES, SLIT = (2.27, 2.38), 0.16  # what they look out through, and half its width
WIDE, BEHIND, FRONT, CEILING = 0.74, -0.55, 0.72, 2.78  # the room up in the turret
TUB, FLOOR = 0.66, 0.95  # and the narrower one below the ring
DECK, ROOF = 1.80, 2.92

LIVERY = Livery((-4.0, 4.0), (0.4, 3.0), 1.9, {"side": (0, 0), "top": (0, 104), "front": (320, 0), "rear": (320, 104)})
Y = 256
SEED = 29  # of the camouflage


def paint() -> Sheet:
    s = Sheet(3511, 512)
    materials(s, Y)
    s.region("gun", 0, Y + 124, 48, 48, "24272a", 0.05).rows((6, 7, 20, 21, 34), 1.35)
    s.region("dome", 48, Y + 124, 64, 64, "4b5440", 0.02).radial([(1.0, "414a37"), (0.93, "555f48"), (0.66, "5f6a50"), (0.36, "69745a")])
    s.region("cap", 112, Y + 124, 40, 40, "4b5440", 0.02).radial([(1.0, "39412f"), (0.90, "505a43"), (0.45, "59644b"), (0.2, "39412f")]).dots(
        [(20 + round(16.5 * math.cos(a / 10 * math.tau)), 20 + round(16.5 * math.sin(a / 10 * math.tau))) for a in range(10)], 0.5)
    dish = s.region("dish", 152, Y + 124, 96, 48, "2b312b", 0.03)
    dish.cols(range(11, 96, 12), 0.85).rows((0, 47), 1.3)
    s.region("dish_back", 248, Y + 124, 96, 48, "333b30", 0.04).cols((24, 48, 72), 0.78).rows((15, 32), 0.82)
    louvre = s.region("louvre", 344, Y + 124, 64, 40, "11130f", 0)
    for y in range(0, 40, 5):
        louvre.rect(0, y, 64, 2, "3a402f").rect(0, y + 2, 64, 1, "252a20")
    mesh = s.region("mesh", 408, Y + 124, 48, 16, "3c4430", 0.03)
    for x in range(2, 46, 3):
        mesh.rect(x, 3, 1, 10, "15170f")
    # The road wheels have thin tyres on wide dishes, bolted round a red hub cap
    road = s.region("road", 456, Y + 124, 44, 44, "202122", 0.04).radial([
        (1.0, "202122"), (0.90, "161717"), (0.87, "59633f"), (0.80, "4c5536"), (0.60, "59633f"), (0.40, "424a31"), (0.30, "5f6944"), (0.14, "8e2c22")])
    road.dots([(22 + round(a * 11.0), 22 + round(b * 11.0)) for a, b in ((math.cos(t / 10 * math.tau), math.sin(t / 10 * math.tau)) for t in range(10))], 0.45)
    camouflage(s)
    return s


def camouflage(s: Sheet) -> None:
    LIVERY.paint(s, SEED)
    spot, outline = LIVERY.spot, LIVERY.outline
    # Bins along the side of the hull, each with a lid, two catches and a seam below
    for z, w in ((-2.10, 0.86), (-1.20, 1.04), (-0.12, 0.72), (0.64, 0.76), (1.44, 0.76)):
        outline("side", z, 1.32, w, 0.40, 0.62)
        for x in (0.14, w - 0.20):
            spot("side", z + x, 1.54, 0.05, 0.12, 0.45)
    spot("side", -2.14, 1.26, 4.40, 0.03, 0.6)
    # The turret's side, and the doors in the housings of the guns
    outline("side", -0.62, 2.16, 1.36, 0.60, 0.72)
    outline("side", -0.98, 2.30, 0.52, 0.30, 0.55)
    spot("side", -0.94, 2.42, 0.04, 0.10, 0.4)
    spot("side", -0.54, 2.42, 0.04, 0.10, 0.4)
    # Engine deck
    outline("top", -3.10, -1.40, 1.96, 2.8, 0.65)
    for z in (-2.42, -1.74):
        outline("top", z, -1.40, 0.62, 2.8, 0.7)
    outline("top", -3.10, -0.42, 1.96, 0.84, 0.7)
    # Hatches on the turret's roof
    outline("top", -0.42, -0.52, 0.62, 1.04, 0.6)
    spot("rear", -1.34, 1.40, 0.30, 0.09, colour="1f231a")
    spot("front", 0.22, 1.18, 0.40, 0.09, colour="1f231a")


# --- The hull -----------------------------------------------------------------------------------

def glacis(z: float) -> float:
    """The top of the front plate."""
    return DECK - (z - 2.25) * (0.70 / 1.03)


def hull(s: Sheet, name: str = "gepard", burnt: bool = False) -> Part:
    p = Part(name, s)
    hide = Hide(p, LIVERY)
    sides(p, hide)
    front(p, hide)
    engine_deck(p, hide)
    back(p, hide)
    if burnt:
        inside = Part("driver", s)
        drivers_place(inside, True, rounds=False)
        add(p, inside, Matrix.Translation((0, 0, -BACK_BY)))
    return p


def sides(p: Part, hide: Hide) -> None:
    for side in (1, -1):
        out = (side, 0, 0)
        x, wide, top = side * 1.05, side * 1.62, side * 1.52
        hide.quad([(x, 0.48, -2.95), (x, 0.48, 2.72), (x, 1.22, 3.20), (x, 1.22, -3.30)], out)
        hide.quad([(x, 1.22, -3.42), (wide, 1.22, -3.42), (wide, 1.22, 2.55), (x, 1.22, 2.55)], (0, -1, 0))
        # The bins: upright below, then leaning in toward the deck
        hide.quad([(wide, 1.22, -2.14), (wide, 1.22, 2.25), (wide, 1.58, 2.25), (wide, 1.58, -2.14)], out)
        hide.quad([(wide, 1.58, -2.14), (wide, 1.58, 2.25), (top, DECK, 2.25), (top, DECK, -2.14)], (side, 0.45, 0))
        # Hot air leaves through louvres on the rear corners
        quad(p, [(wide, 1.27, -3.40), (wide, 1.27, -2.14), (wide, 1.58, -2.14), (wide, 1.58, -3.32)], "louvre", out)
        quad(p, [(wide, 1.58, -3.32), (wide, 1.58, -2.14), (top, 1.77, -2.14), (top, 1.77, -3.26)], "louvre", (side, 0.45, 0))
        hide.quad([(wide, 1.22, -3.42), (wide, 1.22, -2.14), (wide, 1.27, -2.14), (wide, 1.27, -3.40)], out)
        hide.quad([(top, 1.77, -3.26), (top, 1.77, -2.14), (top, DECK, -2.14), (top, DECK, -3.25)], out)
        a, b = span(side, 1.52, 1.645)
        p.box((a, 1.24, -2.17), (b, 1.60, -2.12), "edge")
        for i in range(5):  # their blades stand out a little
            y = 1.30 + i * 0.065
            a, b = span(side, 1.60, 1.65)
            p.box((a, y, -3.34), (b, y + 0.016, -2.20), "edge", "edge")
        # The front corner, then the mudguard that droops over the track
        hide.quad([(wide, 1.22, 2.25), (wide, 1.22, 2.55), (wide, 1.52, 2.55), (wide, 1.58, 2.25)], out)
        hide.quad([(wide, 1.58, 2.25), (wide, 1.52, 2.55), (side * 1.55, 1.58, 2.55), (top, DECK, 2.25)], (side, 0.45, 0))
        hide.quad([(top, DECK, 2.25), (side * 1.55, 1.58, 2.55), (side * 1.06, 1.58, 2.55), (side * 1.06, DECK, 2.25)], (0, 1, 0.5))
        edge = [(2.55, 1.575), (2.74, 1.40), (3.18, 1.20), (3.44, 0.98)]  # low enough for the driver to look over
        lip = side * 1.66
        for (za, ya), (zb, yb) in zip(edge, edge[1:]):
            hide.quad([(side * 1.06, ya, za), (lip, ya, za), (lip, yb, zb), (side * 1.06, yb, zb)], (0, 1, 1))
            if ya < 1.5:  # the driver looks out along the underside of the first
                quad(p, [(side * 1.06, ya - 0.012, za), (lip, ya - 0.012, za), (lip, yb - 0.012, zb), (side * 1.06, yb - 0.012, zb)], "dark", (0, -1, -1))
        hide.quad([(lip, 0.88, 2.55), (lip, 0.92, 3.42), (lip, 0.98, 3.44), (lip, 1.20, 3.18)], out)
        hide.quad([(lip, 0.88, 2.55), (lip, 1.20, 3.18), (lip, 1.40, 2.74), (lip, 1.575, 2.55)], out)
        quad(p, [(lip - side * 0.012, 0.88, 2.55), (lip - side * 0.012, 0.92, 3.42), (lip - side * 0.012, 1.20, 3.18), (lip - side * 0.012, 1.40, 2.55)], "dark", (-side, 0, 0))
        hide.quad([(side * 1.62, 0.88, 2.55), (lip, 0.88, 2.55), (lip, 1.575, 2.55), (side * 1.62, 1.56, 2.55)], (0, 0, -1))
        hide.quad([(side * 1.06, 1.00, 2.25), (side * 1.06, DECK, 2.25), (side * 1.06, 1.10, 3.28), (side * 1.06, 1.00, 3.28)], out)
        # A strip of rubber behind each track
        a, b = span(side, 1.08, 1.60)
        p.box((a, 0.48, -3.36), (b, 1.22, -3.32), "rubber")
        # A cable and tools along the deck
        p.lathe([("rubber", [(0.016, -1.9), (0.016, 1.3)])], frame((side * 1.42, DECK + 0.022, 0), "z"), 6)
        for z in (-1.5, -0.3, 0.9):
            p.box((side * 1.42 - 0.032, DECK, z), (side * 1.42 + 0.032, DECK + 0.045, z + 0.04), "edge")
    # The air for the small engine that feeds the turret goes in on the left
    for z in (-1.14, -0.80, -0.46, -0.06, 0.28, 0.70, 1.06):
        quad(p, [(1.6225 + 0.003, 1.36, z), (1.6225 + 0.003, 1.36, z + 0.29), (1.6225 + 0.003, 1.50, z + 0.29), (1.6225 + 0.003, 1.50, z)], "mesh", (1, 0, 0))
    p.box((-1.40, DECK, 0.35), (-1.30, DECK + 0.05, 1.45), "case" if "case" in p.sheet.regions else "canvas")
    hide.quad([(-1.05, 0.48, -2.95), (1.05, 0.48, -2.95), (1.05, 0.48, 2.72), (-1.05, 0.48, 2.72)], (0, -1, 0))
    hole = [(1.04 * math.sin(i / 16 * math.tau), TURRET[2] + 1.04 * math.cos(i / 16 * math.tau)) for i in range(16)]
    hide.lid([(-1.52, -3.25), (1.52, -3.25), (1.52, 2.25), (-1.52, 2.25)], hole, DECK)


def front(p: Part, hide: Hide) -> None:
    hide.quad([(-1.06, DECK, 2.25), (1.06, DECK, 2.25), (1.06, 1.10, 3.28), (-1.06, 1.10, 3.28)], (0, 1, 0.6))
    hide.quad([(-1.06, 1.10, 3.28), (1.06, 1.10, 3.28), (1.06, 0.48, 2.72), (-1.06, 0.48, 2.72)], (0, -1, 1))
    tilt = Matrix.Translation((0.10, glacis(2.98), 2.98)) @ Matrix.Rotation(math.atan2(0.70, 1.03), 4, "X")
    # Spare links in the middle of the plate, held by a bar
    links = Part("links", p.sheet)
    for i in range(3):
        for k in range(2):
            x, z = -0.42 + i * 0.29, -0.17 + k * 0.17
            links.box((x, 0.0, z), (x + 0.26, 0.045, z + 0.14), "link", "link", at=tilt)
            for dx in (0.015, 0.14):
                links.box((x + dx, 0.045, z + 0.02), (x + dx + 0.105, 0.062, z + 0.12), "pad", "pad", at=tilt)
    links.box((-0.47, 0.045, -0.015), (0.50, 0.075, 0.015), "chassis", "chassis", at=tilt)
    p.faces += [(pts, uvs) for pts, uvs in links.faces if face_normal(pts).y > -0.3]  # the driver sees them from below
    for side in (1, -1):
        # A lamp in a round housing with a guard over it, a side lamp, and the hook below
        x = side * 0.98
        p.lathe([("edge", [(0.0, -0.13), (0.10, -0.10), (0.105, 0.0), (0.085, 0.004)])], frame((x, 1.44, 2.99), "z"), 12)
        p.disc("lamp", 0.085, 0.002, frame((x, 1.44, 2.99), "z"), 12, bulge=0.012)
        p.box((x - 0.05, glacis(2.92) - 0.06, 2.86), (x + 0.05, 1.37, 2.96), "chassis")
        for dx in (-0.135, 0.115):
            p.box((x + dx, 1.30, 2.90), (x + dx + 0.02, 1.58, 3.05), "chassis")
        p.box((x - 0.135, 1.56, 2.90), (x + 0.135, 1.58, 3.05), "chassis")
        p.box((side * 0.74 - 0.05, glacis(2.98) - 0.05, 2.92), (side * 0.74 + 0.05, 1.42, 3.00), "edge")
        p.disc("tail", 0.03, 0.002, frame((side * 0.74, 1.385, 3.00), "z"), 8, bulge=0.006)
        p.box((side * 0.72 - 0.05, 0.92, 3.10), (side * 0.72 + 0.05, 1.14, 3.32), "rubber")
        # A mirror on its stalk
        m = side * 1.36
        p.lathe([("chassis", [(0.012, 0.0), (0.012, 0.42)])], frame((m, 1.60, 2.44), "y"), 6)
        p.lathe([("edge", [(0.0, -0.035), (0.075, -0.02), (0.085, 0.01), (0.07, 0.012)])], frame((m, 2.06, 2.44), "z"), 10)
        p.disc("bright", 0.07, 0.0, frame((m, 2.06, 2.425), "-z"), 10)
    # The driver's hatch, and three periscopes ahead of it
    hide.box((-0.88, DECK, 1.52), (-0.22, DECK + 0.05, 2.02), "-y")
    p.box((-0.92, DECK, 1.60), (-0.88, DECK + 0.08, 1.72), "chassis")
    handle(p, (-0.66, DECK + 0.05, 1.66), (-0.44, DECK + 0.05, 1.66), (0, 0.04, 0), "chassis")
    for x in (-0.87, -0.55, -0.23):
        turn = Matrix.Translation((x, DECK - 0.02, 2.15 - abs(x + 0.55) * 0.18)) @ Matrix.Rotation((x + 0.55) * 0.9, 4, "Y")
        p.box((-0.12, 0.0, -0.06), (0.12, 0.13, 0.06), "edge", at=turn)
        p.face([(-0.10, 0.035, 0.062), (0.10, 0.035, 0.062), (0.10, 0.11, 0.062), (-0.10, 0.11, 0.062)],
               [(0, 1), (1, 1), (1, 0), (0, 0)], "glass", turn)
    # The small engine is under the plate on the left, with its exhaust
    hide.box((0.24, DECK, 1.62), (1.08, DECK + 0.06, 2.16), "-y")
    quad(p, [(0.32, DECK + 0.063, 1.70), (0.86, DECK + 0.063, 1.70), (0.86, DECK + 0.063, 2.06), (0.32, DECK + 0.063, 2.06)], "grille", (0, 1, 0))
    p.lathe([("rubber", [(0.045, 0.0), (0.045, 0.14)]), ("dark", [(0.035, 0.14), (0.035, 0.05), (0.0, 0.05)])], frame((1.20, DECK - 0.01, 1.92), "y"), 8)


def engine_deck(p: Part, hide: Hide) -> None:
    hide.box((-1.40, DECK, -3.20), (1.40, DECK + 0.035, -1.12), "-y")
    top = DECK + 0.041
    for side in (1, -1):
        for z0, z1 in ((-3.02, -2.50), (-2.34, -1.84)):
            a, b = span(side, 0.52, 1.30)
            quad(p, [(a, top, z0), (b, top, z0), (b, top, z1), (a, top, z1)], "grille", (0, 1, 0))
            for x in (a - 0.03, b):
                p.box((x, DECK + 0.03, z0 - 0.03), (x + 0.03, DECK + 0.06, z1 + 0.03), "edge")
        for z in (-2.94, -1.44):
            p.box((side * 0.30 - 0.03, DECK + 0.03, z), (side * 0.30 + 0.03, DECK + 0.09, z + 0.10), "edge")
        p.lathe([("edge", [(0.11, 0.0), (0.11, 0.03), (0.0, 0.04)])], frame((side * 0.80, DECK + 0.035, -1.44), "y"), 10)
    p.box((-0.20, DECK + 0.035, -2.70), (0.20, DECK + 0.055, -2.20), "chassis", "chassis")


def back(p: Part, hide: Hide) -> None:
    # The upper plate leans in toward the deck, the lower one under the hull
    hide.quad([(-1.62, 1.22, -3.42), (1.62, 1.22, -3.42), (1.62, 1.58, -3.32), (-1.62, 1.58, -3.32)], (0, 0, -1))
    hide.quad([(-1.62, 1.58, -3.32), (1.62, 1.58, -3.32), (1.52, DECK, -3.25), (-1.52, DECK, -3.25)], (0, 0.2, -1))
    hide.quad([(-1.05, 1.22, -3.42), (1.05, 1.22, -3.42), (1.05, 0.80, -3.24), (-1.05, 0.80, -3.24)], (0, -0.3, -1))
    hide.quad([(-1.05, 0.80, -3.24), (1.05, 0.80, -3.24), (1.05, 0.48, -2.95), (-1.05, 0.48, -2.95)], (0, -1, -1))
    for side in (1, -1):
        p.disc("tail", 0.05, 0.004, frame((side * 1.48, 1.46, -3.352), "-z"), 10, bulge=0.012)
        p.box((side * 1.48 - 0.07, 1.39, -3.37), (side * 1.48 + 0.07, 1.41, -3.32), "edge")
        p.box((side * 0.80 - 0.05, 0.84, -3.40), (side * 0.80 + 0.05, 1.06, -3.22), "rubber")
        # A step and a rolled-up net in its straps
        for dx in (-0.12, 0.10):
            p.box((side * 1.22 + dx, 1.24, -3.47), (side * 1.22 + dx + 0.02, 1.36, -3.38), "chassis")
        p.box((side * 1.22 - 0.12, 1.24, -3.48), (side * 1.22 + 0.12, 1.26, -3.38), "chassis")
    p.lathe([("canvas", [(0.0, -0.44), (0.10, -0.43), (0.105, 0.43), (0.0, 0.44)])], frame((0, 1.52, -3.44), "x"), 10)
    for x in (-0.28, 0.24):
        p.lathe([("rubber", [(0.109, 0.0), (0.109, 0.04)])], frame((x, 1.52, -3.44), "x"), 10)
    p.box((-0.12, 0.90, -3.42), (0.12, 1.08, -3.24), "chassis")
    p.box((-0.72, 1.30, -3.52), (-0.52, 1.64, -3.33), "can", "can", 0.02)
    p.box((0.52, 1.30, -3.52), (0.72, 1.64, -3.33), "can", "can", 0.02)


# --- The turret ---------------------------------------------------------------------------------

LOWER = [(-0.72, 1.25), (0.72, 1.25), (0.90, 1.05), (0.90, -0.72), (0.72, -0.92), (-0.72, -0.92), (-0.90, -0.72), (-0.90, 1.05)]
UPPER = [(-0.66, 0.82), (0.66, 0.82), (0.80, 0.68), (0.80, -0.70), (0.64, -0.86), (-0.64, -0.86), (-0.80, -0.70), (-0.80, 0.68)]


def turret_parts(s: Sheet, burnt: bool = False) -> list[Part]:
    """The turret; the housings of both guns, which tip beside it; and one barrel, which the game draws twice."""
    end = "_wreck" if burnt else ""
    p, mount, barrel = (Part(f"gepard_{name}{end}", s) for name in ("turret", "mount", "barrel"))
    turret(p, Hide(p, LIVERY), burnt)
    for side in (1, -1):
        housing(mount, Hide(mount, LIVERY), side)
    gun(barrel)
    if burnt:
        for part in (p, mount, barrel):
            buckle(part, 24, lambda v: None)
    x, y, z = TURRET
    return [around(p, x, y, z), around(mount, x, y + GUN_Y, z + GUN_Z), barrel]


def turret_at(parts, turn: float = 0.0, up: float = 0.0):
    """Pairs of a part and its place. The barrel comes twice."""
    ring = Matrix.Translation(TURRET) @ Matrix.Rotation(math.radians(turn), 4, "Y")
    tipped = ring @ Matrix.Translation((0, GUN_Y, GUN_Z)) @ Matrix.Rotation(math.radians(-up), 4, "X")
    return [(parts[0], ring), (parts[1], tipped), *((parts[2], tipped @ Matrix.Translation((side * APART, 0, 0))) for side in (1, -1))]


def turret(p: Part, hide: Hide, burnt: bool) -> None:
    lo, hi = DECK + 0.12, ROOF
    # The ring, and the round skirt that hides it
    p.lathe([("chassis", [(1.09, 0.0), (1.09, 0.03)]), ("plain", [(1.15, 0.03), (1.15, 0.09), (1.02, 0.15), (0.70, 0.15)])], frame((0, DECK, TURRET[2]), "y"), 28)
    n = len(LOWER)
    for i in range(n):
        a, b, c, d = LOWER[i], LOWER[(i + 1) % n], UPPER[(i + 1) % n], UPPER[i]
        out = ((a[0] + b[0]) / 2, 0.25, (a[1] + b[1]) / 2 - 0.15)
        hide.quad([(a[0], lo, a[1]), (b[0], lo, b[1]), (c[0], hi, c[1]), (d[0], hi, d[1])], out)
    for i in range(1, n - 1, 2):
        hide.quad([(q[0], lo, q[1]) for q in [LOWER[0], LOWER[i], LOWER[i + 1]] + ([LOWER[i + 2]] if i + 2 < n else [])], (0, -1, 0))
        hide.quad([(q[0], hi, q[1]) for q in [UPPER[0], UPPER[i], UPPER[i + 1]] + ([UPPER[i + 2]] if i + 2 < n else [])], (0, 1, 0))
    under_the_guns(p, hide)
    tracker(p, hide)
    on_the_roof(p, hide, burnt)
    behind(p, hide)
    if burnt:
        inside_turret(p, burnt)
        antenna = Part("dish", p.sheet)
        dish(antenna)
        add(p, antenna, Matrix.Translation(Vector(TURRET) + Vector(RADAR)) @ Matrix.Rotation(math.radians(-FOLDED), 4, "X") @ Matrix.Translation((0, ARM, 0)))


def under_the_guns(p: Part, hide: Hide) -> None:
    y, z = TURRET[1] + GUN_Y, TURRET[2] + GUN_Z
    for side in (1, -1):
        # The cheek that the ammunition goes up through, rounded off at the bottom
        outline = [(-0.10, 1.96), (0.02, 1.90), (0.66, 1.90), (0.82, 1.98), (0.70, 2.06), (-0.10, 2.06)]
        hide.plate(outline, *span(side, 0.84, 1.36))
        # The drum that the gun tips on
        at = frame((side * 0.76, y, z), "x" if side > 0 else "-x")
        p.lathe([("plain", [(0.29, 0.0), (0.29, 0.10), (0.25, 0.13)]), ("chassis", [(0.21, 0.13), (0.21, 0.18)])], at, 18)
        # Four smoke tubes in a row on their bracket
        a, b = span(side, 1.16, 1.42)
        p.box((a, 2.06, 0.06), (b, 2.085, 0.74), "edge", "edge")
        for i in range(4):
            foot = (side * 1.30, 2.02 + 0.06, 0.62 - 0.16 * i)
            way = Matrix.Translation(foot) @ Matrix.Rotation(math.radians(side * (8 + 14 * i)), 4, "Y") @ Matrix.Rotation(math.radians(50), 4, "X")
            p.lathe([("edge", [(0.0, -0.03), (0.050, -0.03), (0.050, 0.05)]), ("chassis", [(0.043, 0.05), (0.043, 0.15)]),
                     ("edge", [(0.052, 0.15), (0.052, 0.20), (0.040, 0.20)]), ("dark", [(0.040, 0.20), (0.040, 0.10), (0.0, 0.10)])], way, 10)


def tracker(p: Part, hide: Hide) -> None:
    """The tracking radar: a round dish under a smooth cover, between two drums that it nods on, in an armoured cradle."""
    r = Part("tracker", p.sheet)
    cradle = Hide(r, LIVERY)
    y, z = 2.52, 1.24
    outline = [(-0.60, 0.98), (0.60, 0.98), (0.60, 1.44), (0.42, 1.64), (-0.42, 1.64), (-0.60, 1.44)]
    n = len(outline)
    for i in range(1, n):
        a, b = outline[i], outline[(i + 1) % n]
        if a[1] == b[1] == 0.98:
            continue
        out = ((a[0] + b[0]) / 2, 0, (a[1] + b[1]) / 2 - 1.2)
        cradle.quad([(a[0], 1.93, a[1]), (b[0], 1.93, b[1]), (b[0], 2.17, b[1]), (a[0], 2.17, a[1])], out)
        cradle.quad([(a[0], 2.17, a[1]), (b[0], 2.17, b[1]), (b[0] * 0.92, 2.22, (b[1] - 1.2) * 0.92 + 1.2), (a[0] * 0.92, 2.22, (a[1] - 1.2) * 0.92 + 1.2)], (*out[:1], 1, out[2]))
    for y0, up, k in ((1.93, -1, 1.0), (2.22, 1, 0.92)):
        ring = [(x * k, y0, (q - 1.2) * k + 1.2) for x, q in outline]
        for i in range(1, n - 1, 2):
            cradle.quad([ring[0], ring[i], ring[i + 1]] + ([ring[i + 2]] if i + 2 < n else []), (0, up, 0))
    r.box((-0.30, 2.20, 0.98), (0.30, 2.74, 1.30), "plain", "plain")
    for side in (1, -1):
        at = frame((side * 0.33, y, z), "x" if side > 0 else "-x")
        r.lathe([("plain", [(0.31, 0.0), (0.31, 0.20)]), ("edge", [(0.31, 0.20), (0.285, 0.215)])], at, 20)
        r.disc("cap", 0.285, 0.215, at, 20, bulge=0.04)
        a, b = span(side, 0.34, 0.52)
        r.box((a, 2.20, 1.10), (b, 2.40, 1.40), "plain", "plain")
    at = frame((0, 2.56, z), "z")
    r.lathe([("edge", [(0.345, 0.02), (0.385, 0.05), (0.385, 0.21)]), ("bright", [(0.392, 0.21), (0.392, 0.225)])], at, 24)
    for k, (r0, h0, r1, h1) in enumerate(((0.385, 0.225, 0.365, 0.30), (0.365, 0.30, 0.29, 0.38), (0.29, 0.38, 0.16, 0.425), (0.16, 0.425, 0.0, 0.44))):
        for i in range(24):  # seen from the front, so that its shading runs round it
            a, b = i / 24 * math.tau, (i + 1) / 24 * math.tau
            corners = [(r0, h0, a), (r0, h0, b), (r1, h1, b), (r1, h1, a)]
            r.face([(q * math.sin(t), h, q * math.cos(t)) for q, h, t in corners],
                   [(0.5 + q / 0.77 * math.sin(t), 0.5 + q / 0.77 * math.cos(t)) for q, _, t in corners], "dome", at)
    # Its small camera, and a box of electronics on the other side
    r.box((-0.70, 2.24, 1.22), (-0.55, 2.40, 1.52), "edge", "edge", 0.015)
    quad(r, [(-0.68, 2.26, 1.523), (-0.57, 2.26, 1.523), (-0.57, 2.38, 1.523), (-0.68, 2.38, 1.523)], "glass", (0, 0, 1))
    for pts, uvs in r.faces:
        normal, middle = face_normal(pts), sum(pts, Vector()) / len(pts)
        # What looks back at the crew would hide the land ahead of them
        outer = abs(middle.x) > 0.5 and normal.x * middle.x > 0.25
        if normal.z > (-0.2 if outer else -0.05) and (outer or middle.y < 2.18 or all(normal.dot(Vector((x, 2.32, 0.05)) - middle) <= 0 for x in CREW)):
            p.faces.append((pts, uvs))


def on_the_roof(p: Part, hide: Hide, burnt: bool) -> None:
    hi = ROOF
    for x in (-0.40, 0.40):
        # The head of a sight, which can look all round: a drum with a box on it, and doors in front of the glass
        p.lathe([("edge", [(0.15, hi), (0.15, hi + 0.03), (0.12, hi + 0.04), (0.12, hi + 0.07)])], frame((x, 0, 0.50), "y"), 14)
        p.box((x - 0.13, hi + 0.07, 0.39), (x + 0.13, hi + 0.23, 0.60), "plain", "plain", 0.02)
        p.box((x - 0.14, hi + 0.225, 0.40), (x + 0.14, hi + 0.245, 0.68), "edge", "edge")
        quad(p, [(x - 0.10, hi + 0.09, 0.603), (x + 0.10, hi + 0.09, 0.603), (x + 0.10, hi + 0.215, 0.603), (x - 0.10, hi + 0.215, 0.603)], "glass", (0, 0, 1))
        for side in (1, -1):
            door = Matrix.Translation((x + side * 0.13, hi + 0.08, 0.60)) @ Matrix.Rotation(math.radians(side * 24), 4, "Y")
            p.box((-0.008, 0.0, 0.0), (0.008, 0.145, 0.11), "edge", "edge", at=door)
    # One hatch over both of them, with its hinges at the back
    hide.box((-0.52, hi, -0.42), (0.52, hi + 0.045, 0.20), "-y")
    for x in (-0.36, 0.28):
        p.box((x, hi, -0.50), (x + 0.08, hi + 0.07, -0.40), "chassis")
    handle(p, (-0.10, hi + 0.045, 0.10), (0.10, hi + 0.045, 0.10), (0, 0.04, 0), "chassis")
    for x in (-0.66, 0.60):
        p.box((x, hi, -0.30), (x + 0.06, hi + 0.07, -0.18), "edge")
        p.box((x, hi - 0.01, 0.58), (x + 0.06, hi + 0.06, 0.68), "edge")
    p.lathe([("edge", [(0.10, hi), (0.10, hi + 0.05), (0.13, hi + 0.06), (0.12, hi + 0.09), (0.0, hi + 0.10)])], frame((0.0, 0, -0.62), "y"), 12)
    for x in (-0.68, 0.68):
        p.lathe([("rubber", [(0.045, hi - 0.02), (0.032, hi + 0.10), (0.010, hi + 0.14), (0.006, hi + (0.4 if burnt else 1.7)), (0.0, hi + (0.4 if burnt else 1.7))])],
                frame((x, 0, -0.72), "y"), 6)


def behind(p: Part, hide: Hide) -> None:
    """The post that carries the search radar, and the boxes round its foot."""
    z = TURRET[2] + RADAR[2]
    foot = TURRET[1] + RADAR[1]
    hide.box((-0.34, 2.20, z - 0.02), (0.34, 2.62, -0.86), "+z")
    for side in (1, -1):
        a, b = span(side, 0.20, 0.27)
        hide.plate([(-0.84, 2.62), (z - 0.10, 2.62), (z - 0.13, foot), (z - 0.06, foot + 0.12), (z + 0.08, foot + 0.12), (-0.84, foot + 0.02)], a, b)
        p.lathe([("chassis", [(0.085, 0.0), (0.085, 0.03), (0.0, 0.035)])], frame((side * 0.27, foot, z), "x" if side > 0 else "-x"), 10)
    # Bins low down at the back, with a rack of tins between them
    for a, b in ((-0.74, -0.20), (0.20, 0.74)):
        p.box((a, 1.96, -1.42), (b, 2.34, -0.90), "can", "can", 0.02)
        p.box(((a + b) / 2 - 0.05, 2.22, -1.44), ((a + b) / 2 + 0.05, 2.28, -1.42), "chassis")
    p.box((-0.18, 1.96, -1.34), (0.18, 2.20, -0.90), "edge", "edge")
    cable(p, [(0.30, 2.40, -0.96), (0.40, 2.52, -1.02), (0.36, 2.74, -1.04), (0.22, 2.86, -1.02)], 0.022, "rubber")


def housing(p: Part, hide: Hide, side: int) -> None:
    """One gun's armoured housing: a long box with its corners cut off, and the sleeve that the barrel slides in."""
    y, z = TURRET[1] + GUN_Y, TURRET[2] + GUN_Z
    outline = [(-0.62, -0.12), (-0.50, -0.27), (0.20, -0.27), (0.84, -0.12), (0.84, 0.11), (0.42, 0.25), (-0.46, 0.25), (-0.62, 0.14)]
    hide.plate([(z + a, y + b) for a, b in outline], *span(side, 0.96, 1.44))
    # The outer side stands proud, with its door and the catches
    inner = [(-0.54, -0.09), (-0.45, -0.21), (0.16, -0.21), (0.58, -0.10), (0.58, 0.08), (0.36, 0.18), (-0.42, 0.18), (-0.54, 0.11)]
    hide.plate([(z + a, y + b) for a, b in inner], *span(side, 1.44, 1.50))
    a, b = span(side, 1.50, 1.52)
    for dz in (-0.40, -0.04):
        p.box((a, y - 0.03, z + dz), (b, y + 0.05, z + dz + 0.03), "chassis")
    p.box((a, y - 0.14, z - 0.30), (b, y - 0.12, z + 0.02), "chassis")
    # Where the belt goes in on the inner side
    a, b = span(side, 0.90, 0.97)
    p.box((a, y - 0.17, z - 0.17), (b, y + 0.17, z + 0.17), "edge", "edge")
    p.lathe([("gun", [(0.125, z + 0.83), (0.125, z + 0.93), (0.10, z + 0.97), (0.10, z + 1.10), (0.075, z + 1.12)])], frame((side * APART, y, 0), "z"), 14)
    # Lifting eyes
    for dz in (-0.36, 0.26):
        p.box((side * APART - 0.02, y + 0.24, z + dz), (side * APART + 0.02, y + 0.30, z + dz + 0.08), "edge")


def gun(p: Part) -> None:
    """A barrel about what it tips on, pointing along +Z. In front of the muzzle two coils time each shell as it goes by."""
    at = frame((0, 0, 0), "z")
    p.lathe([("gun", [(0.068, 0.90), (0.068, 1.55), (0.060, 1.58), (0.058, 2.20)]), ("gun", [(0.066, 2.20), (0.066, 2.28), (0.054, 2.30), (0.049, 3.00)]),
             ("gun", [(0.058, 3.00), (0.058, 3.07), (0.047, 3.09), (0.044, 3.62)])], at, 12)
    # Flutes along the thick end
    for i in range(6):
        turn = Matrix.Rotation(i / 6 * math.tau, 4, "Z")
        p.box((-0.010, 0.060, 1.16), (0.010, 0.078, 2.16), "gun", "gun", at=turn)
    # The muzzle, with holes that slow the kick, and then the coils in their cage
    p.lathe([("gun", [(0.044, 3.62), (0.062, 3.64), (0.062, 3.88), (0.030, 3.88)]), ("dark", [(0.030, 3.88), (0.030, 3.70), (0.0, 3.70)])], at, 12)
    for i in range(6):
        for k in range(2):
            turn = Matrix.Rotation((i + 0.5 * k) / 6 * math.tau, 4, "Z")
            quad(p, [turn @ Vector(q) for q in ((-0.014, 0.0625, 3.70 + k * 0.08), (0.014, 0.0625, 3.70 + k * 0.08), (0.014, 0.0625, 3.74 + k * 0.08), (-0.014, 0.0625, 3.74 + k * 0.08))],
                 "dark", turn @ Vector((0, 1, 0)))
    for a, b, r in ((3.98, 4.12, 0.075), (4.32, MUZZLE, 0.092)):
        p.lathe([("gun", [(r - 0.022, a), (r, a), (r, b), (r - 0.022, b)]), ("dark", [(r - 0.022, b), (r - 0.022, a)])], at, 14)
    for i in range(4):
        turn = Matrix.Rotation((i + 0.5) / 4 * math.tau, 4, "Z")
        p.box((-0.016, 0.066, 3.66), (0.016, 0.100, MUZZLE - 0.02), "gun", "gun", at=turn)


# --- The search radar ---------------------------------------------------------------------------

def dish(p: Part) -> None:
    """The antenna about its middle, looking along +Z: a wide reflector, bent both ways, with its horn in front."""
    wide, tall = 0.80, 0.33
    columns, rows = 14, 6

    def at(u: float, v: float, back: float) -> Vector:
        # The corners are well rounded
        reach = (1 - abs(v) ** 3.2) ** (1 / 3.2) if abs(v) < 1 else 0
        x = u * wide * (0.62 + 0.38 * reach)
        return Vector((x, v * tall, 0.34 * (x / wide) ** 2 + 0.13 * v * v - 0.10 - back))

    for i in range(columns):
        for k in range(rows):
            u0, u1 = (-1 + 2 * i / columns, -1 + 2 * (i + 1) / columns)
            v0, v1 = (-1 + 2 * k / rows, -1 + 2 * (k + 1) / rows)
            uv = [((u0 + 1) / 2, (1 - v0) / 2), ((u1 + 1) / 2, (1 - v0) / 2), ((u1 + 1) / 2, (1 - v1) / 2), ((u0 + 1) / 2, (1 - v1) / 2)]
            front = [at(u0, v0, 0), at(u1, v0, 0), at(u1, v1, 0), at(u0, v1, 0)]
            rear = [at(u0, v0, 0.03), at(u1, v0, 0.03), at(u1, v1, 0.03), at(u0, v1, 0.03)]
            p.face(front, uv, "dish", FLAT)
            p.face(rear[::-1], uv[::-1], "dish_back", FLAT)
    rim = ([(-1 + 2 * i / columns, -1) for i in range(columns)] + [(1, -1 + 2 * k / rows) for k in range(rows)]
           + [(1 - 2 * i / columns, 1) for i in range(columns)] + [(-1, 1 - 2 * k / rows) for k in range(rows)])
    for a, b in zip(rim, rim[1:] + rim[:1]):
        corners = [at(*a, 0), at(*b, 0), at(*b, 0.03), at(*a, 0.03)]
        quad(p, corners, "edge", (a[0] + b[0], (a[1] + b[1]) * 1.5, 0))
    # Ribs behind, the gearbox below, and the horn on its bent arm
    for x in (-0.34, 0.34):
        p.box((x - 0.018, -0.26, -0.20), (x + 0.018, 0.24, -0.09 + 0.34 * (x / wide) ** 2), "edge", "edge")
    p.box((-0.36, -0.05, -0.215), (0.36, 0.03, -0.16), "edge", "edge")
    p.box((-0.15, -0.44, -0.20), (0.15, -0.12, -0.06), "plain", "plain", 0.02)
    p.lathe([("chassis", [(0.13, -0.44), (0.13, -0.36), (0.10, -0.34)])], frame((0, 0, 0), "y"), 14)
    cable(p, [(0, -0.38, 0.02), (0, -0.40, 0.22), (0, -0.34, 0.40), (0, -0.20, 0.48)], 0.030, "chassis", 6)
    horn = Matrix.Translation((0, -0.15, 0.47)) @ Matrix.Rotation(math.radians(-18), 4, "X")
    p.box((-0.13, -0.05, -0.07), (0.13, 0.05, 0.05), "edge", "dark", at=horn)
    # The aerial that asks friends who they are, on top
    p.box((-0.05, tall, 0.0), (0.05, tall + 0.05, 0.05), "edge", "edge")
    p.lathe([("chassis", [(0.022, tall + 0.05), (0.022, tall + 0.12), (0.0, tall + 0.13)])], frame((0, 0, 0.02), "y"), 8)


def radar_parts(s: Sheet) -> list[Part]:
    """The arm about what it folds on, standing up; and the antenna, which turns on the end of it."""
    arm, antenna = Part("gepard_radar_arm", s), Part("gepard_radar", s)
    for side in (1, -1):
        a, b = span(side, 0.10, 0.18)
        arm.box((a, -0.07, -0.07), (b, 0.20, 0.07), "plain", "plain")
    arm.lathe([("chassis", [(0.0, -0.19), (0.075, -0.19), (0.075, 0.19), (0.0, 0.19)])], frame((0, 0, 0), "x"), 12)
    arm.box((-0.18, 0.12, -0.09), (0.18, 0.24, 0.09), "plain", "plain", 0.02)
    arm.lathe([("plain", [(0.085, 0.24), (0.075, 0.30)]), ("edge", [(0.11, 0.30), (0.11, ARM - 0.44)])], frame((0, 0, 0), "y"), 14)
    cable(arm, [(0.10, 0.10, -0.08), (0.15, 0.20, -0.12), (0.12, 0.29, -0.09)], 0.018, "rubber")
    dish(antenna)
    return [arm, antenna]


def radar_at(ring: Matrix, up: float, turn: float):
    arm = ring @ Matrix.Translation(RADAR) @ Matrix.Rotation(math.radians(-FOLDED * (1 - up)), 4, "X")
    return arm, arm @ Matrix.Translation((0, ARM, 0)) @ Matrix.Rotation(math.radians(turn), 4, "Y")


# --- Inside -------------------------------------------------------------------------------------

def inside_turret(p: Part, burnt: bool) -> None:
    """The room of the gunner and the commander: a box between the guns, and a narrower one down to the floor."""
    shelf = DECK + 0.012  # just clear of the hull's own deck
    wall(p, "z", FRONT, (-WIDE, WIDE), (DECK, CEILING), [((x - SLIT, x + SLIT), SEES) for x in CREW], -1, "pale")
    for side in (1, -1):
        quad(p, [(side * WIDE, DECK, BEHIND), (side * WIDE, DECK, FRONT), (side * WIDE, CEILING, FRONT), (side * WIDE, CEILING, BEHIND)], "white" if not burnt else "lining", (-side, 0, 0))
        quad(p, [(side * TUB, shelf, BEHIND), (side * WIDE, shelf, BEHIND), (side * WIDE, shelf, FRONT), (side * TUB, shelf, FRONT)], "edge", (0, 1, 0))
    plain = "white" if not burnt else "lining"
    quad(p, [(-WIDE, DECK, BEHIND), (WIDE, DECK, BEHIND), (WIDE, CEILING, BEHIND), (-WIDE, CEILING, BEHIND)], plain, (0, 0, 1))
    quad(p, [(-WIDE, CEILING, BEHIND), (WIDE, CEILING, BEHIND), (WIDE, CEILING, FRONT), (-WIDE, CEILING, FRONT)], plain, (0, -1, 0))
    z0, z1 = TURRET[2] - TUB, TURRET[2] + TUB
    quad(p, [(-TUB, shelf, BEHIND), (TUB, shelf, BEHIND), (TUB, shelf, z0), (-TUB, shelf, z0)], "edge", (0, 1, 0))
    quad(p, [(-TUB, DECK, FRONT), (TUB, DECK, FRONT), (TUB, DECK, z1), (-TUB, DECK, z1)], "edge", (0, -1, 0))
    for side in (1, -1):
        quad(p, [(side * TUB, FLOOR, z0), (side * TUB, FLOOR, z1), (side * TUB, shelf, z1), (side * TUB, shelf, z0)], plain, (-side, 0, 0))
    quad(p, [(-TUB, FLOOR, z0), (TUB, FLOOR, z0), (TUB, shelf, z0), (-TUB, shelf, z0)], plain, (0, 0, 1))
    quad(p, [(-TUB, FLOOR, z1), (TUB, FLOOR, z1), (TUB, shelf, z1), (-TUB, shelf, z1)], plain, (0, 0, -1))
    quad(p, [(-TUB, FLOOR, z0), (TUB, FLOOR, z0), (TUB, FLOOR, z1), (-TUB, FLOOR, z1)], "floor", (0, 1, 0))
    for x in CREW:
        seat(p, (x, 1.36, -0.05), burnt)
        p.box((x - 0.04, FLOOR, -0.09), (x + 0.04, 1.24, -0.01), "chassis")


def turret_fittings(p: Part, panels: list[dict]) -> None:
    for panel in panels:
        if panel["place"] == "turret":
            panel_mesh(p, panel, 0.10)
    for x in CREW:
        periscope(p, "z", FRONT, (x - SLIT, x + SLIT), SEES, -1)
        # The foot of the big sight, with its eyepieces and a pad for the forehead
        p.box((x - 0.12, 2.55, 0.44), (x + 0.12, CEILING, FRONT), "can", "edge", 0.02)
        for side in (1, -1):
            p.lathe([("chassis", [(0.028, 0.0), (0.028, 0.045)]), ("cushion", [(0.028, 0.045), (0.038, 0.07), (0.026, 0.075)]), ("dark", [(0.026, 0.075), (0.0, 0.045)])],
                    frame((x + side * 0.045, 2.61, 0.44), "-z"), 12)
        p.box((x - 0.09, 2.66, 0.375), (x + 0.09, 2.695, 0.44), "cushion", "cushion", 0.01)
        # What holds the panel and the grips
        p.box((x - 0.20, 1.812, 0.50), (x + 0.20, 1.98, 0.71), "edge", "edge")
        p.lathe([("chassis", [(0.022, 0.0), (0.018, 0.20)])], frame((x, 1.60, 0.38), "y"), 8)
        p.box((x - 0.05, 1.56, 0.34), (x + 0.05, 1.62, 0.90), "chassis", "chassis")
        # A rest for the feet
        p.box((x - 0.18, 1.06, 0.72), (x + 0.18, 1.09, 0.90), "chassis", "floor")
    # Between the two: the radar's own box, with its cables going up
    p.box((-0.085, 1.812, 0.52), (0.085, 2.40, 0.71), "can", "edge")
    for i in range(3):
        p.box((-0.05, 1.90 + i * 0.13, 0.512), (0.05, 1.98 + i * 0.13, 0.52), "dark", "dark")
        p.box((0.035, 1.985 + i * 0.13, 0.512), (0.05, 2.0 + i * 0.13, 0.52), ("glow", "red", "bright")[i])
    for i, region in enumerate(("cable", "wire", "hose")):
        cable(p, [(-0.04 + i * 0.04, 2.40, 0.62), (-0.04 + i * 0.04, 2.60, 0.64), (-0.04 + i * 0.04, 2.755, 0.56), (-0.04 + i * 0.04, 2.765, 0.1), (-0.04 + i * 0.04, 2.765, -0.45), (-0.04 + i * 0.04, 2.66, BEHIND + 0.02), (-0.04 + i * 0.04, 2.40, BEHIND + 0.02)], 0.010, region)
    # The gunner's wall: fuses and a notice. The commander's: two radios with their handles
    plate(p, "fuses", (2.02, 0.02), (2.32, 0.50), "x", (-WIDE, -WIDE + 0.05))
    note(p, 0, (-WIDE + 0.004, 2.46, 0.20), (0, 0, -1), (0, 1, 0), 0.24)
    cable(p, [(-WIDE + 0.03, 2.32, 0.42), (-WIDE + 0.025, 2.50, 0.44), (-WIDE + 0.022, 2.70, 0.40), (-WIDE + 0.03, 2.755, 0.20), (-WIDE + 0.03, 2.755, -0.50)], 0.010)
    plate(p, "radio", (2.02, -0.06), (2.42, 0.44), "-x", (WIDE, WIDE - 0.10))
    for y in (2.10, 2.30):
        handle(p, (WIDE - 0.102, y, 0.47), (WIDE - 0.102, y + 0.08, 0.47), (-0.03, 0, 0), "bright")
    cable(p, [(WIDE - 0.05, 2.42, 0.30), (WIDE - 0.04, 2.56, 0.28), (WIDE - 0.022, 2.70, 0.2), (WIDE - 0.03, 2.755, 0.0), (WIDE - 0.03, 2.755, -0.50)], 0.010, "hose")
    # Behind them: the shafts that the shells go up on either side, kit, and what puts a fire out
    for side in (1, -1):
        a, b = span(side, 0.44, 0.735)
        p.box((a, 1.82, BEHIND), (b, 2.40, BEHIND + 0.09), "can", "can")
        q = side * 0.587
        quad(p, [(q - 0.13, 2.30, BEHIND + 0.093), (q + 0.13, 2.30, BEHIND + 0.093), (q + 0.13, 2.36, BEHIND + 0.093), (q - 0.13, 2.36, BEHIND + 0.093)], "hazard", (0, 0, 1))
        handle(p, (q - 0.07, 2.10, BEHIND + 0.09), (q + 0.07, 2.10, BEHIND + 0.09), (0, 0, 0.045), "bright")
        handle(p, (side * WIDE, 2.58, -0.30), (side * WIDE, 2.58, 0.06), (-side * 0.045, 0, 0))
        lamp(p, (side * 0.52, CEILING - 0.002, -0.22), "-y")
    p.box((-0.22, 1.82, BEHIND), (0.22, 2.24, BEHIND + 0.11), "canvas", "canvas", 0.02)
    plate_back = Matrix.Translation((0, 0, 0))
    p.box((-0.10, 2.42, BEHIND), (0.10, 2.62, BEHIND + 0.05), "edge", "edge", at=plate_back)
    p.face([(-0.09, 2.43, BEHIND + 0.052), (0.09, 2.43, BEHIND + 0.052), (0.09, 2.61, BEHIND + 0.052), (-0.09, 2.61, BEHIND + 0.052)], [(0, 1), (1, 1), (1, 0), (0, 0)], "aid", FLAT)
    extinguisher(p, (-0.58, FLOOR, -0.32))
    # The hatch above, with its handle
    p.box((-0.50, CEILING - 0.012, -0.40), (0.50, CEILING - 0.001, 0.18), "can", "can")
    handle(p, (-0.26, CEILING - 0.012, 0.08), (-0.10, CEILING - 0.012, 0.08), (0, -0.045, 0), "bright")
    note(p, 1, (0.18, CEILING - 0.015, 0.08), (-1, 0, 0), (0, 0, -1), 0.18)
    for i in range(20):
        a = (i + 0.5) / 20 * math.tau
        x, z = 0.70 * math.copysign(1, math.sin(a)), BEHIND + 0.1 + (i % 10) * 0.12
        if z < FRONT - 0.24:
            p.lathe([("bright", [(0.012, 0.0), (0.012, 0.010), (0.0, 0.012)])], frame((x, shelf_top(), z), "y"), 6)


def shelf_top() -> float:
    return DECK + 0.012


def insides() -> tuple[Sheet, list[Part]]:
    panels, _ = read_layout("gepard")
    s = inside_sheet(35, panels)
    below, above = Part("gepard_inside", s), Part("gepard_turret_inside", s)
    drivers_place(below, False, rounds=False, plain=False)
    # The driver's things are made where a Leopard 2 has them, and then moved back together
    ahead = [{**panel, "at": (panel["at"][0], panel["at"][1], panel["at"][2] + BACK_BY)} for panel in panels]
    drivers_fittings(below, ahead, rounds=False)
    inside_turret(above, False)
    turret_fittings(above, panels)
    return s, [around(below, 0, 0, BACK_BY), around(above, *TURRET)]


# --- Windows ------------------------------------------------------------------------------------

def shutters(s: Sheet) -> list[Part]:
    """Steel plates that slide down over the holes, one part for each window of GEPARD."""
    plates = {"driver": [((a, DRIVER_SEES[0], 2.22), (b, DRIVER_SEES[1], 2.24)) for a, b in DRIVERS]}
    for name, x in zip(("gunner", "commander"), CREW):
        plates[name] = [((x - SLIT, SEES[0], FRONT - 0.03), (x + SLIT, SEES[1], FRONT - 0.01))]
    parts = []
    for name, boxes in plates.items():
        p = Part(f"gepard_shutter_{name}", s)
        for lo, hi in boxes:
            p.box(lo, hi, "chassis", "chassis")
        parts.append(p)
    return parts


def glass() -> list[Part]:
    def facing(x0, x1, y0, y1, z):
        return [Vector((x0, y0, z)), Vector((x1, y0, z)), Vector((x1, y1, z)), Vector((x0, y1, z))]
    panes = {"glass_driver": facing(DRIVERS[0][0], DRIVERS[-1][1], *DRIVER_SEES, 2.245)}
    for name, x in zip(("gunner", "commander"), CREW):
        panes[f"glass_{name}"] = facing(x - SLIT, x + SLIT, *SEES, FRONT - 0.005)
    return window_panes("gepard", panes)


# --- Running gear -------------------------------------------------------------------------------

def loop():
    return track_loop((IDLER, *ROLLERS, SPROCKET), WHEELS, WHEEL, SHOE, LINKS)


def running_gear(s: Sheet) -> dict[str, Part]:
    return {"wheel": turned(s, "gepard_wheel", WHEEL, "road", 0.23), "front": turned(s, "gepard_roller_front", IDLER[2], "road", 0.22),
            "rear": sprocket(s, "gepard_roller_rear", SPROCKET[2] - 0.04, 0.22), "link": link(s, "gepard_link", SHOE, 0.275, 0.066)}


def wheels_at(gear: dict[str, Part]):
    for side in (1, -1):
        turn = Matrix.Identity(4) if side > 0 else Matrix.Rotation(math.pi, 4, "Y")
        for part, z, y in [("wheel", z, WHEEL + SHOE) for z in WHEELS] + [("front", *IDLER[:2]), ("rear", *SPROCKET[:2])]:
            yield gear[part], Matrix.Translation((side * TRACK, y, z)) @ turn


def wreck(s: Sheet) -> Part:
    """What a fire leaves of the hull, in one piece, with the left track run off."""
    p = hull(s, "gepard_wreck", burnt=True)

    def sag(v: Vector) -> None:
        if v.y > 1.7:
            v.y -= 0.04 + 0.03 * math.sin(v.x * 4 + v.z * 2)
    buckle(p, 31, sag)
    gear = running_gear(s)
    for part, at in wheels_at(gear):
        add(p, part, at)
    for at in loop():
        add(p, gear["link"], Matrix.Translation((-TRACK, 0, 0)) @ at)
    for i in range(28):  # lying where it came off
        add(p, gear["link"], Matrix.Translation((TRACK + 0.50 + 0.10 * math.sin(i * 0.4), SHOE / 2, 2.0 - i * 0.158)) @ Matrix.Rotation(
            0.22 * math.cos(i * 0.4), 4, "Y"))
    return p


# --- Pictures -----------------------------------------------------------------------------------

def save_pictures() -> None:
    """Three rounds side by side: explosive ones with blunt noses, and darts."""
    blunt = ["................", "..a....a....a...", ".aab..aab..aab..", ".aab..aab..aab..", ".yyz..yyz..yyz..", ".aab..aab..aab..", ".aab..aab..aab..", ".cde..cde..cde..",
             ".cde..cde..cde..", ".cde..cde..cde..", ".cde..cde..cde..", ".cde..cde..cde..", ".cde..cde..cde..", ".cde..cde..cde..", ".fgg..fgg..fgg..", "................"]
    dart = ["..k....k....k...", "..k....k....k...", "..k....k....k...", ".hhi..hhi..hhi..", ".hhi..hhi..hhi..", ".wwi..wwi..wwi..", ".hhi..hhi..hhi..", ".cde..cde..cde..",
            ".cde..cde..cde..", ".cde..cde..cde..", ".cde..cde..cde..", ".cde..cde..cde..", ".cde..cde..cde..", ".cde..cde..cde..", ".fgg..fgg..fgg..", "................"]
    colours = {"a": "6d7276", "b": "3f4347", "y": "d8b23a", "z": "9a7c22", "c": "d9b878", "d": "b8935a", "e": "7d6238", "f": "9a8a66", "g": "5d5138",
               "h": "2c3034", "i": "17191b", "w": "c9ccc2", "k": "a9b0b3"}
    icon("flak_rounds", blunt, colours)
    icon("flak_piercing_rounds", dart, colours)


def main() -> None:
    sheet = paint()
    burnt = burn(sheet)
    whole, steer, gear, wrecked = hull(sheet), yoke(sheet, "gepard_steering"), running_gear(sheet), wreck(burnt)
    top, scorched_top, radar = turret_parts(sheet), turret_parts(burnt, True), radar_parts(sheet)
    for part in [whole, steer, *gear.values(), wrecked, *top, *scorched_top, *radar, *shutters(sheet), *glass()]:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    lined, (below, above) = insides()
    for part in (below, above):
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    if "preview" in sys.argv:
        new_scene()
    save_pictures()
    image = sheet.save(ASSETS / "textures" / "entity" / "gepard.png")
    finishes("gepard", paint)
    scorched = burnt.save(ASSETS / "textures" / "entity" / "gepard_wreck.png")
    lining = lined.save(ASSETS / "textures" / "entity" / "gepard_inside.png")
    if "preview" not in sys.argv:
        return
    fitted, moving = export_moving()
    mat, soft, small = material(image), material(lining), material(fitted)
    panels, levers = read_layout("gepard")

    def gepard(at: Matrix, turn: float = 0.0, up: float = 0.0, raised: float = 1.0, spin: float = 0.0) -> None:
        place(whole, mat, at)
        posed = turret_at(top, turn, up)
        for part, there in posed:
            place(part, mat, at @ there)
        ring, tipped = posed[0][1], posed[1][1]
        for part, there in zip(radar, radar_at(ring, raised, spin)):
            place(part, mat, at @ there)
        place(below, soft, at)
        place(above, soft, at @ ring)
        for part, there in place_moving(moving, panels, levers, tipped, ring @ Matrix.Translation(-Vector(TURRET))):
            place(part, small, at @ there)
        place(steer, mat, at @ Matrix.Translation(STEERING) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X"))
        for part, there in wheels_at(gear):
            place(part, mat, at @ there)
        belt = Part("belt", sheet)
        for there in loop():
            add(belt, gear["link"], there)
        for side in (1, -1):
            place(belt, mat, at @ Matrix.Translation((side * TRACK, 0, 0)))

    gepard(Matrix.Identity(4), 0, 0, 1.0, 20)
    gepard(Matrix.Translation((14, 0, 0)), 0, 36, 1.0, -30)
    gepard(Matrix.Translation((28, 0, 0)), 150, 85, 0.0)
    ruined = material(scorched)
    place(wrecked, ruined, Matrix.Translation((-14, 0, 0)))
    for part, there in turret_at(scorched_top, -30, -8):
        place(part, ruined, Matrix.Translation((-14, -0.06, 0)) @ there)
    render("gepard", [
        ((20.0, 2.0, 6.6), (14, 1.75, 0.5), 38), ((3.2, 2.6, 6.8), (0, 1.8, 0.8), 32), ((6.0, 3.2, -6.0), (0, 1.8, -0.4), 36),
        ((24.0, 1.7, 0.2), (14, 1.75, 0.2), 42), ((0.3, 9.5, -3.0), (0, 1.6, 0.4), 34), ((14.0, 1.9, 8.0), (14, 1.9, 0.0), 38),
        ((34.0, 3.4, 4.6), (28, 1.8, 0), 36), ((-19.0, 3.4, 6.4), (-14, 1.2, 0.4), 36),
        ((-0.55, 1.50, 1.85), (-0.55, 1.36, 2.85), 18), ((-0.55, 1.50, 1.85), (-0.55, 1.02, 2.42), 18),
        ((-0.36, 2.32, 0.05), (-0.36, 2.30, 1.0), 18), ((-0.36, 2.32, 0.05), (-0.36, 1.95, 0.44), 18),
        ((0.36, 2.32, 0.05), (0.36, 1.95, 0.44), 18), ((0.36, 2.32, 0.05), (0.90, 2.20, 0.25), 18), ((-0.36, 2.32, 0.05), (-0.90, 2.20, 0.25), 18),
        ((-0.36, 2.32, 0.05), (0.30, 2.15, -0.9), 18), ((0.36, 2.32, 0.05), (0.30, 1.20, 0.60), 18)])


if __name__ == "__main__":
    main()
