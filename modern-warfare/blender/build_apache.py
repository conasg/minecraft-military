"""
The AH-64D Apache: a narrow hull with its two seats one behind the other, engines on its shoulders, stub wings, a long
tail and four blades. Faces +Z with +X its left, origin on the ground below the main rotor. Numbers shared with the game
are in Vehicles.APACHE.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_apache.py [-- preview]
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
import bpy  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from cockpit_kit import cable, handle, inside_sheet, moving_parts, panel_mesh, place_moving, read_layout  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import FLAT, Hide, Livery, buckle, burn, icon, one_colour, quad, rim, span, window_panes, write_png  # noqa: E402

DRAB, DARK, STEEL = "4b4f3c", "3a3e30", "3a3d3e"
SEED = 6464
Y = 400
LIVERY = Livery((-10.2, 4.9), (0.3, 4.0), 2.7, {"side": (0, 0), "top": (0, 150), "front": (610, 0), "rear": (610, 150)})

# Shared with Vehicles.APACHE
HUB, RADIUS = (0, 3.75, 0), 7.3
TAIL, TAIL_RADIUS = (0.32, 3.15, -9.35), 1.4
MAIN_WHEEL, TAIL_WHEEL = (1.02, 0.36, 1.3), (0, 0.23, -9.3)
GUN, MUZZLE = (0, 0.80, 2.62), 1.46
PODS, POD_FRONT = [(2.25, 0.96, -0.18), (-2.25, 0.96, -0.18)], 0.86
MISSILES = [(side * (1.45 + (-0.17 if row % 2 == 0 else 0.17)), 1.02 if row < 2 else 0.70, -0.15) for row in range(4) for side in (1, -1)]
PILOT, GUNNER = (0, 1.60, 1.35), (0, 1.12, 2.75)
STICK = (0, 1.20, 1.88)
SILL = 1.86

# The hull from nose to tail: (z, half its width, bottom, top)
HULL = [(4.05, 0.30, 1.16, 1.60), (3.85, 0.42, 1.02, 1.74), (3.55, 0.50, 0.95, SILL), (2.30, 0.54, 0.93, SILL), (0.95, 0.56, 0.93, SILL),
        (-2.40, 0.55, 0.98, 2.00), (-3.60, 0.42, 1.22, 2.06), (-6.40, 0.30, 1.44, 2.10), (-9.00, 0.22, 1.60, 2.12), (-9.70, 0.14, 1.72, 2.06)]
# Panes of the canopy, seen from outside: lower left, lower right, upper right, upper left
PANES = {
    "windscreen": [(0.44, 1.90, 3.52), (-0.44, 1.90, 3.52), (-0.40, 2.36, 3.05), (0.40, 2.36, 3.05)],
    "pilot_screen": [(0.42, 2.46, 2.28), (-0.42, 2.46, 2.28), (-0.39, 2.78, 2.02), (0.39, 2.78, 2.02)],
    "gunner_left": [(0.50, 1.90, 2.34), (0.50, 1.90, 3.40), (0.46, 2.36, 2.96), (0.46, 2.36, 2.34)],
    "pilot_left": [(0.50, 1.90, 1.02), (0.50, 1.90, 2.20), (0.455, 2.78, 1.94), (0.455, 2.78, 1.02)],
    "roof_gunner": [(0.40, 2.42, 2.98), (-0.40, 2.42, 2.98), (-0.40, 2.42, 2.36), (0.40, 2.42, 2.36)],
    "roof_pilot": [(0.40, 2.84, 1.94), (-0.40, 2.84, 1.94), (-0.40, 2.84, 1.02), (0.40, 2.84, 1.02)]}
for left in ("gunner_left", "pilot_left"):
    PANES[left.replace("left", "right")] = [(-x, y, z) for x, y, z in (PANES[left][1], PANES[left][0], PANES[left][3], PANES[left][2])]


# --- Paint --------------------------------------------------------------------------------------

def paint() -> Sheet:
    s = Sheet(SEED, 1024)
    s.region("drab", 0, Y, 64, 64, DRAB, 0.03)
    s.region("dark_drab", 64, Y, 64, 64, DARK, 0.04)
    s.region("chassis", 128, Y, 64, 32, STEEL, 0.05, 2).rows([8, 24], 0.75)
    s.region("rubber", 128, Y + 32, 24, 24, "1f2121", 0.06)
    s.region("bright", 152, Y + 32, 16, 32, "a9adab", 0.05).cols((3, 11), 0.8)
    s.region("stripe", 184, Y + 32, 8, 8, "c9a832", 0.04)
    s.region("dark", 168, Y + 32, 16, 16, "0b0b0a", 0)
    s.region("lamp", 192, Y, 16, 16, "8b8d86", 0).radial([(1.0, "5a5c58"), (0.82, "e9e4c8"), (0.4, "fffbe8")])
    s.region("lens", 208, Y, 32, 32, "20262b", 0).radial([(1.0, "15181a"), (0.8, "2b3a46"), (0.55, "3f5a6d"), (0.25, "8fb2c4")])
    tread = s.region("tread", 192, Y + 32, 128, 24, "1f2121", 0.08)
    tread.rows((6, 12, 18), 0.55)
    s.region("tyre", 320, Y, 48, 48, "1f2121", 0.05).radial([
        (1.0, "202122"), (0.93, "2b2c2d"), (0.66, "1a1b1b"), (0.58, "c4c6bd"), (0.46, "8d9088"), (0.18, STEEL)])
    s.region("rim", 368, Y, 40, 40, DARK, 0.05).radial([(1.0, "1b1c1c"), (0.92, "b4b7ae"), (0.6, "8d9088"), (0.24, STEEL)])
    # A blade is seen flat on: its nose has a strip of bare metal, and its tip a band of yellow
    blade = s.region("blade", 0, Y + 64, 256, 16, "2a2d28", 0.05, 1)
    blade.rect(0, 0, 256, 2, "77796f").rect(244, 0, 7, 16, "b99a34")
    for x in range(24, 240, 24):
        blade.tint(x, 2, 1, 14, 0.75)
    fan = s.region("intake", 408, Y, 40, 40, "0d0e0e", 0.03)
    fan.radial([(1.0, "3a3d33"), (0.9, "121313"), (0.3, "2c2e2b")])
    for k in range(18):
        a = k / 18 * math.tau
        for r in range(7, 17):
            fan.rect(round(20 + math.cos(a) * r), round(20 + math.sin(a) * r), 1, 1, "2f3230")
    grille = s.region("grille", 448, Y, 32, 32, "161815", 0)
    for y in range(1, 32, 4):
        grille.rect(0, y, 32, 2, "343a2b")
    details(s)
    return s


def details(s: Sheet) -> None:
    LIVERY.paint(s, SEED, one_colour(np.random.default_rng(SEED), DRAB))
    spot, outline = LIVERY.spot, LIVERY.outline
    px = 1 / LIVERY.texels
    # Side: frames of the hull, doors in the long bays, steps, exhaust stains, tail joints
    for z in (3.5, 2.3, 0.9, -1.2, -2.4, -3.6, -4.9, -6.4, -7.7, -8.9):
        spot("side", z, 0.95, px, 1.2, 0.72)
        spot("side", z + px, 0.95, px, 1.2, 1.12)
    for z, w in ((2.0, 0.75), (1.0, 0.85), (0.0, 0.85), (-1.0, 0.85), (-2.0, 0.85)):
        outline("side", z, 1.10, w, 0.42)
        for k in (0.12, w - 0.16):
            spot("side", z + k, 1.46, 0.05, 0.03, colour="1e1f1d")
    for z in (3.0, 1.7):
        spot("side", z, 1.02, 0.16, 0.06, colour="16181a")
    for i in range(6):
        spot("side", -2.35 + i * 0.05, 2.1, 0.03, 0.4, 0.6)
    for i in range(24):
        spot("side", -2.4 - i * 0.09, 1.95, 0.09, 0.45, 1 - 0.36 * (1 - i / 24))
    outline("side", -1.9, 2.12, 1.9, 0.44)
    for z in (-1.4, -0.9, -0.4):
        spot("side", z, 2.12, px, 0.44, 0.68)
    outline("side", -9.5, 2.3, 0.45, 0.9)
    spot("side", -9.72, 2.1, 0.06, 1.45, 0.75)
    for z in np.arange(-8.6, -3.6, 0.26):
        spot("side", z, 2.02, px, px, 0.5)
        spot("side", z, 1.68, px, px, 0.5)
    # Top: walkways, hatches, the seam down the tail and across the wings
    spot("top", -9.4, 0, 6.8, px, 0.6)
    outline("top", -2.1, -0.95, 1.8, 0.42)
    outline("top", -2.1, 0.53, 1.8, 0.42)
    for side in (1.25, 1.95, -1.27, -1.97):
        spot("top", -0.66, side, 0.94, px, 0.6)
    for x in (0.7, -2.5):
        outline("top", -0.3, x, 0.34, 1.8, 0.75)
    outline("front", -0.95, 1.1, 0.35, 0.36)
    outline("front", 0.60, 1.1, 0.35, 0.36)


# --- The outside --------------------------------------------------------------------------------

def ring(half: float, low: float, high: float):
    """Half a turn's worth of corners of the hull at one place, from the bottom to the top on the left."""
    tall = high - low
    return [(half * 0.62, low), (half, low + tall * 0.24), (half, high - tall * 0.16), (half * 0.80, high)]


def skin(hide: Hide, sections, bare=lambda z0, z1: False) -> None:
    """A tube of flat panels through sections of (z, half width, bottom, top). ``bare`` leaves the top open."""
    for (z0, *a), (z1, *b) in zip(sections, sections[1:]):
        ra, rb = ring(*a), ring(*b)
        la, lb = ra + [(-x, y) for x, y in reversed(ra)], rb + [(-x, y) for x, y in reversed(rb)]
        cy = (a[1] + a[2]) / 2
        for i in range(8):
            j = (i + 1) % 8
            if i == 3 and bare(z0, z1):
                continue
            mx, my = (la[i][0] + la[j][0]) / 2, (la[i][1] + la[j][1]) / 2
            hide.quad([(*la[i], z0), (*la[j], z0), (*lb[j], z1), (*lb[i], z1)], (mx, (my - cy) * 1.2, 0))
    for (z, *a), way in ((sections[0], 1), (sections[-1], -1)):
        pts = ring(*a)
        for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
            hide.quad([(x0, y0, z), (-x0, y0, z), (-x1, y1, z), (x1, y1, z)], (0, 0, way))


def tube(hide: Hide, x: float, y: float, sections, sides: int = 10) -> None:
    """A round body along z, painted like the rest. Sections are (z, half width, half height)."""
    def corners(z, w, h):
        return [(x + math.cos(i / sides * math.tau) * w, y + math.sin(i / sides * math.tau) * h, z) for i in range(sides)]
    for a, b in zip(sections, sections[1:]):
        ra, rb = corners(*a), corners(*b)
        for i in range(sides):
            j = (i + 1) % sides
            hide.quad([ra[i], ra[j], rb[j], rb[i]], ((ra[i][0] + ra[j][0]) / 2 - x, (ra[i][1] + ra[j][1]) / 2 - y, 0))


def beam(p: Part, a, b, thick: float = 0.022, region: str = "dark_drab") -> None:
    """A square bar from a to b."""
    a, b = Vector(a), Vector(b)
    turn = (b - a).to_track_quat("Y", "Z").to_matrix().to_4x4()
    p.box((-thick, 0, -thick), (thick, (b - a).length, thick), region, region, at=Matrix.Translation(a) @ turn)


def canopy(p: Part) -> None:
    """The bars between the panes."""
    done = set()
    for name, pane in PANES.items():
        for a, b in zip(pane, pane[1:] + pane[:1]):
            key = frozenset(tuple(round(c, 2) for c in q) for q in (a, b))
            if key not in done:
                done.add(key)
                beam(p, a, b)
    # What closes the gaps: over the gunner's head to the pilot's screen, and behind both
    for side in (1, -1):
        quad(p, [(side * 0.46, 2.36, 2.34), (side * 0.50, 1.90, 2.34), (side * 0.50, 1.90, 2.20), (side * 0.455, 2.40, 2.20)], "dark_drab", (side, 0, 0))
        quad(p, [(side * 0.46, 2.36, 2.98), (side * 0.40, 2.42, 2.98), (side * 0.40, 2.42, 2.28), (side * 0.46, 2.36, 2.28)], "dark_drab", (side, 1, 0))
        quad(p, [(side * 0.455, 2.78, 2.00), (side * 0.40, 2.84, 1.94), (side * 0.40, 2.84, 0.95), (side * 0.455, 2.78, 0.95)], "dark_drab", (side, 1, 0))
        quad(p, [(side * 0.42, 2.44, 2.28), (side * 0.455, 2.40, 2.22), (side * 0.455, 2.78, 1.96), (side * 0.39, 2.80, 2.00)], "dark_drab", (side, 0, 0.4))
    quad(p, [(0.42, 2.42, 2.36), (-0.42, 2.42, 2.36), (-0.42, 2.46, 2.28), (0.42, 2.46, 2.28)], "dark_drab", (0, 1, 0.3))
    quad(p, [(0.39, 2.78, 2.02), (-0.39, 2.78, 2.02), (-0.40, 2.84, 1.94), (0.40, 2.84, 1.94)], "dark_drab", (0, 1, 1))
    quad(p, [(0.40, 2.36, 3.05), (-0.40, 2.36, 3.05), (-0.40, 2.42, 2.98), (0.40, 2.42, 2.98)], "dark_drab", (0, 1, 1))
    quad(p, [(0.50, SILL, 3.56), (-0.50, SILL, 3.56), (-0.44, 1.90, 3.52), (0.44, 1.90, 3.52)], "dark_drab", (0, 1, 1))


def body(s: Sheet, name: str = "apache", burnt: bool = False) -> Part:
    p = Part(name, s)
    hide = Hide(p, LIVERY)
    skin(hide, HULL, lambda z0, z1: z0 <= 3.55 and z1 >= 0.95)
    for side in (1, -1):
        # The long bays for electronics along both sides
        a, b = span(side, 0.50, 0.94)
        hide.plate([(2.95, 1.24), (2.45, 1.58), (-2.10, 1.62), (-2.65, 1.30), (-2.15, 1.02), (2.40, 0.99)], a, b)
        # The sill beside the seats
        a, b = span(side, 0.40, 0.505)
        hide.quad([(a, SILL, 0.95), (b, SILL, 0.95), (b, SILL, 3.55), (a, SILL, 3.55)], (0, 1, 0))
        quad(p, [(side * 0.505, SILL - 0.06, 0.95), (side * 0.505, SILL - 0.06, 3.52), (side * 0.50, 1.90, 3.44), (side * 0.50, 1.90, 0.95)], "dark_drab", (side, 0, 0))
        # An engine, its intake in front and three flat pipes behind that cool the exhaust
        x = side * 0.86
        tube(hide, x, 2.34, [(0.52, 0.26, 0.28), (0.30, 0.33, 0.36), (-1.55, 0.33, 0.36), (-2.05, 0.26, 0.30)])
        p.disc("intake", 0.27, 0.0, frame((x, 2.34, 0.525), "z"), 10)
        for i in range(3):
            lean = Matrix.Translation((x + side * (0.05 + i * 0.06), 2.17 + i * 0.17, -2.05)) @ Matrix.Rotation(math.radians(-side * 24), 4, "Y")
            p.box((-0.15, -0.065, -0.42), (0.15, 0.065, 0.10), "chassis", "chassis", at=lean)
            p.box((-0.12, -0.045, -0.425), (0.12, 0.045, -0.40), "dark", "dark", at=lean)
        # A stub wing with two pylons: the inner one carries a rack for four missiles, the outer a pod of rockets
        x0, x1 = span(side, 0.80, 2.60)
        hide.box((x0, 1.54, -0.66), (x1, 1.68, 0.28))
        a, b = span(side, 2.60, 2.66)
        hide.box((a, 1.50, -0.60), (b, 1.72, 0.22))
        for along in (1.45, 2.25):
            a, b = span(side, along - 0.06, along + 0.06)
            hide.box((a, 1.26, -0.52), (b, 1.54, 0.16))
            p.box((a - 0.02, 1.20, -0.45), (b + 0.02, 1.27, 0.08), "chassis", "chassis")
        a, b = span(side, 1.41, 1.49)
        p.box((a, 0.62, -0.62), (b, 1.22, 0.34), "chassis", "chassis")
        for high in (1.02, 0.70):
            a, b = span(side, 1.24, 1.66)
            p.box((a, high + 0.095, -0.60), (b, high + 0.125, 0.30), "dark_drab", "dark_drab")
        p.box((min(side * 2.62, side * 2.70), 1.58, 0.0), (max(side * 2.62, side * 2.70), 1.64, 0.10), "bright")
        # The leg of a wheel, trailing back from the hull, and its shock strut
        wx, wy, wz = side * MAIN_WHEEL[0], MAIN_WHEEL[1], MAIN_WHEEL[2]
        beam(p, (side * 0.52, 1.08, 2.02), (wx - side * 0.17, wy, wz), 0.055, "drab")
        beam(p, (side * 0.56, 1.62, 1.18), (wx - side * 0.17, wy + 0.02, wz), 0.040, "drab")
        p.box((wx - side * 0.17 - 0.05, wy - 0.05, wz - 0.05), (wx - side * 0.17 + 0.05, wy + 0.05, wz + 0.05), "chassis")
        # Steps and a rail for climbing in
        p.box((min(side * 0.94, side * 1.02), 1.02, 1.70), (max(side * 0.94, side * 1.02), 1.05, 1.95), "chassis")
        handle(p, (side * 0.56, 1.80, 1.35), (side * 0.56, 1.80, 1.75), (side * 0.05, 0, 0), "dark_drab" if burnt else "chassis")
    # The deck behind the canopy that carries the rotor
    skin(hide, [(0.95, 0.47, 1.80, 2.86), (0.40, 0.55, 1.80, 3.02), (-1.20, 0.55, 1.80, 3.02), (-2.30, 0.45, 1.85, 2.62), (-3.70, 0.22, 1.95, 2.16)])
    p.box((-0.30, 3.00, -0.45), (0.30, 3.12, 0.35), "dark_drab", "dark_drab", 0.06)
    p.lathe([("chassis", [(0.16, 3.05), (0.11, 3.30), (0.11, 3.95)])], frame((0, 0, 0), "y"), 10)
    for a in (30, 150, 270):
        beam(p, (math.sin(math.radians(a)) * 0.26, 3.10, math.cos(math.radians(a)) * 0.26), (math.sin(math.radians(a)) * 0.10, 3.52, math.cos(math.radians(a)) * 0.10), 0.02, "chassis")
    # The radar over the rotor
    if not burnt:
        p.lathe([("drab", [(0.10, 3.94), (0.30, 4.00), (0.60, 4.05), (0.68, 4.16), (0.66, 4.30), (0.50, 4.41), (0.22, 4.46), (0.0, 4.47)])], frame((0, 0, 0), "y"), 18)
    if not burnt:
        canopy(p)
    nose(p, hide, burnt)
    tail(p, hide)
    return p


def nose(p: Part, hide: Hide, burnt: bool) -> None:
    """The gunner's and the pilot's eyes in the nose, the lamps, and the gun beneath."""
    p.lathe([("dark_drab", [(0.0, -0.40), (0.23, -0.40), (0.26, -0.34), (0.26, 0.34), (0.23, 0.40), (0.0, 0.40)])], frame((0, 1.28, 4.16), "x"), 12)
    p.box((-0.13, 1.00, 4.02), (0.13, 1.60, 4.34), "drab", "drab", 0.04)
    for x, r in ((0.27, 0.095), (-0.27, 0.075)):
        p.lathe([("chassis", [(r + 0.02, 0.0), (r + 0.02, 0.05), (r, 0.05), (r, 0.03)])], frame((x, 1.30, 4.38), "z"), 12)
        p.disc("lens", r, 0.03, frame((x, 1.30, 4.38), "z"), 12)
    p.box((-0.10, 1.62, 3.98), (0.10, 1.80, 4.18), "dark_drab", "dark_drab", 0.03)
    p.disc("lens", 0.062, 0.0, frame((0, 1.71, 4.185), "z"), 10)
    for x in (0.13, -0.13):
        p.lathe([("chassis", [(0.0, -0.10), (0.095, -0.09), (0.095, 0.0), (0.08, 0.0)])], frame((x, 0.96, 3.62), "z"), 10)
        p.disc("lamp", 0.082, -0.004, frame((x, 0.96, 3.62), "z"), 10)
    p.lathe([("chassis", [(0.17, 0.98), (0.17, 0.92), (0.0, 0.92)][::-1])], frame((0, 0, GUN[2]), "y"), 10)
    if burnt:
        for part in gun_parts(p.sheet):
            p.faces += [([v + Vector(GUN) for v in pts], uvs) for pts, uvs in part.faces]


def gun_parts(s: Sheet) -> list[Part]:
    """The cradle under the nose, which turns, and the 30 mm gun in it, which tips. Both about GUN."""
    mount, gun = Part("apache_gun_mount", s), Part("apache_gun", s)
    mount.lathe([("chassis", [(0.0, 0.07), (0.15, 0.07), (0.15, 0.13), (0.0, 0.13)])], frame((0, 0, 0), "y"), 10)
    for x in (0.115, -0.115):
        mount.box((x - 0.018, -0.07, -0.13), (x + 0.018, 0.10, 0.15), "dark_drab", "dark_drab")
        mount.lathe([("chassis", [(0.0, -0.028), (0.05, -0.024), (0.05, 0.024), (0.0, 0.028)])], frame((x, 0, 0), "x"), 8)
    gun.box((-0.085, -0.085, -0.38), (0.085, 0.075, 0.26), "chassis", "chassis", 0.02)
    gun.box((-0.062, 0.075, -0.24), (0.062, 0.115, 0.02), "dark_drab", "dark_drab")
    # The drive for the chain, on the side, and the chute the rounds come down
    gun.box((0.085, -0.055, -0.26), (0.098, 0.035, 0.06), "dark_drab", "dark_drab")
    gun.lathe([("bright", [(0.0, 0.0), (0.022, 0.0), (0.022, 0.05), (0.0, 0.05)])], frame((0.0, -0.03, -0.43), "z"), 8)
    gun.lathe([("chassis", [(0.0, 0.24), (0.046, 0.25), (0.046, 0.56), (0.028, 0.60), (0.028, MUZZLE - 0.18), (0.041, MUZZLE - 0.17),
                            (0.041, MUZZLE), (0.020, MUZZLE), (0.020, MUZZLE - 0.08), (0.0, MUZZLE - 0.08)])], frame((0, 0, 0), "z"), 10)
    # The two rods of the recoil springs beside the barrel
    for x in (0.066, -0.066):
        gun.lathe([("bright", [(0.0, 0.24), (0.013, 0.24), (0.013, 0.50), (0.0, 0.50)])], frame((x, -0.02, 0), "z"), 6)
    return [mount, gun]


def store_parts(s: Sheet) -> list[Part]:
    """A pod for nineteen rockets, about where it tips; the nose of one rocket in its tube; and a missile about its middle."""
    pod, rocket, missile = Part("apache_pod", s), Part("apache_pod_rocket", s), Part("hunter_missile", s)
    front, back = POD_FRONT, POD_FRONT - 1.66
    pod.lathe([("drab", [(0.170, back), (0.200, back + 0.06), (0.200, front - 0.04), (0.192, front)])], frame((0, 0, 0), "z"), 16)
    pod.disc("chassis", 0.192, 0.0, frame((0, 0, front), "z"), 16)
    pod.disc("dark", 0.170, 0.0, frame((0, 0, back), "-z"), 16)
    for z in (-0.35, 0.18):
        pod.lathe([("dark_drab", [(0.200, z - 0.025), (0.206, z - 0.02), (0.206, z + 0.02), (0.200, z + 0.025)])], frame((0, 0, 0), "z"), 16)
    pod.box((-0.035, 0.19, -0.42), (0.035, 0.25, 0.24), "chassis", "chassis")
    holes = [(0.0, 0.0)] + [(math.sin(2 * math.pi * i / (6 * ring)) * ring * 0.078, math.cos(2 * math.pi * i / (6 * ring)) * ring * 0.078)
                            for ring in (1, 2) for i in range(6 * ring)]
    for x, y in holes:
        pod.disc("dark", 0.032, 0.0, frame((x, y, front + 0.003), "z"), 8)
    rocket.lathe([("drab", [(0.028, 0.004), (0.027, 0.045)]), ("bright", [(0.027, 0.045), (0.012, 0.085), (0.0, 0.092)])], frame((0, 0, 0), "z"), 6)

    missile.lathe([("dark_drab", [(0.0, -0.80), (0.070, -0.80), (0.088, -0.76), (0.088, 0.46)]), ("stripe", [(0.0885, 0.46), (0.0885, 0.50)]),
                   ("dark_drab", [(0.088, 0.50), (0.088, 0.62)]), ("lens", [(0.088, 0.62), (0.080, 0.70), (0.055, 0.77), (0.0, 0.80)])],
                  frame((0, 0, 0), "z"), 10)
    missile.disc("dark", 0.058, 0.0, frame((0, 0, -0.803), "-z"), 8)
    for i in range(4):  # Four fins at the back and four small ones ahead of the middle, set on the slant
        turn = Matrix.Rotation(math.radians(45 + 90 * i), 4, "Z")
        missile.box((0.086, -0.006, -0.78), (0.150, 0.006, -0.48), "chassis", "chassis", at=turn)
        missile.box((0.086, -0.005, 0.18), (0.120, 0.005, 0.32), "chassis", "chassis", at=turn)
    return [pod, rocket, missile]


def tail(p: Part, hide: Hide) -> None:
    fin = [(-8.35, 2.08), (-9.02, 3.30), (-9.22, 3.66), (-9.72, 3.66), (-9.80, 3.40), (-9.80, 1.80), (-9.40, 1.62)]
    hide.plate(fin, -0.07, 0.07)
    # The flat tailplane, which tips with speed on the real one
    hide.box((-1.68, 1.52, -9.98), (1.68, 1.58, -9.32))
    # The gearbox of the tail rotor
    p.lathe([("dark_drab", [(0.0, -0.10), (0.13, -0.08), (0.15, 0.06), (0.09, 0.16), (0.045, 0.18), (0.045, 0.32)])], frame((0, TAIL[1], TAIL[2]), "x"), 10)
    # The tail wheel's fork
    beam(p, (0, 1.72, -9.05), (0, 0.60, -9.28), 0.045, "drab")
    for x in (0.085, -0.085):
        p.box((x - 0.012, TAIL_WHEEL[1] - 0.03, -9.33), (x + 0.012, 0.62, -9.25), "chassis")
    p.box((-0.10, 0.56, -9.34), (0.10, 0.63, -9.22), "chassis")
    p.disc("lamp", 0.04, 0.0, frame((0, 3.60, -9.735), "-z"), 8, bulge=0.02)
    beam(p, (0, 2.12, -5.2), (0, 2.55, -5.35), 0.012, "rubber")


def rotor(s: Sheet) -> list[Part]:
    """The middle of the main rotor, one blade reaching along +X, what is left when it breaks, and the whole tail rotor."""
    hub = Part("apache_rotor_hub", s)
    hub.lathe([("chassis", [(0.0, -0.12), (0.22, -0.11), (0.27, -0.03), (0.27, 0.05), (0.20, 0.10), (0.12, 0.10)])], frame((0, 0, 0), "y"), 12)
    for i in range(4):
        turn = Matrix.Rotation(i * math.pi / 2, 4, "Y")
        hub.box((0.18, -0.055, -0.10), (0.72, 0.045, 0.10), "chassis", "chassis", at=turn)
        hub.lathe([("bright", [(0.035, -0.30), (0.035, 0.02), (0.0, 0.03)])], turn @ frame((0.34, 0, 0.17), "y"), 6)

    def blade(name: str, reach: float) -> Part:
        p = Part(name, s)
        lean = Matrix.Rotation(math.radians(-5), 4, "X")
        t, front, back = 0.028, 0.16, -0.37
        steps = [(0.55, 0.45), (1.10, 1.0), (min(reach, 6.85), 1.0)] + ([(7.30, 1.0)] if reach > 7 else [])
        for (x0, w0), (x1, w1) in zip(steps, steps[1:]):
            swept = 0.16 if x1 > 7 else 0.0
            u0, u1 = x0 / 7.3, x1 / 7.3
            nose0, nose1 = (x0, 0, front * w0), (x1, 0, front * w1 - swept)
            for up in (1, -1):
                mid0, mid1 = (x0, up * t, 0.02 * w0), (x1, up * t * (0.6 if swept else 1), 0.02 * w1 - swept)
                end0, end1 = (x0, 0, back * w0), (x1, 0, back * w1 - swept * 0.6)
                for a, b, c, d, v0, v1 in ((nose0, nose1, mid1, mid0, 0.0, 0.26), (mid0, mid1, end1, end0, 0.26, 1.0)):
                    pts, uv = [a, b, c, d], [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
                    p.face(pts[::up], uv[::up], "blade", lean)
        p.box((0.40, -0.035, -0.09), (0.95, 0.035, 0.09), "chassis", "chassis")
        return p

    small = Part("apache_rotor_tail", s)
    # Two pairs that cross like open scissors, as on the real one
    for i, angle in enumerate((0, 180, 55, 235)):
        turn = Matrix.Rotation(math.radians(angle), 4, "X") @ Matrix.Rotation(math.radians(9), 4, "Y")
        x = 0.05 if i < 2 else -0.05
        small.box((x - 0.014, 0.16, -0.125), (x + 0.014, TAIL_RADIUS, 0.125), "rubber", "rubber", at=turn)
        small.box((x - 0.016, TAIL_RADIUS - 0.14, -0.127), (x + 0.016, TAIL_RADIUS - 0.06, 0.127), "bright", "bright", at=turn)
        small.box((x - 0.03, 0.0, -0.05), (x + 0.03, 0.30, 0.05), "chassis", "chassis", at=turn)
    small.lathe([("chassis", [(0.0, -0.10), (0.09, -0.09), (0.09, 0.09), (0.0, 0.11)])], frame((0, 0, 0), "x"), 10)
    return [hub, blade("apache_rotor_blade", RADIUS), blade("apache_rotor_stub", 1.9), small]


def disc() -> Part:
    """A flat ring one block in radius, seen from both sides, for the blur of any rotor."""
    s = Sheet(1, 32)
    s.region("blur", 0, 0, 32, 32, "000000")
    p = Part("rotor_disc", s)
    for way in ("y", "-y"):
        p.disc("blur", 1.0, 0.0, frame((0, 0, 0), way), 32)
    return p


def blur() -> None:
    pixels, n = [], 64
    for y in range(n):
        for x in range(n):
            r = math.hypot((x + 0.5) / n * 2 - 1, (y + 0.5) / n * 2 - 1)
            solid = 0 if r > 1 or r < 0.08 else 0.15 + 0.10 * (r > 0.93)
            pixels += [0.17, 0.18, 0.15, solid]
    write_png(ASSETS / "textures" / "entity" / "rotor_blur.png", n, n, pixels)


def stick(s: Sheet) -> Part:
    """The pilot's stick, which tips about its foot."""
    p = Part("apache_steering", s)
    p.lathe([("rubber", [(0.05, -0.02), (0.045, 0.05), (0.018, 0.09)]), ("chassis", [(0.016, 0.09), (0.014, 0.42)])], frame((0, 0, 0), "y"), 8)
    top = Matrix.Translation((0, 0.42, 0)) @ Matrix.Rotation(math.radians(-14), 4, "X")
    p.lathe([("rubber", [(0.018, 0.0), (0.024, 0.03), (0.020, 0.10), (0.028, 0.14), (0.0, 0.16)])], top, 8)
    p.box((-0.010, 0.145, -0.03), (0.010, 0.165, -0.01), "bright", at=top)
    return p


def smooth_wheel(s: Sheet, name: str, radius: float, half: float) -> Part:
    """An aircraft's wheel has grooves, not blocks of tread. Turns about X with its best side along +X."""
    p = Part(name, s)
    at = frame((0, 0, 0), "x")
    p.lathe([("tread", [(radius - 0.07, -half), (radius - 0.015, -half * 0.7), (radius, -half * 0.3), (radius, half * 0.3),
                        (radius - 0.015, half * 0.7), (radius - 0.07, half)])], at, 20)
    p.disc("tyre", radius - 0.07, half, at, 20, bulge=-0.03)
    p.disc("tyre", radius - 0.07, half, frame((0, 0, 0), "-x"), 20)
    p.lathe([("chassis", [(0.05, half - 0.05), (0.05, half + 0.02), (0.0, half + 0.03)])], at, 8)
    return p


# --- The inside ---------------------------------------------------------------------------------

def armchair(p: Part, x: float, y: float, z: float) -> None:
    """An armoured seat: a bucket with high sides, cushions and a harness. The hips rest at (x, y, z)."""
    p.box((x - 0.25, y - 0.14, z - 0.26), (x + 0.25, y - 0.08, z + 0.24), "edge", "edge", 0.03)
    p.box((x - 0.20, y - 0.08, z - 0.22), (x + 0.20, y, z + 0.22), "seat", "seat", 0.03)
    back = Matrix.Translation((x, y - 0.05, z - 0.24)) @ Matrix.Rotation(math.radians(-7), 4, "X")
    p.box((-0.24, 0.0, -0.09), (0.24, 0.84, -0.03), "edge", "edge", 0.03, at=back)
    for a, b in ((0.04, 0.34), (0.36, 0.66)):
        p.box((-0.19, a, -0.03), (0.19, b, 0.03), "seat", "seat", 0.02, at=back)
    p.box((-0.12, 0.69, -0.03), (0.12, 0.83, 0.03), "cushion", "cushion", 0.02, at=back)
    for side in (1, -1):
        a, b = sorted((side * 0.235, side * 0.265))
        p.box((a, 0.10, -0.05), (b, 0.62, 0.16), "edge", "edge", at=back)
        a, b = sorted((side * 0.06, side * 0.11))
        p.box((a, 0.06, 0.03), (b, 0.68, 0.036), "cable", "cable", at=back)
    p.box((-0.035, 0.05, 0.03), (0.035, 0.12, 0.05), "bright", "bright", at=back)
    p.box((x - 0.10, max(y - 0.34, 0.97), z - 0.12), (x + 0.10, y - 0.14, z + 0.10), "chassis", "chassis")


def inside(panels: list[dict]) -> tuple[Sheet, Part]:
    s = inside_sheet(6400, panels, white="4a4d48", lining="4a4e48", pale="3f433e", cloth="3b4034",
                     notes=(("BLADES", "KEEP CLEAR"), ("DIESEL", "FUEL ONLY"), ("NO STEP", "ON SILL"), ("PULL TO", "OPEN")))
    p = Part("apache_inside", s)

    def side(q0, q1, region="lining"):
        """Both side walls between two places along z, each (z, bottom, top)."""
        for k in (1, -1):
            quad(p, [(k * 0.475, q0[1], q0[0]), (k * 0.475, q1[1], q1[0]), (k * 0.475, q1[2], q1[0]), (k * 0.475, q0[2], q0[0])], region, (-k, 0, 0))

    # Two tubs, the pilot's higher than the gunner's
    side((0.97, 1.10, 1.90), (2.27, 1.10, 1.90))
    side((2.27, 0.96, 1.90), (3.50, 0.96, 1.90))
    quad(p, [(-0.475, 1.10, 0.97), (0.475, 1.10, 0.97), (0.475, 1.10, 2.27), (-0.475, 1.10, 2.27)], "floor", (0, 1, 0))
    quad(p, [(-0.475, 0.96, 2.27), (0.475, 0.96, 2.27), (0.475, 0.96, 3.50), (-0.475, 0.96, 3.50)], "floor", (0, 1, 0))
    p.box((-0.475, 0.96, 3.48), (0.475, 1.88, 3.52), "lining", "edge")
    p.box((-0.475, 1.10, 0.95), (0.475, 2.80, 0.99), "lining", "edge")
    # The armoured wall between them, under the pilot's screen
    p.box((-0.475, 0.96, 2.27), (0.475, 2.20, 2.31), "pale", "edge")
    for k in (1, -1):
        a, b = sorted((k * 0.40, k * 0.480))
        p.box((a, 1.855, 0.99), (b, 1.89, 2.27), "edge", "edge")
        p.box((a, 1.855, 2.31), (b, 1.89, 3.48), "edge", "edge")
        # Boxes of switches at each hand, wiring, map pockets
        a, b = sorted((k * 0.36, k * 0.475))
        p.box((a, 1.20, 1.62), (b, 1.56, 2.20), "can", "fuses")
        p.box((a, 1.20, 2.90), (b, 1.50, 3.40), "can", "radio")
        cable(p, [(k * 0.46, 1.72, 1.05), (k * 0.455, 1.76, 1.6), (k * 0.46, 1.70, 2.2)], 0.010, "hose")
        cable(p, [(k * 0.46, 1.62, 2.36), (k * 0.455, 1.70, 2.9), (k * 0.46, 1.66, 3.42)], 0.010, "wire" if k > 0 else "hose")
        handle(p, (k * 0.44, 2.72, 1.30), (k * 0.44, 2.72, 1.62), (-k * 0.05, -0.03, 0))
        handle(p, (k * 0.445, 2.30, 2.50), (k * 0.445, 2.30, 2.78), (-k * 0.05, -0.03, 0))
    armchair(p, PILOT[0], PILOT[1], PILOT[2])
    armchair(p, GUNNER[0], GUNNER[1], GUNNER[2])
    for panel in panels:
        panel_mesh(p, panel, 0.10)
        x, y, z = panel["at"]
        # A hood over the screens against the sun, and what carries the panel
        p.box((-0.345, y + 0.165, z + 0.02), (0.345, y + 0.180, z + 0.12), "rubber", "rubber")
        p.box((-0.16, y - 0.50, z + 0.03), (0.16, y - 0.14, z + 0.12), "pale", "edge")
    # Pedals for turning, in front of both
    for z, y in ((2.18, 1.24), (3.40, 1.10)):
        for x in (0.14, -0.14):
            p.box((x - 0.06, y, z), (x + 0.06, y + 0.12, z + 0.03), "rubber", "rubber")
            p.box((x - 0.012, y - 0.12, z), (x + 0.012, y, z + 0.02), "chassis")
    # The gunner's hand grips under the screens
    for k in (1, -1):
        p.lathe([("rubber", [(0.0, -0.06), (0.018, -0.05), (0.020, 0.03), (0.016, 0.06), (0.0, 0.065)])],
                Matrix.Translation((k * 0.13, 1.42, 3.28)) @ Matrix.Rotation(math.radians(-20), 4, "X"), 8)
    p.box((-0.14, 1.40, 3.29), (0.14, 1.43, 3.32), "chassis", "chassis")
    return s, p


# --- The rest -----------------------------------------------------------------------------------

def wreck(s: Sheet) -> Part:
    """On its belly with a broken back, its blades bent round it."""
    burnt = burn(s)
    p = body(burnt, "apache_wreck", True)
    hub, blade, stub, small = rotor(burnt)
    for i, piece in enumerate((stub, blade, stub, stub)):
        turn = Matrix.Translation(HUB) @ Matrix.Rotation(math.radians(20 + 90 * i), 4, "Y") @ Matrix.Rotation(math.radians(-16 if piece is blade else -5), 4, "Z")
        p.faces += [([turn @ v for v in pts], uvs) for pts, uvs in piece.faces]
    p.faces += [([v + Vector(HUB) for v in pts], uvs) for pts, uvs in hub.faces]
    bare = Part("", burnt)
    for y, z in ((PILOT[1], PILOT[2]), (GUNNER[1], GUNNER[2])):
        bare.box((-0.22, y - 0.12, z - 0.24), (0.22, y - 0.06, z + 0.22), "chassis", "chassis")
        bare.box((-0.22, y - 0.12, z - 0.32), (0.22, y + 0.62, z - 0.26), "chassis", "chassis")
    bare.box((-0.46, 1.0, 0.97), (0.46, 1.04, 3.48), "chassis", "chassis")
    bare.box((-0.46, 1.0, 2.26), (0.46, 2.1, 2.30), "chassis", "chassis")
    p.faces += bare.faces

    def sag(v: Vector) -> None:
        # The tail has snapped behind the engines and droops; the whole thing has sunk onto its legs
        if v.z < -3.4:
            v.y += (v.z + 3.4) * 0.17
            v.x += (v.z + 3.4) * 0.05
        v.y = max(v.y - 0.42, 0.02)
    buckle(p, 77, sag)
    return p


def icons() -> None:
    brass = {"d": "7a5a22", "e": "e0b45a", "f": "c2933c", "g": "8f6a28", "1": "6b7550", "2": "59633f", "3": "3b442b", "a": "c9cdd0",
             "b": "c98a2e", "c": "8f5f1c", "4": "c98a2e"}
    # Two fat rounds in their box, bigger than the 25 mm ones
    icon("chain_gun_rounds", ["................", "....a......a....", "...aab....aab...", "...bbc....bbc...", "..bbbcc..bbbcc..", "..bbbcc..bbbcc..",
                              "..ddddd..ddddd..", "..eeffg..eeffg..", "..eeffg..eeffg..", ".11111111111111.", ".12222222222223.", ".12444442222223.",
                              ".12222222222223.", ".12222222222223.", ".13333333333333.", "................"], brass)
    # Three slim rockets, fins at the bottom
    icon("aircraft_rockets", ["................", "...a....a....a..", "...a....a....a..", "..aab..aab..aab.", "..yyz..yyz..yyz.", "..123..123..123.",
                              "..123..123..123.", "..123..123..123.", "..123..123..123.", "..123..123..123.", "..123..123..123.", "..123..123..123.",
                              ".41235.1235.1235", ".4.b.5..b.5..b.5", "...f....f....f..", "................"],
         {"a": "c9cdd0", "b": "7e8380", "y": "d9b23a", "z": "a8842a", "1": "76825c", "2": "59633f", "3": "3b442b", "4": "7e8380", "5": "4a4d48", "f": "f3a04a"})
    icon("hunter_missile", ["............ccd.", "...........cced.", "..........yced..", ".........2yyd...", "........2443....", ".......2443.....",
                            "..5...2443......", "..55.24435......", "...524435.......", "...24443........", "..2444355.......", ".52443.555......",
                            ".5543...........", ".555............", ".f5.............", "................"],
         {"c": "4d6472", "d": "22303a", "e": "7f9aa8", "y": "d9b23a", "2": "5b6156", "4": "454a40", "3": "2c302a", "5": "7e8380", "f": "f3a04a"})


def main() -> None:
    entity, textures = ASSETS / "models" / "entity", ASSETS / "textures" / "entity"
    s = paint()
    panels, levers = read_layout("apache")
    hull, spinning, yoke = body(s), rotor(s), stick(s)
    lined, cabin = inside(panels)
    tyre = smooth_wheel(s, "apache_wheel", MAIN_WHEEL[1], 0.11)
    bare = rim(s, "apache_rim", MAIN_WHEEL[1], 0.08)
    ruin = wreck(s)
    guns, stores = gun_parts(s), store_parts(s)
    icons()
    glass = window_panes("apache", {name: corners for name, corners in PANES.items()})
    for part in [hull, *spinning, *guns, *stores, yoke, cabin, tyre, bare, ruin, disc(), *glass]:
        part.export(entity / f"{part.name}.obj")
    painted = s.save(textures / "apache.png")
    inner = lined.save(textures / "apache_inside.png")
    black = ruin.sheet.save(textures / "apache_wreck.png")
    blur()
    if "preview" not in sys.argv:
        return
    new_scene()
    painted, inner, black = (bpy.data.images.load(str(textures / f"{n}.png")) for n in ("apache", "apache_inside", "apache_wreck"))
    paintwork, lining = material(painted), material(inner)
    place(hull, paintwork)
    place(cabin, lining)
    place(yoke, paintwork, Matrix.Translation(STICK))
    for part in guns:
        place(part, paintwork, Matrix.Translation(GUN))
    for at in PODS:
        place(stores[0], paintwork, Matrix.Translation(at))
        place(stores[1], paintwork, Matrix.Translation((at[0], at[1], at[2] + POD_FRONT)))
    for at in MISSILES:
        place(stores[2], paintwork, Matrix.Translation(at))
    hub, blade, _, small = spinning
    place(hub, paintwork, Matrix.Translation(HUB))
    for i in range(4):
        place(blade, paintwork, Matrix.Translation(HUB) @ Matrix.Rotation(math.radians(45 + 90 * i), 4, "Y") @ Matrix.Rotation(math.radians(-2.2), 4, "Z"))
    place(small, paintwork, Matrix.Translation(TAIL))
    for side in (1, -1):
        place(tyre, paintwork, Matrix.Translation((side * MAIN_WHEEL[0], MAIN_WHEEL[1], MAIN_WHEEL[2])) @ Matrix.Rotation(0 if side > 0 else math.pi, 4, "Y"))
    place(tyre, paintwork, Matrix.Translation(TAIL_WHEEL) @ Matrix.Scale(TAIL_WHEEL[1] / MAIN_WHEEL[1], 4))
    kit, movers = moving_parts()
    kit.save(textures / "cockpit.png")
    small_parts = material(bpy.data.images.load(str(textures / "cockpit.png")))
    for part, at in place_moving(movers, panels, levers, Matrix.Identity(4), Matrix.Identity(4)):
        place(part, small_parts, at)
    place(ruin, material(black), Matrix.Translation((14, 0, 0)))
    render("apache", [((9, 4.5, 11), (0, 1.8, -1.5), 35), ((-13, 3.0, -3), (0, 2.0, -2.5), 32), ((7, 7, -14), (0, 1.8, -3), 32),
                      ((2.2, 2.6, 7.0), (0, 1.9, 2.5), 40), ((0, 2.50, 1.45), (0, 2.15, 3.0), 16), ((0, 2.02, 2.85), (0, 1.75, 4.0), 16),
                      ((22, 6, 9), (14, 1.2, -2), 32), ((1.5, 3.4, 1.5), (0, 1.7, 2.2), 24),
                      ((4.6, 1.3, 4.4), (1.2, 0.95, 1.0), 45)])


main()
