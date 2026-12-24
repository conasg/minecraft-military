"""
What the vehicle models share: camouflage painted in flat views and projected onto the bodywork, the dashboard, the
steering wheel, and what a fire does to all of it. Vehicles face +Z, with +X their left and the origin on the ground.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from mesh_kit import Part, Sheet, face_normal, frame, rgb  # noqa: E402

OLIVE, DARK_OLIVE = "59633f", "424a31"
BROWN, BLACK = "57442f", "2a2b27"
STEEL, RUBBER, CANVAS = "3a3d3e", "242526", "4a4a38"
SQUASH = 0.58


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

    ``at`` says where on the sheet the side, top, front and rear views start.
    """

    def __init__(self, z, y, half_width: float, at: dict, texels: int = 40):
        (self.z0, self.z1), (self.y0, self.y1), self.x1 = z, y, half_width
        self.at, self.texels = at, texels

    def paint(self, s: Sheet, seed: int, pattern=None) -> None:
        self.sheet = s
        pattern = pattern or camouflage(np.random.default_rng(seed))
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
        if view == "top":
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
        uvs = [self.livery.uv(view, p) for p in pts]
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
