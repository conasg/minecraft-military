"""
Builds the utility truck, modelled on the cargo Humvee: body with a hollow cab, each window, a bench for the bed,
one wheel with and without its tyre, the steering wheel, and the burnt-out wreck.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_utility_truck.py [-- preview]

Faces +Z, +X is its left, origin on the ground below the middle. Seats, wheels and hull must match UTILITY_TRUCK
in core/vehicle/Vehicles.java; STEERING_* must match VehicleRenderer.

The paintwork is not wrapped panel by panel. It is painted on four flat views of the whole truck (side, top, front,
rear) and projected onto it, so camouflage and door lines run across the edges between panels.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bpy  # noqa: E402
import numpy as np  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render, rgb  # noqa: E402

TRACK, AXLE, TYRE = 1.08, 1.62, 0.56
RIM = TYRE - 0.17  # VehicleBody.TYRE
SEAT_X = 0.5
STEERING_HUB = (SEAT_X, 1.46, 0.56)
STEERING_TILT = 32.0
SQUASH = 0.58

OLIVE, DARK_OLIVE = "59633f", "424a31"
BROWN, BLACK = "57442f", "2a2b27"
STEEL, RUBBER, CANVAS = "3a3d3e", "242526", "4a4a38"

# The four painted views: where each starts on the sheet, and what part of the truck it covers
TEXELS = 40  # per block
Z0, Z1, Y0, Y1, X1 = -2.8, 2.8, 0.45, 2.45, 1.4
VIEWS = {"side": (256, 0), "top": (256, 80), "front": (256, 192), "rear": (368, 192)}


def paint() -> Sheet:
    s = Sheet(4471, 512)
    door = s.region("door", 0, 0, 96, 40, OLIVE, 0.03)
    door.panel(4, 4, 88, 33).rect(76, 12, 10, 3, STEEL).rows([22], 0.82)
    s.region("bed", 96, 0, 96, 32, OLIVE, 0.03).cols(range(8, 96, 16), 0.72).rows([1, 30], 0.8)
    s.region("plain", 192, 0, 64, 64, OLIVE, 0.03)
    hood = s.region("hood", 0, 40, 64, 64, OLIVE, 0.03)
    hood.panel(3, 3, 58, 58).louvres(14, 34, 14, 12, DARK_OLIVE, "545d40").louvres(36, 34, 14, 12, DARK_OLIVE, "545d40")
    nose = s.region("nose", 64, 40, 80, 40, OLIVE, 0.03)
    nose.rect(20, 5, 40, 28, "1c1e1c")
    for x in range(22, 59, 5):
        nose.rect(x, 5, 2, 28, DARK_OLIVE)
    s.region("edge", 144, 40, 48, 24, DARK_OLIVE, 0.03)
    s.region("chassis", 0, 104, 64, 32, STEEL, 0.05, 2).rows([8, 24], 0.75)
    floor = s.region("floor", 64, 80, 64, 48, "4b4d49", 0.04)
    for y in range(3, 48, 6):
        for x in range(3 + (y // 6 % 2) * 4, 64, 8):
            floor.rect(x, y, 3, 1, "60625c")
    s.region("trim", 128, 80, 64, 48, "3f4433", 0.03).panel(3, 3, 58, 42, 0.95, 0.8)
    seat = s.region("seat", 192, 64, 64, 48, CANVAS, 0.05)
    seat.cols([10, 21, 32, 43, 54], 0.72).rows([2, 45], 0.75)
    dash = s.region("dash", 0, 136, 128, 32, "262826", 0.05)
    for cx, r, tip in ((85, 11, (7, -7)), (102, 11, (-9, -3)), (114, 6, (3, -4)), (73, 6, (-3, -4))):
        # The panel is stretched sideways in the model, so the dials are painted narrow to come out round.
        for y in range(-r, r + 1):
            for x in range(-r, r + 1):
                d = math.hypot(x / SQUASH, y)
                if d <= r:
                    dash.rect(cx + x, 15 + y, 1, 1, "8b8d86" if d > r - 1.6 else "0f100f")
        for a in range(-210, 31, 40):
            # The model shows this mirrored, so the low end of a dial is the last tick, not the first.
            low = cx == 85 and a >= -10
            dash.rect(round(cx + math.cos(math.radians(a)) * (r - 3) * SQUASH),
                      round(15 + math.sin(math.radians(a)) * (r - 3)), 1, 2 if low else 1, "e0402c" if low else "d9dccb")
        # The big ones, speed and fuel, have needles that move: see VehicleMeshes.submitDials.
        for k in range(6 if r < 11 else 0):
            dash.rect(round(cx + tip[0] * SQUASH * k / 5), round(15 + tip[1] * k / 5), 1, 1, "d8622c")
    # A fuel pump on the gauge
    dash.rect(83, 8, 3, 5, "e0b23a").rect(84, 9, 1, 1, "0f100f").rect(87, 9, 1, 3, "e0b23a")
    dash.panel(6, 5, 38, 22, 1.15, 0.6)
    for i, c in enumerate(("b23a2a", "c9a02c", "4f8a3c", "8b8d86")):
        dash.rect(76 + i * 7, 27, 3, 2, c)
    tread = s.region("tread", 128, 128, 128, 24, RUBBER, 0.08)
    for x in range(0, 128, 8):
        tread.rect(x, 0, 3, 9, "121313").rect(x + 4, 13, 3, 11, "121313")
    s.region("tyre", 0, 168, 48, 48, RUBBER, 0.05).radial([
        (1.0, "202122"), (0.93, "2b2c2d"), (0.70, "1a1b1b"), (0.62, OLIVE), (0.50, DARK_OLIVE), (0.36, OLIVE),
        (0.16, STEEL)]).dots([(24, 11), (24, 36), (11, 24), (36, 24), (15, 15), (32, 15), (15, 32), (32, 32)], 0.3)
    s.region("lamp", 48, 168, 16, 16, "8b8d86", 0).radial([(1.0, "5a5c58"), (0.82, "e9e4c8"), (0.4, "fffbe8")])
    s.region("tail", 64, 168, 16, 16, "7e1d18", 0).rect(0, 10, 16, 6, "c9762c")
    s.region("rubber", 80, 168, 24, 24, "1b1c1c", 0.06)
    s.region("mirror", 104, 168, 16, 16, "8fa3ad", 0.05)
    s.region("can", 128, 152, 32, 32, "4c5a3a", 0.03).panel(4, 4, 24, 24, 0.9)
    s.region("bench", 160, 152, 64, 16, "6a5a3e", 0.06).rows([5, 10], 0.6)
    s.region("glass", 224, 152, 32, 32, "9fb4b4", 0.03)
    s.region("rim", 0, 216, 40, 40, DARK_OLIVE, 0.05).radial([
        (1.0, "1b1c1c"), (0.92, OLIVE), (0.76, DARK_OLIVE), (0.55, OLIVE), (0.24, STEEL)]).dots(
        [(20, 8), (20, 31), (8, 20), (31, 20)], 0.3)
    views(s)
    s.region("needle", 48, 216, 8, 8, "ff7a2c", 0)
    return s


def camouflage(rng):
    """Three-colour woodland pattern as a function of place, so that every view agrees with its neighbours."""
    waves = [(rng.normal(size=3) * (1.8, 2.6, 2.3), rng.uniform(0, math.tau), 1.0) for _ in range(7)]
    fine = [(rng.normal(size=3) * (4.0, 5.0, 3.2), rng.uniform(0, math.tau), 0.42) for _ in range(6)]

    def at(x, y, z):
        def field(terms, shift):
            return sum(w * np.sin(k[0] * x + k[1] * y + k[2] * z + p + shift) for k, p, w in terms)
        a, b = field(waves, 0.0) + field(fine, 0.0), field(waves, 2.1) + field(fine, 1.3)
        out = np.empty(a.shape + (3,), np.float32)
        out[:] = rgb(OLIVE)
        out[a > 1.75] = rgb(BROWN)
        out[b > 2.0] = rgb(BLACK)
        return out
    return at


def views(s: Sheet) -> None:
    pattern = camouflage(np.random.default_rng(29))
    wide, tall, deep = (round((hi - lo) * TEXELS) for lo, hi in ((Z0, Z1), (Y0, Y1), (-X1, X1)))
    for name, w, h in (("side", wide, tall), ("top", wide, deep), ("front", deep, tall), ("rear", deep, tall)):
        s.region(name, *VIEWS[name], w, h, OLIVE)
        # Pairs of texels, for chunkier pixels
        across = (np.arange(w) // 2 * 2 + 1) / TEXELS
        down = (np.arange(h) // 2 * 2 + 1)[:, None] / TEXELS
        u, v = np.broadcast_arrays(across, down)
        if name == "side":
            px = pattern(np.full(u.shape, 1.2), Y1 - v, Z0 + u)
        elif name == "top":
            px = pattern(X1 - v, np.full(u.shape, 1.6), Z0 + u)
        else:
            px = pattern(u - X1, Y1 - v, np.full(u.shape, 2.5 if name == "front" else -2.6))
        grain = np.repeat(np.repeat(s.rng.uniform(0.95, 1.05, (h // 2 + 1, w // 2 + 1)), 2, 0), 2, 1)[:h, :w, None]
        px = px * grain
        if name != "top":
            # Dust thrown up from the road
            low = np.clip((1.05 - (Y1 - v)) / 0.6, 0, 1)[..., None] * 0.55
            px = px * (1 - low) + rgb("6d6350") * low
        x, y = VIEWS[name]
        s.px[y:y + h, x:x + w] = np.clip(px, 0, 1)

    def spot(name, u, v, w, h, factor=None, colour=None):
        """Marks a rectangle given in blocks on a view. ``u`` and ``v`` are its lowest corner."""
        x, y = VIEWS[name]
        if name == "side":
            x0, y0 = (u - Z0), (Y1 - v - h)
        elif name == "top":
            x0, y0 = (u - Z0), (X1 - v - h)
        else:
            x0, y0 = (u + X1), (Y1 - v - h)
        x0, y0 = x + round(x0 * TEXELS), y + round(y0 * TEXELS)
        x1, y1 = x0 + max(1, round(w * TEXELS)), y0 + max(1, round(h * TEXELS))
        if colour is None:
            s.px[y0:y1, x0:x1] = np.clip(s.px[y0:y1, x0:x1] * factor, 0, 1)
        else:
            s.px[y0:y1, x0:x1] = rgb(colour)

    px = 1 / TEXELS

    def outline(name, u, v, w, h, line=0.55):
        spot(name, u, v, w, px, line)
        spot(name, u, v + h - px, w, px, line)
        spot(name, u, v, px, h, line)
        spot(name, u + w - px, v, px, h, line)
        spot(name, u + px, v + px, w - 2 * px, px, 1.25)

    # Door: seam, pressed cross, handle and hinges
    outline("side", -0.72, 0.80, 1.66, 0.74)
    for i in range(54):
        t = i / 53
        for way in (0, 1):
            y = 0.90 + 0.52 * (t if way else 1 - t)
            spot("side", -0.56 + 1.30 * t, y, 2 * px, 2 * px, colour="3d452e")
    spot("side", -0.60, 1.40, 0.20, 0.06, colour="1e1f1d")
    for y in (0.90, 1.36):
        spot("side", 0.88, y, 0.09, 0.06, colour="33372a")
    # Bed side: pressings and a row of rivets
    for z in np.arange(-2.42, -0.9, 0.38):
        outline("side", z, 1.52, 0.30, 0.34, 0.68)
    for z in np.arange(-2.5, 2.4, 0.16):
        spot("side", z, 1.44, px, px, 0.55)
    # Wing: a seam under the bonnet and a filler plate
    spot("side", 1.02, 1.385, 1.4, px, 0.5)
    outline("side", 1.05, 1.02, 0.12, 0.26)
    # Bonnet: seams, two banks of louvres, a grab strip
    outline("top", 1.03, -0.98, 1.34, 1.96, 0.55)
    spot("top", 1.03, -0.70, 1.34, px, 0.62)
    spot("top", 1.03, 0.70, 1.34, px, 0.62)
    for side in (-0.52, 0.16):
        for i in range(8):
            spot("top", 1.24 + i * 0.075, side, px, 0.36, 0.35)
            spot("top", 1.24 + i * 0.075 + px, side, px, 0.36, 1.3)
    spot("top", 2.02, -0.42, 0.10, 0.84, 0.75)
    # Roof: pressed ribs and a hatch
    for x in (-0.86, -0.55, 0.55, 0.86):
        spot("top", -0.70, x, 1.5, 2 * px, 0.72)
        spot("top", -0.70, x + 2 * px, 1.5, px, 1.2)
    outline("top", -0.30, -0.36, 0.72, 0.72, 0.6)
    # Front: seven slots between the lamps
    spot("front", -0.56, 0.92, 1.12, 0.40, colour="33382a")
    for i in range(7):
        spot("front", -0.52 + i * 0.152, 0.95, 0.10, 0.34, colour="121311")
    for x in (-1.12, 1.00):
        spot("front", x, 1.02, 0.12, 0.09, colour="c8792a")
    # Rear: tailgate
    outline("rear", -1.02, 1.46, 2.04, 0.44)
    for x in (-0.68, 0.0, 0.68):
        spot("rear", x - 0.03, 1.48, 0.06, 0.40, 0.72)
    spot("rear", -0.16, 1.72, 0.32, 0.12, colour="2b2f22")


def burn(s: Sheet) -> Sheet:
    """The same paintwork after a fire: soot, bare grey metal, and rust where the paint went."""
    b = Sheet(918, s.size)
    b.regions = s.regions
    grey = s.px.mean(axis=2, keepdims=True)
    # Broad blotches: coarse noise, smoothed up to full size and broken up a little at the edges
    coarse = b.rng.random((s.size // 16 + 2, s.size // 16 + 2))
    at = np.arange(s.size) / 16
    rows = np.array([np.interp(at, np.arange(coarse.shape[1]), row) for row in coarse])
    patches = np.array([np.interp(at, np.arange(coarse.shape[0]), col) for col in rows.T]).T
    speckle = np.repeat(np.repeat(b.rng.random((s.size // 2, s.size // 2)), 2, 0), 2, 1)
    patches = (patches + 0.16 * speckle)[..., None]
    fine = b.rng.random((s.size, s.size, 1))
    b.px = np.clip(grey * 0.34 * np.array([1.0, 0.96, 0.92]) + 0.02, 0, 1)
    rust = np.array([0.30, 0.17, 0.10]) * (0.6 + 0.9 * grey)
    b.px = np.where(patches > 0.80, rust, b.px)
    b.px = np.where((patches < 0.40), b.px * 0.55, b.px) * (0.88 + 0.24 * fine)
    b.px = b.px.astype(np.float32)
    return b


class Hide:
    """Panels that carry the paintwork."""

    def __init__(self, part: Part):
        self.part = part

    def quad(self, points, out) -> None:
        """One flat panel, turned to face ``out``."""
        pts = [Vector(p) for p in points]
        n = Vector((0.0, 0.0, 0.0))
        for a, b in zip(pts, pts[1:] + pts[:1]):
            n += a.cross(b)
        if n.dot(Vector(out)) < 0:
            pts, n = pts[::-1], -n
        ax, ay, az = abs(n.x), abs(n.y), abs(n.z)
        view = "top" if ay >= max(ax, az) else "side" if ax >= az else "front" if n.z > 0 else "rear"
        uvs = []
        for p in pts:
            if view == "side":
                uvs.append(((p.z - Z0) / (Z1 - Z0), (Y1 - p.y) / (Y1 - Y0)))
            elif view == "top":
                uvs.append(((p.z - Z0) / (Z1 - Z0), (X1 - p.x) / (2 * X1)))
            else:
                uvs.append(((p.x + X1) / (2 * X1), (Y1 - p.y) / (Y1 - Y0)))
        self.part.face(pts, uvs, view, Matrix.Identity(4))

    def box(self, lo, hi, skip: str = "") -> None:
        (x0, y0, z0), (x1, y1, z1) = lo, hi
        sides = {
            "+x": ([(x1, y0, z0), (x1, y1, z0), (x1, y1, z1), (x1, y0, z1)], (1, 0, 0)),
            "-x": ([(x0, y0, z0), (x0, y1, z0), (x0, y1, z1), (x0, y0, z1)], (-1, 0, 0)),
            "+y": ([(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], (0, 1, 0)),
            "-y": ([(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)], (0, -1, 0)),
            "+z": ([(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)], (0, 0, 1)),
            "-z": ([(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)], (0, 0, -1))}
        for name, (pts, out) in sides.items():
            if name not in skip.split():
                self.quad(pts, out)

    def plate(self, outline, x0: float, x1: float) -> None:
        """A side panel: a convex outline of (z, y) between two values of x."""
        n = len(outline)
        cz, cy = sum(p[0] for p in outline) / n, sum(p[1] for p in outline) / n
        for x, out in ((x0, (-1, 0, 0)), (x1, (1, 0, 0))):
            for i in range(1, n - 1, 2):
                corner = [outline[0], outline[i], outline[i + 1]] + ([outline[i + 2]] if i + 2 < n else [])
                self.quad([(x, y, z) for z, y in corner], out)
        for (za, ya), (zb, yb) in zip(outline, outline[1:] + outline[:1]):
            out = (0, (ya + yb) / 2 - cy, (za + zb) / 2 - cz)
            normal = (0, zb - za, -(yb - ya))
            if normal[1] * out[1] + normal[2] * out[2] < 0:
                normal = (0, -normal[1], -normal[2])
            self.quad([(x0, ya, za), (x1, ya, za), (x1, yb, zb), (x0, yb, zb)], normal)

    def loft(self, sections, out=(0, 1, 0)) -> None:
        """A skin over rows of points, such as a bonnet. All rows have the same number of points."""
        for row, after in zip(sections, sections[1:]):
            for i in range(len(row) - 1):
                self.quad([row[i], row[i + 1], after[i + 1], after[i]], out)


def bonnet(hide: Hide) -> None:
    """One wide panel: flat along the middle, falling away to the wings and rolling over at the nose."""
    rows = []
    for z, y, half in ((1.0, 1.60, 1.2), (1.95, 1.50, 1.2), (2.24, 1.44, 1.18), (2.38, 1.35, 1.14)):
        rows.append([(-half, y - 0.17, z), (-half + 0.09, y - 0.07, z), (-0.70, y, z),
                     (0.70, y, z), (half - 0.09, y - 0.07, z), (half, y - 0.17, z)])
    hide.loft(rows)
    # Roll over the nose, and close the back edge under the windscreen
    front = rows[-1]
    foot = [(x, 1.30 if abs(x) < 1.1 else y, 2.44 if abs(x) < 1.1 else 2.40) for x, y, _ in front]
    foot = [(x, min(y, 1.30 if abs(x) < 1.0 else 1.18), z) for x, y, z in foot]
    for i in range(len(front) - 1):
        hide.quad([front[i], front[i + 1], foot[i + 1], foot[i]], (0, 0.3, 1))


def body(s: Sheet, name: str = "utility_truck", burnt: bool = False) -> Part:
    p = Part(name, s)
    hide = Hide(p)
    # Frame, axles, gearbox and exhaust
    for x in (-0.44, 0.34):
        p.box((x, 0.56, -2.5), (x + 0.10, 0.72, 2.42), "chassis")
    p.box((-0.24, 0.50, -0.7), (0.24, 0.74, 0.6), "chassis")
    for z in (AXLE, -AXLE):
        p.box((-0.24, 0.44, z - 0.17), (0.24, 0.70, z + 0.17), "chassis")
        for side in (1, -1):
            x0, x1 = sorted((side * 0.22, side * 0.92))
            p.box((x0, 0.53, z - 0.05), (x1, 0.60, z + 0.05), "chassis")
            p.box((x0, 0.62, z - 0.16), (x1, 0.66, z + 0.16), "edge")
            k = side * 0.58
            p.lathe([("rubber", [(0.07, 0), (0.07, 0.42)])], frame((k, 0.62, z - 0.12), "y"), 8)
    p.lathe([("chassis", [(0.045, 0), (0.045, 1.5)]), ("rubber", [(0.045, 1.5), (0.03, 1.5), (0.03, 1.3)])],
            frame((0.62, 0.6, -1.05), "-z"), 8)

    for side in (1, -1):
        def span(a: float, b: float) -> tuple[float, float]:
            return tuple(sorted((side * a, side * b)))

        # Sill, door with its frame, and trim inside
        x0, x1 = span(0.80, 1.20)
        hide.box((x0, 0.62, -0.84), (x1, 0.79, 1.0))
        a, b = span(1.10, 1.19)
        hide.box((a, 0.79, -0.76), (b, 1.55, 1.0))
        x0, x1 = span(1.075, 1.10)
        p.box((x0, 0.80, -0.75), (x1, 1.53, 0.98), "trim")
        hide.box((a, 1.55, -0.82), (b, 2.27, -0.64))
        hide.plate([(0.90, 1.55), (1.0, 1.55), (0.90, 2.27), (0.79, 2.27)], a, b)
        hide.box((a, 2.19, -0.64), (b, 2.27, 0.82))
        x0, x1 = span(1.19, 1.225)
        p.box((x0, 1.43, -0.60), (x1, 1.47, -0.42), "rubber")
        # Mirror on its arm
        x0, x1 = span(1.18, 1.40)
        p.box((x0, 1.60, 0.93), (x1, 1.63, 0.96), "rubber")
        p.box((x0, 1.98, 0.88), (x1, 2.01, 0.91), "rubber")
        x0, x1 = span(1.28, 1.48)
        p.box((x0, 1.62, 0.90), (x1, 1.99, 0.95), "rubber")
        m0, m1 = span(1.30, 1.46)
        p.face([(m1, 1.64, 0.898), (m0, 1.64, 0.898), (m0, 1.97, 0.898), (m1, 1.97, 0.898)],
               [(0, 1), (1, 1), (1, 0), (0, 0)], "mirror", Matrix.Identity(4))
        # Front wing, cut back around the wheel, and the dark well inside it
        x0, x1 = span(1.02, 1.21)
        hide.plate([(1.0, 0.79), (1.02, 0.79), (1.14, 1.22), (1.14, 1.43), (1.0, 1.43)], x0, x1)
        hide.plate([(1.14, 1.22), (2.16, 1.22), (2.10, 1.34), (1.14, 1.43)], x0, x1)
        hide.plate([(2.16, 1.22), (2.26, 0.90), (2.42, 0.90), (2.40, 1.20), (2.24, 1.28), (2.10, 1.34)], x0, x1)
        x0, x1 = span(0.56, 0.60)
        p.box((x0, 0.62, 1.0), (x1, 1.42, 2.36), "chassis")
        x0, x1 = span(0.60, 1.18)
        p.box((x0, 0.79, 0.98), (x1, 1.42, 1.0), "chassis")
        # Bed: upright sides over a wheel arch, with a lip along the top
        x0, x1 = span(1.12, 1.20)
        hide.box((x0, 1.40, -2.58), (x1, 1.92, -0.84))
        x0, x1 = span(1.09, 1.23)
        hide.box((x0, 1.90, -2.60), (x1, 1.96, -0.83))
        x0, x1 = span(0.96, 1.21)
        hide.plate([(-0.84, 0.79), (-0.84, 1.41), (-1.04, 1.41), (-1.12, 1.24), (-1.00, 0.79)], x0, x1)
        hide.plate([(-1.04, 1.41), (-2.20, 1.41), (-2.12, 1.24), (-1.12, 1.24)], x0, x1)
        hide.plate([(-2.20, 1.41), (-2.58, 1.41), (-2.58, 0.86), (-2.26, 0.86), (-2.12, 1.24)], x0, x1)
        x0, x1 = span(0.56, 0.60)
        p.box((x0, 0.62, -2.50), (x1, 1.40, -0.84), "chassis")
        for z in (-2.42, -1.66, -0.95):
            x0, x1 = span(1.20, 1.235)
            p.box((x0, 1.50, z), (x1, 1.90, z + 0.05), "edge")
        # Mud flap, tail lamps, reflector
        x0, x1 = span(0.92, 1.22)
        p.box((x0, 0.42, -2.40), (x1, 0.88, -2.37), "rubber")
        p.box((x0 + 0.02, 1.02, -2.64), (x1 - 0.02, 1.26, -2.58), "chassis")
        k = side * 1.07
        for y, r in ((1.19, 0.055), (1.08, 0.045)):
            p.disc("tail", r, 0.0, frame((k, y, -2.645), "-z"), 10, bulge=0.015)
        # Head lamp in its ring
        k = side * 0.80
        p.lathe([("rubber", [(0.165, 0), (0.165, 0.045), (0.135, 0.045), (0.135, 0.01)])], frame((k, 1.12, 2.44), "z"), 14)
        p.disc("lamp", 0.137, 0.012, frame((k, 1.12, 2.44), "z"), 14, bulge=0.03)
        p.box((k - 0.17, 1.27, 2.44), (k + 0.17, 1.29, 2.52), "edge")
        # Lifting eyes on the bonnet, tow hooks on the bumper
        for z, y in ((1.12, 1.575), (2.05, 1.46)):
            p.box((side * 0.88 - 0.02, y - 0.03, z), (side * 0.88 + 0.02, y + 0.05, z + 0.09), "rubber")
        p.box((side * 0.62 - 0.03, 0.64, 2.60), (side * 0.62 + 0.03, 0.78, 2.70), "rubber")

    bonnet(hide)
    # Nose, bumper, and a guard standing in front of the slots
    hide.box((-1.02, 0.84, 2.36), (1.02, 1.31, 2.44), "-z")
    p.box((-0.56, 0.62, 2.30), (0.56, 0.86, 2.36), "chassis")
    p.box((-1.14, 0.62, 2.46), (1.14, 0.80, 2.60), "chassis")
    for x in (-0.46, 0.46):
        p.box((x - 0.025, 0.80, 2.53), (x + 0.025, 1.34, 2.58), "rubber")
    for y in (1.0, 1.31):
        p.box((-0.50, y, 2.53), (0.50, y + 0.045, 2.58), "rubber")
    # Air intake standing beside the windscreen
    p.lathe([("edge", [(0.075, 0), (0.075, 0.56)]), ("rubber", [(0.12, 0.56), (0.13, 0.66), (0.09, 0.73), (0.0, 0.75)])],
            frame((-0.98, 1.46, 1.14), "y"), 10)

    # Cab: floor, bulkheads, roof, windscreen frame leaning back
    p.box((-1.1, 0.76, -0.75), (1.1, 0.8, 1.0), "floor")
    p.box((-1.1, 0.8, -0.80), (1.1, 1.52, -0.75), "trim")
    hide.box((-1.12, 0.80, -0.84), (1.12, 1.62, -0.80))
    hide.box((-1.12, 1.62, -0.84), (-0.98, 2.27, -0.76))
    hide.box((0.98, 1.62, -0.84), (1.12, 2.27, -0.76))
    hide.box((-0.98, 2.10, -0.84), (0.98, 2.27, -0.76))
    p.box((-1.12, 2.255, -0.82), (1.12, 2.275, 0.86), "trim")
    lip, top = [(-1.21, -0.88), (1.21, -0.88), (1.21, 0.92), (-1.21, 0.92)], 2.33
    crown = [(-1.10, -0.76), (1.10, -0.76), (1.10, 0.78), (-1.10, 0.78)]
    hide.box((-1.21, 2.27, -0.88), (1.21, top, 0.92), "+y")
    for i in range(4):
        (ax, az), (bx, bz), (cx, cz), (dx, dz) = lip[i], lip[(i + 1) % 4], crown[(i + 1) % 4], crown[i]
        hide.quad([(ax, top, az), (bx, top, bz), (cx, 2.40, cz), (dx, 2.40, dz)], (0, 1, 0))
    hide.quad([(x, 2.40, z) for x, z in crown], (0, 1, 0))
    p.box((-1.1, 0.8, 0.94), (1.1, 1.56, 1.0), "trim")
    for x0, x1 in ((-1.12, -1.04), (-0.04, 0.04), (1.04, 1.12)):
        hide.plate([(0.94, 1.55), (1.01, 1.55), (0.90, 2.27), (0.83, 2.27)], x0, x1)
    hide.plate([(0.955, 1.54), (1.02, 1.54), (1.01, 1.61), (0.945, 1.61)], -1.10, 1.10)
    hide.plate([(0.85, 2.18), (0.925, 2.18), (0.915, 2.27), (0.835, 2.27)], -1.10, 1.10)
    for x in (-0.62, 0.42):
        p.box((x, 1.61, 1.0), (x + 0.02, 1.64, 1.03), "rubber")
        wiper = Matrix.Translation((x, 1.62, 1.015)) @ Matrix.Rotation(math.radians(-9), 4, "X") @ Matrix.Rotation(
            math.radians(-38), 4, "Z")
        p.box((-0.008, 0.0, 0.0), (0.008, 0.40, 0.012), "rubber", at=wiper)

    # Dashboard, pushed out towards the crew
    p.box((-1.08, 1.18, 0.7), (1.08, 1.5, 0.94), "trim", "rubber")
    p.face([(1.08, 1.18, 0.698), (-1.08, 1.18, 0.698), (-1.08, 1.5, 0.698), (1.08, 1.5, 0.698)],
           [(1, 1), (0, 1), (0, 0), (1, 0)], "dash", Matrix.Identity(4))
    # The hump over the gearbox, with a radio on it
    p.box((-0.17, 0.8, -0.72), (0.17, 1.04, 0.7), "trim")
    p.box((-0.15, 1.04, -0.10), (0.02, 1.20, 0.26), "chassis", "rubber")
    # Steering column, gear lever, pedals, grab handle
    tilt = Matrix.Translation(STEERING_HUB) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X")
    p.lathe([("rubber", [(0.03, -0.02), (0.03, 0.0)])], tilt @ frame((0, 0, 0), "z"), 6)
    p.lathe([("rubber", [(0.045, 0.02), (0.045, 0.34)])], tilt @ frame((0, 0, 0), "z"), 8)
    lever = Matrix.Translation((0.09, 1.02, 0.40)) @ Matrix.Rotation(math.radians(-14), 4, "X")
    p.lathe([("chassis", [(0.018, 0), (0.018, 0.30)]), ("rubber", [(0.045, 0.30), (0.045, 0.36), (0.0, 0.40)])], lever, 8)
    for x in (0.38, 0.52, 0.66):
        p.box((x - 0.05, 0.86, 0.84), (x + 0.05, 0.98, 0.88), "rubber")
    p.box((-0.75, 1.54, 0.72), (-0.35, 1.57, 0.75), "rubber")
    # Seats
    for x in (SEAT_X, -SEAT_X):
        p.box((x - 0.27, 0.8, -0.42), (x + 0.27, 0.92, 0.14), "chassis")
        if burnt:
            continue
        p.box((x - 0.29, 0.92, -0.45), (x + 0.29, 1.04, 0.2), "seat", "seat", 0.04)
        back = Matrix.Translation((x, 1.0, -0.46)) @ Matrix.Rotation(math.radians(-9), 4, "X")
        p.box((-0.28, 0.0, -0.1), (0.28, 0.72, 0.02), "seat", "seat", at=back)
    # Load bed: floor, front wall, tailgate on its chains
    p.box((-1.12, 1.38, -2.56), (1.12, 1.46, -0.84), "chassis", "floor")
    hide.box((-1.12, 1.46, -0.92), (1.12, 1.92, -0.85))
    hide.box((-1.10, 1.40, -2.64), (1.10, 1.92, -2.57))
    # Closes the space under the bed
    hide.box((-0.96, 0.84, -2.60), (0.96, 1.40, -2.56))
    for x in (-1.12, 1.12):
        chain = Matrix.Translation((x, 1.88, -2.60)) @ Matrix.Rotation(math.radians(6), 4, "X")
        p.box((-0.012, -0.36, -0.05), (0.012, 0.0, -0.03), "rubber", at=chain)
    p.box((-1.16, 0.66, -2.70), (1.16, 0.84, -2.58), "chassis")
    p.box((-0.09, 0.66, -2.80), (0.09, 0.84, -2.70), "rubber")
    # Stowed outside: fuel can on the right, spade on the left, and a whip aerial
    p.box((-1.38, 1.46, -1.24), (-1.21, 1.88, -0.92), "can", "can", 0.03)
    p.box((-1.35, 1.88, -1.12), (-1.25, 1.92, -1.02), "rubber")
    p.box((1.24, 1.70, -2.30), (1.27, 1.73, -1.42), "bench")
    p.box((1.235, 1.62, -1.44), (1.265, 1.81, -1.18), "chassis")
    p.box((0.98, 1.92, -2.56), (1.10, 2.04, -2.44), "rubber")
    if not burnt:
        p.lathe([("rubber", [(0.012, 0), (0.005, 1.25)])], frame((1.04, 2.04, -2.50), "y"), 5)
    return p


def bench(s: Sheet) -> Part:
    """Room for one on the left-hand side of the bed. The right-hand side is the same, turned round."""
    p = Part("utility_truck_bench", s)
    for x in (0.76, 0.88, 1.00):
        p.box((x, 1.70, -0.40), (x + 0.10, 1.75, 0.40), "bench")
    for z in (-0.34, 0.28):
        p.box((0.80, 1.46, z), (0.86, 1.70, z + 0.05), "edge")
        p.box((0.76, 1.67, z), (1.12, 1.70, z + 0.05), "edge")
    p.box((1.08, 1.98, -0.40), (1.12, 2.10, 0.40), "bench")
    for z in (-0.34, 0.28):
        p.box((1.085, 1.75, z), (1.115, 1.98, z + 0.05), "edge")
    return p


def wreck(s: Sheet) -> Part:
    """What a fire leaves, in one piece: buckled, on its rims, with the soft parts gone."""
    p = body(s, "utility_truck_wreck", burnt=True)
    rng = np.random.default_rng(77)
    moved: dict[tuple, Vector] = {}

    def buckle(v: Vector) -> Vector:
        key = tuple(round(c, 2) for c in v)
        if key not in moved:
            out = Vector(rng.uniform(-0.028, 0.028, 3))
            if v.y > 2.05:
                out.y -= 0.16 * max(0.0, 1.0 - abs(v.x + 0.35)) + 0.05
            if v.z > 1.0 and v.y > 1.45:
                out.y += 0.07 * math.sin(v.z * 3.1)
            moved[key] = v + out
        return moved[key]

    p.faces = [([buckle(v) for v in pts], uvs) for pts, uvs in p.faces]
    for i, (x, z) in enumerate(((TRACK, AXLE), (-TRACK, AXLE), (TRACK, -AXLE), (-TRACK, -AXLE))):
        turn = Matrix.Rotation(0 if x > 0 else math.pi, 4, "Y") @ Matrix.Rotation(math.radians((7, -5, 3, 9)[i]), 4, "Z")
        p.faces += [([Matrix.Translation((x, TYRE, z)) @ turn @ v for v in pts], uvs) for pts, uvs in rim(s).faces]
    return p


def windows() -> list[Part]:
    """Each breaks by itself, so each is a mesh. Seen from both sides, so every pane is drawn twice."""
    s = Sheet(1, 32)
    s.region("glass", 0, 0, 32, 32, "9fb4b4")
    panes = {f"windscreen_{side}": [(x0, 1.60, 0.965), (x1, 1.60, 0.965), (x1, 2.19, 0.875), (x0, 2.19, 0.875)]
             for side, x0, x1 in (("right", -1.05, -0.04), ("left", 0.04, 1.05))}
    panes["window_rear"] = [(-0.98, 1.62, -0.80), (0.98, 1.62, -0.80), (0.98, 2.1, -0.80), (-0.98, 2.1, -0.80)]
    for side, x in (("right", -1.14), ("left", 1.14)):
        panes[f"window_{side}"] = [(x, 1.55, -0.64), (x, 1.55, 0.91), (x, 2.19, 0.81), (x, 2.19, -0.64)]
    parts = []
    for name, corners in panes.items():
        p = Part(f"utility_truck_{name}", s)
        uv = [(0, 1), (1, 1), (1, 0), (0, 0)]
        p.face(corners, uv, "glass", Matrix.Identity(4))
        p.face(corners[::-1], uv[::-1], "glass", Matrix.Identity(4))
        parts.append(p)
    return parts


def rim(s: Sheet) -> Part:
    """A wheel that has lost its tyre. Turns about X like the whole one."""
    p = Part("utility_truck_rim", s)
    at = frame((0, 0, 0), "x")
    p.lathe([("chassis", [(RIM, -0.12), (RIM - 0.04, -0.09), (RIM - 0.04, 0.09), (RIM, 0.12)])], at, 16)
    p.disc("rim", RIM, 0.12, at, 16, bulge=-0.05)
    p.disc("rim", RIM, 0.12, frame((0, 0, 0), "-x"), 16)
    p.lathe([("chassis", [(0.09, 0.08), (0.09, 0.15), (0.0, 0.15)])], at, 8)
    return p


def wheel(s: Sheet) -> Part:
    """Turns about X. The dished face looks along +X. Blocks of tread stand out all the way round."""
    p = Part("utility_truck_wheel", s)
    at, half, tyre = frame((0, 0, 0), "x"), 0.19, TYRE - 0.015
    p.lathe([("tread", [(tyre - 0.09, -half), (tyre - 0.02, -half + 0.05), (tyre, -0.09), (tyre, 0.09),
                        (tyre - 0.02, half - 0.05), (tyre - 0.09, half)])], at, 20)
    p.disc("tyre", tyre - 0.09, half, at, 20, bulge=-0.06)
    p.disc("tyre", tyre - 0.09, half, frame((0, 0, 0), "-x"), 20)
    for i in range(20):
        turn = Matrix.Rotation(i / 20 * math.tau, 4, "X")
        x0, x1 = (-0.15, 0.01) if i % 2 else (-0.01, 0.15)
        p.box((x0, tyre - 0.05, -0.045), (x1, TYRE, 0.045), "rubber", at=turn)
    p.lathe([("chassis", [(0.10, 0.11), (0.10, 0.20), (0.06, 0.23), (0.0, 0.23)])], at, 8)
    for i in range(8):
        a = i / 8 * math.tau
        p.lathe([("rubber", [(0.018, 0.14), (0.018, 0.165), (0.0, 0.165)])],
                Matrix.Translation((0, math.sin(a) * 0.17, math.cos(a) * 0.17)) @ at, 5)
    return p


def needle(s: Sheet) -> Part:
    """Points up and faces the driver, turning about Z."""
    p = Part("utility_truck_needle", s)
    p.box((-0.005, -0.018, -0.003), (0.005, 0.082, 0.0), "needle")
    return p


def steering(s: Sheet) -> Part:
    """Faces the driver along -Z and turns about Z."""
    p = Part("utility_truck_steering", s)
    n, r, t = 16, 0.21, 0.02
    for i in range(n):
        a, b = i / n * math.tau, (i + 1) / n * math.tau
        for j in range(6):
            c, d = j / 6 * math.tau, (j + 1) / 6 * math.tau

            def at(u, v):
                k = r + math.cos(v) * t
                return math.cos(u) * k, math.sin(u) * k, math.sin(v) * t

            p.face([at(a, c), at(b, c), at(b, d), at(a, d)], [(0, 0), (1, 0), (1, 1), (0, 1)], "rubber",
                   Matrix.Identity(4))
    for angle in (90, 210, 330):
        spoke = Matrix.Rotation(math.radians(angle), 4, "Z")
        p.box((0.03, -0.018, -0.01), (r, 0.018, 0.01), "chassis", at=spoke)
    p.lathe([("rubber", [(0.055, -0.02), (0.055, 0.02), (0.0, 0.025)])], frame((0, 0, 0), "-z"), 10)
    return p


def save_glass() -> None:
    """The panes' texture whole, cracked and broken. See-through, unlike the others."""
    n = 32
    rng = np.random.default_rng(12)
    clear = np.zeros((n, n, 4), np.float32)
    clear[...] = (0.66, 0.74, 0.74, 0.16)
    clear[4:13, 5:7] = clear[6:13, 7:8] = (0.80, 0.86, 0.86, 0.20)

    cracked = clear.copy()
    cx, cy = 19.0, 13.0
    for k in range(11):
        angle, x, y = k / 11 * math.tau + rng.uniform(-0.2, 0.2), cx, cy
        for _ in range(int(rng.uniform(9, 26))):
            x, y = x + math.cos(angle), y + math.sin(angle)
            angle += rng.uniform(-0.22, 0.22)
            if 0 <= x < n and 0 <= y < n:
                cracked[int(y), int(x)] = (0.88, 0.93, 0.93, 0.72)
    for r in (3.5, 7.5):
        for a in np.arange(0, math.tau, 0.09):
            if rng.random() < 0.6:
                x, y = int(cx + math.cos(a) * r), int(cy + math.sin(a) * r)
                cracked[y, x] = (0.88, 0.93, 0.93, 0.62)
    cracked[12:15, 18:21] = (0.94, 0.97, 0.97, 0.8)

    broken = np.zeros_like(clear)
    for side in range(4):
        edge = np.interp(np.arange(n), np.arange(0, n + 4, 4), rng.uniform(0, 8, 9) * (np.arange(9) % 2) + 1)
        for i in range(n):
            deep = int(edge[i])
            for d in range(deep + 1):
                at = [(d, i), (n - 1 - d, i), (i, d), (i, n - 1 - d)][side]
                broken[at] = (0.86, 0.92, 0.92, 0.6) if d == deep else (0.66, 0.74, 0.74, 0.26)

    for name, px in (("glass", clear), ("glass_cracked", cracked), ("glass_broken", broken)):
        image = bpy.data.images.new(f"utility_truck_{name}", n, n, alpha=True)
        image.colorspace_settings.name = "sRGB"
        image.alpha_mode = "CHANNEL_PACKED"
        image.pixels.foreach_set(px[::-1].ravel())
        image.filepath_raw = str(ASSETS / "textures" / "entity" / f"utility_truck_{name}.png")
        image.file_format = "PNG"
        image.save()


def main() -> None:
    sheet = paint()
    burnt = burn(sheet)
    parts = [body(sheet), wheel(sheet), steering(sheet), rim(sheet), wreck(burnt)]
    for part in parts + [bench(sheet), needle(sheet)] + windows():
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    if "preview" in sys.argv:
        new_scene()
    save_glass()
    image = sheet.save(ASSETS / "textures" / "entity" / "utility_truck.png")
    scorched = burnt.save(ASSETS / "textures" / "entity" / "utility_truck_wreck.png")
    if "preview" in sys.argv:
        mat = material(image)
        place(parts[0], mat)
        for x in (1, -1):
            for z in (AXLE, -AXLE):
                turn = Matrix.Identity(4) if x > 0 else Matrix.Rotation(math.pi, 4, "Y")
                place(parts[3 if x > 0 and z > 0 else 1], mat, Matrix.Translation((x * TRACK, TYRE, z)) @ turn)
        for x in (1, -1):
            for z in (-1.25, -2.05):
                turn = Matrix.Identity(4) if x > 0 else Matrix.Rotation(math.pi, 4, "Y")
                place(bench(sheet), mat, Matrix.Translation((0, 0, z)) @ turn)
        place(parts[2], mat, Matrix.Translation(STEERING_HUB) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X"))
        place(parts[4], material(scorched), Matrix.Translation((5.5, -0.17, 0)))
        render("utility_truck", [
            ((4.6, 2.6, 5.4), (0, 1.1, 0), 40), ((-4.8, 2.9, -5.0), (0, 1.1, 0), 40), ((7.8, 1.5, 0), (0, 1.15, 0), 45),
            ((0, 1.7, 7.6), (0, 1.15, 0), 45), ((SEAT_X, 1.88, -0.02), (0.1, 1.5, 1.0), 18),
            ((10.2, 3.0, 5.6), (5.5, 0.9, 0), 40)])


main()
