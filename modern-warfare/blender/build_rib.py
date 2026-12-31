"""
Builds the rigid inflatable boat, after the ones that navies and coastguards launch from their ships: a hard V-shaped
bottom between two air tubes, a console, eight seats to ride astride, an arch with a radar, and two outboard motors.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_rib.py [-- preview]

Faces +Z, +X is its left, origin at the lowest point of the keel. At rest the water stands at 0.40. Seats, hull and
motors must match RIB in core/vehicle/Vehicles.java, MOTOR_* the numbers in BoatMeshes and STEERING_* those in
VehicleMeshes. The panels come from core/src/main/resources/cockpits/rib.txt.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from cockpit_kit import cable, export_moving, handle, inside_sheet, note, panel_mesh, place_moving, read_layout  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import finishes, FLAT, buckle, burn, quad, steering_wheel, window_panes, write_png  # noqa: E402

STEERING_HUB = (0.42, 1.18, 0.98)
STEERING_TILT = 32.0
MOTOR = (0.34, 0.80, -3.02)
ROWS = (0.6, -0.35, -1.3, -2.2)
SEAT_X = 0.42
DECK = 0.50
TUBE = 0.27
STERN = -2.9
# The left tube's middle, from its end behind the transom to where it meets the other at the bow
RUN = [(1.0, 0.72, -3.0), (1.0, 0.72, -2.0), (1.0, 0.72, -1.0), (1.0, 0.72, 0.0), (1.0, 0.725, 0.8), (0.985, 0.74, 1.4), (0.92, 0.765, 1.95),
       (0.79, 0.80, 2.42), (0.60, 0.835, 2.78), (0.35, 0.86, 3.00), (0.0, 0.87, 3.08)]


def paint() -> Sheet:
    s = Sheet(2407, 256)
    tube = s.region("tube", 0, 0, 96, 64, "3b4045", 0.025, 1)
    # Seams where the panels are glued, and patches worn shiny
    tube.cols((0, 48), 0.72).cols((1, 49), 1.15)
    tube.rows((14, 50), 0.88)
    s.region("strake", 96, 0, 64, 16, "17181a", 0.05, 1).rows((3, 12), 1.5)
    s.region("patch", 96, 16, 64, 16, "2c3034", 0.04, 1).rows((0, 15), 0.7).cols((0, 63), 0.7)
    s.region("cone", 96, 32, 32, 32, "2f3337", 0.04, 1)
    s.region("hull", 160, 0, 96, 48, "6f777b", 0.02, 2).rows((40,), 0.8)
    s.region("inner", 128, 32, 32, 32, "565d61", 0.03, 1)
    deck = s.region("deck", 0, 64, 96, 96, "4f5558", 0.03, 1)
    for y in range(2, 96, 6):
        for x in range(2 + (y // 6 % 2) * 4, 96, 8):
            deck.rect(x, y, 4, 1, "666d70").rect(x, y + 1, 4, 1, "3c4143")
    s.region("console", 96, 64, 64, 48, "787f82", 0.02, 1).panel(3, 3, 58, 42, 0.98, 0.78)
    s.region("console_door", 160, 48, 48, 48, "727a7d", 0.02, 1).panel(5, 5, 38, 38, 0.96, 0.6).rect(37, 21, 3, 6, "1b1c1d")
    seat = s.region("seat", 96, 112, 64, 32, "1f2224", 0.05, 1)
    seat.rows((2, 29), 1.5).cols((15, 31, 47), 0.6)
    s.region("post", 208, 48, 32, 32, "8b9295", 0.03, 1)
    s.region("rail", 208, 80, 32, 16, "aeb4b6", 0.05, 1).rows((4,), 1.15)
    s.region("chassis", 160, 96, 32, 32, "2b2e30", 0.05, 1)
    s.region("rubber", 192, 96, 24, 24, "161718", 0.07, 1)
    s.region("bright", 216, 96, 16, 24, "b9bec0", 0.05, 1)
    s.region("rope", 232, 96, 24, 8, "c98f34", 0.10, 1).cols(range(0, 24, 3), 0.7)
    s.region("line", 232, 104, 24, 8, "c6c2ae", 0.10, 1).cols(range(0, 24, 3), 0.75)
    s.region("lamp", 232, 112, 16, 16, "8b8d86", 0).radial([(1.0, "3a3c3c"), (0.82, "e9e4c8"), (0.4, "fffbe8")])
    s.region("cowl", 0, 160, 64, 48, "24272a", 0.03, 1).rows((30,), 0.6).rows((31,), 1.4).rect(8, 36, 48, 3, "a33a2c")
    s.region("cowl_top", 64, 160, 32, 32, "2a2e31", 0.03, 1).panel(4, 4, 24, 24, 1.05, 0.7)
    s.region("leg", 96, 144, 32, 48, "3a3f43", 0.04, 1)
    s.region("radome", 128, 144, 32, 16, "d9dcd8", 0.02, 1)
    s.region("radome_top", 128, 160, 32, 32, "d9dcd8", 0.02, 1).radial([(1.0, "c5c8c4"), (0.85, "dfe2de")])
    s.region("red", 160, 128, 16, 16, "b32a1c", 0.03, 1)
    s.region("green", 176, 128, 16, 16, "1f8a4a", 0.03, 1)
    s.region("orange", 192, 120, 40, 24, "d8661c", 0.04, 1).rows((8, 16), 0.8)
    s.region("anti", 160, 144, 64, 24, "5b2620", 0.05, 1)
    return s


def ring(at, way, radius: float, sides: int = 12, squash: float = 1.0):
    """Points round a tube, starting at its outside and going over the top. ``way`` runs along it, level."""
    way = Vector(way).normalized()
    up = Vector((0, 1, 0))
    out = up.cross(way).normalized()  # to the left of the way it runs
    return [Vector(at) + (out * math.cos(k / sides * math.tau) + up * math.sin(k / sides * math.tau) * squash) * radius for k in range(sides)]


def tubes(p: Part, burnt: bool) -> None:
    sides, squash = 12, 0.5 if burnt else 1.0
    low = -0.10 if burnt else 0.0
    left = [Vector((x, y + low, z)) for x, y, z in RUN]
    right = [Vector((-q.x, q.y, q.z)) for q in reversed(left[:-1])]
    path = left + right
    rings, runs, run = [], [], 0.0
    for i, at in enumerate(path):
        # Forwards along the left tube and back along the right, so its outside is always on the left hand
        before, after = path[max(i - 1, 0)], path[min(i + 1, len(path) - 1)]
        way = after - before
        way.y = 0
        rings.append(ring(at, way, TUBE, sides, squash))
        run += (at - before).length
        runs.append(run)
    for i, (a, b) in enumerate(zip(rings, rings[1:])):
        middle = (path[i] + path[i + 1]) / 2
        # Each stretch gets as much of the picture as it is long, one picture to about 1.5 blocks
        u0 = runs[i] / 1.5 % 1.0
        u1 = min(1.0, u0 + (runs[i + 1] - runs[i]) / 1.5)
        for k in range(sides):
            n = (k + 1) % sides
            pts = [a[k], a[n], b[n], b[k]]
            uv = [(u0, k / sides), (u0, (k + 1) / sides), (u1, (k + 1) / sides), (u1, k / sides)]
            normal = (pts[1] - pts[0]).cross(pts[2] - pts[0])
            if normal.dot(sum(pts, Vector()) / 4 - middle) < 0:
                pts, uv = pts[::-1], uv[::-1]
            p.face(pts, uv, "tube", FLAT)
        if not burnt:
            strake(p, path[i], path[i + 1], a, b)
    # Cones close the ends behind the transom
    for side, face in ((1, rings[0]), (-1, rings[-1])):
        tip = Vector((side * 1.0, 0.76 + low, -3.42))
        inner = Vector((side * 1.0, 0.72 + low, -3.0))
        for k in range(sides):
            n = (k + 1) % sides
            pts = [face[k], face[n], tip]
            uv = [(k / sides, 1), ((k + 1) / sides, 1), ((k + 0.5) / sides, 0)]
            if (pts[1] - pts[0]).cross(pts[2] - pts[0]).dot((pts[0] + pts[1]) / 2 - inner) < 0:
                pts, uv = pts[::-1], uv[::-1]
            p.face(pts, uv, "cone", FLAT)


def strake(p: Part, a, b, ring_a, ring_b) -> None:
    """The rubber strip round the outside, that the boat leans on when it comes alongside."""
    for low, high in ((-0.075, 0.0), (0.0, 0.075)):
        out_a, out_b = ring_a[0] - a, ring_b[0] - b
        grow = 1 + 0.03 / TUBE
        flat = 1 + 0.012 / TUBE
        reach = (flat, grow) if low < 0 else (grow, flat)
        pts = [a + out_a * reach[0] + Vector((0, low, 0)), b + out_b * reach[0] + Vector((0, low, 0)),
               b + out_b * reach[1] + Vector((0, high, 0)), a + out_a * reach[1] + Vector((0, high, 0))]
        quad(p, pts, "strake", (out_a + out_b))


def lines(p: Part) -> None:
    """Grab lines looped along the tubes, handles, and wear patches where people climb over."""
    for side in (1, -1):
        stops = [(side * (1.0 + TUBE * 0.62), 0.72 + TUBE * 0.80, z) for z in (-2.7, -1.9, -1.1, -0.3, 0.5, 1.25)]
        for a, b in zip(stops, stops[1:]):
            mid = ((a[0] + b[0]) / 2 + side * 0.075, a[1] - 0.09, (a[2] + b[2]) / 2)
            cable(p, [a, mid, b], 0.013, "line", 4)
        for x, y, z in stops:
            p.box((x - 0.035, y - 0.03, z - 0.04), (x + 0.035, y + 0.02, z + 0.04), "patch", "patch")
        for z in (0.1, -0.85, -1.75):
            # Where a foot goes
            quad(p, [(side * 0.88, 0.988, z - 0.2), (side * 1.12, 0.988, z - 0.2), (side * 1.12, 0.988, z + 0.2), (side * 0.88, 0.988, z + 0.2)], "patch", (0, 1, 0))


def bottom(p: Part) -> None:
    """A deep V, which comes up to a point at the bow. Dull red below the water, as it keeps weed off."""
    rows = []
    for z, keel, chine, edge, top in ((STERN, 0.0, 0.66, 0.20, 0.50), (-1.4, 0.0, 0.70, 0.21, 0.50), (0.2, 0.0, 0.72, 0.23, 0.50), (1.2, 0.04, 0.68, 0.29, 0.54),
                                      (2.0, 0.15, 0.55, 0.42, 0.60), (2.6, 0.34, 0.34, 0.58, 0.68), (3.02, 0.62, 0.05, 0.74, 0.78)):
        rows.append((Vector((0, keel, z)), Vector((chine, edge, z)), Vector((min(0.80, chine + 0.12), top, z))))
    for a, b in zip(rows, rows[1:]):
        for side in (1, -1):
            def m(v):
                return Vector((side * v.x, v.y, v.z))
            quad(p, [m(a[0]), m(b[0]), m(b[1]), m(a[1])], "anti", (side * 0.5, -1, 0))
            quad(p, [m(a[1]), m(b[1]), m(b[2]), m(a[2])], "hull", (side, -0.3, 0.1))
    # Spray rails along each side of the bottom
    for side in (1, -1):
        pts = [Vector((side * x, y, z)) for x, y, z in ((0.40, 0.115, STERN), (0.42, 0.12, 0.2), (0.38, 0.19, 1.2), (0.26, 0.30, 2.0))]
        for a, b in zip(pts, pts[1:]):
            quad(p, [a, b, b + Vector((side * 0.05, -0.01, 0)), a + Vector((side * 0.05, -0.01, 0))], "hull", (0, -1, 0))
            quad(p, [a + Vector((side * 0.05, -0.01, 0)), b + Vector((side * 0.05, -0.01, 0)), b + Vector((side * 0.05, 0.03, 0)), a + Vector((side * 0.05, 0.03, 0))], "hull", (side, 0, 0))


def deck(p: Part) -> None:
    for z0, z1 in ((STERN, -1.45), (-1.45, 0.0), (0.0, 1.45), (1.45, 1.95)):
        quad(p, [(-0.80, DECK, z0), (0.80, DECK, z0), (0.80, DECK, z1), (-0.80, DECK, z1)], "deck", (0, 1, 0))
    # A step up to the fore deck, with a locker's lid in it
    quad(p, [(-0.80, DECK, 1.95), (0.80, DECK, 1.95), (0.80, 0.66, 1.95), (-0.80, 0.66, 1.95)], "inner", (0, 0, -1))
    fore = [(0.80, 1.95), (0.66, 2.35), (0.44, 2.68), (0.0, 2.88)]
    for (xa, za), (xb, zb) in zip(fore, fore[1:]):
        quad(p, [(-xa, 0.66, za), (xa, 0.66, za), (xb, 0.66 + (zb - 1.95) * 0.06, zb), (-xb, 0.66 + (zb - 1.95) * 0.06, zb)], "deck", (0, 1, 0))
    p.box((-0.30, 0.66, 2.02), (0.30, 0.685, 2.40), "console", "console")
    # Lining between the deck and the tubes
    for side in (1, -1):
        quad(p, [(side * 0.80, DECK, STERN), (side * 0.80, DECK, 1.95), (side * 0.76, 0.76, 1.95), (side * 0.76, 0.76, STERN)], "inner", (-side, 0, 0))
    # Transom, cut down where the motors hang, with a well behind it
    p.box((-0.80, 0.20, STERN - 0.05), (0.80, 0.84, STERN + 0.03), "hull", "inner")
    for side in (1, -1):
        x0, x1 = sorted((side * 0.62, side * 0.80))
        p.box((x0, 0.84, STERN - 0.05), (x1, 1.00, STERN + 0.03), "hull", "inner")
    # A post to tow from, cleats, and the anchor in its clips with its rope
    p.lathe([("bright", [(0.035, 0.0), (0.030, 0.20), (0.05, 0.21), (0.05, 0.235), (0.0, 0.24)])], frame((0, 0.68, 2.55), "y"), 8)
    p.box((-0.11, 0.84, 2.535), (0.11, 0.862, 2.565), "bright")
    for side in (1, -1):
        p.box((side * 0.70 - 0.02, 1.0, STERN - 0.04), (side * 0.70 + 0.02, 1.05, STERN + 0.02), "bright")
        p.box((side * 0.70 - 0.02, 1.04, STERN - 0.09), (side * 0.70 + 0.02, 1.06, STERN + 0.07), "bright")
    coil = [(0.42 + 0.13 * math.cos(i * 0.8), 0.70 + i * 0.004, 2.18 + 0.13 * math.sin(i * 0.8)) for i in range(20)]
    cable(p, coil, 0.014, "rope", 4)
    p.box((-0.52, 0.665, 2.10), (-0.48, 0.70, 2.50), "chassis")
    p.box((-0.62, 0.665, 2.44), (-0.38, 0.70, 2.48), "chassis")


def console(p: Part) -> None:
    """A box in the middle of the boat that leans away from the helm at the top."""
    front, back, foot = 1.75, 1.15, DECK
    side_outline = [(back, foot), (front, foot), (front, 1.40), (1.60, 1.55), (1.32, 1.55), (back, 1.37)]
    for side in (1, -1):
        x = side * 0.62
        for i in range(1, len(side_outline) - 1):
            pts = [side_outline[0], side_outline[i], side_outline[i + 1]]
            face = [Vector((x, y, z)) for z, y in pts]
            uv = [((z - back) / 0.6, 1 - (y - foot) / 1.05) for z, y in pts]
            if (face[1] - face[0]).cross(face[2] - face[0]).x * side < 0:
                face, uv = face[::-1], uv[::-1]
            p.face(face, uv, "console", FLAT)
    quad(p, [(-0.62, foot, front), (0.62, foot, front), (0.62, 1.40, front), (-0.62, 1.40, front)], "console_door", (0, 0, 1))
    quad(p, [(-0.62, 1.40, front), (0.62, 1.40, front), (0.62, 1.55, 1.60), (-0.62, 1.55, 1.60)], "console", (0, 1, 1))
    quad(p, [(-0.62, 1.55, 1.60), (0.62, 1.55, 1.60), (0.62, 1.55, 1.32), (-0.62, 1.55, 1.32)], "console", (0, 1, 0))
    quad(p, [(-0.62, 1.55, 1.32), (0.62, 1.55, 1.32), (0.62, 1.37, back), (-0.62, 1.37, back)], "console", (0, 1, -1))
    quad(p, [(-0.62, foot, back), (0.62, foot, back), (0.62, 1.37, back), (-0.62, 1.37, back)], "console", (0, 0, -1))
    # A rail round the windscreen to hold on to
    cable(p, [(0.64, 1.42, 1.60), (0.64, 1.83, 1.46), (0.60, 1.86, 1.45), (-0.60, 1.86, 1.45), (-0.64, 1.83, 1.46), (-0.64, 1.42, 1.60)], 0.018, "rail", 6)
    for side in (1, -1):
        p.lathe([("rubber", [(0.085, -0.03), (0.085, 0.05), (0.065, 0.05), (0.065, 0.01)])], frame((side * 0.40, 1.42, 1.75), "z"), 12)
        p.disc("lamp", 0.068, 0.012, frame((side * 0.40, 1.42, 1.75), "z"), 12, bulge=0.02)


def seats(p: Part, burnt: bool) -> None:
    """Saddles on sprung posts: whoever rides astride can take the knocks with their knees."""
    for z in ROWS:
        for x in (SEAT_X, -SEAT_X):
            p.box((x - 0.12, DECK, z - 0.22), (x + 0.12, DECK + 0.03, z + 0.20), "chassis", "chassis")
            if burnt:
                p.box((x - 0.05, DECK + 0.03, z - 0.08), (x + 0.05, DECK + 0.42, z + 0.02), "chassis", "chassis")
                continue
            p.box((x - 0.11, DECK + 0.03, z - 0.20), (x + 0.11, 0.98, z + 0.16), "post", "post", 0.02)
            for y in (0.62, 0.70, 0.78, 0.86):
                p.box((x - 0.118, y, z - 0.208), (x + 0.118, y + 0.025, z + 0.168), "rubber", "rubber")
            p.box((x - 0.17, 0.98, z - 0.27), (x + 0.17, 1.10, z + 0.24), "seat", "seat", 0.05)
            back = Matrix.Translation((x, 1.08, z - 0.27)) @ Matrix.Rotation(math.radians(-7), 4, "X")
            p.box((-0.18, 0.0, -0.075), (0.18, 0.36, 0.0), "seat", "seat", 0.03, at=back)
            # What the next one holds on to
            cable(p, [back @ Vector(q) for q in ((0.13, 0.30, -0.07), (0.13, 0.34, -0.16), (0.0, 0.35, -0.18), (-0.13, 0.34, -0.16), (-0.13, 0.30, -0.07))], 0.014, "rail", 5)
    if not burnt:
        for z in (0.30, -0.65, -1.60):
            for x in (0.10, -0.10):
                # Straps for the feet
                p.box((x - 0.07, DECK + 0.001, z), (x + 0.07, DECK + 0.035, z + 0.04), "rubber", "rubber")


def arch(p: Part, burnt: bool) -> None:
    z = -2.66
    for side in (1, -1):
        for back in (0.0, -0.20):
            cable(p, [(side * 0.76, 0.80, z + back * 0.8), (side * 0.76, 1.60, z + back * 0.6), (side * 0.70, 2.20, z + back * 0.3), (side * 0.60, 2.38, z), (0, 2.40, z)], 0.028, "post", 6)
        p.box((side * 0.76 - 0.05, 0.76, z - 0.22), (side * 0.76 + 0.05, 0.80, z + 0.06), "chassis", "chassis")
    if burnt:
        return
    p.box((-0.16, 2.40, z - 0.14), (0.16, 2.43, z + 0.14), "chassis", "chassis")
    p.lathe([("radome", [(0.20, 0.0), (0.215, 0.04), (0.215, 0.11), (0.17, 0.155)])], frame((0, 2.43, z), "y"), 14)
    p.disc("radome_top", 0.17, 0.155, frame((0, 2.43, z), "y"), 14, bulge=0.012)
    for side, colour in ((1, "red"), (-1, "green")):
        p.box((side * 0.80 - 0.025, 2.15, -2.70), (side * 0.80 + 0.025, 2.25, -2.60), "chassis", "chassis")
        p.box((side * 0.80 - 0.018, 2.165, -2.60), (side * 0.80 + 0.018, 2.235, -2.585), colour, colour)
    p.lathe([("bright", [(0.022, 0.0), (0.022, 0.05), (0.0, 0.055)])], frame((0, 2.58, z), "y"), 8)
    for x, tall in ((0.46, 1.05), (-0.46, 0.80)):
        p.lathe([("rubber", [(0.022, 0.0), (0.022, 0.10)]), ("rubber", [(0.010, 0.10), (0.004, tall)])], frame((x, 2.39, z), "y"), 5)
    # A lifebuoy light and a ring on the arch
    ring_at = Vector((0.0, 1.62, z - 0.13))
    loop = [ring_at + Vector((math.cos(i / 14 * math.tau) * 0.24, math.sin(i / 14 * math.tau) * 0.24, 0)) for i in range(15)]
    cable(p, loop, 0.055, "orange", 6)
    p.box((-0.74, 1.60, z - 0.10), (0.74, 1.635, z - 0.065), "post", "post")


def outboard(s: Sheet) -> Part:
    """Hangs on the transom and turns about its post, which is the origin."""
    p = Part("rib_outboard", s)
    p.box((-0.11, -0.22, 0.0), (0.11, 0.06, 0.16), "chassis", "chassis")
    p.lathe([("bright", [(0.035, -0.26), (0.035, 0.10), (0.0, 0.11)])], frame((0, 0, -0.05), "y"), 8)
    # The cowl: narrower at the top, sloping down to the back
    low = [(-0.19, 0.02), (0.19, 0.02), (0.20, -0.30), (0.13, -0.56), (-0.13, -0.56), (-0.20, -0.30)]
    p.prism(low, 0.14, 0.24, "cowl", "cowl", Matrix.Identity(4))
    p.prism(low, 0.24, 0.60, "cowl", "cowl_top", Matrix.Identity(4), 0.90)
    p.prism([(x * 0.86, z * 0.86 - 0.04) for x, z in low], 0.60, 0.67, "cowl_top", "cowl_top", Matrix.Identity(4), 0.80)
    # Leg, the plate that keeps air away from the screw, gearcase and fin
    p.prism([(-0.085, -0.02), (0.085, -0.02), (0.075, -0.34), (0.0, -0.44), (-0.075, -0.34)], -0.62, 0.14, "leg", "leg", Matrix.Identity(4))
    p.box((-0.15, -0.64, -0.62), (0.15, -0.615, 0.0), "leg", "leg", 0.05)
    p.prism([(-0.035, 0.0), (0.035, 0.0), (0.03, -0.30), (-0.03, -0.30)], -1.10, -0.64, "leg", "leg", Matrix.Identity(4))
    p.lathe([("leg", [(0.0, -0.14), (0.05, -0.08), (0.068, 0.02), (0.065, 0.30), (0.04, 0.36), (0.0, 0.37)])], frame((0, -0.88, -0.02), "-z"), 10)
    for i in range(3):
        blade = Matrix.Translation((0, -0.88, -0.36)) @ Matrix.Rotation(i / 3 * math.tau, 4, "Z") @ Matrix.Rotation(math.radians(38), 4, "Y")
        p.box((-0.055, 0.03, -0.006), (0.055, 0.17, 0.006), "bright", "bright", at=blade)
    # Cables forward to the boat
    cable(p, [(0.05, 0.12, 0.02), (0.05, 0.20, 0.14), (0.03, 0.06, 0.24), (0.0, -0.12, 0.28)], 0.018, "rubber", 5)
    return p


def body(s: Sheet, name: str = "rib", burnt: bool = False) -> Part:
    p = Part(name, s)
    bottom(p)
    deck(p)
    tubes(p, burnt)
    if not burnt:
        lines(p)
    console(p)
    seats(p, burnt)
    arch(p, burnt)
    return p


def inside(panels: list[dict]) -> tuple[Sheet, Part]:
    """What is on the console: its panels, the column, and the small things that only show from the boat itself."""
    s = inside_sheet(2408, panels, white="8a9194", lining="787f82", pale="6b7275", cloth="1f2224",
                     notes=(("LIFEJACKETS", "ON"), ("KILL CORD", "ON WRIST"), ("MAX 8", "PERSONS"), ("VHF CH 16", "DISTRESS")))
    p = Part("rib_inside", s)
    for panel in panels:
        if panel["id"] != "wheel":
            panel_mesh(p, panel, 0.03)
    tilt = Matrix.Translation(STEERING_HUB) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X")
    p.lathe([("rubber", [(0.03, -0.02), (0.03, 0.02)]), ("chassis", [(0.045, 0.02), (0.045, 0.26)])], tilt @ frame((0, 0, 0), "z"), 10)
    # The box that the throttle stands on, with the cord that stops the motors if the helm goes overboard
    p.box((-0.02, 1.08, 1.02), (0.14, 1.22, 1.16), "edge", "edge", 0.01)
    p.box((0.055, 1.219, 1.05), (0.065, 1.222, 1.14), "dark", "dark")
    curl = [(0.13 + 0.05 * i / 18 + 0.016 * math.cos(i * 1.9), 1.12 - 0.20 * math.sin(i / 18 * math.pi), 1.03 + 0.016 * math.sin(i * 1.9)) for i in range(19)]
    cable(p, curl, 0.005, "red", 4)
    p.lathe([("red", [(0.016, 0.0), (0.016, 0.02), (0.0, 0.022)])], frame((0.13, 1.12, 1.02), "-z"), 8)
    # Radio with its microphone, a compass on top, a grip for the navigator, notices, and a locker below
    p.box((-0.50, 1.08, 1.09), (-0.22, 1.24, 1.16), "can", "edge")
    p.face([(-0.225, 1.085, 1.088), (-0.495, 1.085, 1.088), (-0.495, 1.235, 1.088), (-0.225, 1.235, 1.088)], [(0, 1), (1, 1), (1, 0), (0, 0)], "radio", FLAT)
    p.box((-0.60, 1.12, 1.10), (-0.55, 1.21, 1.14), "cushion", "cushion", 0.008)
    cable(p, [(-0.575, 1.12, 1.12), (-0.56, 1.00, 1.10), (-0.46, 1.01, 1.10), (-0.42, 1.09, 1.11)], 0.005)
    p.lathe([("dark", [(0.065, 0.0), (0.065, 0.03), (0.055, 0.06)]), ("glow", [(0.055, 0.06), (0.035, 0.085), (0.0, 0.09)])], frame((0.0, 1.55, 1.47), "y"), 12)
    handle(p, (-0.12, 1.26, 1.15), (-0.12, 1.04, 1.15), (0, 0, -0.06), "bright")
    note(p, 1, (0.30, 0.95, 1.147), (-1, 0, 0), (0, 1, 0), 0.15)
    note(p, 3, (-0.36, 1.00, 1.147), (-1, 0, 0), (0, 1, 0), 0.15)
    p.box((-0.20, 0.58, 1.135), (0.20, 0.88, 1.15), "lining", "edge")
    p.box((-0.03, 0.72, 1.12), (0.03, 0.75, 1.135), "bright", "bright")
    # A flare box under the helm's seat and a paddle along the side
    p.box((-0.76, 0.50, -2.55), (-0.60, 0.70, -2.30), "red", "red", 0.01)
    p.lathe([("wire", [(0.014, 0.0), (0.014, 1.0)])], frame((0.745, 0.60, -0.9), "z"), 6)
    p.box((0.735, 0.54, 0.08), (0.755, 0.67, 0.42), "wire", "wire", 0.0)
    return s, p


def wreck(s: Sheet) -> Part:
    p = body(s, "rib_wreck", burnt=True)
    for side in (1, -1):
        motor = outboard(s)
        tip = Matrix.Translation((side * MOTOR[0], MOTOR[1] - 0.05, MOTOR[2])) @ Matrix.Rotation(math.radians(14 * side), 4, "Y") @ Matrix.Rotation(math.radians(9), 4, "X")
        p.faces += [([tip @ v for v in pts], uvs) for pts, uvs in motor.faces]

    def sag(v: Vector) -> None:
        if v.y > 1.5:
            v.y -= 0.25 * (v.y - 1.5) * (1.3 + v.x)
            v.z -= 0.2 * (v.y - 1.5)
    buckle(p, 24, sag)
    return p


STEPS = 8


def save_foam() -> None:
    """
    The white water of a wake, and the drops in the air. Every pixel is there or not, as anything see-through would hide the
    game's water; both fall apart in STEPS pictures side by side. Foam is 32 across by 96 along, and its ends meet.
    """
    w, h = 32, 96
    rng = np.random.default_rng(5)

    def cloud(cells_x: int, cells_y: int) -> np.ndarray:
        grid = rng.random((cells_y, cells_x + 1))
        ys, xs = np.arange(h) / h * cells_y, np.arange(w) / w * cells_x
        y0, x0 = ys.astype(int), xs.astype(int)
        fy, fx = (ys - y0)[:, None], (xs - x0)[None]
        fy, fx = fy * fy * (3 - 2 * fy), fx * fx * (3 - 2 * fx)
        a, b = grid[y0][:, x0], grid[y0][:, x0 + 1]
        c, d = grid[(y0 + 1) % cells_y][:, x0], grid[(y0 + 1) % cells_y][:, x0 + 1]
        return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy

    noise = cloud(4, 12) * 0.45 + cloud(8, 24) * 0.33 + cloud(16, 48) * 0.22
    across = np.abs((np.arange(w) + 0.5) / w * 2 - 1)[None]
    solid = noise + 0.22 * (1 - across ** 2) - 0.50 * across ** 4
    px = np.zeros((h, w * STEPS, 4), np.float32)
    for step in range(STEPS):
        there = solid > np.quantile(solid, 0.42 + 0.55 * step / (STEPS - 1))
        thick = solid > np.quantile(solid, 0.66 + 0.33 * step / (STEPS - 1))
        px[:, step * w:(step + 1) * w, :3] = np.where(thick, 1.0, 0.86)[..., None] * np.array([0.98, 1.0, 1.0])
        px[:, step * w:(step + 1) * w, 3] = there
    write_png(ASSETS / "textures" / "entity" / "foam.png", w * STEPS, h, px.ravel())

    size, kinds = 16, 4
    px = np.zeros((size * kinds, size * STEPS, 4), np.float32)
    y, x = np.mgrid[0:size, 0:size]
    for kind in range(kinds):
        field = rng.random((size, size)) * 0.75
        for _ in range(5):
            cx, cy = rng.uniform(4, 11, 2)
            field += 0.55 * np.exp(-((x - cx) ** 2 + (y - cy) ** 2) / rng.uniform(3, 9))
        field -= 1.4 * np.maximum(0, np.hypot(x - 7.5, y - 7.5) / 8 - 0.72)
        for step in range(STEPS):
            at = (slice(kind * size, (kind + 1) * size), slice(step * size, (step + 1) * size))
            px[at][..., :3] = np.where(field > np.quantile(field, 0.8), 1.0, 0.90)[..., None]
            px[at][..., 3] = field > np.quantile(field, 0.62 + 0.34 * step / (STEPS - 1))
    write_png(ASSETS / "textures" / "entity" / "spray.png", size * STEPS, size * kinds, px.ravel())


def main() -> None:
    sheet = paint()
    burnt = burn(sheet)
    panels, levers = read_layout("rib")
    lined, fitted_in = inside([q for q in panels if q["id"] != "wheel"])
    screen = window_panes("rib", {"windscreen": [(-0.60, 1.55, 1.58), (0.60, 1.55, 1.58), (0.60, 1.84, 1.47), (-0.60, 1.84, 1.47)]})
    parts = [body(sheet), outboard(sheet), steering_wheel(sheet, "rib_steering"), wreck(burnt), fitted_in]
    for part in parts + screen:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    if "preview" in sys.argv:
        new_scene()
    save_foam()
    image = sheet.save(ASSETS / "textures" / "entity" / "rib.png")
    finishes("rib", paint, swap={}, patterned={"tube": ("3b4045", 40), "hull": ("6f777b", 40), "console": ("787f82", 40), "console_door": ("727a7d", 40), "cowl": ("24272a", 40), "cowl_top": ("2a2e31", 40), "patch": ("2c3034", 40), "cone": ("2f3337", 40)})
    scorched = burnt.save(ASSETS / "textures" / "entity" / "rib_wreck.png")
    lining = lined.save(ASSETS / "textures" / "entity" / "rib_inside.png")
    fitted, moving = export_moving()
    if "preview" in sys.argv:
        mat, small = material(image), material(fitted)
        place(parts[0], mat)
        place(fitted_in, material(lining))
        for part, there in place_moving(moving, panels, levers, Matrix.Identity(4), Matrix.Identity(4)):
            place(part, small, there)
        for side in (1, -1):
            place(parts[1], mat, Matrix.Translation((side * MOTOR[0], MOTOR[1], MOTOR[2])))
        place(parts[2], mat, Matrix.Translation(STEERING_HUB) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X"))
        place(parts[3], material(scorched), Matrix.Translation((5.0, 0, 0)))
        helm, chart = (SEAT_X, 2.02, 0.7), (-SEAT_X, 2.02, 0.7)
        render("rib", [
            ((4.6, 2.9, 5.6), (0, 0.9, 0), 38), ((-4.4, 3.2, -5.6), (0, 0.9, -0.2), 38), ((8.0, 1.2, 0), (0, 1.0, 0), 42), ((0, 1.6, 8.0), (0, 0.9, 0), 42),
            ((0, 7.5, 0.01), (0, 0, 0), 32), ((2.4, 0.2, 4.6), (0, 0.6, 0), 34), (helm, (0.31, 1.4, 1.23), 18), (helm, (0.3, 1.7, 4.0), 18),
            (chart, (-0.31, 1.4, 1.23), 18), (chart, (0.6, 1.0, -2.0), 18), ((-2.6, 1.9, -4.4), (0, 0.9, -3.0), 45), ((9.6, 3.0, 5.6), (5.0, 0.8, 0), 38)], floor=-0.4)


main()
