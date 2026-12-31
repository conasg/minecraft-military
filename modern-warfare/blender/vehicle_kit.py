"""
What the vehicle models share: camouflage painted in flat views and projected onto the bodywork, the dashboard, the
steering wheel, and what a fire does to all of it. Vehicles face +Z, with +X their left and the origin on the ground.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
import bpy  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from camo_kit import STROKES  # noqa: E402
from mesh_kit import ASSETS, SWAP, Part, Sheet, face_normal, frame, rgb  # noqa: E402

OLIVE, DARK_OLIVE = "59633f", "424a31"
STEEL, RUBBER, CANVAS = "3a3d3e", "242526", "4a4a38"
GREEN, DARK, LIGHT = "59633f", "424a31", "6b7550"
FLAT = Matrix.Identity(4)
SQUASH = 0.58


def camouflage(rng, name: str = "woodland", broad_by: float = 1.0):
    """Strokes of three colours as a function of place, so that every view agrees with its neighbours. Larger on a larger vehicle."""
    coat, broad, fine_strokes = (rgb(c) for c in STROKES[name])
    waves = [(rng.normal(size=3) * (1.8, 2.6, 2.3), rng.uniform(0, math.tau), 1.0) for _ in range(7)]
    fine = [(rng.normal(size=3) * (4.0, 5.0, 3.2), rng.uniform(0, math.tau), 0.42) for _ in range(6)]

    def at(x, y, z):
        def field(terms, shift):
            return sum(w * np.sin((k[0] * x + k[1] * y + k[2] * z) / broad_by + p + shift) for k, p, w in terms)
        a, b = field(waves, 0.0) + field(fine, 0.0), field(waves, 2.1) + field(fine, 1.3)
        out = np.empty(a.shape + (3,), np.float32)
        out[:] = coat
        out[a > 1.75] = broad
        out[b > 2.0] = fine_strokes
        return out
    return at


#: The camouflage that is being painted, or None for the factory's finish
_finish: str | None = None
_broad = 1.0


def finishes(vehicle: str, paint, swap: dict | None = None, patterned: dict | None = None, broad: float = 1.0) -> None:
    """
    Paints a vehicle again in every camouflage, with the same seams, dust and lettering, as ``<vehicle>_<camouflage>.png``.

    ``swap`` says which of its colours are paint, and how bright each is beside the coat. ``patterned`` are regions outside the
    four views that get strokes too: their colour, how many dots make a block, and between
    which columns if the rest stays as it is. ``broad`` makes the strokes larger.
    """
    global _finish, _broad
    _broad = broad
    for name in STROKES:
        _finish = name
        coat = rgb(STROKES[name][0])
        for colour, bright in (swap or {OLIVE: 1.0, DARK_OLIVE: 0.72, "545d40": 0.93, "4c5536": 0.85, "5f6944": 1.05, "6b7550": 1.15}).items():
            SWAP[colour] = "".join(f"{round(min(1, c * bright) * 255):02x}" for c in coat)
        s = paint()
        coats = {region: rgb(colour) for region, (colour, *_) in (patterned or {}).items()}
        SWAP.clear()
        strokes = camouflage(np.random.default_rng(len(vehicle)), name, broad)
        for region, (_, dots, *columns) in (patterned or {}).items():
            x, y, w, h = s.regions[region]
            view = s.px[y:y + h, x:x + w]
            ratio = view / coats[region]
            # Seams and rivets are the same colour, only darker or lighter. Anything else is not paint
            paintwork = (ratio.max(2) - ratio.min(2) < 0.14) & (ratio.mean(2) > 0.35) & (ratio.mean(2) < 1.5)
            if columns:
                paintwork[:, :columns[0]] = paintwork[:, columns[1]:] = False
            u, v = np.meshgrid(np.arange(w) // 2 * 2 / dots, np.arange(h) // 2 * 2 / dots)
            view[paintwork] = np.clip(strokes(v, np.full(u.shape, 0.4), u) * ratio.mean(2)[..., None], 0, 1)[paintwork]
        s.save(ASSETS / "textures" / "entity" / f"{vehicle}_{name}.png")
    _finish = None


def one_colour(rng, colour: str):
    """A single coat, a little faded and patched in places."""
    waves = [(rng.normal(size=3) * (1.6, 2.2, 1.9), rng.uniform(0, math.tau)) for _ in range(6)]

    def at(x, y, z):
        field = sum(np.sin(k[0] * x + k[1] * y + k[2] * z + p) for k, p in waves)
        return (rgb(colour) * (1 + 0.035 * np.round(np.clip(field, -2, 2))[..., None])).astype(np.float32)
    return at


class Livery:
    """
    Four painted views of a whole vehicle, so that camouflage and seams run across the edges between panels.

    ``at`` says where on the sheet the side, top, front and rear views start. A plane also has a ``belly``, with its size: it
    is the top as the factory paints it, and stays so under any camouflage.
    """

    def __init__(self, z, y, half_width: float, at: dict, texels: int = 40):
        (self.z0, self.z1), (self.y0, self.y1), self.x1 = z, y, half_width
        self.at, self.texels = at, texels

    def paint(self, s: Sheet, seed: int, pattern=None) -> None:
        self.sheet = s
        pattern = camouflage(np.random.default_rng(seed), _finish, _broad) if _finish else pattern or one_colour(np.random.default_rng(seed), GREEN)
        wide, tall, deep = (round((hi - lo) * self.texels) for lo, hi in (
            (self.z0, self.z1), (self.y0, self.y1), (-self.x1, self.x1)))
        for name, w, h in (("side", wide, tall), ("top", wide, deep), ("front", deep, tall), ("rear", deep, tall)):
            s.region(name, *self.at[name], w, h, OLIVE)
            # Pairs of texels, for chunkier pixels
            across = (np.arange(w) // 2 * 2 + 1) / self.texels
            down = (np.arange(h) // 2 * 2 + 1)[:, None] / self.texels
            u, v = np.broadcast_arrays(across, down)
            if name == "side":
                px = pattern(np.full(u.shape, 1.2), self.y1 - v, self.z0 + u)
            elif name == "top":
                px = pattern(self.x1 - v, np.full(u.shape, 1.6), self.z0 + u)
            else:
                px = pattern(u - self.x1, self.y1 - v, np.full(u.shape, 2.5 if name == "front" else -2.6))
            grain = np.repeat(np.repeat(s.rng.uniform(0.95, 1.05, (h // 2 + 1, w // 2 + 1)), 2, 0), 2, 1)[:h, :w, None]
            px = px * grain
            if name != "top":
                # Dust thrown up from the road
                low = np.clip((1.05 - (self.y1 - v)) / 0.6, 0, 1)[..., None] * 0.55
                px = px * (1 - low) + rgb("6d6350") * low
            x, y = self.at[name]
            s.px[y:y + h, x:x + w] = np.clip(px, 0, 1)

    def underside(self) -> None:
        """Paints the belly, once the top is done."""
        x, y = self.at["top"]
        w, h = round((self.z1 - self.z0) * self.texels), round(2 * self.x1 * self.texels)
        if not _finish:
            self.bare = self.sheet.px[y:y + h, x:x + w].copy()
        bx, by, bw, bh = self.at["belly"]
        self.sheet.region("belly", bx, by, bw, bh, GREEN)
        self.sheet.px[by:by + bh, bx:bx + bw] = self.bare[np.arange(bh) * h // bh][:, np.arange(bw) * w // bw]

    def spot(self, name, u, v, w, h, factor=None, colour=None) -> None:
        """Marks a rectangle given in blocks on a view. ``u`` and ``v`` are its lowest corner."""
        px = self.sheet.px
        x, y = self.at[name]
        if name == "side":
            x0, y0 = (u - self.z0), (self.y1 - v - h)
        elif name == "top":
            x0, y0 = (u - self.z0), (self.x1 - v - h)
        else:
            x0, y0 = (u + self.x1), (self.y1 - v - h)
        x0, y0 = x + round(x0 * self.texels), y + round(y0 * self.texels)
        x1, y1 = x0 + max(1, round(w * self.texels)), y0 + max(1, round(h * self.texels))
        if colour is None:
            px[y0:y1, x0:x1] = np.clip(px[y0:y1, x0:x1] * factor, 0, 1)
        else:
            px[y0:y1, x0:x1] = rgb(colour)

    def outline(self, name, u, v, w, h, line=0.55) -> None:
        """The seam around a door or hatch."""
        px = 1 / self.texels
        self.spot(name, u, v, w, px, line)
        self.spot(name, u, v + h - px, w, px, line)
        self.spot(name, u, v, px, h, line)
        self.spot(name, u + w - px, v, px, h, line)
        self.spot(name, u + px, v + px, w - 2 * px, px, 1.25)

    def uv(self, view: str, p) -> tuple[float, float]:
        if view == "side":
            return (p.z - self.z0) / (self.z1 - self.z0), (self.y1 - p.y) / (self.y1 - self.y0)
        if view in ("top", "belly"):
            return (p.z - self.z0) / (self.z1 - self.z0), (self.x1 - p.x) / (2 * self.x1)
        return (p.x + self.x1) / (2 * self.x1), (self.y1 - p.y) / (self.y1 - self.y0)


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

    def __init__(self, part: Part, livery: Livery):
        self.part = part
        self.livery = livery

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
        if view == "top" and n.y < 0 and "belly" in self.livery.at:
            view = "belly"
        uvs = [self.livery.uv(view, p) for p in pts]
        self.part.face(pts, uvs, view, Matrix.Identity(4))

    def lid(self, outline, hole, y: float) -> None:
        """A level plate facing up with a hole in it. Both outlines are convex, as (x, z) points."""
        def cut(shape, a, b, keep):
            """The part of a shape on one side of the line from a to b."""
            def side(q):
                return keep * ((b[0] - a[0]) * (q[1] - a[1]) - (b[1] - a[1]) * (q[0] - a[0]))
            out = []
            for q, r in zip(shape, shape[1:] + shape[:1]):
                here, there = side(q), side(r)
                if here >= 0:
                    out.append(q)
                if here * there < 0:
                    t = here / (here - there)
                    out.append((q[0] + (r[0] - q[0]) * t, q[1] + (r[1] - q[1]) * t))
            return out

        middle = (sum(q[0] for q in hole) / len(hole), sum(q[1] for q in hole) / len(hole))
        left = list(outline)
        for a, b in zip(hole, hole[1:] + hole[:1]):
            inside = 1 if (b[0] - a[0]) * (middle[1] - a[1]) - (b[1] - a[1]) * (middle[0] - a[0]) > 0 else -1
            piece = cut(left, a, b, -inside)
            left = cut(left, a, b, inside)
            for i in range(1, len(piece) - 1, 2):
                self.quad([(x, y, z) for x, z in [piece[0]] + piece[i:i + 3]], (0, 1, 0))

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


def dashboard(s: Sheet, x0: int, y0: int) -> None:
    dash = s.region("dash", x0, y0, 128, 32, "262826", 0.05)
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


def steering_wheel(s: Sheet, name: str) -> Part:
    """Faces the driver along -Z and turns about Z."""
    p = Part(name, s)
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


def rim(s: Sheet, name: str, tyre: float, half: float = 0.12) -> Part:
    """A wheel that has lost its tyre. Turns about X like the whole one."""
    p = Part(name, s)
    radius = tyre - 0.17  # VehicleBody.TYRE
    at = frame((0, 0, 0), "x")
    p.lathe([("chassis", [(radius, -half), (radius - 0.04, -0.09), (radius - 0.04, 0.09), (radius, half)])], at, 16)
    p.disc("rim", radius, half, at, 16, bulge=-0.05)
    p.disc("rim", radius, half, frame((0, 0, 0), "-x"), 16)
    p.lathe([("chassis", [(0.09, 0.08), (0.09, 0.15), (0.0, 0.15)])], at, 8)
    return p


def wheel(s: Sheet, name: str, radius: float, half: float = 0.19) -> Part:
    """Turns about X. The dished face looks along +X. Blocks of tread stand out all the way round."""
    p = Part(name, s)
    at, tyre = frame((0, 0, 0), "x"), radius - 0.015
    p.lathe([("tread", [(tyre - 0.09, -half), (tyre - 0.02, -half + 0.05), (tyre, -0.09), (tyre, 0.09),
                        (tyre - 0.02, half - 0.05), (tyre - 0.09, half)])], at, 20)
    p.disc("tyre", tyre - 0.09, half, at, 20, bulge=-0.06)
    p.disc("tyre", tyre - 0.09, half, frame((0, 0, 0), "-x"), 20)
    for i in range(20):
        turn = Matrix.Rotation(i / 20 * math.tau, 4, "X")
        x0, x1 = (-0.15, 0.01) if i % 2 else (-0.01, 0.15)
        p.box((x0, tyre - 0.05, -0.045), (x1, radius, 0.045), "rubber", at=turn)
    p.lathe([("chassis", [(0.10, 0.11), (0.10, 0.20), (0.06, 0.23), (0.0, 0.23)])], at, 8)
    for i in range(8):
        a = i / 8 * math.tau
        p.lathe([("rubber", [(0.018, 0.14), (0.018, 0.165), (0.0, 0.165)])],
                Matrix.Translation((0, math.sin(a) * 0.17, math.cos(a) * 0.17)) @ at, 5)
    return p


def needle(s: Sheet, name: str) -> Part:
    """Points up and faces the driver, turning about Z."""
    p = Part(name, s)
    p.box((-0.005, -0.018, -0.003), (0.005, 0.082, 0.0), "needle")
    return p


def window_panes(vehicle: str, panes: dict) -> list[Part]:
    """Each breaks by itself, so each is a mesh. Seen from both sides, so every pane is drawn twice."""
    s = Sheet(1, 32)
    s.region("glass", 0, 0, 32, 32, "9fb4b4")
    parts = []
    for name, corners in panes.items():
        p = Part(f"{vehicle}_{name}", s)
        uv = [(0, 1), (1, 1), (1, 0), (0, 0)]
        p.face(corners, uv, "glass", Matrix.Identity(4))
        p.face(corners[::-1], uv[::-1], "glass", Matrix.Identity(4))
        parts.append(p)
    return parts


def buckle(p: Part, seed: int, sag) -> None:
    """Bends a burnt shell out of true. ``sag`` moves a point further, in place."""
    rng = np.random.default_rng(seed)
    moved: dict[tuple, Vector] = {}

    def bend(v: Vector) -> Vector:
        key = tuple(round(c, 2) for c in v)
        if key not in moved:
            nudge = Vector(rng.uniform(-0.028, 0.028, 3))
            out = v.copy()
            sag(out)
            moved[key] = out + nudge
        return moved[key]

    bent = [([bend(v) for v in pts], uvs) for pts, uvs in p.faces]
    # Bolts and wires too small to bend are lost in the fire
    p.faces = [(pts, uvs) for pts, uvs in bent if face_normal(pts).length > 0.5
               and all((a - b).length > 1e-4 for a, b in zip(pts, pts[1:] + pts[:1]))]


# --- Plain shapes --------------------------------------------------------------------------------

def span(side: int, a: float, b: float) -> tuple[float, float]:
    return tuple(sorted((side * a, side * b)))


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


def around(p: Part, x: float, y: float, z: float) -> Part:
    """Moves a part so that it turns about this place."""
    p.faces = [([v - Vector((x, y, z)) for v in pts], uvs) for pts, uvs in p.faces]
    return p


def seat(p: Part, at, burnt: bool) -> None:
    x, y, z = at
    p.box((x - 0.10, y - 0.16, z - 0.10), (x + 0.10, y, z + 0.10), "chassis")
    if burnt:
        return
    p.box((x - 0.21, y, z - 0.24), (x + 0.21, y + 0.10, z + 0.22), "seat", "seat", 0.03)
    back = Matrix.Translation((x, y + 0.08, z - 0.25)) @ Matrix.Rotation(math.radians(-6), 4, "X")
    p.box((-0.20, 0.0, -0.07), (0.20, 0.62, 0.02), "seat", "seat", at=back)


# --- Tracked vehicles ----------------------------------------------------------------------------

def materials(s: Sheet, top: int) -> None:
    """The plain colours, fittings and running gear of a tracked vehicle, in a band across the sheet that starts at ``top``."""
    s.region("plain", 0, top, 64, 64, GREEN, 0.03)
    s.region("chassis", 64, top, 64, 32, STEEL, 0.05, 2).rows([8, 24], 0.75)
    floor = s.region("floor", 64, top + 32, 64, 48, "4b4d49", 0.04)
    for y in range(3, 48, 6):
        for x in range(3 + (y // 6 % 2) * 4, 64, 8):
            floor.rect(x, y, 3, 1, "60625c")
    # Inside it is painted a pale green, with bolted panels
    lining = s.region("lining", 128, top, 64, 48, "8d9a84", 0.03)
    lining.panel(3, 3, 27, 42, 0.97, 0.8).panel(33, 3, 28, 42, 0.97, 0.8)
    lining.dots([(x, y) for x in (6, 27, 36, 58) for y in (6, 24, 41)], 0.6)
    s.region("pale", 192, top + 48, 32, 32, "7f8b77", 0.04)
    s.region("seat", 192, top, 64, 48, CANVAS, 0.05).cols([10, 21, 32, 43, 54], 0.72).rows([2, 45], 0.75)
    dashboard(s, 256, top)
    s.region("rubber", 384, top, 24, 24, RUBBER, 0.06)
    s.region("lamp", 408, top, 16, 16, "8b8d86", 0).radial([(1.0, "5a5c58"), (0.82, "e9e4c8"), (0.4, "fffbe8")])
    s.region("tail", 424, top, 16, 16, "7e1d18", 0).rect(0, 10, 16, 6, "c9762c")
    s.region("needle", 440, top, 8, 8, "ff7a2c", 0)
    s.region("glow", 448, top, 8, 8, "f3ecd0", 0)
    s.region("dark", 456, top, 16, 16, "0b0b0a", 0)
    s.region("bright", 472, top, 16, 32, "a9adab", 0.05).cols((3, 11), 0.8)
    s.region("glass", 488, top, 16, 16, "233038", 0.05).rect(2, 2, 5, 3, "49616c")
    s.region("edge", 384, top + 32, 64, 24, DARK, 0.03)
    s.region("can", 448, top + 32, 32, 32, "4c553a", 0.03).panel(4, 4, 24, 24, 0.9)
    s.region("band", 480, top + 64, 8, 8, "c9a32e", 0.02)
    s.region("canvas", 480, top + 32, 32, 32, "5b5a45", 0.05).rows((9, 21), 0.75)
    grille = s.region("grille", 384, top + 64, 32, 32, "161815", 0)
    for y in range(1, 32, 4):
        grille.rect(0, y, 32, 2, "343a2b")
    disc = [(1.0, "202122"), (0.84, "2b2c2d"), (0.80, "1a1b1b"), (0.76, GREEN), (0.58, DARK), (0.46, GREEN),
            (0.28, DARK), (0.18, STEEL)]
    s.region("wheel", 0, top + 80, 40, 40, RUBBER, 0.04).radial(disc).dots(
        [(20 + round(10.4 * math.cos(a / 8 * math.tau)), 20 + round(10.4 * math.sin(a / 8 * math.tau))) for a in range(8)], 0.3)
    s.region("hub", 40, top + 80, 40, 40, DARK, 0.04).radial([
        (1.0, "2f3130"), (0.86, GREEN), (0.62, DARK), (0.40, GREEN), (0.2, STEEL)])
    s.region("link", 80, top + 80, 48, 16, "4a4946", 0.08, 1).cols((0, 11, 36, 47), 0.6)
    s.region("pad", 80, top + 96, 32, 16, "1c1d1d", 0.08, 1)
    panel = s.region("panel", 128, top + 80, 64, 40, "2c2f2a", 0.04)
    panel.rect(4, 4, 26, 18, "0d1a11").rect(6, 7, 14, 1, "5fe06a").rect(6, 11, 19, 1, "5fe06a").rect(6, 15, 9, 1, "5fe06a")
    for i, c in enumerate(("b23a2a", "c9a02c", "4f8a3c", "8b8d86", "8b8d86", "c9a02c")):
        panel.rect(35 + i % 3 * 9, 6 + i // 3 * 9, 5, 5, c)
    panel.rect(4, 28, 56, 7, "1d1f1c")
    for i in range(9):
        panel.rect(6 + i * 6, 30, 3, 3, "8b8d86")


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


def sprocket(s: Sheet, name: str, radius: float, half: float = 0.18) -> Part:
    p = turned(s, name, radius, "hub", half)
    for i in range(11):
        turn = Matrix.Rotation(i / 11 * math.tau, 4, "X")
        for x in (-half, half - 0.05):
            p.box((x, radius - 0.02, -0.035), (x + 0.05, radius + 0.06, 0.035), "chassis", at=turn)
    return p


def link(s: Sheet, name: str, shoe: float, half: float = 0.26, along: float = 0.066) -> Part:
    """One link of track. Its outer side is down, -Y, and it runs along +Z."""
    p = Part(name, s)
    p.box((-half, -0.02, -along), (half, 0.02, along), "link", "link")
    for x in (0.03 - half, 0.03):
        p.box((x, -shoe / 2, 0.016 - along), (x + half - 0.06, -0.02, along - 0.016), "pad", "pad")
    p.box((-0.025, 0.02, -0.03), (0.025, 0.085, 0.03), "link", "link")
    return p


def yoke(s: Sheet, name: str) -> Part:
    """What the driver of a tracked vehicle steers with. Faces them along -Z and turns about Z."""
    p = Part(name, s)
    p.box((-0.17, -0.018, -0.015), (0.17, 0.018, 0.015), "chassis", "chassis")
    p.box((-0.05, -0.05, -0.02), (0.05, 0.05, 0.02), "edge", "edge")
    for side in (1, -1):
        x0, x1 = span(side, 0.15, 0.19)
        p.box((x0, -0.05, -0.02), (x1, 0.12, 0.02), "rubber")
    return p


def track_loop(rollers, wheels, wheel: float, shoe: float, links: int, rolled: float = 0.0):
    """Where every link lies on level ground: the same as TrackPath, for previews and the wreck."""
    half = shoe / 2
    circles = [(z, y, r + half) for z, y, r in rollers] + [
        (z, wheel + shoe, wheel + half) for z in reversed(wheels)]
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
    pitch = sum(lengths) / links
    s, at, done = rolled % pitch, 0, 0.0
    for i in range(links):
        while at < len(lengths) - 1 and done + lengths[at] < s:
            done += lengths[at]
            at += 1
        t = (s - done) / lengths[at] if lengths[at] else 0
        a, b = points[at], points[at + 1]
        yield Matrix.Translation((0, a[1] + (b[1] - a[1]) * t, a[0] + (b[0] - a[0]) * t)) @ Matrix.Rotation(
            -math.atan2(b[1] - a[1], b[0] - a[0]), 4, "X")
        s += pitch


# --- Pictures ------------------------------------------------------------------------------------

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
