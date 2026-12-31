"""
Builds the M2 Bradley: hull, turret, what is inside them, the ramp, the running gear and one link of track.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_bradley.py [-- preview]

Faces +Z, +X is its left, origin on the ground below the middle. Everything here must match BRADLEY in
core/vehicle/Vehicles.java. The crew look out through openings in the lining: the armour outside it is only drawn from
its outer side, so nothing else is in the way. What is inside is a mesh of its own with its own, finer texture
(bradley_inside and bradley_turret_inside), and its panels come from core/src/main/resources/cockpits/bradley.txt; the wreck
keeps a plainer inside. Whatever turns with the turret must stay inside BASKET. A link's outer side is down, -Y, and it
runs along +Z.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bpy
import numpy as np  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from cockpit_kit import (cable, export_moving, extinguisher, handle, handwheel, inside_sheet, lamp, note, panel_mesh, periscope,  # noqa: E402
                         place_moving, plate, read_layout)
from mesh_kit import ASSETS, Part, Sheet, face_normal, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import (finishes, FLAT, Hide, Livery, add, around, buckle, burn, icon, link, materials, quad, room, seat, span,  # noqa: E402
                         sprocket, track_loop, turned, wall, window_panes, write_png, yoke)

TRACK, WHEELS, WHEEL = 1.32, (1.9, 1.14, 0.38, -0.38, -1.14, -1.9), 0.30
SPROCKET, IDLER, SHOE = (2.72, 0.84, 0.29), (-2.68, 0.74, 0.26), 0.06
ROLLERS = ((1.25, 0.97, 0.09), (-0.4, 0.97, 0.09), (-1.6, 0.95, 0.09))
LINKS = 84
TURRET = (-0.25, 2.05, -0.05)
GUN_Y, GUN_Z = 0.42, 0.65  # what the gun tips about, from the ring
TOW_HINGE, TUBES = (0.80, 2.66, -0.05), (2.30, 2.54)
HINGE = (0.0, 0.56, -3.14)
STEERING = (0.72, 1.28, 1.82)
STEERING_TILT = 50.0
DASH = (0.17, 1.25, 1.22, 1.54, 1.98)  # x, x, y, y, z
DRIVER, GUNNER, COMMANDER = (0.72, 0.74, 1.3), (0.15, 1.42, -0.1), (-0.65, 1.42, -0.1)
TROOPS = (-1.4, -2.05, -2.7)
# What they look out through: narrow periscopes, each at the height of the eyes behind it (SeatSpec)
DRIVERS, DRIVER_SEES = ((0.26, 0.46), (0.55, 0.89), (0.98, 1.18)), (1.73, 1.86)
GUNNERS, COMMANDERS, ASIDE, LOOK = (0.0, 0.30), (-0.80, -0.50), (-0.16, 0.16), (2.42, 2.53)  # x and x, both, z and z, y and y
TROOP_SEES, TROOP_WIDE = (1.72, 1.88), 0.20
# The room in the turret, from above. Its corners must clear the driver's place and the back however it turns
LEFT, RIGHT, AHEAD, BEHIND = 0.50, -1.00, 0.45, -0.63
BASKET = [(RIGHT, AHEAD), (LEFT, AHEAD), (LEFT, -0.51), (0.38, BEHIND), (-0.88, BEHIND), (RIGHT, -0.51)]
FLOOR, DECK, TOP = 0.98, 2.05, 2.76
NOTES = (("CAUTION", "GUN RECOIL"), ("ENGINE", "BEHIND"), ("GEARS", "R  N  D"), ("KEEP", "CLEAR"))

LIVERY = Livery((-3.5, 3.3), (0.4, 2.9), 1.65,
                {"side": (0, 0), "top": (0, 100), "front": (272, 0), "rear": (272, 100)})
Y = 232


def paint() -> Sheet:
    s = Sheet(2520, 512)
    materials(s, Y)
    camouflage(s)
    return s


def camouflage(s: Sheet) -> None:
    LIVERY.paint(s, 88)
    spot, outline = LIVERY.spot, LIVERY.outline
    px = 1 / LIVERY.texels
    # Skirts: bolted armour in panels, and the applique above them
    for i in range(6):
        outline("side", -2.98 + i * 0.93, 0.68, 0.91, 0.72)
        for x in (0.1, 0.8):
            for y in (0.80, 1.28):
                spot("side", -2.98 + i * 0.93 + x, y, 0.05, 0.05, 0.5)
    for i in range(5):
        outline("side", -3.0 + i * 0.92, 1.46, 0.90, 0.54, 0.7)
    spot("side", 0.30, 1.66, 0.42, 0.12, colour="1f231a")
    # Roof: the big hatch over the back, the driver's, the engine's grilles and lifting eyes
    outline("top", -2.75, -0.62, 1.45, 1.24)
    for z in (-2.6, -1.6):
        spot("top", z, 0.62, 0.12, 0.08, colour="2f3527")
    outline("top", 0.86, 0.40, 0.60, 0.66)
    outline("top", 1.60, -1.30, 1.2, 1.22, 0.65)
    for z in (1.0, 1.52, 2.9):
        spot("top", z, -1.4, px, 2.8, 0.6)
    # A white star and the unit's marks, as faded stencils
    spot("front", 0.95, 1.22, 0.26, 0.08, colour="1f231a")
    spot("front", -1.21, 1.22, 0.26, 0.08, colour="1f231a")
    outline("rear", -1.52, 1.1, 0.6, 0.72)
    outline("rear", 0.92, 1.1, 0.6, 0.72)


# --- The hull -----------------------------------------------------------------------------------

def hull(s: Sheet, name: str = "bradley", burnt: bool = False) -> Part:
    p = Part(name, s)
    hide = Hide(p, LIVERY)
    outside(p, hide)
    front(p, hide)
    back(p, hide)
    if burnt:
        drivers_place(p)
        troops_place(p)
    return p


def outside(p: Part, hide: Hide) -> None:
    for side in (1, -1):
        x = side * 1.02
        out = (side, 0, 0)
        # The lower hull, between the tracks
        hide.quad([(x, 0.46, -3.10), (x, 0.46, 2.46), (x, 1.12, 3.16), (x, 1.12, -3.10)], out)
        # The shelf over the track, the skirt, and the armour leaning in above it
        hide.quad([(x, 1.12, -3.10), (side * 1.58, 1.12, -3.10), (side * 1.58, 1.12, 3.05), (x, 1.12, 3.05)], (0, -1, 0))
        a, b = span(side, 1.575, 1.615)
        hide.plate([(-3.02, 0.70), (-2.80, 0.66), (2.34, 0.66), (2.62, 0.86), (2.62, 1.44), (-3.02, 1.44)], a, b)
        hide.quad([(side * 1.60, 1.42, -3.10), (side * 1.60, 1.42, 2.70), (side * 1.38, 2.05, 1.55), (side * 1.38, 2.05, -3.10)], out)
        hide.quad([(side * 1.60, 1.12, -3.10), (side * 1.60, 1.12, 3.16), (side * 1.60, 1.42, 2.70), (side * 1.60, 1.42, -3.10)], out)
        # Applique slabs stand out from it
        for i in range(4):
            z0 = -2.95 + i * 1.06
            lean = Matrix.Translation((side * 1.585, 1.50, 0)) @ Matrix.Rotation(math.radians(19.2 * side), 4, "Z")
            q0, q1 = span(side, 0, 0.045)
            before = len(p.faces)
            p.box((q0, 0.0, z0), (q1, 0.46, z0 + 1.0), "plain", "plain", at=lean)
            for z in (z0 + 0.12, z0 + 0.84):
                for y in (0.08, 0.36):
                    r0, r1 = span(side, 0.045, 0.06)
                    p.box((r0, y, z), (r1, y + 0.04, z + 0.04), "chassis", at=lean)
            # Only what shows from outside, so that the soldiers' windows are clear
            p.faces[before:] = [f for f in p.faces[before:] if face_normal(f[0]).x * side > 0.3 or face_normal(f[0]).y > 0.5]
        # Mud flaps, and a tow cable along the side of the roof
        a, b = span(side, 1.06, 1.58)
        p.box((a, 0.60, -3.13), (b, 1.12, -3.10), "rubber")
        p.lathe([("rubber", [(0.016, -2.6), (0.016, 0.6)])], frame((side * 1.32, 2.075, 0), "z"), 6)
        for z in (-2.4, -1.4, 0.4):
            p.box((side * 1.32 - 0.03, 2.05, z), (side * 1.32 + 0.03, 2.10, z + 0.04), "edge")
        # Firing ports and vision blocks for the troops
        for z in TROOPS:
            p.box((side * 1.40 - 0.02, 2.0, z - 0.17), (side * 1.40 + 0.02, 2.06, z + 0.17), "edge")
    for i in range(6):
        block(p, f"troop_{i + 1}")
    hide.quad([(-1.02, 0.46, -3.10), (1.02, 0.46, -3.10), (1.02, 0.46, 2.46), (-1.02, 0.46, 2.46)], (0, -1, 0))
    # The deck is open under the turret, or the crew would look down on its paint
    hole = [(TURRET[0] + 0.94 * math.sin(i / 16 * math.tau), TURRET[2] + 0.94 * math.cos(i / 16 * math.tau)) for i in range(16)]
    hide.lid([(-1.38, -3.10), (1.38, -3.10), (1.38, 1.55), (-1.38, 1.55)], hole, DECK)
    # The big hatch over the back, its hinges, and lifting eyes
    hide.box((-0.60, 2.05, -2.72), (0.60, 2.10, -1.32), "-y")
    for x in (-0.42, 0.34):
        p.box((x, 2.05, -2.80), (x + 0.08, 2.13, -2.70), "chassis")
    for x in (-1.24, 1.16):
        for z in (-2.95, 1.28):
            p.box((x, 2.05, z), (x + 0.08, 2.12, z + 0.05), "edge")


def front(p: Part, hide: Hide) -> None:
    def slope(z: float) -> float:
        return 2.05 - (z - 1.55) * (0.90 / 1.65)

    hide.quad([(-1.38, 2.05, 1.55), (1.38, 2.05, 1.55), (1.60, slope(2.70), 2.70), (-1.60, slope(2.70), 2.70)], (0, 1, 0.5))
    hide.quad([(-1.60, slope(2.70), 2.70), (1.60, slope(2.70), 2.70), (1.60, 1.15, 3.20), (-1.60, 1.15, 3.20)], (0, 1, 0.5))
    hide.quad([(-1.60, 1.12, 3.18), (1.60, 1.12, 3.18), (1.60, 1.15, 3.20), (-1.60, 1.15, 3.20)], (0, -0.2, 1))
    hide.quad([(-1.02, 0.46, 2.46), (1.02, 0.46, 2.46), (1.02, 1.13, 3.19), (-1.02, 1.13, 3.19)], (0, -1, 1))
    # The trim vane folded on the nose, with its struts
    tilt = Matrix.Translation((0, slope(2.95), 2.95)) @ Matrix.Rotation(math.atan2(0.90, 1.65), 4, "X")
    p.box((-1.30, 0.0, -0.42), (1.30, 0.035, 0.24), "plain", "plain", at=tilt)
    for x in (-1.0, -0.34, 0.30, 0.96):
        p.box((x, 0.035, -0.40), (x + 0.05, 0.06, 0.22), "edge", at=tilt)
    # Engine deck on the right: intake and exhaust grilles
    deck = Matrix.Translation((0, slope(2.02), 2.02)) @ Matrix.Rotation(math.atan2(0.90, 1.65), 4, "X")
    p.box((-1.22, 0.0, -0.34), (-0.52, 0.05, 0.36), "edge", at=deck)
    quads = [(-1.17, 0.052, -0.29), (-0.57, 0.052, -0.29), (-0.57, 0.052, 0.31), (-1.17, 0.052, 0.31)]
    p.face(quads[::-1], [(0, 0), (1, 0), (1, 1), (0, 1)], "grille", deck)
    p.box((-1.36, 1.74, 1.02), (-1.10, 2.16, 1.44), "edge")
    quad(p, [(-1.362, 1.80, 1.06), (-1.362, 1.80, 1.40), (-1.362, 2.12, 1.40), (-1.362, 2.12, 1.06)], "grille", (-1, 0, 0))
    # Lamps in their guards
    for side in (1, -1):
        x = side * 1.26
        y = slope(2.62)
        p.box((x - 0.16, y - 0.02, 2.52), (x + 0.16, y + 0.17, 2.64), "edge")
        for dx, r in ((-0.075, 0.065), (0.075, 0.05)):
            p.disc("lamp", r, 0.004, frame((x + dx, y + 0.08, 2.64), "z"), 12, bulge=0.015)
        for dx in (-0.17, 0.15):
            p.box((x + dx, y - 0.10, 2.64), (x + dx + 0.02, y + 0.22, 2.74), "edge")
        p.box((x - 0.17, y + 0.20, 2.50), (x + 0.17, y + 0.22, 2.74), "edge")
        # Tow eyes
        p.box((side * 0.70 - 0.05, 0.62, 2.66), (side * 0.70 + 0.05, 0.84, 2.90), "rubber")
    # The driver's hatch, with periscopes in an arc before it
    hide.box((0.42, 2.05, 0.92), (1.02, 2.12, 1.48), "-y")
    p.box((0.66, 2.12, 0.86), (0.78, 2.15, 0.98), "chassis")
    for x in (0.36, 0.72, 1.08):
        turn = Matrix.Translation((x, slope(1.62) - 0.03, 1.62 - abs(x - 0.72) * 0.35)) @ Matrix.Rotation((x - 0.72) * 1.2, 4, "Y")
        p.box((-0.12, 0.0, -0.06), (0.12, 0.15, 0.06), "edge", at=turn)
        p.face([(-0.10, 0.05, 0.062), (0.10, 0.05, 0.062), (0.10, 0.13, 0.062), (-0.10, 0.13, 0.062)],
               [(0, 1), (1, 1), (1, 0), (0, 0)], "glass", turn)


def back(p: Part, hide: Hide) -> None:
    out = (0, 0, -1)
    z = -3.10
    hide.quad([(-1.60, 1.12, z), (-0.82, 1.12, z), (-0.82, 2.05, z), (-1.38, 2.05, z)], out)
    hide.quad([(1.60, 1.12, z), (0.82, 1.12, z), (0.82, 2.05, z), (1.38, 2.05, z)], out)
    hide.quad([(-1.02, 0.46, z), (-0.82, 0.46, z), (-0.82, 1.12, z), (-1.02, 1.12, z)], out)
    hide.quad([(1.02, 0.46, z), (0.82, 0.46, z), (0.82, 1.12, z), (1.02, 1.12, z)], out)
    hide.quad([(-0.82, 0.46, z), (0.82, 0.46, z), (0.82, 0.58, z), (-0.82, 0.58, z)], out)
    hide.quad([(-0.82, 1.93, z), (0.82, 1.93, z), (0.82, 2.05, z), (-0.82, 2.05, z)], out)
    for side in (1, -1):
        # Stowage bins and lamps beside the ramp
        a, b = span(side, 0.94, 1.50)
        hide.box((a, 1.18, -3.38), (b, 1.72, -3.10), "+z")
        p.box((side * 1.22 - 0.05, 1.42, -3.40), (side * 1.22 + 0.05, 1.50, -3.38), "chassis")
        p.disc("tail", 0.055, 0.0, frame((side * 1.22, 1.84, -3.115), "-z"), 10, bulge=0.015)
        # Frame round the doorway
        a, b = span(side, 0.82, 0.88)
        p.box((a, 0.56, -3.13), (b, 1.95, -3.10), "edge")
    p.box((-0.10, 0.36, -3.24), (0.10, 0.50, -3.08), "rubber")


def ramp(s: Sheet) -> Part:
    """From its hinge, shut. It has a small door in it for when the ramp itself will not open."""
    p = Part("bradley_ramp", s)
    p.box((-0.81, 0.0, -0.06), (0.81, 1.38, 0.02), "plain", "edge")
    p.box((-0.72, 0.10, -0.085), (0.72, 1.28, -0.06), "can", "edge")
    p.box((-0.10, 0.24, -0.10), (0.46, 1.18, -0.085), "plain", "edge")
    for y in (0.36, 0.98):
        p.box((-0.14, y, -0.115), (-0.04, y + 0.08, -0.085), "chassis")
    p.box((0.34, 0.66, -0.13), (0.40, 0.80, -0.10), "rubber")
    quad(p, [(-0.78, 0.03, 0.022), (0.78, 0.03, 0.022), (0.78, 1.35, 0.022), (-0.78, 1.35, 0.022)], "floor", (0, 0, 1))
    for i in range(7):
        p.box((-0.70, 0.14 + i * 0.18, 0.022), (0.70, 0.16 + i * 0.18, 0.034), "chassis")
    return p


# --- Inside -------------------------------------------------------------------------------------

def drivers_place(p: Part) -> None:
    """What is left of it in a wreck."""
    x0, x1, y1, z0 = 0.17, 1.30, 2.02, 0.76
    room(p, (x0, 1.14, z0), (x1, y1, 1.70), skip="-y +z")
    room(p, (x0, 0.58, z0), (1.0, 1.14, 2.28), skip="+y")
    quad(p, [(1.0, 1.14, z0), (x1, 1.14, z0), (x1, 1.14, 1.98), (1.0, 1.14, 1.98)], "lining", (0, 1, 0))
    # Below and ahead of the windows
    room(p, (x0, 1.14, 1.70), (x1, 1.64, 1.985), skip="-y -z +z")
    wall(p, "z", 1.70, (x0, x1), (1.64, y1), [(u, DRIVER_SEES) for u in DRIVERS], -1, "pale")
    a, b, c, d, z = DASH
    p.face([(b, c, z), (a, c, z), (a, d, z), (b, d, z)], [(1, 1), (0.5, 1), (0.5, 0), (1, 0)], "dash", FLAT)
    quad(p, [(a, d, z), (x1, d, z), (x1, 1.64, z), (a, 1.64, z)], "pale", (0, 0, -1))
    quad(p, [(b, c, z), (x1, c, z), (x1, d, z), (b, d, z)], "pale", (0, 0, -1))
    # Under the dashboard, and over the feet
    quad(p, [(x0, 1.14, z), (x1, 1.14, z), (x1, c, z), (x0, c, z)], "pale", (0, 0, -1))
    quad(p, [(x0, 1.14, z), (1.0, 1.14, z), (1.0, 1.14, 2.28), (x0, 1.14, 2.28)], "lining", (0, -1, 0))
    tilt = Matrix.Translation(STEERING) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X")
    p.lathe([("rubber", [(0.03, 0.02), (0.03, 0.30)])], tilt @ frame((0, 0, 0), "z"), 8)
    for x in (0.58, 0.80):
        p.box((x - 0.05, 0.66, 2.08), (x + 0.05, 0.86, 2.12), "rubber")
    p.box((0.19, 0.60, 1.20), (0.32, 1.22, 1.62), "pale")
    p.box((0.23, 1.22, 1.34), (0.27, 1.40, 1.38), "rubber")
    for i, c_ in enumerate(("tail", "lamp", "glow")):
        p.box((0.22, 1.22, 1.44 + i * 0.05), (0.26, 1.23, 1.47 + i * 0.05), c_)
    seat(p, DRIVER, True)
    p.box((0.62, 1.96, 0.86), (0.82, 2.0, 0.92), "glow")


def troops_place(p: Part) -> None:
    """What is left of it in a wreck."""
    z0, z1 = -3.09, -0.98
    room(p, (-1.0, 0.58, z0), (1.0, 1.14, z1), skip="+y -z")
    for side in (1, -1):
        a, b = span(side, 1.0, 1.28)
        quad(p, [(a, 1.14, z0), (b, 1.14, z0), (b, 1.14, z1), (a, 1.14, z1)], "lining", (0, 1, 0))
        wall(p, "x", side * 1.28, (z0, z1), (1.14, 2.02), [((z - TROOP_WIDE, z + TROOP_WIDE), TROOP_SEES) for z in TROOPS], -side)
        # Beside the doorway
        a, b = span(side, 0.82, 1.28)
        quad(p, [(a, 1.14, z0), (b, 1.14, z0), (b, 2.02, z0), (a, 2.02, z0)], "lining", (0, 0, 1))
        a, b = span(side, 0.82, 1.0)
        quad(p, [(a, 0.58, z0), (b, 0.58, z0), (b, 1.14, z0), (a, 1.14, z0)], "lining", (0, 0, 1))
        # A bench of three folding seats, with ammunition under it
        a, b = span(side, 0.64, 0.99)
        p.box((a, 0.58, -2.98), (b, 0.76, -1.08), "can", "can")
    quad(p, [(-1.28, 2.02, z0), (1.28, 2.02, z0), (1.28, 2.02, z1), (-1.28, 2.02, z1)], "lining", (0, -1, 0))
    quad(p, [(-0.82, 1.93, z0), (0.82, 1.93, z0), (0.82, 2.02, z0), (-0.82, 2.02, z0)], "lining", (0, 0, 1))
    quad(p, [(-1.28, 1.14, z1), (1.28, 1.14, z1), (1.28, 2.02, z1), (-1.28, 2.02, z1)], "lining", (0, 0, -1))
    # The doorway, right up to the ramp when it is shut
    z = -3.122
    for side in (1, -1):
        q = side * 0.80
        a, b = span(side, 0.80, 0.82)
        quad(p, [(q, 0.58, z), (q, 0.58, z0), (q, 1.93, z0), (q, 1.93, z)], "pale", (-side, 0, 0))
        quad(p, [(a, 0.58, z0), (b, 0.58, z0), (b, 1.93, z0), (a, 1.93, z0)], "pale", (0, 0, 1))
    quad(p, [(-0.80, 1.93, z), (0.80, 1.93, z), (0.80, 1.93, z0), (-0.80, 1.93, z0)], "pale", (0, -1, 0))
    quad(p, [(-0.80, 0.58, z), (0.80, 0.58, z), (0.80, 0.58, z0), (-0.80, 0.58, z0)], "floor", (0, 1, 0))
    # What is on the forward wall: the shield round the turret, a fire bottle and a lamp
    p.box((-0.92, 0.70, z1 - 0.03), (0.44, 1.86, z1), "pale")
    p.lathe([("tail", [(0.0, 0), (0.07, 0.01), (0.07, 0.30), (0.03, 0.36), (0.0, 0.36)])], frame((0.74, 1.16, -1.08), "y"), 10)
    for z in (-1.6, -2.5):
        p.box((-0.10, 1.98, z - 0.14), (0.10, 2.02, z + 0.14), "glow")


def bays(low: float, high: float, count: int):
    """Even pieces of a wall, so that the paint on each is as fine as the next."""
    for i in range(count):
        yield low + (high - low) * i / count, low + (high - low) * (i + 1) / count


def drivers_cabin(p: Part, panels: list[dict]) -> None:
    """The driver's place, with the engine behind the wall on their right."""
    x0, x1, y1, z0, face = 0.17, 1.30, 2.02, 0.76, DASH[4]
    room(p, (x0, 1.14, z0), (x1, y1, 1.70), "white", skip="-y +z")
    room(p, (x0, 0.58, z0), (1.0, 1.14, 2.28), skip="+y")
    quad(p, [(1.0, 1.14, z0), (x1, 1.14, z0), (x1, 1.14, face), (1.0, 1.14, face)], "edge", (0, 1, 0))
    wall(p, "z", 1.70, (x0, x1), (1.67, y1), [(u, DRIVER_SEES) for u in DRIVERS], -1, "pale")
    for u in DRIVERS:
        periscope(p, "z", 1.70, u, DRIVER_SEES, -1)
    # The dashboard stands further forward than the periscopes, and the pedals further still
    room(p, (x0, 1.14, 1.70), (x1, 1.67, face), "pale", skip="-y -z")
    quad(p, [(x0, 1.14, face), (1.0, 1.14, face), (1.0, 1.14, 2.28), (x0, 1.14, 2.28)], "lining", (0, -1, 0))
    panel_mesh(p, next(q for q in panels if q["id"] == "dash"), 0.0)
    p.box((x0, 1.556, 1.90), (x1, 1.572, face), "edge", "edge")
    tilt = Matrix.Translation(STEERING) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X")
    p.lathe([("chassis", [(0.03, 0.02), (0.03, 0.18)])], tilt @ frame((0, 0, 0), "z"), 8)
    p.box((0.50, 0.895, 2.10), (0.94, 0.925, 2.18), "chassis", "chassis")
    p.box((0.30, 0.58, 1.98), (0.44, 0.64, 2.22), "edge", "floor")
    # On the wall to the engine: the fuses, and looms that run from them to the dashboard
    plate(p, "fuses", (1.32, 1.00), (1.64, 1.50), "x", (x0, x0 + 0.06))
    for i in range(3):
        cable(p, [(x0 + 0.03, 1.36 + i * 0.08, 1.49), (x0 + 0.025, 1.35 + i * 0.07, 1.62), (x0 + 0.02, 1.27 + i * 0.05, 1.80), (x0 + 0.025, 1.24 + i * 0.05, face)],
              0.010, ("cable", "wire", "hose")[i])
    cable(p, [(x0 + 0.02, 1.97, z0 + 0.02), (x0 + 0.02, 1.98, 1.2), (x0 + 0.02, 1.97, 1.69)], 0.012, "hose")
    cable(p, [(x0 + 0.03, 1.63, 1.12), (x0 + 0.02, 1.78, 1.10), (x0 + 0.02, 1.97, 1.06)], 0.008)
    note(p, 1, (x0 + 0.004, 1.80, 1.34), (0, 0, -1), (0, 1, 0), 0.20)
    p.box((x0, 0.58, 1.24), (x0 + 0.20, 1.04, 1.62), "can", "edge")
    p.box((x0 + 0.075, 1.04, 1.33), (x0 + 0.125, 1.046, 1.53), "rubber", "rubber")
    note(p, 2, (x0 + 0.202, 0.94, 1.43), (0, 0, -1), (0, 1, 0), 0.16)
    # On their left: the radio, a fire bottle and what they carry
    plate(p, "radio", (1.20, 1.02), (1.62, 1.50), "-x", (x1, x1 - 0.13))
    for z in (1.06, 1.46):
        handle(p, (x1 - 0.132, 1.225, z), (x1 - 0.132, 1.285, z), (-0.03, 0, 0), "bright")
    cable(p, [(x1 - 0.06, 1.62, 1.30), (x1 - 0.03, 1.72, 1.32), (x1 - 0.02, 1.90, 1.34), (x1 - 0.02, 1.985, 1.36)], 0.010)
    extinguisher(p, (1.18, 1.14, 0.87))
    p.box((1.0, 1.14, 1.50), (x1, 1.215, face), "edge", "edge")  # over the track, which climbs to its front wheel here
    p.box((1.06, 1.215, 1.53), (1.29, 1.375, 1.69), "canvas", "canvas", 0.02)
    # The hatch overhead, and behind them the wall to the turret
    p.box((0.44, 2.003, 0.92), (1.00, 2.02, 1.46), "can", "edge")
    handle(p, (0.61, 2.003, 1.02), (0.83, 2.003, 1.02), (0, -0.045, 0), "bright")
    lamp(p, (0.29, 2.017, 1.56), "-y", 0.04)
    p.box((0.34, 1.20, z0), (1.10, 1.24, z0 + 0.02), "edge", "edge")
    p.box((0.34, 1.80, z0), (1.10, 1.84, z0 + 0.02), "edge", "edge")
    seat(p, DRIVER, False)


def soldiers_cabin(p: Part, panels: list[dict]) -> None:
    """The back: two benches of three, what is stowed round them, and the way out."""
    z0, z1 = -3.09, -0.98
    ends = ((-3.09, -2.375), (-2.375, -1.725), (-1.725, z1))
    for (a, b), z in zip(ends, TROOPS[::-1]):
        for x0, x1 in bays(-1.0, 1.0, 2):
            quad(p, [(x0, 0.58, a), (x1, 0.58, a), (x1, 0.58, b), (x0, 0.58, b)], "floor", (0, 1, 0))
        for x0, x1 in bays(-1.28, 1.28, 3):
            quad(p, [(x0, 2.02, a), (x1, 2.02, a), (x1, 2.02, b), (x0, 2.02, b)], "white", (0, -1, 0))
        for side in (1, -1):
            quad(p, [(side, 0.58, a), (side, 0.58, b), (side, 1.14, b), (side, 1.14, a)], "lining", (-side, 0, 0))
            q0, q1 = span(side, 1.0, 1.28)
            quad(p, [(q0, 1.14, a), (q1, 1.14, a), (q1, 1.14, b), (q0, 1.14, b)], "edge", (0, 1, 0))
            hole = (z - TROOP_WIDE, z + TROOP_WIDE)
            wall(p, "x", side * 1.28, (a, b), (1.14, 2.02), [(hole, TROOP_SEES)], -side, "white")
            periscope(p, "x", side * 1.28, hole, TROOP_SEES, -side)
            folding_seat(p, side, z)
    for side in (1, -1):
        # Ribs between the places, with a roll of kit behind each, and looms along the roof
        for z in (-2.375, -1.725):
            a, b = span(side, 1.245, 1.28)
            p.box((a, 1.14, z - 0.022), (b, 2.02, z + 0.022), "edge", "edge")
            p.lathe([("canvas", [(0.0, 0.0), (0.062, 0.006), (0.062, 0.24), (0.0, 0.246)])], frame((side * 1.18, 1.14, z), "y"), 10)
        for i, region in enumerate(("hose", "cable")):
            cable(p, [(side * (1.25 - i * 0.03), 1.995, z0 + 0.02), (side * (1.25 - i * 0.03), 1.995, -2.0), (side * (1.25 - i * 0.03), 1.995, z1)], 0.011, region)
        handle(p, (side * 0.36, 2.02, -2.50), (side * 0.36, 2.02, -2.24), (0, -0.045, 0))
        handle(p, (side * 0.36, 2.02, -1.84), (side * 0.36, 2.02, -1.58), (0, -0.045, 0))
        # Beside the doorway
        a, b = span(side, 0.82, 1.28)
        quad(p, [(a, 1.14, z0), (b, 1.14, z0), (b, 2.02, z0), (a, 2.02, z0)], "white", (0, 0, 1))
        a, b = span(side, 0.82, 1.0)
        quad(p, [(a, 0.58, z0), (b, 0.58, z0), (b, 1.14, z0), (a, 1.14, z0)], "lining", (0, 0, 1))
        cable(p, [(side * 1.06, 1.71, z0 + 0.02), (side * 1.08, 1.84, z0 + 0.02), (side * 1.20, 1.97, z0 + 0.03)], 0.009)
        handle(p, (side * 0.87, 1.24, z0), (side * 0.87, 1.50, z0), (0, 0, 0.05), "bright")
    # Under the left bench two spare missiles in their tubes, and under the right one boxes of shells
    for x in (0.73, 0.90):
        p.lathe([("edge", [(0.0, -2.96), (0.080, -2.96), (0.080, -2.88)]), ("can", [(0.072, -2.88), (0.072, -1.22)]), ("edge", [(0.080, -1.22), (0.080, -1.14), (0.0, -1.14)])],
                frame((x, 0.662, 0), "z"), 10)
    for a, b in ends:
        p.box((-0.98, 0.58, a + 0.06), (-0.66, 0.74, b - 0.05), "can", "edge")
        handle(p, (-0.66, 0.68, (a + b) / 2 - 0.07), (-0.66, 0.68, (a + b) / 2 + 0.07), (0.022, 0, 0), "bright")
    quad(p, [(-0.82, 1.93, z0), (0.82, 1.93, z0), (0.82, 2.02, z0), (-0.82, 2.02, z0)], "white", (0, 0, 1))
    # The wall to the turret, with the shield round it, a door to pass shells through, and the map
    for x0, x1 in bays(-1.28, 1.28, 3):
        quad(p, [(x0, 1.14, z1), (x1, 1.14, z1), (x1, 2.02, z1), (x0, 2.02, z1)], "white", (0, 0, -1))
    for x0, x1 in bays(-1.0, 1.0, 2):
        quad(p, [(x0, 0.58, z1), (x1, 0.58, z1), (x1, 1.14, z1), (x0, 1.14, z1)], "lining", (0, 0, -1))
    p.box((-0.40, 0.68, z1 - 0.035), (0.40, 1.50, z1), "pale", "edge")
    for y in (0.78, 1.32):
        p.box((-0.46, y, z1 - 0.05), (-0.36, y + 0.08, z1), "chassis", "chassis")
    handle(p, (0.32, 1.02, z1 - 0.035), (0.32, 1.22, z1 - 0.035), (0, 0, -0.05), "bright")
    quad(p, [(-0.34, 0.72, z1 - 0.037), (0.34, 0.72, z1 - 0.037), (0.34, 0.77, z1 - 0.037), (-0.34, 0.77, z1 - 0.037)], "hazard", (0, 0, -1))
    note(p, 0, (0.0, 1.40, z1 - 0.037), (-1, 0, 0), (0, 1, 0), 0.22)
    for panel in panels:
        if panel["place"] == "hull" and panel["id"] != "dash":
            panel_mesh(p, panel, 0.03 if panel["id"].startswith("ramp") else 0.022 if panel["id"].startswith("port") else 0.055)
    cable(p, [(0.24, 1.72, z1 - 0.02), (0.36, 1.78, z1 - 0.02), (0.60, 1.96, z1 - 0.02), (1.20, 1.995, z1 - 0.02)], 0.010)
    extinguisher(p, (0.74, 1.14, -1.05))
    extinguisher(p, (0.60, 1.14, -1.05))
    p.box((0.50, 1.10, -1.11), (0.84, 1.14, z1), "chassis", "chassis")
    p.box((-0.90, 1.10, -1.14), (-0.54, 1.46, z1), "canvas", "canvas", 0.02)
    p.box((-0.74, 1.24, -1.147), (-0.70, 1.32, -1.14), "bright", "bright")
    # The doorway, right up to the ramp when it is shut
    z = -3.122
    for side in (1, -1):
        q = side * 0.80
        a, b = span(side, 0.80, 0.82)
        quad(p, [(q, 0.58, z), (q, 0.58, z0), (q, 1.93, z0), (q, 1.93, z)], "pale", (-side, 0, 0))
        quad(p, [(a, 0.58, z0), (b, 0.58, z0), (b, 1.93, z0), (a, 1.93, z0)], "rubber", (0, 0, 1))
    quad(p, [(-0.80, 1.93, z), (0.80, 1.93, z), (0.80, 1.93, z0), (-0.80, 1.93, z0)], "pale", (0, -1, 0))
    quad(p, [(-0.80, 0.58, z), (0.80, 0.58, z), (0.80, 0.58, z0), (-0.80, 0.58, z0)], "floor", (0, 1, 0))
    for x0, x1 in bays(-0.64, 0.64, 4):
        quad(p, [(x0, 0.584, z0), (x1, 0.584, z0), (x1, 0.584, z0 + 0.06), (x0, 0.584, z0 + 0.06)], "hazard", (0, 1, 0))
    for z in (-1.72, -2.40):
        lamp(p, (0.0, 2.018, z), "-y")


def folding_seat(p: Part, side: int, z: float) -> None:
    """One of the soldiers' places: a tube frame with a cushion, a back against the wall, and a belt."""
    a, b = span(side, 0.63, 0.99)
    p.box((a, 0.765, z - 0.27), (b, 0.785, z + 0.27), "chassis", "chassis")
    p.box((a, 0.785, z - 0.26), (b, 0.865, z + 0.26), "seat", "seat", 0.02)
    for dz in (-0.25, 0.25):
        cable(p, [(side * 0.65, 0.58, z + dz), (side * 0.65, 0.77, z + dz)], 0.014, "chassis", 6)
        cable(p, [(side * 0.99, 0.78, z + dz), (side * 1.12, 1.0, z + dz * 0.96), (side * 1.23, 1.18, z + dz * 0.92), (side * 1.245, 1.50, z + dz * 0.92)], 0.014, "chassis", 6)
    a, b = span(side, 1.15, 1.225)
    p.box((a, 1.15, z - 0.215), (b, 1.50, z + 0.215), "seat", "seat", 0.02)
    for dz in (-0.11, 0.11):  # over both shoulders
        x = side * 1.146
        quad(p, [(x, 1.16, z + dz - 0.018), (x, 1.16, z + dz + 0.018), (x, 1.49, z + dz + 0.018), (x, 1.49, z + dz - 0.018)], "cable", (-side, 0, 0))
    a, b = span(side, 0.80, 0.84)
    p.box((a, 0.866, z - 0.03), (b, 0.876, z + 0.03), "bright", "bright")
    quad(p, [(side * 0.805, 0.868, z - 0.25), (side * 0.835, 0.868, z - 0.25), (side * 0.835, 0.868, z + 0.25), (side * 0.805, 0.868, z + 0.25)], "cable", (0, 1, 0))


def shutters(s: Sheet) -> list[Part]:
    """Steel plates that slide down over the holes, one part for each window of BRADLEY."""
    plates = {"driver": [((a, DRIVER_SEES[0], 1.67), (b, DRIVER_SEES[1], 1.69)) for a, b in DRIVERS]}
    for name, (a, b), x in (("gunner", GUNNERS, LEFT - 0.02), ("commander", COMMANDERS, RIGHT + 0.005)):
        plates[name] = [((a, LOOK[0], 0.42), (b, LOOK[1], 0.44)), ((x, LOOK[0], ASIDE[0]), (x + 0.015, LOOK[1], ASIDE[1]))]
    for i in range(6):
        a, b = span(1 if i % 2 == 0 else -1, 1.255, 1.275)
        z = TROOPS[i // 2]
        plates[f"troop_{i + 1}"] = [((a, TROOP_SEES[0], z - TROOP_WIDE), (b, TROOP_SEES[1], z + TROOP_WIDE))]
    parts = []
    for name, boxes in plates.items():
        p = Part(f"bradley_shutter_{name}", s)
        for lo, hi in boxes:
            p.box(lo, hi, "chassis", "chassis")
        parts.append(p)
    return parts


def blocks() -> dict:
    """The small windows as they look from outside: for each, its four corners and which way it faces."""
    out = {}
    for i in range(6):
        side, z = 1 if i % 2 == 0 else -1, TROOPS[i // 2]
        lean = Matrix.Translation((side * 1.585, 1.50, 0)) @ Matrix.Rotation(math.radians(19.2 * side), 4, "Z")
        out[f"troop_{i + 1}"] = [lean @ Vector((side * 0.066, y, z + dz)) for y, dz in ((0.11, -0.18), (0.11, 0.18), (0.33, 0.18), (0.33, -0.18))], (side, 0.3, 0)
    cx, base, cz = TURRET

    def share(y):
        return (y - base - 0.06) / (2.80 - base - 0.06)

    def ahead(x, y):
        return Vector((x, y, cz + LOWER[0][1] + (UPPER[0][1] - LOWER[0][1]) * share(y) + 0.014))

    def aside(z, y):
        return Vector((cx - 1.02 + (1.02 - 0.86) * share(y) - 0.014, y, z))

    for name, x0, x1 in (("gunner", 0.05, 0.30), ("commander", -0.80, -0.55)):
        out[name] = [ahead(x0, 2.40), ahead(x1, 2.40), ahead(x1, 2.56), ahead(x0, 2.56)], (0, 0.4, 1)
    out["commander_side"] = [aside(-0.14, 2.40), aside(0.20, 2.40), aside(0.20, 2.56), aside(-0.14, 2.56)], (-1, 0.2, 0)
    return out


def block(p: Part, name: str) -> None:
    """What is behind the glass of one: a black rim, and the dark inside."""
    corners, out = blocks()[name]
    middle = sum(corners, Vector()) / 4
    away = Vector(out).normalized()
    quad(p, [middle + (c - middle) * 1.22 - away * 0.007 for c in corners], "rubber", out)
    quad(p, [c - away * 0.003 for c in corners], "glass", out)


def glass() -> list[Part]:
    """A pane behind each shutter. Which corner comes first does not matter: they are drawn from both sides."""
    def facing(x0, x1, y0, y1, z):
        return [(x0, y0, z), (x1, y0, z), (x1, y1, z), (x0, y1, z)]

    def beside(x, y0, y1, z0, z1):
        return [(x, y0, z0), (x, y0, z1), (x, y1, z1), (x, y1, z0)]

    panes = {"driver": facing(DRIVERS[0][0], DRIVERS[-1][1], *DRIVER_SEES, 1.695),
             "gunner": facing(*GUNNERS, *LOOK, 0.445), "gunner_side": beside(LEFT - 0.004, *LOOK, *ASIDE),
             "commander": facing(*COMMANDERS, *LOOK, 0.445), "commander_side": beside(RIGHT + 0.004, *LOOK, *ASIDE)}
    for i in range(6):
        z = TROOPS[i // 2]
        panes[f"troop_{i + 1}"] = beside(1.277 if i % 2 == 0 else -1.277, *TROOP_SEES, z - TROOP_WIDE, z + TROOP_WIDE)
    parts = window_panes("bradley", {f"glass_{name}": [Vector(c) for c in corners] for name, corners in panes.items()})
    outside_too = blocks()
    for p in parts:
        name = p.name.removeprefix("bradley_glass_")
        if name in outside_too:
            quad(p, outside_too[name][0], "glass", outside_too[name][1])
    return parts


# --- The turret ---------------------------------------------------------------------------------

LOWER = [(-0.62, 1.08), (0.62, 1.08), (1.02, 0.55), (1.02, -0.75), (0.60, -1.08), (-0.60, -1.08), (-1.02, -0.75), (-1.02, 0.55)]
UPPER = [(-0.50, 0.72), (0.50, 0.72), (0.86, 0.42), (0.86, -0.72), (0.50, -0.98), (-0.50, -0.98), (-0.86, -0.72), (-0.86, 0.42)]


def turret_parts(s: Sheet, burnt: bool = False) -> list[Part]:
    """The turret, which turns; the gun's mount, which tips in it; and the barrel, which also kicks back."""
    end = "_wreck" if burnt else ""
    p, mount, barrel = (Part(f"bradley_{name}{end}", s) for name in ("turret", "mount", "barrel"))
    turret(p, Hide(p, LIVERY), burnt)
    gun(mount, barrel, Hide(mount, LIVERY))
    if burnt:
        for part in (p, mount, barrel):
            buckle(part, 25, lambda v: None)
    x, y, z = TURRET
    return [around(p, x, y, z), around(mount, x, y + GUN_Y, z + GUN_Z), around(barrel, x, y + GUN_Y, z + GUN_Z)]


def turret_at(parts, turn: float = 0.0, up: float = 0.0):
    ring = Matrix.Translation(TURRET) @ Matrix.Rotation(math.radians(turn), 4, "Y")
    tipped = ring @ Matrix.Translation((0, GUN_Y, GUN_Z)) @ Matrix.Rotation(math.radians(-up), 4, "X")
    return zip(parts, (ring, tipped, tipped))


def turret(p: Part, hide: Hide, burnt: bool) -> None:
    cx, base, cz = TURRET
    lo, hi = base + 0.06, 2.80
    p.lathe([("chassis", [(1.04, 0.0), (1.04, 0.06)])], frame((cx, base, cz), "y"), 24)

    def at(q, y):
        return cx + q[0], y, cz + q[1]

    n = len(LOWER)
    for i in range(n):
        a, b, c, d = LOWER[i], LOWER[(i + 1) % n], UPPER[(i + 1) % n], UPPER[i]
        out = ((a[0] + b[0]) / 2, 0.25, (a[1] + b[1]) / 2)
        hide.quad([at(a, lo), at(b, lo), at(c, hi), at(d, hi)], out)
    for i in range(1, n - 1, 2):
        ring = [UPPER[0], UPPER[i], UPPER[i + 1]] + ([UPPER[i + 2]] if i + 2 < n else [])
        hide.quad([at(q, hi) for q in ring], (0, 1, 0))
        ring = [LOWER[0], LOWER[i], LOWER[i + 1]] + ([LOWER[i + 2]] if i + 2 < n else [])
        hide.quad([at(q, lo) for q in ring], (0, -1, 0))
    # Two hatches, the commander's sight, the gunner's sight in its armoured box
    for x in (GUNNER[0], COMMANDER[0]):
        p.lathe([("edge", [(0.27, 0), (0.27, 0.05), (0.22, 0.09), (0.0, 0.10)])], frame((x, hi, -0.22), "y"), 12)
        for k in range(5):
            turn = Matrix.Translation((x, hi, -0.22)) @ Matrix.Rotation(math.radians(-80 + k * 40), 4, "Y")
            p.box((-0.07, 0.0, 0.29), (0.07, 0.09, 0.37), "edge", at=turn)
            p.face([(-0.055, 0.02, 0.372), (0.055, 0.02, 0.372), (0.055, 0.08, 0.372), (-0.055, 0.08, 0.372)],
                   [(0, 1), (1, 1), (1, 0), (0, 0)], "glass", turn)
    hide.box((0.06, hi - 0.10, 0.18), (0.50, hi + 0.20, 0.62), "-y")
    p.face([(0.12, hi - 0.02, 0.622), (0.44, hi - 0.02, 0.622), (0.44, hi + 0.15, 0.622), (0.12, hi + 0.15, 0.622)],
           [(0, 1), (1, 1), (1, 0), (0, 0)], "glass", FLAT)
    for name in ("gunner", "commander", "commander_side"):
        block(p, name)
    # What the missile launcher hangs from
    p.box((0.60, 2.36, -0.24), (0.785, 2.56, 0.14), "chassis")
    if burnt:
        tow_box(p)
    # Smoke grenade tubes on both cheeks
    for side in (1, -1):
        for i in range(2):
            for j in range(2):
                way = Matrix.Translation((cx + side * (0.66 + 0.11 * i), 2.15 + 0.11 * j, cz + 0.98 - 0.12 * i)) @ Matrix.Rotation(
                    math.radians(side * (24 + 16 * i)), 4, "Y") @ Matrix.Rotation(math.radians(62), 4, "X")
                p.lathe([("edge", [(0.045, 0.0), (0.045, 0.20)]), ("dark", [(0.036, 0.20), (0.036, 0.12), (0.0, 0.12)])], way, 8)
    # Bustle rack with the crew's kit, aerials
    for y in (2.22, 2.44, 2.66):
        p.box((cx - 0.72, y, cz - 1.36), (cx + 0.72, y + 0.02, cz - 1.34), "edge")
        for x in (cx - 0.72, cx + 0.70):
            p.box((x, y, cz - 1.36), (x + 0.02, y + 0.02, cz - 0.86), "edge")
    p.box((cx - 0.72, 2.20, cz - 1.36), (cx + 0.72, 2.22, cz - 0.94), "edge")
    if not burnt:
        for x, w, h, what in ((-0.64, 0.42, 0.30, "canvas"), (-0.18, 0.36, 0.38, "can"), (0.22, 0.42, 0.28, "canvas")):
            p.box((cx + x, 2.22, cz - 1.32), (cx + x + w, 2.22 + h, cz - 1.04), what, what, 0.03)
    for x in (cx - 0.70, cx + 0.62):
        p.lathe([("rubber", [(0.04, 0), (0.03, 0.10), (0.009, 0.14), (0.006, 1.5), (0.0, 1.51)])],
                frame((x, hi, cz - 0.70), "y"), 6)
    if burnt:
        inside_turret(p)


def tow_box(p: Part) -> None:
    """The missile launcher, folded against the turret's left side with one tube above the other."""
    p.box((0.80, 2.18, -0.66), (1.18, 2.66, 0.56), "plain", "plain", 0.03)
    for z in (-0.46, 0.36):  # bands round it
        p.box((0.79, 2.17, z), (1.19, 2.67, z + 0.05), "edge")
    p.lathe([("chassis", [(0.0, -0.52), (0.035, -0.52), (0.035, 0.42), (0.0, 0.42)])], frame((0.80, 2.66, 0), "z"), 8)
    for y in TUBES:
        for z, way in ((0.56, "z"), (-0.66, "-z")):
            at = frame((0.99, y, z), way)
            p.lathe([("edge", [(0.112, 0.0), (0.112, 0.06), (0.090, 0.06)]), ("dark", [(0.090, 0.06), (0.090, -0.02)])], at, 14)
            p.disc("dark", 0.090, 0.004, at, 14)


def tow_parts(s: Sheet) -> list[Part]:
    """The launcher, about its hinge; the ends of a missile's container, about the middle of a tube; and the missile, about its own."""
    box = Part("bradley_tow", s)
    tow_box(box)
    around(box, *TOW_HINGE)
    ends = Part("bradley_tow_round", s)
    for z, way in ((0.56, "z"), (-0.66, "-z")):
        ends.lathe([("can", [(0.088, 0.03), (0.080, 0.045), (0.0, 0.050)]), ("band", [(0.030, 0.052), (0.0, 0.054)])],
                   frame((0, 0, z - TOW_HINGE[2]), way), 14)
    m = Part("tow_missile", s)
    along = frame((0, 0, 0), "z")
    m.lathe([("bright", [(0.0, 0.94), (0.020, 0.93), (0.020, 0.66)]), ("can", [(0.020, 0.66), (0.055, 0.62), (0.075, 0.52), (0.075, 0.44)]),
             ("band", [(0.075, 0.44), (0.075, 0.39)]), ("can", [(0.075, 0.39), (0.075, -0.52)]),
             ("chassis", [(0.075, -0.52), (0.060, -0.58), (0.0, -0.58)])], along, 12)
    for k in range(4):
        turn = Matrix.Rotation(math.radians(45 + 90 * k), 4, "Z")
        m.box((0.06, -0.006, -0.10), (0.23, 0.006, 0.06), "edge", at=turn)  # wings
        m.box((0.06, -0.006, -0.55), (0.21, 0.006, -0.43), "edge", at=turn)  # tail
    for x in (1, -1):  # the motor blows out on both sides
        m.lathe([("dark", [(0.030, 0.0), (0.024, 0.02), (0.0, 0.005)])], frame((x * 0.068, 0, 0.16), "x" if x > 0 else "-x"), 8)
    m.disc("glow", 0.034, 0.004, frame((0, 0, -0.58), "-z"), 10)
    return [box, ends, m]


def tow_at(turn: float, up: float, out: float) -> tuple[Matrix, list[Matrix]]:
    """Where the launcher is, and each of its tubes. ``out`` runs from 0, folded, to 1."""
    x, y, z = (a - b for a, b in zip(TOW_HINGE, TURRET))
    px, py = 0.24, 0.19
    ring = Matrix.Translation(TURRET) @ Matrix.Rotation(math.radians(turn), 4, "Y")
    tipped = Matrix.Translation((x + px, y + py, z)) @ Matrix.Rotation(math.radians(-min(up, 30) * out), 4, "X") @ Matrix.Translation(
        (-px, -py, 0))
    at = ring @ tipped @ Matrix.Rotation(math.radians(90 * out), 4, "Z")
    return at, [at @ Matrix.Translation((0.99 - TOW_HINGE[0], tube - TOW_HINGE[1], 0)) for tube in TUBES]


def gun(mount: Part, barrel: Part, hide: Hide) -> None:
    """The 25 mm cannon and, beside it, the machine gun."""
    cx, base, cz = TURRET
    y = base + GUN_Y
    hide.box((cx - 0.26, y - 0.18, cz + GUN_Z), (cx + 0.26, y + 0.20, 1.10), "-z")
    mount.lathe([("edge", [(0.115, 1.10), (0.10, 1.28), (0.062, 1.30)]), ("dark", [(0.062, 1.30), (0.052, 1.29)])],
                frame((cx, y, 0), "z"), 12)
    mount.lathe([("edge", [(0.045, 1.08), (0.045, 1.14), (0.018, 1.15)]), ("chassis", [(0.018, 1.15), (0.018, 1.28), (0.026, 1.28), (0.026, 1.38), (0.014, 1.38)]),
                 ("dark", [(0.014, 1.38), (0.0, 1.36)])],
                frame((cx - 0.17, y - 0.04, 0), "z"), 8)
    # The breech, inside between the crew
    mount.box((cx - 0.065, y - 0.17, 0.06), (cx + 0.065, y + 0.02, 0.58), "chassis", "chassis", 0.012)
    mount.box((cx - 0.045, y + 0.02, 0.14), (cx + 0.045, y + 0.045, 0.50), "edge", "edge")
    mount.lathe([("edge", [(0.0, -0.14), (0.034, -0.14), (0.052, -0.12), (0.052, 0.06)]), ("bright", [(0.060, 0.02), (0.060, 0.05), (0.052, 0.05)])], frame((cx, y - 0.075, 0), "z"), 12)
    mount.lathe([("bright", [(0.0, -0.20), (0.018, -0.20), (0.018, -0.14)])], frame((cx, y - 0.075, 0), "z"), 8)
    # Where the belts go in on both sides, the cover above them, and the lever that draws it back
    for side in (1, -1):
        a, b = span(side, 0.065, 0.10)
        mount.box((cx + a, y - 0.15, 0.26), (cx + b, y - 0.03, 0.46), "can", "edge")
        a, b = span(side, 0.10, 0.104)
        for z in (0.29, 0.41):
            mount.box((cx + a, y - 0.10, z), (cx + b, y - 0.08, z + 0.02), "bright")
    mount.box((cx + 0.065, y - 0.02, 0.10), (cx + 0.12, y, 0.12), "bright", "bright")
    mount.box((cx - 0.02, y + 0.045, 0.18), (cx + 0.02, y + 0.06, 0.24), "rubber")
    barrel.lathe([("chassis", [(0.055, 1.12), (0.055, 1.30), (0.050, 1.9), (0.040, 2.0), (0.036, 2.72)]),
                  ("edge", [(0.036, 2.72), (0.050, 2.72), (0.050, 2.96), (0.030, 2.96)]),
                  ("dark", [(0.022, 2.96), (0.022, 2.85), (0.0, 2.85)])], frame((cx, y, 0), "z"), 12)


def inside_turret(p: Part) -> None:
    """What is left of it in a wreck."""
    room(p, (RIGHT, FLOOR, BEHIND), (LEFT, TOP, AHEAD), skip="+z -x +x")
    wall(p, "z", AHEAD, (RIGHT, LEFT), (FLOOR, TOP), [(COMMANDERS, LOOK), (GUNNERS, LOOK)], -1, "pale")
    wall(p, "x", RIGHT, (BEHIND, AHEAD), (FLOOR, TOP), [(ASIDE, LOOK)], 1, "pale")
    wall(p, "x", LEFT, (BEHIND, AHEAD), (FLOOR, TOP), [(ASIDE, LOOK)], -1, "pale")
    p.box((-0.36, 1.92, 0.08), (-0.14, 2.10, 0.45), "edge", "edge")
    for x in (GUNNER[0], COMMANDER[0]):
        p.box((x - 0.20, 2.02, 0.36), (x + 0.20, 2.29, 0.45), "edge", "edge")
        seat(p, (x, GUNNER[1], GUNNER[2]), True)
        p.box((x - 0.05, FLOOR, -0.15), (x + 0.05, 1.28, -0.05), "chassis")


def crew_basket(p: Part, panels: list[dict]) -> None:
    """The room that turns with the turret, with the gunner and the commander on either side of the gun."""
    middle = TURRET[0]
    # Down in the hull and up in the turret it has the same six walls
    for low, high, region in ((FLOOR, 1.50, "lining"), (1.50, DECK, "lining"), (DECK, TOP, "white")):
        for (ax, az), (bx, bz) in zip(BASKET, BASKET[1:] + BASKET[:1]):
            if low == DECK and (az == bz == AHEAD or ax == bx):
                continue  # these have openings
            parts = 2 if abs(ax - bx) > 1 else 1
            for t0, t1 in bays(0, 1, parts):
                a, b = (ax + (bx - ax) * t0, az + (bz - az) * t0), (ax + (bx - ax) * t1, az + (bz - az) * t1)
                quad(p, [(a[0], low, a[1]), (b[0], low, b[1]), (b[0], high, b[1]), (a[0], high, a[1])], region, (2 * middle - a[0] - b[0], 0, -a[1] - b[1]))
    wall(p, "z", AHEAD, (RIGHT, middle), (DECK, TOP), [(COMMANDERS, LOOK)], -1, "pale")
    wall(p, "z", AHEAD, (middle, LEFT), (DECK, TOP), [(GUNNERS, LOOK)], -1, "pale")
    for x, inward in ((RIGHT, 1), (LEFT, -1)):
        wall(p, "x", x, (-0.51, AHEAD), (DECK, TOP), [(ASIDE, LOOK)], inward, "white")
        periscope(p, "x", x, ASIDE, LOOK, inward)
    periscope(p, "z", AHEAD, GUNNERS, LOOK, -1)
    periscope(p, "z", AHEAD, COMMANDERS, LOOK, -1)
    for y, region, out in ((FLOOR, "floor", 1), (TOP, "white", -1)):
        for x0, x1 in bays(RIGHT, LEFT, 2):
            quad(p, [(x0, y, -0.51), (x1, y, -0.51), (x1, y, AHEAD), (x0, y, AHEAD)], region, (0, out, 0))
        quad(p, [(RIGHT, y, -0.51), (LEFT, y, -0.51), (0.38, y, BEHIND), (-0.88, y, BEHIND)], region, (0, out, 0))
    # The ring that it turns on, with its bolts
    for lo, hi in (((RIGHT, AHEAD - 0.03), (LEFT, AHEAD)), ((RIGHT, -0.51), (RIGHT + 0.03, AHEAD)), ((LEFT - 0.03, -0.51), (LEFT, AHEAD)), ((-0.88, BEHIND), (0.38, BEHIND + 0.03))):
        p.box((lo[0], DECK - 0.03, lo[1]), (hi[0], DECK + 0.03, hi[1]), "edge", "edge")
    for i in range(6):
        for x, way in ((RIGHT + 0.03, "x"), (LEFT - 0.03, "-x")):
            p.lathe([("bright", [(0.012, 0.0), (0.012, 0.009), (0.0, 0.011)])], frame((x, DECK, -0.44 + i * 0.16), way), 6)
        p.lathe([("bright", [(0.012, 0.0), (0.012, 0.009), (0.0, 0.011)])], frame((-0.80 + i * 0.22, DECK, BEHIND + 0.03), "z"), 6)
    for panel in panels:
        if panel["place"] == "turret":
            panel_mesh(p, panel)
    for x in (GUNNER[0], COMMANDER[0]):
        # What holds the panel and the grips, a rest for the feet, the seat and the hatch above it
        p.box((x - 0.20, 1.80, 0.38), (x + 0.20, 2.04, AHEAD), "edge", "edge")
        p.box((x - 0.14, 1.80, 0.19), (x + 0.14, 1.835, 0.39), "chassis", "chassis")
        p.lathe([("chassis", [(0.022, 0.0), (0.018, 0.12)])], frame((x, 1.835, 0.25), "y"), 8)
        cable(p, [(x - 0.19, 1.05, 0.40), (x - 0.19, 1.10, 0.34), (x + 0.19, 1.10, 0.34), (x + 0.19, 1.05, 0.40)], 0.014, "chassis", 6)
        seat(p, (x, GUNNER[1], GUNNER[2]), False)
        p.lathe([("chassis", [(0.045, 0.0), (0.040, GUNNER[1] - FLOOR - 0.15)])], frame((x, FLOOR, GUNNER[2]), "y"), 8)
        p.lathe([("can", [(0.225, 0.0), (0.225, 0.014), (0.0, 0.014)])], frame((x, TOP, -0.24), "-y"), 16)
        handle(p, (x - 0.09, TOP - 0.014, -0.32), (x + 0.09, TOP - 0.014, -0.32), (0, -0.04, 0), "bright")
    # Eyepieces of the sight for both of them, above the periscopes, as the sight's own box is on the roof
    for x in (GUNNER[0], COMMANDER[0]):
        p.box((x - 0.12, 2.635, 0.30), (x + 0.12, TOP, AHEAD), "can", "edge", 0.015)
        for side in (1, -1):
            p.lathe([("chassis", [(0.026, 0.0), (0.026, 0.035)]), ("cushion", [(0.026, 0.035), (0.036, 0.055), (0.024, 0.06)]), ("dark", [(0.024, 0.06), (0.0, 0.035)])],
                    frame((x + side * 0.042, 2.685, 0.30), "-z"), 12)
    # Between them: guards beside the breech, the boxes that feed it, and the chute up from them
    for x0, x1 in ((-0.115, -0.100), (-0.400, -0.385)):
        for y in (2.09, 2.27):
            p.box((x0, y, -0.24), (x1, y + 0.022, 0.34), "edge", "edge")
        for z in (-0.24, 0.04, 0.32):
            p.box((x0, 1.50, z), (x1, 2.29, z + 0.022), "edge", "edge")
    for low in (FLOOR + 0.02, 1.27):
        p.box((-0.39, low, -0.18), (-0.11, low + 0.24, 0.40), "can", "edge")
        for x, way in ((-0.108, 1), (-0.392, -1)):
            handle(p, (x, low + 0.17, 0.02), (x, low + 0.17, 0.18), (way * 0.025, 0, 0), "bright")
    note(p, 0, (-0.25, 1.40, -0.182), (-1, 0, 0), (0, 1, 0), 0.20)
    cable(p, [(-0.25, 1.50, 0.30), (-0.25, 1.70, 0.38), (-0.25, 1.95, 0.40), (-0.25, 2.24, 0.42)], 0.045, "hose", 8)
    # The gunner's side: the turret's fuses, and the handwheel for when the power fails
    plate(p, "fuses", (2.09, -0.36), (2.35, 0.05), "-x", (LEFT, LEFT - 0.05))
    p.box((0.36, 1.80, 0.38), (0.48, 1.92, AHEAD), "edge", "edge")
    handwheel(p, frame((0.42, 1.86, 0.38), "-z"), 0.065)
    cable(p, [(LEFT - 0.03, 2.10, -0.10), (LEFT - 0.03, 1.98, 0.04), (LEFT - 0.05, 1.90, 0.20), (0.36, 1.96, 0.36), (0.30, 2.02, 0.40)], 0.010)
    # The commander's: a radio on the wall, its wires, and a bag on the back wall
    plate(p, "radio", (1.97, -0.40), (2.35, 0.03), "x", (RIGHT, RIGHT + 0.12))
    for y in (2.08, 2.25):
        handle(p, (RIGHT + 0.122, y - 0.03, -0.37), (RIGHT + 0.122, y + 0.03, -0.37), (0.03, 0, 0), "bright")
    cable(p, [(RIGHT + 0.06, 2.35, -0.30), (RIGHT + 0.04, 2.48, -0.32), (RIGHT + 0.03, 2.66, -0.32), (RIGHT + 0.03, 2.73, -0.20)], 0.010)
    for i, region in enumerate(("cable", "wire", "hose")):
        cable(p, [(-0.80, 2.73 - i * 0.026, BEHIND + 0.016), (-0.25, 2.73 - i * 0.026, BEHIND + 0.016), (0.32, 2.73 - i * 0.026, BEHIND + 0.016)], 0.010, region)
    p.box((-0.84, 2.16, BEHIND), (-0.48, 2.50, BEHIND + 0.10), "canvas", "canvas", 0.02)
    p.box((-0.68, 2.30, BEHIND + 0.10), (-0.64, 2.37, BEHIND + 0.107), "bright", "bright")
    p.box((0.02, 2.18, BEHIND), (0.32, 2.48, BEHIND + 0.09), "can", "edge", 0.01)
    handle(p, (0.10, 2.48, BEHIND + 0.05), (0.24, 2.48, BEHIND + 0.05), (0, 0.035, 0), "bright")
    extinguisher(p, (-0.25, DECK + 0.03, BEHIND + 0.06), 0.28)
    lamp(p, (-0.25, TOP - 0.002, -0.36), "-y")


def insides() -> tuple[Sheet, list[Part]]:
    """The driver's place and the back, and the inside of the turret about its ring."""
    panels, _ = read_layout("bradley")
    s = inside_sheet(83, panels, notes=NOTES)
    below, above = Part("bradley_inside", s), Part("bradley_turret_inside", s)
    drivers_cabin(below, panels)
    soldiers_cabin(below, panels)
    crew_basket(above, panels)
    return s, [below, around(above, *TURRET)]


# --- Running gear -------------------------------------------------------------------------------

def loop():
    return track_loop((SPROCKET, *ROLLERS, IDLER), WHEELS, WHEEL, SHOE, LINKS)


def running_gear(s: Sheet) -> dict[str, Part]:
    return {"wheel": turned(s, "bradley_wheel", WHEEL, "wheel"), "front": sprocket(s, "bradley_roller_front", 0.25),
            "rear": turned(s, "bradley_roller_rear", IDLER[2], "hub", 0.18), "link": link(s, "bradley_link", SHOE)}


def wheels_at(gear: dict[str, Part]):
    for side in (1, -1):
        turn = Matrix.Identity(4) if side > 0 else Matrix.Rotation(math.pi, 4, "Y")
        for part, z, y in [("wheel", z, WHEEL + SHOE) for z in WHEELS] + [("front", *SPROCKET[:2]), ("rear", *IDLER[:2])]:
            yield gear[part], Matrix.Translation((side * TRACK, y, z)) @ turn


def ramp_at(opened: float) -> Matrix:
    return Matrix.Translation(HINGE) @ Matrix.Rotation(math.radians(-opened), 4, "X")


def wreck(s: Sheet) -> Part:
    """What a fire leaves of the hull, in one piece, with the left track run off and the ramp hanging."""
    p = hull(s, "bradley_wreck", burnt=True)

    def sag(v: Vector) -> None:
        if v.y > 2.0:
            v.y -= 0.05 + 0.03 * math.sin(v.x * 4 + v.z * 2)
            v.x += 0.04 * (v.y - 2.0)
    buckle(p, 25, sag)
    add(p, ramp(s), ramp_at(100))
    gear = running_gear(s)
    for part, at in wheels_at(gear):
        add(p, part, at)
    for at in loop():
        add(p, gear["link"], Matrix.Translation((-TRACK, 0, 0)) @ at)
    for i in range(26):  # lying where it came off
        add(p, gear["link"], Matrix.Translation((TRACK + 0.42 + 0.10 * math.sin(i * 0.4), SHOE / 2, 1.7 - i * 0.146)) @ Matrix.Rotation(
            0.24 * math.cos(i * 0.4), 4, "Y"))
    return p


def save_pictures() -> None:
    """The smoke grenade: a grey-green can with a white band, a primer below and a rounded cap."""
    rows = ["................", "................", "......3443......", ".....344443.....", "....34444443....", "....35666753....",
            "....35666753....", "....34444443....", "....34454443....", "....34454443....", "....34454443....", "....34454443....",
            "....23333332....", ".....111111.....", "......1221......", "................"]
    colours = {"1": "3a3c3b", "2": "2b2f26", "3": "3f4833", "4": "5f6b4b", "5": "7d8a66", "6": "d9dcd6", "7": "b3b8ae"}
    icon("smoke_grenade", rows, colours)
    # Three shells of the belt standing in their box. Black tips go through armour, yellow ones burst
    rows = ["................", "...a....a....a..", "...a....a....a..", "..bab..bab..bab.", "..bbc..bbc..bbc.", "..bbc..bbc..bbc.",
            "..ddd..ddd..ddd.", "..efg..efg..efg.", "..efg..efg..efg.", ".11111111111111.", ".12222222222223.", ".12444442222223.",
            ".12222222222223.", ".12222222222223.", ".13333333333333.", "................"]
    brass = {"d": "7a5a22", "e": "e0b45a", "f": "c2933c", "g": "8f6a28", "1": "6b7550", "2": "59633f", "3": "3b442b"}
    icon("armour_piercing_shells", rows, brass | {"a": "8d9296", "b": "33373a", "c": "1f2224", "4": "33373a"})
    icon("explosive_shells", rows, brass | {"a": "6d7276", "b": "e3c22e", "c": "a88c1a", "4": "e3c22e"})
    # A tin of belted bullets, with the end of the belt hanging out
    rows = ["................", "................", "......1111......", ".....1....1.....", "..111111111111..", "..122222222223..",
            "..122222222223..", "..1aaaaaaaaa23..", "..1bcbcbcbcb23..", "..1bcbcbcbcb23..", "..1dcdcdcdcd23..", "..122222222223..",
            "..122222222223..", "..133333333333..", "................", "................"]
    icon("machine_gun_belt", rows, {"1": "6b7550", "2": "59633f", "3": "3b442b", "a": "b06a3c", "b": "e0b45a", "c": "4a4a44", "d": "a87a30"})
    # A missile on its way up to the right, wings out, with a yellow band round the warhead
    rows = ["..............ab", ".............aab", "............ab..", "..........24b...", ".........2443...", "........yy43....",
            ".......2yy3.....", "...55.24443.....", "....5524435.....", ".....24443555...", "....24443..5....", "..52444355......",
            "..5544355.......", "...553.5........", "...f55..........", "..f............."]
    icon("tow_missile", rows, {"a": "b9bdbb", "b": "7e8380", "2": "76825c", "4": "59633f", "3": "3b442b", "y": "d9b23a", "5": "353b2a", "f": "f3ecd0"})
    # The dark round the gunner's sight
    size = 512
    across = (np.arange(size) + 0.5) / size * 2 - 1
    out = np.hypot(across[None, :], across[:, None])
    dark = np.zeros((size, size, 4), np.float32)
    dark[..., 3] = np.clip((out - 0.955) / 0.03, 0, 1)
    write_png(ASSETS / "textures" / "gui" / "gunner_sight.png", size, size, dark.ravel())


def main() -> None:
    sheet = paint()
    burnt = burn(sheet)
    whole, door, steer, gear, wrecked = hull(sheet), ramp(sheet), yoke(sheet, "bradley_steering"), running_gear(sheet), wreck(burnt)
    top, scorched_top = turret_parts(sheet), turret_parts(burnt, True)
    tow = tow_parts(sheet)
    for part in [*tow, whole, door, steer, *gear.values(), wrecked, *top, *scorched_top, *shutters(sheet), *glass()]:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    lined, (below, above) = insides()
    for part in (below, above):
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    if "preview" in sys.argv:
        new_scene()
    save_pictures()
    image = sheet.save(ASSETS / "textures" / "entity" / "bradley.png")
    finishes("bradley", paint)
    scorched = burnt.save(ASSETS / "textures" / "entity" / "bradley_wreck.png")
    lining = lined.save(ASSETS / "textures" / "entity" / "bradley_inside.png")
    fitted, moving = export_moving()
    if "preview" not in sys.argv:
        return
    mat, soft, small = material(image), material(lining), material(fitted)
    panels, levers = read_layout("bradley")

    def bradley(at: Matrix, opened: float, turn: float = 0.0, up: float = 0.0, out: float = 0.0) -> None:
        place(whole, mat, at)
        for part, there in turret_at(top, turn, up):
            place(part, mat, at @ there)
        ring, tipped = [m for _, m in turret_at(top, turn, up)][:2]
        place(below, soft, at)
        place(above, soft, at @ ring)
        for part, there in place_moving(moving, panels, levers, tipped, ring @ Matrix.Translation(-Vector(TURRET))):
            place(part, small, at @ there)
        box, tubes = tow_at(turn, up, out)
        place(tow[0], mat, at @ box)
        for there in tubes[int(out):]:
            place(tow[1], mat, at @ there)
        place(door, mat, at @ ramp_at(opened))
        place(steer, mat, at @ Matrix.Translation(STEERING) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X"))
        for part, there in wheels_at(gear):
            place(part, mat, at @ there)
        belt = Part("belt", sheet)
        for there in loop():
            add(belt, gear["link"], there)
        for side in (1, -1):
            place(belt, mat, at @ Matrix.Translation((side * TRACK, 0, 0)))

    bradley(Matrix.Identity(4), 0)
    bradley(Matrix.Translation((9, 0, 0)), 108, 100, 50)
    bradley(Matrix.Translation((18, 0, 0)), 0, 0, 5, 1)
    place(tow[2], mat, Matrix.Translation((19.2, 3.4, 2.6)))
    ruined = material(scorched)
    place(wrecked, ruined, Matrix.Translation((-9, 0, 0)))
    for part, there in turret_at(scorched_top, 30, -8):
        place(part, ruined, Matrix.Translation((-9, -0.06, 0)) @ there)
    render("bradley", [
        ((5.4, 2.8, 7.0), (0, 1.3, 0), 38), ((-5.8, 3.4, -6.4), (0, 1.3, 0), 38), ((8.0, 1.2, 0.2), (0, 1.2, 0), 32),
        ((10.6, 2.2, -8.0), (9, 1.2, -2.4), 38), ((0.72, 1.80, 1.4), (0.72, 1.62, 2.4), 18),
        ((0.72, 1.80, 1.4), (0.72, 1.35, 1.98), 18), ((0.72, 1.80, 1.4), (0.17, 1.40, 1.35), 18), ((0.72, 1.80, 1.4), (1.30, 1.40, 1.30), 18),
        ((0.15, 2.48, 0.0), (0.15, 2.42, 1.0), 18), ((0.15, 2.48, 0.0), (0.15, 2.10, 0.40), 18), ((0.15, 2.48, 0.0), (0.50, 2.25, 0.20), 18),
        ((0.15, 2.48, 0.0), (-0.65, 2.10, 0.25), 18), ((0.15, 2.48, 0.0), (-0.20, 1.3, 0.2), 18), ((-0.65, 2.48, 0.0), (-0.65, 2.15, 0.45), 18),
        ((-0.65, 2.48, 0.0), (-1.0, 2.2, -0.12), 18), ((-0.65, 2.48, 0.0), (0.0, 2.2, -0.6), 18),
        ((0.74, 1.80, -2.05), (-1.2, 1.5, -2.0), 18), ((0.74, 1.80, -2.05), (1.28, 1.62, -2.05), 18), ((0.74, 1.80, -2.05), (0.0, 1.6, -0.98), 18),
        ((0.74, 1.80, -2.05), (0.9, 1.5, -3.1), 18), ((0.0, 1.7, -3.0), (0.0, 1.2, -1.0), 18),
        ((-3.4, 3.0, 6.6), (-9, 1.2, 0), 40), ((0.4, 5.4, 6.8), (0, 1.4, 0), 40), ((14.2, 3.6, 4.0), (9, 2.0, 0), 34), ((21.4, 4.0, 4.6), (18.6, 2.6, 0.6), 34),
        ((20.4, 3.9, 4.0), (19.2, 3.4, 2.6), 40), ((3.6, 3.4, 2.6), (0.8, 2.3, 0), 34), ((20.6, 3.9, -3.6), (18.4, 2.6, 0), 34)])


if __name__ == "__main__":
    main()
