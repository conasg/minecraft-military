"""
Builds the LARS-2 rocket launcher: the MAN lorry with its cab, the turntable with the gunner's seat, the two packs of
tubes, one rocket, one jack, wheels, windows and the wreck.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_lars.py [-- preview]

Faces +Z, +X is its left, origin on the ground below the middle. Everything here must match LARS in
core/vehicle/Vehicles.java. The turntable's mesh starts at its middle, and the packs' at their hinge.

What is inside the cab (lars_inside) and around the gunner (lars_turret_inside, which turns with the turntable) are meshes
of their own with their own, finer texture, and their panels come from core/src/main/resources/cockpits/lars.txt. The
wreck keeps a plainer cab.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from cockpit_kit import (cable, chair, export_moving, extinguisher, handle, headset, inside_sheet, lamp, note, on_panel,  # noqa: E402
                         panel_mesh, place_moving, read_layout)
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import (finishes, CANVAS, DARK_OLIVE, OLIVE, RUBBER, STEEL, Hide, Livery, buckle, burn, camouflage,  # noqa: E402
                         dashboard, rim, steering_wheel, wheel, window_panes)

TRACK, AXLES, TYRE = 1.05, (2.75, -1.35, -2.75), 0.62
SEAT_X, SEAT_Z = 0.58, 2.9
STEERING_HUB = (SEAT_X, 2.14, 3.58)
STEERING_TILT = 40.0
TURNTABLE = (0.0, 1.45, -2.05)
HINGE = (0.0, 0.72, -0.9)
PACK_X, TUBE_ACROSS, TUBE_DOWN, MOUTH, LENGTH = 0.81, 0.17, 0.165, 2.5, 3.2
ROWS = (5, 5, 5, 3)
JACK = (0.95, 0.75, -3.9)
DASH_Z = 3.74
FLAT = Matrix.Identity(4)

LIVERY = Livery((-4.3, 4.3), (0.5, 3.1), 1.35, {"side": (0, 0), "top": (0, 104), "front": (344, 0), "rear": (344, 104)})
Y = 212


def paint() -> Sheet:
    s = Sheet(5120, 512)
    s.region("plain", 0, Y, 64, 64, OLIVE, 0.03)
    s.region("chassis", 64, Y, 64, 32, STEEL, 0.05, 2).rows([8, 24], 0.75)
    floor = s.region("floor", 64, Y + 32, 64, 48, "4b4d49", 0.04)
    for y in range(3, 48, 6):
        for x in range(3 + (y // 6 % 2) * 4, 64, 8):
            floor.rect(x, y, 3, 1, "60625c")
    s.region("trim", 128, Y, 64, 48, "5b6150", 0.03).panel(3, 3, 58, 42, 0.95, 0.8)
    seat = s.region("seat", 192, Y, 64, 48, CANVAS, 0.05)
    seat.cols([10, 21, 32, 43, 54], 0.72).rows([2, 45], 0.75)
    dashboard(s, 256, Y)
    tread = s.region("tread", 256, Y + 32, 128, 24, RUBBER, 0.08)
    for x in range(0, 128, 8):
        tread.rect(x, 0, 3, 9, "121313").rect(x + 4, 13, 3, 11, "121313")
    s.region("tyre", 0, Y + 64, 48, 48, RUBBER, 0.05).radial([
        (1.0, "202122"), (0.93, "2b2c2d"), (0.70, "1a1b1b"), (0.62, OLIVE), (0.50, DARK_OLIVE), (0.36, OLIVE),
        (0.16, STEEL)]).dots([(24, 11), (24, 36), (11, 24), (36, 24), (15, 15), (32, 15), (15, 32), (32, 32)], 0.3)
    s.region("rim", 48, Y + 80, 40, 40, DARK_OLIVE, 0.05).radial([
        (1.0, "1b1c1c"), (0.92, OLIVE), (0.76, DARK_OLIVE), (0.55, OLIVE), (0.24, STEEL)]).dots(
        [(20, 8), (20, 31), (8, 20), (31, 20)], 0.3)
    s.region("lamp", 384, Y, 16, 16, "8b8d86", 0).radial([(1.0, "5a5c58"), (0.82, "e9e4c8"), (0.4, "fffbe8")])
    s.region("tail", 400, Y, 16, 16, "7e1d18", 0).rect(0, 10, 16, 6, "c9762c")
    s.region("rubber", 416, Y, 24, 24, "1b1c1c", 0.06)
    s.region("mirror", 440, Y, 16, 16, "8fa3ad", 0.05)
    s.region("edge", 456, Y, 48, 24, DARK_OLIVE, 0.03)
    s.region("can", 384, Y + 24, 32, 32, "4c5a3a", 0.03).panel(4, 4, 24, 24, 0.9)
    s.region("needle", 384, Y + 16, 8, 8, "ff7a2c", 0)
    s.region("bore", 416, Y + 24, 32, 16, "1a1a18", 0.05).cols(range(0, 32, 4), 0.8)
    s.region("dark", 448, Y + 24, 16, 16, "0b0b0a", 0)
    s.region("pipe", 464, Y + 24, 32, 32, "3b4030", 0.05).rows([0, 31], 0.6)
    # Rocket
    s.region("nose", 128, Y + 48, 32, 24, "7a6f4f", 0.04).rows([20], 0.65).rect(0, 14, 32, 3, "b99a34")
    s.region("nose_red", 384, Y + 64, 32, 24, "b8675a", 0.04).rows([20], 0.65).rect(0, 14, 32, 3, "b99a34")
    sand = s.region("nose_sand", 416, Y + 64, 32, 24, "a08c5c", 0.04).rows([20], 0.65)
    for x in range(1, 32, 8):
        for row in range(4):
            sand.rect(x + 3 - row, 12 + row, 1 + 2 * row, 1, "d9bd3c")
    s.region("nozzle", 160, Y + 48, 24, 24, "77756c", 0.03).radial(
        [(1.0, "4a473b"), (0.86, "77756c"), (0.62, "2a2723"), (0.4, "0e0d0c")])
    # The gunner's panel: a screen, with switches below
    panel = s.region("panel", 192, Y + 56, 64, 40, "2c2f2a", 0.04)
    panel.rect(3, 3, 58, 26, "0a120c").rect(4, 4, 56, 24, "0d1a11")
    for i, c in enumerate(("b23a2a", "c9a02c", "4f8a3c", "8b8d86", "8b8d86", "8b8d86")):
        panel.rect(6 + i * 9, 32, 4, 4, c)
    # The packs' tin casing, painted like the rest
    pattern = camouflage(np.random.default_rng(61))
    for name, y, down in (("pack_side", Y + 124, 40), ("pack_top", Y + 164, 40)):
        s.region(name, 0, y, 128, down, OLIVE)
        u, v = np.meshgrid(np.arange(128) // 2 * 2 / 40, np.arange(down) // 2 * 2 / 40)
        px = pattern(v, np.full(u.shape, 2.0 if name == "pack_top" else 1.0), u)
        grain = np.repeat(np.repeat(s.rng.uniform(0.95, 1.05, (down // 2, 64)), 2, 0), 2, 1)[..., None]
        s.px[y:y + down, 0:128] = np.clip(px * grain, 0, 1)
        for x in (0, 26, 58, 90, 126):
            s.px[y:y + down, x:x + 2] *= 0.68
    livery_details(s)
    return s


def livery_details(s: Sheet) -> None:
    LIVERY.paint(s, 43)
    spot, outline = LIVERY.spot, LIVERY.outline
    px = 1 / LIVERY.texels
    # Cab doors, handles, steps
    outline("side", 2.70, 1.46, 1.12, 1.34)
    spot("side", 2.78, 1.92, 0.18, 0.06, colour="1e1f1d")
    spot("side", 2.72, 2.02, 1.08, px, 0.6)
    for y in (1.60, 1.92, 2.62):
        spot("side", 3.76, y, 0.06, 0.08, colour="33372a")
    # Body behind the cab: two lockers and a grille for the engine
    outline("side", 0.62, 1.50, 0.62, 1.12)
    outline("side", 1.28, 1.50, 0.66, 0.50)
    for i in range(8):
        spot("side", 1.34, 2.10 + i * 0.065, 0.54, px, 0.35)
    for z in (0.94, 1.60):
        spot("side", z - 0.06, 1.98, 0.12, 0.05, colour="1e1f1d")
    # Skirt over the rear wheels
    for z in np.arange(-3.9, 0.4, 0.22):
        spot("side", z, 1.36, px, px, 0.5)
    # Roof: ribs, hatch
    for x in (-0.95, -0.6, 0.6, 0.95):
        spot("top", 2.10, x, 1.8, 2 * px, 0.72)
        spot("top", 2.10, x + 2 * px, 1.8, px, 1.2)
    outline("top", 0.62, -1.1, 0.70, 2.2, 0.6)
    outline("top", 1.40, 0.1, 0.60, 1.0, 0.6)
    # Rear deck: chequer plate seams
    for z in np.arange(-4.0, 0.4, 0.55):
        spot("top", z, -1.3, px, 2.6, 0.7)
    # Front: pressed ribs under the windscreen, a dark slot for air, unit marks
    for i in range(5):
        spot("front", -0.80, 1.62 + i * 0.07, 1.60, px, 0.5)
        spot("front", -0.80, 1.62 + i * 0.07 - px, 1.60, px, 1.2)
    outline("front", -1.12, 1.50, 2.24, 0.52, 0.7)
    spot("front", 0.86, 1.76, 0.16, 0.14, colour="d9dccb")
    spot("front", 0.90, 1.79, 0.08, 0.08, colour="2b2f22")
    for x in (-1.24, 1.12):
        spot("front", x, 1.28, 0.12, 0.08, colour="c8792a")
    outline("rear", -1.0, 0.95, 2.0, 0.36)


def body(s: Sheet, name: str = "lars", burnt: bool = False) -> Part:
    p = Part(name, s)
    hide = Hide(p, LIVERY)
    # Frame, cross members, axles, springs, gearbox, exhaust
    for x in (-0.50, 0.38):
        p.box((x, 0.80, -4.0), (x + 0.12, 1.06, 4.0), "chassis")
    for z in (-3.8, -2.05, -0.4, 1.0, 3.7):
        p.box((-0.40, 0.84, z), (0.40, 1.00, z + 0.12), "chassis")
    p.box((-0.30, 0.68, 0.4), (0.30, 1.10, 1.9), "chassis")
    p.lathe([("chassis", [(0.055, 0), (0.055, 3.0)])], frame((0, 0.80, -2.6), "z"), 8)
    for z in AXLES:
        p.box((-0.20, 0.50, z - 0.20), (0.20, 0.82, z + 0.20), "chassis")
        for side in (1, -1):
            x0, x1 = sorted((side * 0.18, side * 0.88))
            p.box((x0, 0.60, z - 0.07), (x1, 0.74, z + 0.07), "chassis")
            x0, x1 = sorted((side * 0.56, side * 0.68))
            p.box((x0, 0.76, z - 0.55), (x1, 0.84, z + 0.55), "rubber")
    p.lathe([("chassis", [(0.10, 0), (0.10, 0.9)]), ("rubber", [(0.05, 0.9), (0.05, 1.2), (0.035, 1.2), (0.035, 1.0)])],
            frame((-0.86, 0.78, 1.5), "-z"), 10)

    for side in (1, -1):
        def span(a: float, b: float) -> tuple[float, float]:
            return tuple(sorted((side * a, side * b)))

        # Cab side: below the window, cut back around the wheel; then the window frame
        a, b = span(1.17, 1.25)
        hide.box((a, 1.42, 2.05), (b, 2.08, 4.05))
        if burnt:
            x0, x1 = span(1.145, 1.17)
            p.box((x0, 1.44, 2.10), (x1, 2.06, 4.02), "trim")
        hide.plate([(3.44, 1.02), (4.10, 1.02), (4.10, 1.42), (3.32, 1.42)], a, b)
        hide.plate([(2.05, 1.10), (2.12, 1.10), (2.22, 1.42), (2.05, 1.42)], a, b)
        hide.box((a, 2.08, 2.05), (b, 2.86, 2.75))
        hide.plate([(3.75, 2.08), (4.10, 2.08), (4.00, 2.86), (3.75, 2.86)], a, b)
        hide.box((a, 2.72, 2.75), (b, 2.86, 3.75))
        # Dark well above the front wheel
        x0, x1 = span(0.66, 0.70)
        p.box((x0, 0.95, 2.05), (x1, 1.42, 3.45), "chassis")
        # Handle rail, step, mirror
        x0, x1 = span(1.26, 1.29)
        p.box((x0, 1.70, 3.88), (x1, 2.45, 3.91), "rubber")
        x0, x1 = span(1.02, 1.27)
        p.box((x0, 0.72, 3.50), (x1, 0.76, 3.76), "floor")
        p.box((x0, 0.76, 3.48), (x1, 1.02, 3.50), "chassis")
        x0, x1 = span(1.24, 1.46)
        p.box((x0, 2.66, 3.96), (x1, 2.69, 3.99), "rubber")
        x0, x1 = span(1.36, 1.56)
        p.box((x0, 2.20, 3.94), (x1, 2.66, 3.99), "rubber")
        m0, m1 = span(1.38, 1.54)
        p.face([(m1, 2.22, 3.938), (m0, 2.22, 3.938), (m0, 2.64, 3.938), (m1, 2.64, 3.938)],
               [(0, 1), (1, 1), (1, 0), (0, 0)], "mirror", Matrix.Identity(4))
        # Head lamps in the bumper
        k = side * 0.92
        p.lathe([("rubber", [(0.13, 0), (0.13, 0.03), (0.11, 0.03), (0.11, 0.0)])], frame((k, 0.98, 4.20), "z"), 12)
        p.disc("lamp", 0.112, 0.006, frame((k, 0.98, 4.20), "z"), 12, bulge=0.02)
        p.box((side * 0.50 - 0.04, 0.78, 4.20), (side * 0.50 + 0.04, 0.94, 4.30), "rubber")
        # Skirt over the rear wheels, sloping down at both ends as on the real one
        a, b = span(1.20, 1.25)
        hide.box((a, 1.30, -3.45), (b, 1.42, -0.62))
        hide.plate([(-0.62, 1.42), (0.45, 1.42), (0.45, 1.30), (-0.30, 0.95), (-0.42, 0.95), (-0.62, 1.30)], a, b)
        hide.plate([(-3.45, 1.42), (-3.45, 1.30), (-3.62, 0.95), (-4.08, 0.95), (-4.08, 1.42)], a, b)
        x0, x1 = span(0.72, 1.22)
        p.box((x0, 0.50, -3.66), (x1, 1.02, -3.63), "rubber")
        # Rear lamps
        x0, x1 = span(0.72, 1.20)
        p.box((x0, 0.98, -4.14), (x1, 1.22, -4.08), "chassis")
        for i, r in ((0.84, 0.06), (1.04, 0.06)):
            p.disc("tail", r, 0.0, frame((side * i, 1.10, -4.145), "-z"), 10, bulge=0.015)
        # Housing for a jack
        k = side * JACK[0]
        p.box((k - 0.11, 0.66, JACK[2] - 0.11), (k + 0.11, 1.34, JACK[2] + 0.11), "plain", chamfer=0.03)

    # Cab front, bumper, back wall, roof
    hide.quad([(-1.25, 1.02, 4.10), (1.25, 1.02, 4.10), (1.25, 2.08, 4.10), (-1.25, 2.08, 4.10)], (0, 0, 1))
    if burnt:
        p.box((-1.17, 1.44, 4.0), (1.17, 2.06, 4.03), "trim")
    p.box((-1.25, 0.78, 4.02), (1.25, 1.14, 4.20), "edge", chamfer=0.03)
    for x0, x1 in ((-1.25, -1.12), (-0.04, 0.04), (1.12, 1.25)):
        hide.plate([(4.02, 2.08), (4.10, 2.08), (4.0, 2.86), (3.92, 2.86)], x0, x1)
    hide.plate([(3.935, 2.72), (4.018, 2.72), (4.0, 2.86), (3.92, 2.86)], -1.20, 1.20)
    hide.box((-1.25, 1.42, 2.05), (1.25, 2.86, 2.11))
    if burnt:
        p.box((-1.17, 1.44, 2.11), (1.17, 2.84, 2.13), "trim")
        p.box((-1.24, 2.84, 2.06), (1.24, 2.87, 3.98), "trim")
    hide.box((-1.25, 2.86, 2.02), (1.25, 2.91, 4.04), "+y")
    lip = [(-1.25, 2.02), (1.25, 2.02), (1.25, 4.04), (-1.25, 4.04)]
    crown = [(-1.14, 2.13), (1.14, 2.13), (1.14, 3.90), (-1.14, 3.90)]
    for i in range(4):
        (ax, az), (bx, bz), (cx, cz), (dx, dz) = lip[i], lip[(i + 1) % 4], crown[(i + 1) % 4], crown[i]
        hide.quad([(ax, 2.91, az), (bx, 2.91, bz), (cx, 2.97, cz), (dx, 2.97, dz)], (0, 1, 0))
    hide.quad([(x, 2.97, z) for x, z in crown], (0, 1, 0))
    # Ring over the commander's hatch, for a machine gun
    p.lathe([("chassis", [(0.40, 0), (0.42, 0.10), (0.36, 0.10), (0.34, 0.03), (0.0, 0.05)])], frame((-0.5, 2.96, 2.75), "y"), 16)
    for x in (-0.66, 0.40):
        p.box((x, 2.11, 4.09), (x + 0.02, 2.14, 4.13), "rubber")
        wiper = Matrix.Translation((x, 2.12, 4.115)) @ Matrix.Rotation(math.radians(-7), 4, "X") @ Matrix.Rotation(
            math.radians(-38), 4, "Z")
        p.box((-0.008, 0.0, 0.0), (0.008, 0.42, 0.012), "rubber", at=wiper)

    p.box((-1.17, 1.38, 2.11), (1.17, 1.42, 4.02), "chassis", "floor")
    if burnt:
        bare_cab(p)

    # Engine and lockers behind the cab, with the spare wheel standing on the right
    hide.box((-1.22, 1.42, 0.55), (1.22, 2.68, 1.32))
    hide.box((-0.02, 1.42, 1.32), (1.22, 2.68, 2.02))
    p.box((-1.22, 1.42, 1.32), (-0.02, 1.48, 2.05), "chassis", "floor")
    spare = Matrix.Translation((-0.63, 2.10, 1.62)) @ Matrix.Rotation(math.radians(90), 4, "Y")
    p.faces += [([spare @ v for v in pts], uvs) for pts, uvs in (
        rim(s, "", TYRE, 0.12) if burnt else wheel(s, "", TYRE, 0.19)).faces]
    p.box((-0.66, 1.48, 1.86), (-0.60, 2.72, 1.92), "chassis")
    p.box((-0.95, 2.66, 1.30), (-0.30, 2.71, 1.90), "chassis")
    # Lower down: fuel tank on the left, batteries and air bottles on the right
    p.box((0.70, 0.62, 0.10), (1.24, 1.12, 1.20), "can", "can", 0.05)
    for z in (0.32, 0.92):
        p.box((0.69, 0.61, z), (1.25, 1.13, z + 0.05), "rubber")
    p.lathe([("rubber", [(0.06, 0), (0.06, 0.04), (0.0, 0.04)])], frame((0.98, 1.12, 0.30), "y"), 8)
    p.box((-1.22, 0.66, -0.20), (-0.72, 1.12, 0.35), "plain", "plain", 0.03)
    for y in (0.72, 0.98):
        p.lathe([("can", [(0.0, 0), (0.09, 0.03), (0.11, 0.08), (0.11, 0.62), (0.09, 0.67), (0.0, 0.70)])],
                frame((-1.06, y, 0.45), "z"), 10)
    # Rear deck, tail, tow hook
    hide.box((-1.25, 1.36, -4.08), (1.25, 1.42, 0.55))
    hide.box((-1.20, 0.95, -4.10), (1.20, 1.38, -4.04))
    p.box((-1.10, 0.74, -4.16), (1.10, 0.92, -4.02), "chassis")
    p.box((-0.10, 0.74, -4.28), (0.10, 0.92, -4.16), "rubber")
    # A step up to the gunner on each side
    for side in (1, -1):
        x0, x1 = sorted((side * 1.25, side * 1.33))
        for y in (0.62, 0.98):
            p.box((x0, y, -0.36), (x1, y + 0.04, 0.00), "floor")
        p.box((x0, 0.62, -0.38), (x1, 1.40, -0.36), "chassis")
        p.box((x0, 0.62, 0.00), (x1, 1.40, 0.02), "chassis")
    return p


def bare_cab(p: Part) -> None:
    """What is left inside after a fire."""
    p.box((-1.15, 1.80, 3.742), (1.15, 2.10, 4.0), "trim", "rubber")
    p.face([(1.16, 1.80, 3.74), (-1.00, 1.80, 3.74), (-1.00, 2.12, 3.74), (1.16, 2.12, 3.74)],
           [(1, 1), (0, 1), (0, 0), (1, 0)], "dash", Matrix.Identity(4))
    p.box((-0.24, 1.42, 2.15), (0.24, 1.66, 3.55), "trim")
    p.box((-0.20, 1.66, 3.10), (0.04, 1.84, 3.50), "chassis", "rubber")
    tilt = Matrix.Translation(STEERING_HUB) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X")
    p.lathe([("rubber", [(0.045, 0.02), (0.045, 0.42)])], tilt @ frame((0, 0, 0), "z"), 8)
    lever = Matrix.Translation((0.14, 1.64, 3.34)) @ Matrix.Rotation(math.radians(-12), 4, "X")
    p.lathe([("chassis", [(0.018, 0), (0.018, 0.34)]), ("rubber", [(0.045, 0.34), (0.045, 0.40), (0.0, 0.44)])], lever, 8)
    for x in (0.45, 0.59, 0.73):
        p.box((x - 0.05, 1.47, 3.86), (x + 0.05, 1.60, 3.90), "rubber")
    for x in (SEAT_X, -SEAT_X):
        p.box((x - 0.24, 1.42, SEAT_Z - 0.28), (x + 0.24, 1.64, SEAT_Z + 0.20), "chassis")


def inside(panels: list[dict]) -> tuple[Sheet, Part, Part]:
    """The cab, with the driver on the left and the commander on the right, and the gunner's place on the turntable."""
    s = inside_sheet(1977, panels, white="b9bda9", lining="7f8872", pale="6a725c", cloth="45483d",
                     notes=(("DO NOT FIRE", "JACKS UP"), ("DIESEL", "FUEL ONLY"), ("MAX SPEED", "72 KMH"), ("KEEP CLEAR", "BEHIND TUBES")))
    p = Part("lars_inside", s)
    p.box((-1.17, 1.415, 2.13), (1.17, 1.425, 4.00), "floor", "floor")
    p.box((-1.15, 1.42, 2.11), (1.15, 2.84, 2.14), "lining", "edge")
    p.box((-1.15, 1.42, 3.97), (1.15, 2.09, 4.02), "lining", "edge")
    p.box((-1.17, 2.82, 2.11), (1.17, 2.86, 3.94), "white", "white")
    for side in (1, -1):
        wall(p, side)
    # Round the windscreen
    for x0, x1 in ((-1.17, -1.115), (-0.045, 0.045), (1.115, 1.17)):
        plate(p, [(4.0, 2.08), (4.09, 2.08), (3.99, 2.84), (3.90, 2.84)], x0, x1, "lining")
    plate(p, [(3.917, 2.712), (4.008, 2.712), (3.99, 2.84), (3.90, 2.84)], -1.17, 1.17, "lining")
    base = Part("", s)
    for x in (SEAT_X, -SEAT_X):
        chair(base, x)
        p.box((x - 0.20, 1.42, 2.64), (x + 0.20, 1.52, 3.10), "chassis", "edge")
        p.box((x - 0.16, 1.52, 2.68), (x + 0.16, 1.64, 3.06), "rubber", "rubber", 0.02)
    p.faces += [([v + Vector((0, 0.735, 3.01)) for v in pts], uvs) for pts, uvs in base.faces]
    dash(p, [q for q in panels if q["place"] == "hull"])
    tunnel(p)
    stowed(p)
    overhead(p)
    return s, p, gunners_place(s, next(q for q in panels if q["place"] == "turret"))


def wall(p: Part, side: int) -> None:
    """Thin sheet metal with ribs, a big window that winds down, and a door with a pull, a catch and a map pocket."""
    def x(a: float, b: float) -> tuple[float, float]:
        return tuple(sorted((side * a, side * b)))

    a, b = x(1.125, 1.17)
    p.box((a, 1.42, 2.14), (b, 2.065, 3.98), "lining", "edge")
    p.box((a, 2.065, 2.14), (b, 2.84, 2.74), "lining", "edge")
    p.box((a, 2.735, 2.74), (b, 2.84, 3.76), "lining", "edge")
    plate(p, [(3.76, 2.065), (3.99, 2.065), (3.89, 2.84), (3.76, 2.84)], a, b, "lining")
    a, b = x(1.112, 1.18)
    for lo, hi in (((a, 2.045, 2.72), (b, 2.078, 3.78)), ((a, 2.722, 2.72), (b, 2.755, 3.78)), ((a, 2.078, 2.72), (b, 2.722, 2.75)), ((a, 2.078, 3.75), (b, 2.722, 3.78))):
        p.box(lo, hi, "rubber", "rubber")
    # The gap round the door, its hinges, and ribs pressed into the wall behind it
    a, b = x(1.119, 1.126)
    p.box((a, 1.46, 2.690), (b, 2.045, 2.702), "dark", "dark")
    p.box((a, 1.46, 3.812), (b, 2.045, 3.824), "dark", "dark")
    a, b = x(1.105, 1.126)
    for y in (1.56, 1.92):
        p.box((a, y, 3.80), (b, y + 0.07, 3.85), "bright", "bright")
    for z in (2.24, 2.38, 2.52):
        p.box((a, 1.50, z), (b, 2.70, z + 0.05), "pale", "pale")
    # Where the crank goes, the catch, the pull and the pocket
    p.box((a, 1.785, 3.245), (b, 1.935, 3.395), "edge", "edge")
    a, b = x(1.085, 1.126)
    p.box((a, 1.92, 2.78), (b, 1.98, 2.90), "chassis", "chassis")
    p.box((a - side * 0.012, 1.94, 2.80), (b - side * 0.012, 1.958, 2.95), "bright", "bright")
    handle(p, (side * 1.125, 1.98, 3.42), (side * 1.125, 1.98, 3.74), (-side * 0.05, 0, 0), "rubber")
    a, b = x(1.060, 1.126)
    p.box((a, 1.48, 2.80), (b, 1.70, 3.40), "pale", "edge", 0.01)
    p.box((x(1.075, 1.115)[0], 1.62, 2.86), (x(1.075, 1.115)[1], 1.76, 3.08), "canvas", "canvas")
    handle(p, (side * 1.125, 2.14, 3.86), (side * 1.125, 2.62, 3.82), (-side * 0.05, 0, 0))
    note(p, 1 if side > 0 else 2, (side * 1.1245, 1.88, 3.08), (0, 0, side), (0, 1, 0), 0.13)


def dash(p: Part, panels: list[dict]) -> None:
    p.box((-1.12, 1.76, DASH_Z), (1.12, 2.08, 3.98), "pale", "edge")
    p.box((-1.12, 2.075, DASH_Z - 0.03), (1.12, 2.105, 3.98), "cushion", "cushion", 0.012)
    for panel in panels:
        if panel["id"] == "wheel":
            continue
        if panel["id"] in ("dash", "map"):
            w, h = panel["size"]
            p.box((-w / 2 - 0.012, -h / 2 - 0.012, -0.14), (w / 2 + 0.012, h / 2 + 0.012, -0.002), "edge", "edge", at=on_panel(panel))
        panel_mesh(p, panel, 0.004)
    # Between the two: the radio the crew talk to the battery with, and its handset
    p.box((-0.34, 1.80, 3.62), (0.06, 2.06, DASH_Z), "can", "edge")
    p.face([(0.05, 1.81, 3.618), (-0.33, 1.81, 3.618), (-0.33, 2.05, 3.618), (0.05, 2.05, 3.618)], [(0, 1), (1, 1), (1, 0), (0, 0)], "radio", FLAT)
    cable(p, [(-0.22, 1.82, 3.61), (-0.23, 1.74, 3.56), (-0.18, 1.70, 3.58), (-0.10, 1.68, 3.55)], 0.008, "wire")
    # The commander has the fuses, a rail to hold and a locker
    p.box((-0.98, 1.50, 3.88), (-0.52, 1.74, 3.97), "edge", "edge")
    p.face([(-0.54, 1.52, 3.878), (-0.96, 1.52, 3.878), (-0.96, 1.72, 3.878), (-0.54, 1.72, 3.878)], [(0, 1), (1, 1), (1, 0), (0, 0)], "fuses", FLAT)
    handle(p, (-1.04, 1.84, DASH_Z), (-0.40, 1.84, DASH_Z), (0, 0, -0.05))
    for x0 in (-1.02, -0.50, 0.24, 0.76):
        for i in range(5):
            p.box((x0 + i * 0.055, 2.104, 3.84), (x0 + i * 0.055 + 0.04, 2.110, 3.94), "dark", "dark")
    for i, region in enumerate(("hose", "cable", "wire", "hose")):
        cable(p, [(0.20 + i * 0.03, 1.78, 3.90), (0.20 + i * 0.03, 1.62, 3.92), (0.10 + i * 0.05, 1.45, 3.94)], 0.011, region)
    # Steering column, with the lever for the lamps' beam, and the clutch
    tilt = Matrix.Translation(STEERING_HUB) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X")
    p.lathe([("rubber", [(0.03, -0.02), (0.03, 0.02)]), ("chassis", [(0.045, 0.02), (0.045, 0.46)])], tilt @ frame((0, 0, 0), "z"), 10)
    p.box((-0.055, -0.05, 0.05), (0.055, 0.05, 0.13), "edge", "edge", at=tilt)
    cable(p, [tilt @ Vector(q) for q in ((0.05, 0.0, 0.09), (0.12, 0.01, 0.075), (0.17, 0.02, 0.06))], 0.007, "rubber")
    p.box((0.34, 1.70, 3.56), (0.84, 1.73, 3.76), "chassis", "chassis")
    p.box((0.74, 1.55, 3.57), (0.76, 1.71, 3.59), "chassis", "chassis")
    clutch = Matrix.Translation((0.75, 1.54, 3.57)) @ Matrix.Rotation(math.radians(-18), 4, "X")
    p.box((-0.05, -0.06, -0.016), (0.05, 0.06, 0.0), "rubber", "rubber", at=clutch)


def tunnel(p: Part) -> None:
    """The hump over the gearbox, with the gear lever in its rubber boot and the parking brake."""
    p.box((-0.24, 1.42, 2.20), (0.24, 1.62, 3.56), "pale", "edge", 0.02)
    p.lathe([("rubber", [(0.075, 1.62), (0.070, 1.645), (0.045, 1.655), (0.048, 1.67), (0.020, 1.69)])], frame((0.14, 0, 3.24), "y"), 12)
    p.box((0.13, 1.62, 2.74), (0.19, 1.70, 2.90), "chassis", "chassis")
    # A tray for a flask and maps, and a hand lamp
    p.box((-0.20, 1.62, 2.94), (0.06, 1.635, 3.44), "rubber", "rubber")
    p.box((-0.17, 1.635, 3.10), (0.00, 1.650, 3.40), "canvas", "canvas")
    p.lathe([("can", [(0.0, 0.0), (0.045, 0.0), (0.045, 0.17), (0.030, 0.19)]), ("bright", [(0.032, 0.19), (0.032, 0.235), (0.0, 0.24)])], frame((-0.02, 1.635, 3.02), "y"), 10)
    extinguisher(p, (-0.16, 1.62, 2.36), 0.30)


def stowed(p: Part) -> None:
    """On the back wall: a shelf with packs and boxes, first aid, and two coats' worth of canvas."""
    p.box((-1.10, 2.50, 2.14), (1.10, 2.525, 2.42), "chassis", "chassis")
    p.box((-1.10, 2.525, 2.405), (1.10, 2.555, 2.42), "bright", "bright")
    for x in (-1.06, -0.36, 0.34, 1.04):
        plate(p, [(2.14, 2.32), (2.16, 2.32), (2.40, 2.50), (2.14, 2.50)], x, x + 0.02, "chassis")
    for x, w, region in ((-1.05, 0.52, "canvas"), (-0.48, 0.36, "can"), (-0.06, 0.52, "canvas"), (0.52, 0.48, "can")):
        p.box((x, 2.525, 2.16), (x + w, 2.72, 2.39), region, region, 0.02)
        for dx in (0.25, 0.75):
            p.box((x + w * dx - 0.012, 2.524, 2.155), (x + w * dx + 0.012, 2.725, 2.395), "cable", "cable")
    p.box((-0.14, 2.00, 2.14), (0.14, 2.28, 2.22), "edge", "edge")
    p.face([(-0.13, 2.01, 2.222), (0.13, 2.01, 2.222), (0.13, 2.27, 2.222), (-0.13, 2.27, 2.222)], [(0, 1), (1, 1), (1, 0), (0, 0)], "aid", FLAT)
    note(p, 0, (0.0, 1.88, 2.142), (1, 0, 0), (0, 1, 0), 0.20)
    for x in (-0.24, 0.24):
        cable(p, [(x, 1.44, 2.15), (x, 1.90, 2.155), (x, 2.48, 2.15)], 0.010, "hose")


def overhead(p: Part) -> None:
    for z in (2.46, 3.44):
        p.box((-1.125, 2.785, z), (1.125, 2.82, z + 0.05), "edge", "edge")
    # The hatch below the ring on the roof, with its catch
    p.lathe([("edge", [(0.36, 0.0), (0.36, 0.03), (0.32, 0.035)]), ("pale", [(0.32, 0.022), (0.0, 0.022)])], frame((-0.5, 2.82, 2.95), "-y"), 16)
    handle(p, (-0.60, 2.798, 2.95), (-0.40, 2.798, 2.95), (0, -0.045, 0), "bright")
    for x in (SEAT_X, -SEAT_X):
        visor = Matrix.Translation((x, 2.80, 3.86)) @ Matrix.Rotation(math.radians(6), 4, "X")
        p.box((-0.36, -0.02, -0.18), (0.36, 0.0, 0.0), "cushion", "cushion", 0.006, at=visor)
    lamp(p, (0.24, 2.82, 2.86), "-y", 0.055)
    cable(p, [(0.24, 2.81, 2.80), (0.25, 2.805, 2.60), (0.30, 2.79, 2.24), (0.30, 2.74, 2.17)], 0.008, "hose")
    for x in (0.20, -0.20):
        headset(p, (x, 2.40, 2.44))
        p.box((x - 0.012, 2.40, 2.40), (x + 0.012, 2.51, 2.44), "chassis", "chassis")


def gunners_place(s: Sheet, panel: dict) -> Part:
    """From the turntable's middle: the seat between the packs, the panel on its post with two grips, and the sight."""
    p = Part("lars_turret_inside", s)
    p.box((-0.27, 0.155, -0.84), (0.27, 0.168, 0.34), "floor", "floor")
    p.lathe([("chassis", [(0.13, 0.16), (0.13, 0.18), (0.05, 0.20), (0.05, 0.38)])], frame((0, 0, -0.52), "y"), 10)
    p.box((-0.22, 0.36, -0.76), (0.22, 0.385, -0.24), "chassis", "chassis")
    p.box((-0.24, 0.385, -0.76), (0.24, 0.50, -0.22), "seat", "seat", 0.035)
    for x in (-0.18, 0.18):
        cable(p, [(x, 0.37, -0.74), (x, 0.42, -0.80), (x, 0.96, -0.82)], 0.014, "chassis", 6)
    for y0, y1 in ((0.52, 0.76), (0.77, 1.00)):
        p.box((-0.24, y0, -0.80), (0.24, y1, -0.735), "seat", "seat", 0.025)
    # The panel is given in the vehicle's space, like the rest of the layout
    at = Matrix.Translation(-Vector(TURNTABLE)) @ on_panel(panel)
    w, h = panel["size"]
    p.box((-w / 2 - 0.012, -h / 2 - 0.012, -0.12), (w / 2 + 0.012, h / 2 + 0.012, -0.002), "can", "edge", at=at)
    face = Part("", s)
    panel_mesh(face, panel, 0.004)
    p.faces += [([v - Vector(TURNTABLE) for v in pts], uvs) for pts, uvs in face.faces]
    # A hood that keeps the sun off the screen
    for side in (1, -1):
        x0, x1 = sorted((side * (w / 2 + 0.006), side * (w / 2 + 0.018)))
        p.box((x0, -0.04, 0.0), (x1, h / 2 + 0.018, 0.07), "chassis", "chassis", at=at)
    p.box((-w / 2 - 0.018, h / 2 + 0.006, 0.0), (w / 2 + 0.018, h / 2 + 0.018, 0.09), "chassis", "chassis", at=at)
    p.box((-0.045, 0.16, 0.13), (0.045, 0.86, 0.20), "chassis", "chassis")
    p.box((-0.16, 0.16, 0.06), (0.16, 0.175, 0.27), "chassis", "chassis")
    for x in (-0.05, 0.05):
        cable(p, [(x, 0.80, 0.21), (x * 1.6, 0.55, 0.24), (x * 2.4, 0.20, 0.27)], 0.012, "hose" if x > 0 else "cable")
    for x in (-0.17, 0.17):
        p.box((min(x, 0), 0.59, 0.05), (max(x, 0), 0.62, 0.15), "chassis", "chassis")
        p.box((x - 0.03, 0.57, -0.03), (x + 0.03, 0.63, 0.15), "chassis", "chassis")
        stick = Matrix.Translation((x, 0.63, 0.00)) @ Matrix.Rotation(math.radians(12), 4, "X")
        p.lathe([("chassis", [(0.015, -0.02), (0.015, 0.04)]), ("rubber", [(0.020, 0.04), (0.022, 0.12), (0.014, 0.14), (0.0, 0.145)])], stick, 8)
        p.box((-0.006, 0.10, -0.030), (0.006, 0.12, -0.015), "red", "red", at=stick)
    for x in (-0.11, 0.11):
        rest = Matrix.Translation((x, 0.17, 0.10)) @ Matrix.Rotation(math.radians(-28), 4, "X")
        p.box((-0.055, 0.0, 0.0), (0.055, 0.018, 0.24), "rubber", "rubber", at=rest)
    note(p, 3, (0.0, 0.92, -0.803), (1, 0, 0), (0, 1, 0), 0.24)
    return p


def turntable(s: Sheet, burnt: bool = False) -> Part:
    """Turns about its middle. Carries the gunner, who sits between the packs."""
    p = Part("lars_turntable", s)
    p.lathe([("chassis", [(0.98, -0.04), (0.98, 0.05)]), ("edge", [(0.90, 0.05), (0.90, 0.16), (0.0, 0.16)])], None, 24)
    hx, hy, hz = HINGE
    for side in (1, -1):
        x0, x1 = sorted((side * 0.30, side * 0.345))
        plate(p, [(hz - 0.42, 0.16), (hz + 0.78, 0.16), (hz + 0.14, hy + 0.10), (hz - 0.14, hy + 0.10)], x0, x1, "edge")
        # The ram that lifts the packs
        foot, head = Vector((side * 0.22, 0.20, 0.42)), Vector((side * 0.22, 0.44, -0.30))
        ram = Matrix.Translation(foot) @ Vector((0, 1, 0)).rotation_difference(head - foot).to_matrix().to_4x4()
        p.lathe([("chassis", [(0.05, 0), (0.05, 0.45)]), ("mirror", [(0.03, 0.45), (0.03, 0.76)])], ram, 8)
    if burnt:
        # Its seat's foot, and the panel on its post
        p.box((-0.20, 0.16, -0.80), (0.20, 0.38, -0.40), "chassis")
        p.box((-0.05, 0.16, 0.10), (0.05, 0.86, 0.17), "chassis")
        p.box((-0.29, 0.78, 0.082), (0.29, 1.14, 0.16), "edge", "edge")
        p.face([(0.29, 0.78, 0.08), (-0.29, 0.78, 0.08), (-0.29, 1.14, 0.08), (0.29, 1.14, 0.08)],
               [(1, 1), (0, 1), (0, 0), (1, 0)], "panel", FLAT)
    # Panoramic sight standing on the left cheek
    p.lathe([("edge", [(0.035, 0.0), (0.035, 0.36)]), ("rubber", [(0.055, 0.36), (0.055, 0.50), (0.0, 0.52)])],
            frame((0.322, hy + 0.10, hz), "y"), 8)
    p.box((0.29, hy + 0.48, hz + 0.02), (0.355, hy + 0.58, hz + 0.09), "rubber")
    return p


def plate(p: Part, outline, x0: float, x1: float, region: str) -> None:
    """A flat plate of any material: a convex outline of (z, y) between two values of x."""
    turn = Matrix(((0, 1, 0, 0), (0, 0, 1, 0), (1, 0, 0, 0), (0, 0, 0, 1)))  # x from y, y from z, z from x
    area = sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(outline, outline[1:] + outline[:1]))
    p.prism(outline if area < 0 else outline[::-1], x0, x1, region, region, turn)


def tubes() -> list[tuple[float, float]]:
    return [(PACK_X + ((n - 1) / 2 - i) * TUBE_ACROSS, (1.5 - row) * TUBE_DOWN)
            for row, n in enumerate(ROWS) for i in range(n)]


def packs(s: Sheet) -> Part:
    """Both packs of tubes, about their hinge."""
    p = Part("lars_packs", s)
    back = MOUTH - LENGTH
    for side in (1, -1):
        for x, y in tubes():
            for z, out in ((MOUTH, "z"), (back, "-z")):
                # A pipe with a dark inside, standing out of the casing at each end
                p.lathe([("pipe", [(0.080, -0.34), (0.080, 0.0)]), ("chassis", [(0.080, 0.0), (0.068, 0.0)]),
                         ("bore", [(0.068, 0.0), (0.068, -0.55)])], frame((side * x, y, z), out), 10)
                p.disc("dark", 0.069, -0.55, frame((side * x, y, z), out), 10)
        ring = [(-0.46, 0.27), (-0.38, 0.35), (0.38, 0.35), (0.46, 0.27), (0.46, -0.14), (0.27, -0.35), (-0.27, -0.35),
                (-0.46, -0.14)]
        z0, z1 = back + 0.16, MOUTH - 0.22
        shell(p, ring, side * PACK_X, z0, z1)
        for z in (z0, z0 + 0.66, z0 + 1.46, z1 - 0.07):
            band(p, ring, side * PACK_X, z, z + 0.07)
        # Stiffening rail along the outside
        x0, x1 = sorted((side * (PACK_X + 0.46), side * (PACK_X + 0.49)))
        p.box((x0, 0.02, z0 + 0.1), (x1, 0.07, z1 - 0.1), "edge")
    p.lathe([("chassis", [(0.07, -0.36), (0.07, 0.36)])], frame((0, 0, 0), "x"), 12)
    p.box((-0.36, -0.36, 1.30), (0.36, -0.30, 1.80), "edge", "edge")
    return p


def shell(p: Part, ring, x: float, z0: float, z1: float) -> None:
    n = len(ring)
    for i in range(n):
        (ax, ay), (bx, by) = ring[i], ring[(i + 1) % n]
        flat = abs(bx - ax) > abs(by - ay)
        region = "pack_top" if flat else "pack_side"

        def uv(u, v, z):
            return (z - z0) / (z1 - z0), ((u + 0.5) if flat else (0.4 - v) / 0.8)
        p.face([(x + ax, ay, z0), (x + ax, ay, z1), (x + bx, by, z1), (x + bx, by, z0)],
               [uv(ax, ay, z0), uv(ax, ay, z1), uv(bx, by, z1), uv(bx, by, z0)], region, Matrix.Identity(4))
    for z, turned in ((z1, False), (z0, True)):
        for i in range(1, n - 1, 2):
            pts = [ring[0], ring[i], ring[i + 1]] + ([ring[i + 2]] if i + 2 < n else [])
            pts = pts if turned else pts[::-1]
            p.face([(x + a, b, z) for a, b in pts], [(a + 0.5, 0.5 - b) for a, b in pts], "dark", Matrix.Identity(4))


def band(p: Part, ring, x: float, z0: float, z1: float) -> None:
    big = [(a * 1.035, b * 1.045) for a, b in ring]
    n = len(ring)
    for i in range(n):
        a, b, c, d = big[i], big[(i + 1) % n], ring[(i + 1) % n], ring[i]
        uv = [(0, 0), (1, 0), (1, 1), (0, 1)]
        p.face([(x + a[0], a[1], z0), (x + a[0], a[1], z1), (x + b[0], b[1], z1), (x + b[0], b[1], z0)], uv, "edge",
               Matrix.Identity(4))
        p.face([(x + a[0], a[1], z1), (x + d[0], d[1], z1), (x + c[0], c[1], z1), (x + b[0], b[1], z1)], uv, "edge",
               Matrix.Identity(4))
        p.face([(x + a[0], a[1], z0), (x + b[0], b[1], z0), (x + c[0], c[1], z0), (x + d[0], d[1], z0)], uv, "edge",
               Matrix.Identity(4))


def rocket(s: Sheet, kind: str, nose: str) -> Part:
    """What shows of a loaded rocket at both ends of its tube. Starts at the mouth."""
    p = Part(f"lars_rocket_{kind}", s)
    p.lathe([(nose, [(0.062, -0.50), (0.062, -0.26), (0.050, -0.14), (0.028, -0.05), (0.0, -0.02)])], frame((0, 0, 0), "z"), 10)
    p.lathe([("chassis", [(0.062, -0.40), (0.062, -0.10), (0.048, -0.10)])], frame((0, 0, -LENGTH), "-z"), 10)
    p.disc("nozzle", 0.062, -0.10, frame((0, 0, -LENGTH), "-z"), 10)
    return p


def jack(s: Sheet) -> Part:
    """One leg, drawn up. The game slides it down until its foot stands on the ground."""
    p = Part("lars_jack", s)
    p.lathe([("mirror", [(0.055, -0.16), (0.055, 0.56)])], None, 10)
    p.lathe([("chassis", [(0.0, -0.24), (0.17, -0.24), (0.17, -0.20), (0.07, -0.14), (0.0, -0.14)])], None, 10)
    return p


def wreck(s: Sheet) -> Part:
    """What a fire leaves, in one piece, on its rims."""
    p = body(s, "lars_wreck", burnt=True)
    on = Matrix.Translation(TURNTABLE) @ Matrix.Rotation(math.radians(14), 4, "Y")
    p.faces += [([on @ v for v in pts], uvs) for pts, uvs in turntable(s, True).faces]
    tipped = on @ Matrix.Translation(HINGE) @ Matrix.Rotation(math.radians(-9), 4, "X")
    p.faces += [([tipped @ v for v in pts], uvs) for pts, uvs in packs(s).faces]

    def sag(v: Vector) -> None:
        if v.z > 2.0 and v.y > 2.7:
            v.y -= 0.18 * max(0.0, 1.0 - abs(v.x - 0.3)) + 0.05
        elif v.z < 0.4 and v.y > 1.6:
            v.y += 0.05 * math.sin(v.z * 2.3 + v.x * 3)
    buckle(p, 91, sag)
    for i, z in enumerate(AXLES):
        for side in (1, -1):
            turn = Matrix.Rotation(0 if side > 0 else math.pi, 4, "Y") @ Matrix.Rotation(
                math.radians((6, -4, 3)[i] * side), 4, "Z")
            p.faces += [([Matrix.Translation((side * TRACK, TYRE, z)) @ turn @ v for v in pts], uvs)
                        for pts, uvs in rim(s, "", TYRE).faces]
    return p


def windows() -> list[Part]:
    panes = {f"windscreen_{side}": [(x0, 2.08, 4.075), (x1, 2.08, 4.075), (x1, 2.74, 3.99), (x0, 2.74, 3.99)]
             for side, x0, x1 in (("right", -1.13, -0.03), ("left", 0.03, 1.13))}
    for side, x in (("right", -1.21), ("left", 1.21)):
        panes[f"window_{side}"] = [(x, 2.08, 2.75), (x, 2.08, 3.75), (x, 2.72, 3.75), (x, 2.72, 2.75)]
    return window_panes("lars", panes)


def main() -> None:
    sheet = paint()
    burnt = burn(sheet)
    lorry, table, rack, shot, leg = body(sheet), turntable(sheet), packs(sheet), rocket(sheet, "explosive", "nose"), jack(sheet)
    others = [rocket(sheet, "incendiary", "nose_red"), rocket(sheet, "mines", "nose_sand")]
    tyre, wheelless, wrecked = wheel(sheet, "lars_wheel", TYRE, 0.2), rim(sheet, "lars_rim", TYRE), wreck(burnt)
    steer = steering_wheel(sheet, "lars_steering")
    panels, levers = read_layout("lars")
    lined, cabin, place_up = inside([q for q in panels if q["id"] != "wheel"])
    for part in [lorry, table, rack, shot, *others, leg, tyre, wheelless, wrecked, steer, cabin, place_up] + windows():
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    print("faces", {q.name: len(q.faces) for q in (lorry, table, rack, shot, wrecked, cabin, place_up)})
    if "preview" in sys.argv:
        new_scene()
    image = sheet.save(ASSETS / "textures" / "entity" / "lars.png")
    finishes("lars", paint)
    scorched = burnt.save(ASSETS / "textures" / "entity" / "lars_wreck.png")
    lining = lined.save(ASSETS / "textures" / "entity" / "lars_inside.png")
    fitted, moving = export_moving()
    if "preview" not in sys.argv:
        return
    mat, fine, small = material(image), material(lining), material(fitted)

    def lars(at: Matrix, turned: float, raised: float, jacks: float) -> None:
        place(lorry, mat, at)
        for side in (1, -1):
            for z in AXLES:
                turn = Matrix.Identity(4) if side > 0 else Matrix.Rotation(math.pi, 4, "Y")
                place(tyre, mat, at @ Matrix.Translation((side * TRACK, TYRE + 0.05, z)) @ turn)
            place(leg, mat, at @ Matrix.Translation((side * JACK[0], JACK[1] - jacks, JACK[2])))
        place(steer, mat, at @ Matrix.Translation(STEERING_HUB) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X"))
        on = at @ Matrix.Translation(TURNTABLE) @ Matrix.Rotation(math.radians(turned), 4, "Y")
        place(table, mat, on)
        tip = on @ Matrix.Translation(HINGE) @ Matrix.Rotation(math.radians(-raised), 4, "X")
        place(rack, mat, tip)
        for i, (x, y) in enumerate(tubes()):
            for side in (1, -1):
                if i % 3 or side > 0:
                    place(shot, mat, tip @ Matrix.Translation((side * x, y, MOUTH)))

    lars(Matrix.Identity(4), 0, 0, 0)
    place(cabin, fine)
    place(place_up, fine, Matrix.Translation(TURNTABLE))
    for part, there in place_moving(moving, panels, levers, Matrix.Identity(4), Matrix.Identity(4)):
        place(part, small, there)
    lars(Matrix.Translation((8, 0, 0)), 20, 42, 0.45)
    place(wrecked, material(scorched), Matrix.Translation((16, -0.17, 0)))
    render("lars", [
        ((6.0, 3.2, 8.0), (0, 1.5, 0), 40), ((-6.4, 3.4, -7.4), (0, 1.5, 0), 40), ((14.6, 4.2, 9.0), (8, 1.9, -0.5), 40),
        ((3.6, 4.4, -8.6), (8, 2.0, -1.0), 40), ((SEAT_X, 2.58, 3.02), (0.50, 2.28, 4.1), 18),
        ((SEAT_X, 2.58, 3.02), (0.25, 1.75, 3.3), 18), ((SEAT_X, 2.58, 3.02), (1.18, 1.95, 3.2), 18), ((-SEAT_X, 2.58, 3.02), (-SEAT_X, 2.08, 3.7), 18),
        ((-SEAT_X, 2.58, 3.02), (0.6, 2.0, 2.9), 16), ((0.0, 2.45, 3.45), (0.0, 2.35, 2.2), 16), ((0, 2.75, -2.5), (0, 2.42, -1.9), 20),
        ((1.7, 3.5, -3.6), (0, 2.1, -2.2), 32), ((SEAT_X, 2.58, 3.02), (0.55, 1.5, 3.5), 18),
        ((21.5, 3.4, 7.6), (16, 1.3, 0), 40), ((9.6, 1.5, 0), (0, 1.5, 0), 38)])


main()
