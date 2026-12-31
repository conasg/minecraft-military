"""
The JAS 39C Gripen: a small fighter with a delta wing, two little wings beside the cockpit that steer it, an air intake on
each side and one engine. Faces +Z with +X its left, origin on the ground below its middle. Numbers shared with the game
are in Vehicles.GRIPEN and PlaneMeshes.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_gripen.py [-- preview]
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
import bpy  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from aircraft_kit import armchair, bars, beam, skin, smooth_wheel  # noqa: E402
from cockpit_kit import cable, inside_sheet, moving_parts, panel_mesh, place_moving, read_layout  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import finishes, Hide, Livery, buckle, burn, icon, one_colour, quad, rim, span, window_panes  # noqa: E402

GREY, DARK, STEEL = "8b9298", "6d747a", "43474a"
SEED = 3939
Y = 504
LIVERY = Livery((-6.8, 7.6), (0.9, 4.6), 4.4, {"side": (0, 0), "top": (0, 150), "front": (580, 0), "rear": (580, 150), "belly": (580, 302, 288, 176)})

# Shared with Vehicles.GRIPEN
MAIN_WHEEL, NOSE_WHEEL = (1.2, 0.33, -0.7), (0, 0.24, 4.5)
PILOT = (0, 1.75, 3.90)
# Shared with PlaneMeshes: what each moving piece turns about, for the left side
CANARD, ELEVON, BRAKE = (1.05, 2.22, 2.05), (0.0, 1.98, -3.50), (0.86, 1.90, -4.35)
MAIN_LEG, NOSE_LEG = (0.95, 1.36, -0.7), (0, 1.40, 4.5)
STICK = (0, 1.52, 4.40)
NOZZLE = (0, 1.81, -6.55)
# Under each wing: how far out, how low, and from where to where along the plane. The places are in Vehicles.gripenStores
PYLONS = [(1.72, 1.64, -3.0, -0.75), (2.40, 1.60, -3.1, -1.05), (3.05, 1.61, -3.3, -1.45)]
GUN = (0.40, 1.13)
SILL = 2.30

# The hull from nose to tail: (z, half its width, bottom, top)
HULL = [(7.40, 0.03, 1.73, 1.79), (7.05, 0.11, 1.65, 1.87), (6.45, 0.23, 1.53, 2.01), (5.80, 0.35, 1.40, 2.17), (5.32, 0.43, 1.33, SILL),
        (4.50, 0.50, 1.27, SILL), (2.88, 0.52, 1.23, SILL), (1.85, 0.54, 1.21, 2.36)]
BODY = [(1.85, 1.05, 1.22, 2.30), (0.10, 1.07, 1.20, 2.38), (-2.40, 1.00, 1.20, 2.38), (-4.35, 0.82, 1.22, 2.36), (-5.70, 0.60, 1.28, 2.33)]
SPINE = [(2.90, 0.36, 2.20, 2.93), (2.30, 0.42, 2.20, 2.90), (0.60, 0.44, 2.20, 2.78), (-1.60, 0.42, 2.20, 2.66), (-3.80, 0.34, 2.20, 2.54), (-5.50, 0.22, 2.10, 2.40)]
# Panes of the canopy, seen from outside: lower left, lower right, upper right, upper left
PANES = {
    "windscreen": [(0.42, 2.33, 5.30), (-0.42, 2.33, 5.30), (-0.33, 2.87, 4.24), (0.33, 2.87, 4.24)],
    "screen_left": [(0.485, 2.33, 4.24), (0.43, 2.33, 5.26), (0.385, 2.62, 4.76), (0.335, 2.87, 4.24)],
    "canopy_left": [(0.49, 2.33, 2.92), (0.485, 2.33, 4.18), (0.335, 2.88, 4.18), (0.335, 2.92, 2.92)],
    "canopy_top": [(0.31, 2.93, 4.18), (-0.31, 2.93, 4.18), (-0.31, 2.97, 2.92), (0.31, 2.97, 2.92)]}
for left in ("screen_left", "canopy_left"):
    PANES[left.replace("left", "right")] = [(-x, y, z) for x, y, z in (PANES[left][1], PANES[left][0], PANES[left][3], PANES[left][2])]


# --- Paint --------------------------------------------------------------------------------------

def paint() -> Sheet:
    s = Sheet(SEED, 1024)
    s.region("grey", 0, Y, 64, 64, GREY, 0.02)
    s.region("dark_drab", 64, Y, 64, 64, DARK, 0.03)
    s.region("chassis", 128, Y, 64, 32, "c3c7c6", 0.04, 2).rows([8, 24], 0.8)
    s.region("rubber", 128, Y + 32, 24, 24, "1f2121", 0.06)
    s.region("bright", 152, Y + 32, 16, 32, "b2b6b4", 0.05).cols((3, 11), 0.8)
    s.region("dark", 168, Y + 32, 16, 16, "0b0b0a", 0)
    s.region("lamp", 192, Y, 16, 16, "8b8d86", 0).radial([(1.0, "5a5c58"), (0.82, "e9e4c8"), (0.4, "fffbe8")])
    s.region("red", 208, Y, 8, 8, "c0342a", 0)
    s.region("green", 216, Y, 8, 8, "3aa35a", 0)
    s.region("white", 224, Y, 8, 8, "e6e8e4", 0)
    s.region("olive", 408, Y, 32, 32, "4f5540", 0.05)
    s.region("yellow", 440, Y, 8, 8, "c9a832", 0.04)
    s.region("pale", 448, Y, 32, 32, "c4c6c2", 0.03)
    s.region("seeker", 480, Y, 16, 16, "d8d4c6", 0.02)
    s.region("tread", 192, Y + 32, 128, 24, "1f2121", 0.08).rows((6, 12, 18), 0.55)
    s.region("tyre", 320, Y, 48, 48, "1f2121", 0.05).radial([
        (1.0, "202122"), (0.93, "2b2c2d"), (0.66, "1a1b1b"), (0.58, "d4d6cf"), (0.46, "9da099"), (0.18, STEEL)])
    s.region("rim", 368, Y, 40, 40, DARK, 0.05).radial([(1.0, "1b1c1c"), (0.92, "b4b7ae"), (0.6, "8d9088"), (0.24, STEEL)])
    # The nozzle's petals, blued and sooted by the heat, darkest at the rim
    petals = s.region("petals", 0, Y + 64, 128, 40, "57585a", 0.05, 1)
    for x in range(0, 128, 8):
        petals.tint(x, 0, 1, 40, 0.55)
        petals.tint(x + 1, 0, 1, 40, 1.2)
    for y in range(16):
        petals.tint(0, y, 128, 1, 0.55 + y * 0.028)
    hot = s.region("burner", 128, Y + 64, 48, 48, "0c0b0a", 0.03)
    hot.radial([(1.0, "0a0a0a"), (0.95, "2b2520"), (0.72, "171412"), (0.6, "3b2c20"), (0.52, "15110e"), (0.2, "2a2019")])
    details(s)
    return s


def details(s: Sheet) -> None:
    LIVERY.paint(s, SEED, one_colour(np.random.default_rng(SEED), GREY))
    spot, outline = LIVERY.spot, LIVERY.outline
    px = 1 / LIVERY.texels
    # The belly is lighter and the nose cone a different grey: radar has to see through it
    spot("side", 6.45, 1.4, 1.15, 0.8, colour="7b8187")
    spot("top", 6.45, -0.5, 1.15, 1.0, colour="7b8187")
    spot("front", -0.24, 1.5, 0.48, 0.55, colour="7b8187")
    # A dull black patch before the windscreen, against glare
    spot("top", 5.30, -0.26, 1.0, 0.52, colour="3a3d40")
    # Side: frames, access doors, an arrow for the way out, the engine bay
    for z in (6.4, 5.75, 2.8, 1.8, 0.4, -1.0, -2.4, -4.3, -5.65):
        spot("side", z, 1.18, px, 1.25, 0.76)
        spot("side", z + px, 1.18, px, 1.25, 1.08)
    for z, y, w, h in ((3.0, 1.40, 0.8, 0.36), (4.0, 1.40, 0.6, 0.30), (5.0, 1.45, 0.55, 0.36), (0.6, 1.36, 0.9, 0.36), (-0.8, 1.36, 0.8, 0.40),
                       (-2.2, 1.36, 0.95, 0.40), (-3.7, 1.36, 1.0, 0.34), (-5.3, 1.45, 0.6, 0.5)):
        outline("side", z, y, w, h, 0.72)
        for k in (0.08, w - 0.11):
            spot("side", z + k, y + h - 0.08, 0.03, 0.03, 0.5)
    for k in range(4):
        spot("side", 2.98 + k * px, 2.04 + k * px, px, 0.20 - 2 * k * px, colour="c0342a")
    spot("side", 3.10, 2.12, 0.12, 0.05, colour="c0342a")
    for i in range(24):
        spot("side", -5.70 + i * 0.05, 1.2, 0.05, 1.2, 0.80 + i * 0.008)
    # The fin, with its rudder
    spot("side", -5.55, 2.62, px, 1.75, 0.6)
    outline("side", -4.9, 3.2, 0.5, 0.5, 0.78)
    spot("side", -6.3, 4.24, 2.0, 0.24, 0.86)
    # Top: a seam down the spine, the joints of the wings, walkways
    spot("top", -5.6, 0, 8.4, px, 0.72)
    for side in (1, -1):
        spot("top", -4.0, side * 1.02, 5.3, px, 0.66)
        spot("top", -3.52, min(side * 1.05, side * 3.95), 0.03, 2.9, 0.55)
        for x, z, w, d in ((1.3, -2.6, 0.7, 0.55), (2.2, -3.2, 0.6, 0.5), (1.3, -1.2, 0.8, 0.4), (3.0, -3.3, 0.45, 0.4)):
            outline("top", z, x if side > 0 else -x - d, w, d, 0.76)
        for x in (1.12, 1.18):
            spot("top", -3.3, side * x, 3.8, px, 0.84)
        outline("top", 2.95, 0.12 if side > 0 else -0.42, 0.02, 0.30)
        outline("top", 0.8, 0.58 if side > 0 else -0.98, 0.7, 0.40, 0.76)
        outline("top", -1.6, 0.50 if side > 0 else -0.92, 1.1, 0.42, 0.76)
        for i in range(5):
            spot("top", -2.9 + i * 0.10, 0.52 if side > 0 else -0.90, 0.05, 0.38, 0.6)
    LIVERY.underside()


# --- The outside --------------------------------------------------------------------------------

def slab(hide: Hide, root, tip, thick: float, tip_thick: float, at=(0.0, 0.0, 0.0)) -> None:
    """
    Half a wing as thin panels: highest at a third of the way back. ``root`` and ``tip`` are (x, y, front z, back z), and
    ``at`` is taken off all of it, for a piece that turns about that place.
    """
    def row(end, half):
        x, y, front, back = end
        ridge = front + (back - front) * 0.34
        return [(x, y, front), (x, y + half, ridge), (x, y + half * 0.3, back), (x, y - half * 0.3, back), (x, y - half, ridge)]
    a, b = row(root, thick / 2), row(tip, tip_thick / 2)
    side = 1 if tip[0] > root[0] else -1
    faces = []
    for i, out in ((0, (0, 1, 0)), (1, (0, 1, 0)), (2, (0, 0, -1)), (3, (0, -1, 0)), (4, (0, -1, 0))):
        j = (i + 1) % 5
        faces.append(([a[i], a[j], b[j], b[i]], out))
    for end, way in ((a, -side), (b, side)):
        faces.append((end[:3], (way, 0, 0)))
        faces.append(([end[0], end[2], end[3], end[4]], (way, 0, 0)))
    before = len(hide.part.faces)
    for points, out in faces:
        hide.quad(points, out)
    if any(at):
        hide.part.faces[before:] = [([v - Vector(at) for v in pts], uvs) for pts, uvs in hide.part.faces[before:]]


def intake(p: Part, hide: Hide, side: int) -> None:
    """A mouth on the hull's side, standing off it a little so that it does not swallow the slow air there."""
    front, back, y0, y1 = 2.98, 1.85, 1.34, 2.26
    x0, x1, xb = side * 0.60, side * 1.00, side * 1.05
    lean = 0.14  # The outer lip lies further back
    hide.quad([(x1, y0, front - lean), (x1, y1, front - lean), (xb, 2.24, back), (xb, 1.30, back)], (side, 0, 0))
    hide.quad([(x0, y1, front), (x1, y1, front - lean), (xb, 2.30, back), (side * 0.52, 2.30, back)], (0, 1, 0))
    hide.quad([(x0, y0, front), (x1, y0, front - lean), (xb, 1.24, back), (side * 0.52, 1.24, back)], (0, -1, 0))
    hide.quad([(x0, y0, front), (x0, y1, front), (x0, y1, back), (x0, y0, back)], (-side, 0, 0))
    # Down its throat it is dark
    t, deep = 0.025, 2.20
    a0, a1, b0, b1 = x0 + side * t, x1 - side * t, y0 + t, y1 - t
    quad(p, [(a0, b0, front), (a0, b1, front), (a0, b1, deep), (a0, b0, deep)], "dark_drab", (side, 0, 0))
    quad(p, [(a1, b0, front - lean), (a1, b1, front - lean), (a1, b1, deep), (a1, b0, deep)], "dark_drab", (-side, 0, 0))
    quad(p, [(a0, b1, front), (a1, b1, front - lean), (a1, b1, deep), (a0, b1, deep)], "dark_drab", (0, -1, 0))
    quad(p, [(a0, b0, front), (a1, b0, front - lean), (a1, b0, deep), (a0, b0, deep)], "dark_drab", (0, 1, 0))
    quad(p, [(a0, b0, deep), (a1, b0, deep), (a1, b1, deep), (a0, b1, deep)], "dark", (0, 0, 1))
    for c, d in (((x0, y0), (a0, b0)), ((x0, y1), (a0, b1))):
        e, f = ((x1, y0), (a1, b0)) if c[1] == y0 else ((x1, y1), (a1, b1))
        quad(p, [(*c, front), (*e, front - lean), (*f, front - lean), (*d, front)], "bright", (0, 0, 1))
    quad(p, [(x0, y0, front), (x0, y1, front), (a0, b1, front), (a0, b0, front)], "bright", (0, 0, 1))
    quad(p, [(x1, y0, front - lean), (x1, y1, front - lean), (a1, b1, front - lean), (a1, b0, front - lean)], "bright", (0, 0, 1))


def body(s: Sheet, name: str = "gripen", burnt: bool = False) -> Part:
    p = Part(name, s)
    hide = Hide(p, LIVERY)
    skin(hide, HULL, lambda z0, z1: z0 <= 5.32 and z1 >= 2.88)
    skin(hide, BODY)
    skin(hide, SPINE)
    for side in (1, -1):
        intake(p, hide, side)
        a, b = span(side, 0.42, 0.505)
        hide.quad([(a, SILL, 2.88), (b, SILL, 2.88), (b, SILL, 5.32), (a, SILL, 5.32)], (0, 1, 0))
        quad(p, [(side * 0.50, SILL - 0.05, 2.88), (side * 0.49, SILL - 0.05, 4.24), (side * 0.485, 2.33, 4.24), (side * 0.49, 2.33, 2.88)], "dark_drab", (side, 0, 0))
        # Two strakes behind the small wings, and the airbrake's bay, seen when it is open
        hide.plate([(1.2, 2.30), (-0.6, 2.36), (-0.6, 2.42), (0.8, 2.42)], *span(side, 0.98, 1.02))
        quad(p, [(side * 0.835, 1.62, -4.36), (side * 0.835, 2.16, -4.36), (side * 0.70, 2.16, -5.24), (side * 0.70, 1.62, -5.24)], "dark", (side, 0, 0))
        # Aerials and lamps
        p.box((side * 1.02 - 0.015, 1.86, 0.9), (side * 1.02 + 0.015, 1.94, 1.0), "green" if side < 0 else "red")
    # The fin, thicker at its foot, with a fat top full of aerials
    hide.plate([(-2.95, 2.48), (-4.85, 4.30), (-6.16, 4.30), (-5.98, 2.34), (-5.40, 2.24)], -0.055, 0.055)
    hide.box((-0.085, 4.28, -6.24), (0.085, 4.46, -4.86))
    p.disc("white", 0.035, 0.0, frame((0, 4.37, -6.243), "-z"), 8, bulge=0.02)
    # The scoop at the foot of the fin
    hide.box((-0.13, 2.44, -3.35), (0.13, 2.68, -2.50), skip="+z")
    quad(p, [(-0.13, 2.44, -2.60), (0.13, 2.44, -2.60), (0.13, 2.68, -2.60), (-0.13, 2.68, -2.60)], "dark", (0, 0, 1))
    # The camera below the nose, which looks out where Vehicles.GRIPEN has its sight
    p.lathe([("chassis", [(0.105, 1.43), (0.105, 1.34)][::-1]), ("dark", [(0.0, 1.235), (0.06, 1.25), (0.10, 1.30), (0.105, 1.34)])], frame((0, 0, 5.75), "y"), 10)
    # The gun, in a blister under the left side of the belly. Its muzzle is in Vehicles.GRIPEN
    p.lathe([("grey", [(0.0, 2.12), (0.07, 2.30), (0.11, 2.60), (0.105, 2.95), (0.06, 3.14)][::-1]), ("chassis", [(0.034, 3.10), (0.034, 3.40)][::-1]),
             ("dark", [(0.034, 3.40), (0.0, 3.36)][::-1])], frame((GUN[0], GUN[1], 0), "z"), 10)
    # The racks for the bombs, two behind each other on either side
    for z in (-2.60, 0.90):
        for x in (0.30, -0.30):
            hide.box((x - 0.05, 1.07, z - 0.42), (x + 0.05, 1.23, z + 0.42))
    # The nozzle: petals outside and in, and at the bottom of it the burner
    p.lathe([("petals", [(0.60, -5.62), (0.585, -6.0), (0.50, -6.56)][::-1]), ("dark", [(0.46, -5.95), (0.46, -6.56), (0.50, -6.56)][::1])],
            frame((0, NOZZLE[1], 0), "z"), 18)
    p.disc("burner", 0.46, 0.0, frame((0, NOZZLE[1], -5.96), "-z"), 18)
    # The probe on the nose, small aerials under it, and the heat exchangers' vents
    p.lathe([("bright", [(0.022, 7.36), (0.014, 7.60), (0.006, 7.95), (0.0, 7.96)])], frame((0, 1.76, 0), "z"), 6)
    for z in (6.0, 0.0, -3.0):
        hide.plate([(z, 1.40 if z > 5 else 1.22), (z - 0.18, 1.14 if z < 5 else 1.28), (z - 0.32, 1.14 if z < 5 else 1.28), (z - 0.30, 1.40 if z > 5 else 1.22)], -0.012, 0.012)
    if not burnt:
        canopy(p)
        tub(p)
    else:
        for part, at in fixtures(s):
            if "leg" not in part.name and "brake" not in part.name:
                p.faces += [([at @ v for v in pts], uvs) for pts, uvs in part.faces]
    return p


def bulkhead(p: Part, low: float, z: float, wide: float, region: str) -> None:
    """The wall behind the seat, which narrows with the canopy so that its corners stay under the glass."""
    quad(p, [(wide, low, z), (-wide, low, z), (-wide, 2.33, z), (wide, 2.33, z)], region, (0, 0, 1))
    quad(p, [(wide, 2.33, z), (-wide, 2.33, z), (-0.325, 2.915, z), (0.325, 2.915, z)], region, (0, 0, 1))


def tub(p: Part) -> None:
    """The bare shell of the cockpit. The lining hides it from close by, and from afar, where that is not drawn, it stops
    the ground showing through the glass. In front of the dashboard it is closed on top."""
    low, back, bend, front = 1.32, 2.885, 5.12, 5.315
    for side in (1, -1):
        a, b = side * 0.475, side * 0.42
        quad(p, [(a, low, back), (a, low, bend), (a, SILL, bend), (a, SILL, back)], "dark", (-side, 0, 0))
        quad(p, [(a, low, bend), (b, low, front), (b, SILL, front), (a, SILL, bend)], "dark", (-side, 0, 0))
    quad(p, [(0.475, low, back), (-0.475, low, back), (-0.475, low, front), (0.475, low, front)], "dark", (0, 1, 0))
    bulkhead(p, low, back, 0.475, "dark")
    quad(p, [(0.42, low, front), (-0.42, low, front), (-0.42, SILL, front), (0.42, SILL, front)], "dark", (0, 0, -1))
    quad(p, [(0.43, SILL, 5.09), (-0.43, SILL, 5.09), (-0.43, SILL + 0.005, 5.33), (0.43, SILL + 0.005, 5.33)], "rubber", (0, 1, 0))


def canopy(p: Part) -> None:
    bars(p, PANES, 0.013)

    def both(points, region, out) -> None:
        """Seen from both sides, as the pilot looks at its back."""
        for way in (1, -1):
            quad(p, points, region, tuple(way * c for c in out))
    for side in (1, -1):
        # The frame between the windscreen and the part that opens, and a rail along its top
        both([(side * 0.485, 2.33, 4.24), (side * 0.485, 2.33, 4.18), (side * 0.335, 2.88, 4.18), (side * 0.335, 2.87, 4.24)], "dark_drab", (side, 0.4, 0))
        both([(side * 0.335, 2.88, 4.18), (side * 0.31, 2.93, 4.18), (side * 0.31, 2.97, 2.92), (side * 0.335, 2.92, 2.92)], "dark_drab", (side, 1, 0))
        both([(side * 0.49, 2.33, 2.92), (side * 0.335, 2.92, 2.92), (side * 0.30, 2.93, 2.86), (side * 0.42, 2.33, 2.86)], "dark_drab", (side, 0.3, 0))
    both([(0.33, 2.87, 4.24), (-0.33, 2.87, 4.24), (-0.31, 2.93, 4.18), (0.31, 2.93, 4.18)], "dark_drab", (0, 1, 1))
    both([(0.31, 2.97, 2.92), (-0.31, 2.97, 2.92), (-0.30, 2.93, 2.86), (0.30, 2.93, 2.86)], "dark_drab", (0, 1, -1))


def wing(s: Sheet, side: int) -> Part:
    p = Part("gripen_wing_" + ("left" if side > 0 else "right"), s)
    hide = Hide(p, LIVERY)
    # The front edge has a step in it further out, which keeps the air on the wing
    slab(hide, (side * 0.96, 2.00, 1.30, -3.48), (side * 2.75, 1.96, -1.10, -3.48), 0.20, 0.13)
    slab(hide, (side * 2.75, 1.96, -0.95, -3.48), (side * 4.10, 1.93, -2.72, -3.48), 0.13, 0.06)
    # What is behind the elevon's end, and the rail on the tip
    a, b = span(side, 3.92, 4.10)
    hide.box((a, 1.90, -4.02), (b, 1.96, -3.46))
    a, b = span(side, 4.10, 4.20)
    hide.box((a, 1.88, -4.25), (b, 1.98, -2.35))
    p.box((a + 0.03, 1.90, -2.36), (b - 0.03, 1.96, -2.30), "red" if side > 0 else "green")
    # Fat fairings under the hinges, and two rails to hang things on
    for x in (1.75, 3.05):
        a, b = span(side, x - 0.05, x + 0.05)
        hide.box((a, 1.80, -3.62), (b, 1.96, -2.4 if x < 2 else -2.75))
    # What the missiles hang from, deeper for the big one
    for x, low, back, front in PYLONS:
        hide.plate([(back, 1.94), (back + 0.14, low), (front - 0.34, low), (front, 1.94)], *span(side, x - 0.042, x + 0.042))
    return p


def store_parts(s: Sheet) -> list[Part]:
    """A bomb and a missile that hunts radars, each about its middle."""
    bomb, hunter = Part("gravity_bomb", s), Part("radar_missile", s)
    bomb.lathe([("olive", [(0.045, -0.98), (0.075, -0.60), (0.118, -0.30), (0.137, 0.0), (0.134, 0.34)]), ("yellow", [(0.134, 0.34), (0.131, 0.39)]),
                ("olive", [(0.131, 0.39), (0.100, 0.66), (0.045, 0.90)]), ("chassis", [(0.045, 0.90), (0.030, 0.98), (0.0, 0.99)])], frame((0, 0, 0), "z"), 10)
    bomb.disc("dark", 0.045, 0.0, frame((0, 0, -0.98), "-z"), 10)
    for i in range(4):
        turn = Matrix.Rotation(math.radians(45 + 90 * i), 4, "Z")
        bomb.box((0.03, -0.006, -1.02), (0.195, 0.006, -0.62), "olive", "olive", at=turn)
    for z in (-0.18, 0.18):
        bomb.box((-0.012, 0.12, z - 0.03), (0.012, 0.165, z + 0.03), "chassis", "chassis")
    r = 0.127
    hunter.lathe([("pale", [(0.105, -1.66), (r, -1.62), (r, -0.55)]), ("yellow", [(r + 0.001, -0.55), (r + 0.001, -0.50)]), ("pale", [(r, -0.50), (r, 0.62)]),
                  ("chassis", [(r + 0.001, 0.62), (r + 0.001, 0.66)]), ("pale", [(r, 0.66), (r, 1.10)]),
                  ("seeker", [(r, 1.10), (0.115, 1.30), (0.075, 1.52), (0.0, 1.68)])], frame((0, 0, 0), "z"), 12)
    hunter.disc("dark", 0.105, 0.0, frame((0, 0, -1.66), "-z"), 12)
    for i in range(4):  # Small fins at the back, and the big pointed ones that steer it at the middle
        turn = Matrix.Rotation(math.radians(45 + 90 * i), 4, "Z")
        hunter.box((r - 0.01, -0.007, -1.62), (0.28, 0.007, -1.30), "chassis", "chassis", at=turn)
        for way in (1, -1):
            points = [turn @ Vector(q) for q in ((r - 0.01, way * 0.007, -0.18), (0.40, way * 0.007, 0.02), (0.40, way * 0.007, 0.10), (r - 0.01, way * 0.007, 0.42))]
            quad(hunter, points, "chassis", turn.to_3x3() @ Vector((0, way, 0)))
    return [bomb, hunter]


def icons() -> None:
    icon("gravity_bomb", ["................", ".22.........22..", ".233.......332..", "..2433...3342...", "...24433344 2...".replace(" ", "4"), "....2222222.....",
                          "....2344432.....", "...234444432....", "...234444432....", "...234444432....", "...yyyyyyyyy....", "...234444432....",
                          "....2344432.....", ".....23432......", "......ccc.......", "................"],
         {"2": "33382a", "3": "5b6249", "4": "717a5b", "y": "d9b23a", "c": "9da09c"})
    icon("fighter_gun_rounds", ["................", "...a...a...a....", "..aab.aab.aab...", "..aab.aab.aab...", "..yyz.yyz.yyz...", "..aab.aab.aab...",
                                "..ddd.ddd.ddd...", "..efg.efg.efg...", "..efg.efg.efg...", ".11111111111111.", ".12222222222223.", ".12yyyyy2222223.",
                                ".12222222222223.", ".12222222222223.", ".13333333333333.", "................"],
         {"a": "4a4d52", "b": "2f3236", "y": "d9b23a", "z": "a8842a", "d": "7a5a22", "e": "e0b45a", "f": "c2933c", "g": "8f6a28", "1": "7d858b", "2": "666e74", "3": "3f454a"})
    icon("radar_missile", ["............eed.", "...........eeed.", "..........peed..", ".........2ppd...", "........2pp3....", "...5...2pp3.....",
                           "...55.2pp3......", "....52pp3.......", "....2pp355......", "...2pp3.555.....", "..2yy3..........", ".52pp3..........",
                           ".552355.........", ".5555...........", ".f5.............", "................"],
         {"e": "ece7d6", "d": "b3ad9a", "p": "d2d4d0", "2": "eceeea", "3": "9a9d99", "5": "7e8380", "y": "d9b23a", "f": "f3a04a"})


def fixtures(s: Sheet) -> list[tuple[Part, Matrix]]:
    """Everything that moves, each about its own hinge, and where that is."""
    out = []
    for side, name in ((1, "left"), (-1, "right")):
        def there(at):
            return Matrix.Translation((side * at[0], at[1], at[2]))
        small = Part("gripen_canard_" + name, s)
        c = (side * CANARD[0], CANARD[1], CANARD[2])
        slab(Hide(small, LIVERY), (side * 1.06, 2.22, 2.80, 1.48), (side * 2.28, 2.30, 1.72, 1.34), 0.09, 0.03, c)
        small.lathe([("chassis", [(0.0, -0.09), (0.10, -0.08), (0.10, 0.03), (0.0, 0.04)])], frame((0, 0, 0), "x" if side > 0 else "-x"), 8)
        out.append((small, there(CANARD)))
        flap = Part("gripen_elevon_" + name, s)
        slab(Hide(flap, LIVERY), (side * 1.02, 1.98, -3.50, -4.16), (side * 3.91, 1.94, -3.50, -4.02), 0.085, 0.05, ELEVON)
        out.append((flap, Matrix.Translation(ELEVON)))
        door = Part("gripen_brake_" + name, s)
        hide = Hide(door, LIVERY)
        b = Vector((side * BRAKE[0], BRAKE[1], BRAKE[2]))
        hide.quad([(side * 0.850, 1.60, -4.35), (side * 0.850, 2.18, -4.35), (side * 0.715, 2.18, -5.25), (side * 0.715, 1.60, -5.25)], (side, 0, 0))
        door.faces = [([v - b for v in pts], uvs) for pts, uvs in door.faces]
        quad(door, [Vector((side * 0.835, 1.60, -4.35)) - b, Vector((side * 0.835, 2.18, -4.35)) - b, Vector((side * 0.700, 2.18, -5.25)) - b, Vector((side * 0.700, 1.60, -5.25)) - b], "red", (-side, 0, 0))
        out.append((door, there(BRAKE)))
        # A main leg: a strut down and out to the wheel, its shock absorber, a brace, and the door fixed to it
        leg = Part("gripen_leg_" + name, s)
        foot = (side * (MAIN_WHEEL[0] - MAIN_LEG[0] - 0.10), MAIN_WHEEL[1] - MAIN_LEG[1], 0)
        beam(leg, (0, 0.05, 0), (foot[0] * 0.8, foot[1] * 0.45, 0), 0.062, "chassis")
        beam(leg, (foot[0] * 0.8, foot[1] * 0.45, 0), foot, 0.040, "bright")
        beam(leg, (0, -0.05, 0.42), (foot[0] * 0.7, foot[1] * 0.45, 0.02), 0.026, "chassis")
        beam(leg, (foot[0] * 0.8, foot[1] * 0.42, -0.07), (foot[0], foot[1] + 0.05, -0.07), 0.018, "chassis")
        leg.lathe([("chassis", [(0.0, 0.0), (0.05, 0.0), (0.05, 0.07), (0.0, 0.07)])], frame(foot, "x" if side > 0 else "-x"), 8)
        a, e = sorted((side * 0.115, side * 0.135))
        tilt = Matrix.Rotation(math.radians(side * 6), 4, "Z")
        leg.box((a, -0.62, -0.30), (e, -0.02, 0.30), "grey", "grey", at=tilt)
        out.append((leg, there(MAIN_LEG)))
    # The nose leg, with a fork, the arms that steer it and a lamp
    leg = Part("gripen_leg_nose", s)
    low = NOSE_WHEEL[1] - NOSE_LEG[1]
    beam(leg, (0, 0.04, 0), (0, low * 0.55, 0), 0.055, "chassis")
    beam(leg, (0, low * 0.55, 0), (0, low + 0.30, 0), 0.036, "bright")
    leg.box((-0.12, low + 0.26, -0.05), (0.12, low + 0.32, 0.05), "chassis", "chassis")
    for x in (0.105, -0.105):
        leg.box((x - 0.012, low - 0.04, -0.035), (x + 0.012, low + 0.28, 0.035), "chassis", "chassis")
    beam(leg, (0, -0.02, 0.50), (0, low * 0.45, 0.02), 0.024, "chassis")
    leg.box((-0.10, 0.93 - NOSE_LEG[1], 0.02), (0.10, 0.97 - NOSE_LEG[1], 0.08), "chassis", "chassis")
    for x in (0.10, -0.10):
        at = frame((x, 0.95 - NOSE_LEG[1], 0.13), "z")
        leg.lathe([("chassis", [(0.0, -0.08), (0.078, -0.07), (0.078, 0.0), (0.066, 0.0)])], at, 10)
        leg.disc("lamp", 0.068, -0.004, at, 10)
    leg.box((-0.155, -0.52, -0.22), (-0.140, -0.08, 0.26), "grey", "grey")
    leg.box((0.140, -0.52, -0.22), (0.155, -0.08, 0.26), "grey", "grey")
    out.append((leg, Matrix.Translation(NOSE_LEG)))
    return out


def stick(s: Sheet) -> Part:
    """The pilot's stick, which tips about its foot."""
    p = Part("gripen_steering", s)
    p.lathe([("rubber", [(0.05, -0.02), (0.045, 0.05), (0.018, 0.09)]), ("chassis", [(0.016, 0.09), (0.014, 0.30)])], frame((0, 0, 0), "y"), 8)
    top = Matrix.Translation((0, 0.30, 0)) @ Matrix.Rotation(math.radians(-14), 4, "X")
    p.lathe([("rubber", [(0.018, 0.0), (0.024, 0.03), (0.020, 0.10), (0.028, 0.14), (0.0, 0.16)])], top, 8)
    p.box((-0.010, 0.145, -0.03), (0.010, 0.165, -0.01), "red", at=top)
    return p


# --- The inside ---------------------------------------------------------------------------------

def inside(panels: list[dict]) -> tuple[Sheet, Part]:
    s = inside_sheet(3900, panels, white="565b60", lining="595e62", pale="4a4f53", cloth="4c5a45",
                     notes=(("EJECTION", "SEAT"), ("DIESEL", "FUEL ONLY"), ("NO STEP", "ON SILL"), ("PULL TO", "OPEN")))
    p = Part("gripen_inside", s)
    floor = 1.34
    for k in (1, -1):
        quad(p, [(k * 0.46, floor, 2.92), (k * 0.46, floor, 5.10), (k * 0.41, SILL + 0.02, 5.24), (k * 0.46, SILL + 0.02, 2.92)], "lining", (-k, 0, 0))
        a, b = sorted((k * 0.40, k * 0.480))
        p.box((a, SILL - 0.04, 2.92), (b, SILL + 0.015, 4.90), "edge", "edge")
        # The shelf at each hand: switches and radios on its top
        a, b = sorted((k * 0.265, k * 0.460))
        p.box((a, floor, 3.55), (b, 1.84, 4.62), "pale", "can")
        for z, region in ((3.72, "fuses"), (4.36 if k < 0 else 3.94, "radio")):
            c, d = sorted((k * 0.285, k * 0.440))
            p.box((c, 1.84, z - 0.10), (d, 1.855, z + 0.10), "can", region)
        cable(p, [(k * 0.445, 2.10, 2.98), (k * 0.440, 2.16, 3.8), (k * 0.430, 2.08, 4.55)], 0.010, "hose" if k > 0 else "wire")
    # The slot the throttle runs in
    p.box((0.325, 1.838, 4.06), (0.355, 1.848, 4.30), "rubber", "rubber")
    quad(p, [(-0.46, floor, 2.92), (0.46, floor, 2.92), (0.46, floor, 5.10), (-0.46, floor, 5.10)], "floor", (0, 1, 0))
    p.box((-0.46, floor, 5.08), (0.46, 2.30, 5.12), "lining", "edge")
    bulkhead(p, floor, 2.94, 0.46, "lining")
    # The seat, with the rails it goes up on, and the striped loop that sets it off
    x, y, z = PILOT
    armchair(p, x, y, z)
    for k in (0.15, -0.15):
        p.box((k - 0.02, 1.36, 3.36), (k + 0.02, 2.86, 3.42), "chassis", "chassis")
    p.box((-0.17, 2.52, 3.42), (0.17, 2.80, 3.54), "edge", "edge", 0.03)
    p.box((-0.10, y - 0.02, z + 0.20), (0.10, y + 0.02, z + 0.26), "edge", "edge")
    for k in range(5):
        a = -0.05 + k * 0.02
        p.box((a, y + 0.02, z + 0.22), (a + 0.02, y + 0.075, z + 0.24), "seat" if k % 2 else "bright", "bright")
    for panel in panels:
        panel_mesh(p, panel, 0.10)
        _, py, pz = panel["at"]
        p.box((-0.44, py + 0.165, pz + 0.02), (0.44, py + 0.180, pz + 0.36), "rubber", "rubber")
        p.box((-0.16, py - 0.48, pz + 0.03), (0.16, py - 0.14, pz + 0.12), "pale", "edge")
    # The frame of the glass that the flight numbers seem to float in
    for k in (1, -1):
        beam(p, (k * 0.15, 2.30, 4.92), (k * 0.13, 2.58, 4.80), 0.008, "rubber")
    beam(p, (-0.13, 2.58, 4.80), (0.13, 2.58, 4.80), 0.006, "rubber")
    p.box((-0.15, 2.30, 4.80), (0.15, 2.335, 4.98), "rubber", "rubber")
    for k in (0.14, -0.14):
        p.box((k - 0.06, 1.50, 4.96), (k + 0.06, 1.62, 4.99), "rubber", "rubber")
        p.box((k - 0.012, floor, 4.96), (k + 0.012, 1.50, 4.98), "chassis")
    return s, p


# --- The rest -----------------------------------------------------------------------------------

def wreck(s: Sheet) -> Part:
    """On its belly, broken behind the cockpit, with one wing gone and the other bent."""
    burnt = burn(s)
    p = body(burnt, "gripen_wreck", True)
    whole = wing(burnt, 1)
    p.faces += whole.faces
    torn = wing(burnt, -1)
    p.faces += [f for f in torn.faces if max(-v.x for v in f[0]) < 2.8]
    bare = Part("", burnt)
    bare.box((-0.46, 1.40, 2.92), (0.46, 1.44, 5.10), "chassis", "chassis")
    bare.box((-0.22, 1.62, 3.66), (0.22, 1.70, 4.10), "chassis", "chassis")
    bare.box((-0.22, 1.62, 3.56), (0.22, 2.60, 3.64), "chassis", "chassis")
    p.faces += bare.faces

    def sag(v: Vector) -> None:
        if v.z > 2.4:
            v.y -= (v.z - 2.4) * 0.14
            v.x += (v.z - 2.4) * 0.06
        if v.x > 1.4:
            v.y -= (v.x - 1.4) * 0.22
        v.y = max(v.y - 1.12, 0.02)
    buckle(p, 39, sag)
    return p


def main() -> None:
    entity, textures = ASSETS / "models" / "entity", ASSETS / "textures" / "entity"
    s = paint()
    panels, levers = read_layout("gripen")
    hull, yoke, moves = body(s), stick(s), fixtures(s)
    wings = [wing(s, 1), wing(s, -1)]
    lined, cabin = inside(panels)
    # All the wheels are one model, made for the first, which is the nose wheel
    tyre = smooth_wheel(s, "gripen_wheel", NOSE_WHEEL[1], 0.085)
    bare = rim(s, "gripen_rim", NOSE_WHEEL[1], 0.06)
    ruin = wreck(s)
    glass = window_panes("gripen", PANES)
    stores = store_parts(s)
    icons()
    for part in [hull, *stores, *wings, *(m for m, _ in moves), yoke, cabin, tyre, bare, ruin, *glass]:
        part.export(entity / f"{part.name}.obj")
    s.save(textures / "gripen.png")
    finishes("gripen", paint, swap={}, broad=1.5)
    lined.save(textures / "gripen_inside.png")
    ruin.sheet.save(textures / "gripen_wreck.png")
    if "preview" not in sys.argv:
        return
    new_scene()
    painted, inner, black = (bpy.data.images.load(str(textures / f"{n}.png")) for n in ("gripen", "gripen_inside", "gripen_wreck"))
    paintwork, lining = material(painted), material(inner)
    for part in (hull, *wings):
        place(part, paintwork)
    for part, at in moves:
        place(part, paintwork, at)
    place(cabin, lining)
    place(yoke, paintwork, Matrix.Translation(STICK))
    for side in (1, -1):
        place(tyre, paintwork, Matrix.Translation((side * MAIN_WHEEL[0], MAIN_WHEEL[1], MAIN_WHEEL[2])) @ Matrix.Rotation(0 if side > 0 else math.pi, 4, "Y")
              @ Matrix.Scale(MAIN_WHEEL[1] / NOSE_WHEEL[1], 4))
    place(tyre, paintwork, Matrix.Translation(NOSE_WHEEL))
    for part, places in zip(stores, (((0.30, 0.93, -2.60), (0.30, 0.93, 0.90)), ((3.05, 1.48, -2.50),))):
        for x, y, z in places:
            for k in (1, -1):
                place(part, paintwork, Matrix.Translation((k * x, y, z)))
    kit, movers = moving_parts()
    kit.save(textures / "cockpit.png")
    small_parts = material(bpy.data.images.load(str(textures / "cockpit.png")))
    for part, at in place_moving(movers, panels, levers, Matrix.Identity(4), Matrix.Identity(4)):
        place(part, small_parts, at)
    place(ruin, material(black), Matrix.Translation((16, 0, 0)))
    render("gripen", [((9, 4.5, 11), (0, 1.8, 0.5), 35), ((-11, 5.0, -9), (0, 1.8, -1), 35), ((0.1, 20, -0.5), (0, 1.8, 0.4), 42),
                      ((3.6, 2.6, 7.4), (0, 2.1, 3.6), 40), ((0, 2.65, 4.00), (0, 2.45, 6.0), 16), ((0, 2.65, 4.00), (0, 1.95, 4.8), 18),
                      ((24, 5, 8), (16, 0.8, 0), 35), ((12, 1.7, 0.2), (0, 1.9, 0.2), 32), ((0, 1.6, 14), (0, 2.0, 0), 45),
                      ((6.5, 0.6, 4.5), (1.2, 1.3, -1.6), 40)])


main()
