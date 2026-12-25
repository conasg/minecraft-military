"""
Builds the M2 Bradley: hull, turret, what is inside them, the ramp, the running gear and one link of track.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_bradley.py [-- preview]

Faces +Z, +X is its left, origin on the ground below the middle. Everything here must match BRADLEY in
core/vehicle/Vehicles.java. The crew look out through openings in the lining: the armour outside it is only drawn from
its outer side, so nothing else is in the way. A link's outer side is down, -Y, and it runs along +Z.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bpy
import numpy as np  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, face_normal, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import (CANVAS, RUBBER, STEEL, Hide, Livery, buckle, burn, dashboard, needle, window_panes)  # noqa: E402

GREEN, DARK, LIGHT = "59633f", "424a31", "6b7550"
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
FLAT = Matrix.Identity(4)

LIVERY = Livery((-3.5, 3.3), (0.4, 2.9), 1.65,
                {"side": (0, 0), "top": (0, 100), "front": (272, 0), "rear": (272, 100)})
Y = 232


def span(side: int, a: float, b: float) -> tuple[float, float]:
    return tuple(sorted((side * a, side * b)))


def paint() -> Sheet:
    s = Sheet(2520, 512)
    s.region("plain", 0, Y, 64, 64, GREEN, 0.03)
    s.region("chassis", 64, Y, 64, 32, STEEL, 0.05, 2).rows([8, 24], 0.75)
    floor = s.region("floor", 64, Y + 32, 64, 48, "4b4d49", 0.04)
    for y in range(3, 48, 6):
        for x in range(3 + (y // 6 % 2) * 4, 64, 8):
            floor.rect(x, y, 3, 1, "60625c")
    # Inside it is painted a pale green, with bolted panels
    lining = s.region("lining", 128, Y, 64, 48, "8d9a84", 0.03)
    lining.panel(3, 3, 27, 42, 0.97, 0.8).panel(33, 3, 28, 42, 0.97, 0.8)
    lining.dots([(x, y) for x in (6, 27, 36, 58) for y in (6, 24, 41)], 0.6)
    s.region("pale", 192, Y + 48, 32, 32, "7f8b77", 0.04)
    s.region("seat", 192, Y, 64, 48, CANVAS, 0.05).cols([10, 21, 32, 43, 54], 0.72).rows([2, 45], 0.75)
    dashboard(s, 256, Y)
    s.region("rubber", 384, Y, 24, 24, RUBBER, 0.06)
    s.region("lamp", 408, Y, 16, 16, "8b8d86", 0).radial([(1.0, "5a5c58"), (0.82, "e9e4c8"), (0.4, "fffbe8")])
    s.region("tail", 424, Y, 16, 16, "7e1d18", 0).rect(0, 10, 16, 6, "c9762c")
    s.region("needle", 440, Y, 8, 8, "ff7a2c", 0)
    s.region("glow", 448, Y, 8, 8, "f3ecd0", 0)
    s.region("dark", 456, Y, 16, 16, "0b0b0a", 0)
    s.region("bright", 472, Y, 16, 32, "a9adab", 0.05).cols((3, 11), 0.8)
    s.region("glass", 488, Y, 16, 16, "233038", 0.05).rect(2, 2, 5, 3, "49616c")
    s.region("edge", 384, Y + 32, 64, 24, DARK, 0.03)
    s.region("can", 448, Y + 32, 32, 32, "4c553a", 0.03).panel(4, 4, 24, 24, 0.9)
    s.region("band", 480, Y + 64, 8, 8, "c9a32e", 0.02)
    s.region("canvas", 480, Y + 32, 32, 32, "5b5a45", 0.05).rows((9, 21), 0.75)
    grille = s.region("grille", 384, Y + 64, 32, 32, "161815", 0)
    for y in range(1, 32, 4):
        grille.rect(0, y, 32, 2, "343a2b")
    disc = [(1.0, "202122"), (0.84, "2b2c2d"), (0.80, "1a1b1b"), (0.76, GREEN), (0.58, DARK), (0.46, GREEN),
            (0.28, DARK), (0.18, STEEL)]
    s.region("wheel", 0, Y + 80, 40, 40, RUBBER, 0.04).radial(disc).dots(
        [(20 + round(10.4 * math.cos(a / 8 * math.tau)), 20 + round(10.4 * math.sin(a / 8 * math.tau))) for a in range(8)], 0.3)
    s.region("hub", 40, Y + 80, 40, 40, DARK, 0.04).radial([
        (1.0, "2f3130"), (0.86, GREEN), (0.62, DARK), (0.40, GREEN), (0.2, STEEL)])
    s.region("link", 80, Y + 80, 48, 16, "4a4946", 0.08, 1).cols((0, 11, 36, 47), 0.6)
    s.region("pad", 80, Y + 96, 32, 16, "1c1d1d", 0.08, 1)
    panel = s.region("panel", 128, Y + 80, 64, 40, "2c2f2a", 0.04)
    panel.rect(4, 4, 26, 18, "0d1a11").rect(6, 7, 14, 1, "5fe06a").rect(6, 11, 19, 1, "5fe06a").rect(6, 15, 9, 1, "5fe06a")
    for i, c in enumerate(("b23a2a", "c9a02c", "4f8a3c", "8b8d86", "8b8d86", "c9a02c")):
        panel.rect(35 + i % 3 * 9, 6 + i // 3 * 9, 5, 5, c)
    panel.rect(4, 28, 56, 7, "1d1f1c")
    for i in range(9):
        panel.rect(6 + i * 6, 30, 3, 3, "8b8d86")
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


# --- Shapes -------------------------------------------------------------------------------------

def quad(p: Part, points, region: str, out) -> None:
    """A flat panel of plain material, turned to face ``out``."""
    pts = [Vector(q) for q in points]
    uv = [(0, 1), (1, 1), (1, 0), (0, 0)]
    if (pts[1] - pts[0]).cross(pts[2] - pts[0]).dot(Vector(out)) < 0:
        pts, uv = pts[::-1], uv[::-1]
    p.face(pts, uv, region, FLAT)


def room(p: Part, lo, hi, region: str = "lining", skip: str = "") -> None:
    """The inside of a box."""
    (x0, y0, z0), (x1, y1, z1) = lo, hi
    walls = {
        "-x": ([(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)], (1, 0, 0), region),
        "+x": ([(x1, y0, z0), (x1, y0, z1), (x1, y1, z1), (x1, y1, z0)], (-1, 0, 0), region),
        "-y": ([(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)], (0, 1, 0), "floor"),
        "+y": ([(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], (0, -1, 0), region),
        "-z": ([(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)], (0, 0, 1), region),
        "+z": ([(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)], (0, 0, -1), region)}
    for name, (pts, inward, what) in walls.items():
        if name not in skip.split():
            quad(p, pts, what, inward)


def wall(p: Part, axis: str, at: float, u, v, holes, inward: float, region: str = "lining") -> None:
    """
    An inner wall with oblong openings to look through, each in a thick frame. ``u`` runs along the wall and ``v`` is
    up; all holes are at the same height.
    """
    def put(a, b):
        return (a, b, at) if axis == "z" else (at, b, a)

    out = (0, 0, inward) if axis == "z" else (inward, 0, 0)
    low, high = holes[0][1]
    strips = [(u, (v[0], low)), (u, (high, v[1]))]
    edge = u[0]
    for (a, b), _ in sorted(holes):
        strips.append(((edge, a), (low, high)))
        edge = b
    strips.append(((edge, u[1]), (low, high)))
    for (a0, a1), (b0, b1) in strips:
        if a1 - a0 > 1e-6 and b1 - b0 > 1e-6:
            quad(p, [put(a0, b0), put(a1, b0), put(a1, b1), put(a0, b1)], region, out)
    t, deep = 0.018, 0.03 * inward
    for (a, b), (c, d) in holes:
        for lo_a, lo_b, hi_a, hi_b in ((a - t, c - t, b + t, c), (a - t, d, b + t, d + t), (a - t, c, a, d), (b, c, b + t, d)):
            z0, z1 = sorted((at, at + deep))
            if axis == "z":
                p.box((lo_a, lo_b, z0), (hi_a, hi_b, z1), "rubber")
            else:
                p.box((z0, lo_b, lo_a), (z1, hi_b, hi_a), "rubber")


def add(p: Part, other: Part, at: Matrix) -> None:
    p.faces += [([at @ v for v in pts], uvs) for pts, uvs in other.faces]


def seat(p: Part, at, burnt: bool) -> None:
    x, y, z = at
    p.box((x - 0.10, y - 0.16, z - 0.10), (x + 0.10, y, z + 0.10), "chassis")
    if burnt:
        return
    p.box((x - 0.21, y, z - 0.24), (x + 0.21, y + 0.10, z + 0.22), "seat", "seat", 0.03)
    back = Matrix.Translation((x, y + 0.08, z - 0.25)) @ Matrix.Rotation(math.radians(-6), 4, "X")
    p.box((-0.20, 0.0, -0.07), (0.20, 0.62, 0.02), "seat", "seat", at=back)


# --- The hull -----------------------------------------------------------------------------------

def hull(s: Sheet, name: str = "bradley", burnt: bool = False) -> Part:
    p = Part(name, s)
    hide = Hide(p, LIVERY)
    outside(p, hide)
    front(p, hide)
    back(p, hide)
    drivers_place(p, burnt)
    troops_place(p, burnt)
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
    hide.quad([(-1.38, 2.05, -3.10), (1.38, 2.05, -3.10), (1.38, 2.05, 1.55), (-1.38, 2.05, 1.55)], (0, 1, 0))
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

def drivers_place(p: Part, burnt: bool) -> None:
    x0, x1, y1, z0 = 0.17, 1.30, 2.02, 0.76
    room(p, (x0, 1.14, z0), (x1, y1, 1.70), skip="-y +z")
    room(p, (x0, 0.58, z0), (1.0, 1.14, 2.28), skip="+y")
    quad(p, [(1.0, 1.14, z0), (x1, 1.14, z0), (x1, 1.14, 1.98), (1.0, 1.14, 1.98)], "lining", (0, 1, 0))
    # Below and ahead of the windows
    room(p, (x0, 1.14, 1.70), (x1, 1.64, 1.985), skip="-y -z +z")
    wall(p, "z", 1.70, (x0, x1), (1.64, y1), [((0.24, 0.47), (1.70, 1.92)), ((0.53, 0.91), (1.70, 1.92)),
                                              ((0.97, 1.20), (1.70, 1.92))], -1, "pale")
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
    seat(p, DRIVER, burnt)
    p.box((0.62, 1.96, 0.86), (0.82, 2.0, 0.92), "glow")


def troops_place(p: Part, burnt: bool) -> None:
    z0, z1 = -3.09, -0.98
    room(p, (-1.0, 0.58, z0), (1.0, 1.14, z1), skip="+y -z")
    for side in (1, -1):
        a, b = span(side, 1.0, 1.28)
        quad(p, [(a, 1.14, z0), (b, 1.14, z0), (b, 1.14, z1), (a, 1.14, z1)], "lining", (0, 1, 0))
        wall(p, "x", side * 1.28, (z0, z1), (1.14, 2.02), [((z - 0.20, z + 0.20), (1.60, 1.84)) for z in TROOPS], -side)
        # Beside the doorway
        a, b = span(side, 0.82, 1.28)
        quad(p, [(a, 1.14, z0), (b, 1.14, z0), (b, 2.02, z0), (a, 2.02, z0)], "lining", (0, 0, 1))
        a, b = span(side, 0.82, 1.0)
        quad(p, [(a, 0.58, z0), (b, 0.58, z0), (b, 1.14, z0), (a, 1.14, z0)], "lining", (0, 0, 1))
        # A bench of three folding seats, with ammunition under it
        a, b = span(side, 0.64, 0.99)
        p.box((a, 0.58, -2.98), (b, 0.76, -1.08), "can", "can")
        for z in TROOPS:
            if not burnt:
                p.box((a, 0.76, z - 0.28), (b, 0.86, z + 0.28), "seat", "seat", 0.02)
                q0, q1 = span(side, 1.17, 1.26)
                p.box((q0, 1.14, z - 0.24), (q1, 1.52, z + 0.24), "seat", "seat")
        # A rifle in its clips beside the window
        q0, q1 = span(side, 1.22, 1.26)
        p.box((q0, 1.20, -1.10), (q1, 1.98, -1.05), "rubber")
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


def shutters(s: Sheet) -> list[Part]:
    """Steel plates that slide down over the holes, one part for each window of BRADLEY."""
    plates = {"driver": [((0.24, 1.70, 1.67), (0.47, 1.92, 1.69)), ((0.53, 1.70, 1.67), (0.91, 1.92, 1.69)),
                         ((0.97, 1.70, 1.67), (1.20, 1.92, 1.69))],
              "gunner": [((0.06, 2.35, 0.42), (0.46, 2.61, 0.44)), ((0.48, 2.35, -0.24), (0.495, 2.61, 0.30))],
              "commander": [((-0.96, 2.35, 0.42), (-0.56, 2.61, 0.44)), ((-1.015, 2.35, -0.24), (-1.0, 2.61, 0.30))]}
    for i in range(6):
        a, b = span(1 if i % 2 == 0 else -1, 1.255, 1.275)
        z = TROOPS[i // 2]
        plates[f"troop_{i + 1}"] = [((a, 1.60, z - 0.20), (b, 1.84, z + 0.20))]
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

    panes = {"driver": facing(0.24, 1.20, 1.70, 1.92, 1.665),
             "gunner": facing(0.06, 0.46, 2.35, 2.61, 0.415), "gunner_side": beside(0.475, 2.35, 2.61, -0.24, 0.30),
             "commander": facing(-0.96, -0.56, 2.35, 2.61, 0.415), "commander_side": beside(-0.995, 2.35, 2.61, -0.24, 0.30)}
    for i in range(6):
        z = TROOPS[i // 2]
        panes[f"troop_{i + 1}"] = beside(1.25 if i % 2 == 0 else -1.25, 1.60, 1.84, z - 0.20, z + 0.20)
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


def around(p: Part, x: float, y: float, z: float) -> Part:
    """Moves a part so that it turns about this place."""
    p.faces = [([v - Vector((x, y, z)) for v in pts], uvs) for pts, uvs in p.faces]
    return p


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
    inside_turret(p, burnt)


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
    mount.box((cx - 0.08, y - 0.23, -0.10), (cx + 0.08, y + 0.05, 0.56), "chassis", "chassis")
    mount.lathe([("bright", [(0.0, 0), (0.035, 0), (0.035, 0.16), (0.0, 0.16)])], frame((cx, y - 0.07, -0.20), "z"), 8)
    barrel.lathe([("chassis", [(0.055, 1.12), (0.055, 1.30), (0.050, 1.9), (0.040, 2.0), (0.036, 2.72)]),
                  ("edge", [(0.036, 2.72), (0.050, 2.72), (0.050, 2.96), (0.030, 2.96)]),
                  ("dark", [(0.022, 2.96), (0.022, 2.85), (0.0, 2.85)])], frame((cx, y, 0), "z"), 12)


def inside_turret(p: Part, burnt: bool) -> None:
    x0, x1, y0, y1, z0, z1 = -1.02, 0.50, 0.98, 2.76, -0.66, 0.45
    look = (2.35, 2.61)
    room(p, (x0, y0, z0), (x1, y1, z1), skip="+z -x +x")
    wall(p, "z", z1, (x0, x1), (y0, y1), [((-0.96, -0.56), look), ((0.06, 0.46), look)], -1, "pale")
    wall(p, "x", x0, (z0, z1), (y0, y1), [((-0.24, 0.30), look)], 1, "pale")
    wall(p, "x", x1, (z0, z1), (y0, y1), [((-0.24, 0.30), look)], -1, "pale")
    # The ammunition boxes under the breech
    p.box((-0.36, 1.92, 0.08), (-0.14, 2.10, 0.45), "edge", "edge")
    # A panel and hand grips each
    for x in (GUNNER[0], COMMANDER[0]):
        p.box((x - 0.20, 2.02, 0.36), (x + 0.20, 2.29, 0.45), "edge", "edge")
        p.face([(x + 0.19, 2.03, 0.358), (x - 0.19, 2.03, 0.358), (x - 0.19, 2.28, 0.358), (x + 0.19, 2.28, 0.358)],
               [(1, 1), (0, 1), (0, 0), (1, 0)], "panel", FLAT)
        p.box((x - 0.14, 1.88, 0.24), (x + 0.14, 1.93, 0.45), "chassis")
        for dx in (-0.13, 0.09):
            p.box((x + dx, 1.86, 0.20), (x + dx + 0.04, 2.02, 0.25), "rubber")
        seat(p, (x, GUNNER[1], GUNNER[2]), burnt)
        p.box((x - 0.05, y0, -0.15), (x + 0.05, 1.28, -0.05), "chassis")
    p.box((-0.34, 2.72, -0.40), (-0.16, 2.76, -0.22), "glow")


# --- Running gear -------------------------------------------------------------------------------

def turned(s: Sheet, name: str, radius: float, face: str, half: float = 0.20) -> Part:
    """A pair of wheels on one hub with a gap for the track's guides. Turns about X, and its best side looks along +X."""
    p = Part(name, s)
    at = frame((0, 0, 0), "x")
    for a, b in ((-half, -0.05), (0.05, half)):
        p.lathe([("rubber", [(radius, a), (radius, b)])], at, 18)
        p.disc(face, radius, b, at, 18, bulge=-0.05 if b == half else 0.0)
        p.disc(face, radius, -a, frame((0, 0, 0), "-x"), 18)
    p.lathe([("chassis", [(0.07, -0.05), (0.07, 0.05)])], at, 8)
    p.lathe([("chassis", [(0.075, half - 0.05), (0.07, half + 0.04), (0.0, half + 0.05)])], at, 10)
    return p


def sprocket(s: Sheet) -> Part:
    p = turned(s, "bradley_sprocket", 0.25, "hub", 0.18)
    for i in range(11):
        turn = Matrix.Rotation(i / 11 * math.tau, 4, "X")
        for x in (-0.18, 0.13):
            p.box((x, 0.23, -0.035), (x + 0.05, 0.31, 0.035), "chassis", at=turn)
    return p


def link(s: Sheet) -> Part:
    p = Part("bradley_link", s)
    p.box((-0.26, -0.02, -0.066), (0.26, 0.02, 0.066), "link", "link")
    for x in (-0.23, 0.03):
        p.box((x, -SHOE / 2, -0.05), (x + 0.20, -0.02, 0.05), "pad", "pad")
    p.box((-0.025, 0.02, -0.03), (0.025, 0.085, 0.03), "link", "link")
    return p


def yoke(s: Sheet) -> Part:
    """What a Bradley's driver steers with. Faces them along -Z and turns about Z."""
    p = Part("bradley_steering", s)
    p.box((-0.17, -0.018, -0.015), (0.17, 0.018, 0.015), "chassis", "chassis")
    p.box((-0.05, -0.05, -0.02), (0.05, 0.05, 0.02), "edge", "edge")
    for side in (1, -1):
        x0, x1 = span(side, 0.15, 0.19)
        p.box((x0, -0.05, -0.02), (x1, 0.12, 0.02), "rubber")
    return p


def loop(rolled: float = 0.0):
    """Where every link lies on level ground: the same as TrackPath, for previews and the wreck."""
    half = SHOE / 2
    circles = [(z, y, r + half) for z, y, r in (SPROCKET, *ROLLERS, IDLER)] + [
        (z, WHEEL + SHOE, WHEEL + half) for z in reversed(WHEELS)]
    points = []
    n = len(circles)

    def outward(a, b):
        dz, dy = b[0] - a[0], b[1] - a[1]
        return math.atan2(dy, dz) - math.acos(max(-1, min(1, (a[2] - b[2]) / math.hypot(dz, dy))))
    for i, c in enumerate(circles):
        first = outward(circles[i - 1], c)
        turn = (outward(c, circles[(i + 1) % n]) - first) % math.tau
        steps = 0 if turn > math.pi else math.ceil(turn / math.radians(12))
        points += [(c[0] + math.cos(first + (turn * k / steps if steps else 0)) * c[2],
                    c[1] + math.sin(first + (turn * k / steps if steps else 0)) * c[2]) for k in range(steps + 1)]
    points.append(points[0])
    lengths = [math.dist(a, b) for a, b in zip(points, points[1:])]
    pitch = sum(lengths) / LINKS
    s, at, done = rolled % pitch, 0, 0.0
    for i in range(LINKS):
        while at < len(lengths) - 1 and done + lengths[at] < s:
            done += lengths[at]
            at += 1
        t = (s - done) / lengths[at] if lengths[at] else 0
        a, b = points[at], points[at + 1]
        yield Matrix.Translation((0, a[1] + (b[1] - a[1]) * t, a[0] + (b[0] - a[0]) * t)) @ Matrix.Rotation(
            -math.atan2(b[1] - a[1], b[0] - a[0]), 4, "X")
        s += pitch


def running_gear(s: Sheet) -> dict[str, Part]:
    return {"wheel": turned(s, "bradley_wheel", WHEEL, "wheel"), "sprocket": sprocket(s),
            "idler": turned(s, "bradley_idler", IDLER[2], "hub", 0.18), "link": link(s)}


def wheels_at(gear: dict[str, Part]):
    for side in (1, -1):
        turn = Matrix.Identity(4) if side > 0 else Matrix.Rotation(math.pi, 4, "Y")
        for part, z, y in [("wheel", z, WHEEL + SHOE) for z in WHEELS] + [("sprocket", *SPROCKET[:2]), ("idler", *IDLER[:2])]:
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


def write_png(path, width: int, height: int, pixels) -> None:
    """``pixels`` run from the bottom row up, red, green, blue and how solid."""
    image = bpy.data.images.new(path.stem, width, height, alpha=True)
    image.colorspace_settings.name = "sRGB"
    image.pixels.foreach_set(pixels)
    image.filepath_raw = str(path)
    image.file_format = "PNG"
    image.save()


def icon(name: str, rows, colours) -> None:
    pixels = []
    for row in reversed(rows):
        for c in row:
            pixels += [int(colours[c][i:i + 2], 16) / 255 for i in (0, 2, 4)] + [1.0] if c in colours else [0.0] * 4
    write_png(ASSETS / "textures" / "item" / f"{name}.png", 16, 16, pixels)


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
    whole, door, steer, gear, wrecked = hull(sheet), ramp(sheet), yoke(sheet), running_gear(sheet), wreck(burnt)
    top, scorched_top = turret_parts(sheet), turret_parts(burnt, True)
    tow = tow_parts(sheet)
    for part in [*tow, whole, door, steer, *gear.values(), wrecked, *top, *scorched_top, needle(sheet, "bradley_needle"), *shutters(sheet), *glass()]:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    if "preview" in sys.argv:
        new_scene()
    save_pictures()
    image = sheet.save(ASSETS / "textures" / "entity" / "bradley.png")
    scorched = burnt.save(ASSETS / "textures" / "entity" / "bradley_wreck.png")
    if "preview" not in sys.argv:
        return
    mat = material(image)

    def bradley(at: Matrix, opened: float, turn: float = 0.0, up: float = 0.0, out: float = 0.0) -> None:
        place(whole, mat, at)
        for part, there in turret_at(top, turn, up):
            place(part, mat, at @ there)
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
        ((0.15, 2.48, 0.0), (0.15, 2.38, 1.0), 18), ((0.74, 1.80, -2.05), (-1.2, 1.5, -2.0), 18),
        ((-3.4, 3.0, 6.6), (-9, 1.2, 0), 40), ((0.4, 5.4, 6.8), (0, 1.4, 0), 40), ((14.2, 3.6, 4.0), (9, 2.0, 0), 34), ((21.4, 4.0, 4.6), (18.6, 2.6, 0.6), 34),
        ((20.4, 3.9, 4.0), (19.2, 3.4, 2.6), 40), ((3.6, 3.4, 2.6), (0.8, 2.3, 0), 34), ((20.6, 3.9, -3.6), (18.4, 2.6, 0), 34)])


main()
