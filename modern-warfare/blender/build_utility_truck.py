"""
Builds the utility truck: body with a hollow cab, each window, one wheel with and without its tyre, the
steering wheel, and the burnt-out wreck.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_utility_truck.py [-- preview]

Faces +Z, +X is its left, origin on the ground below the middle. Seats, wheels and hull must match UTILITY_TRUCK
in core/vehicle/Vehicles.java; STEERING_* must match VehicleRenderer.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bpy  # noqa: E402
import numpy as np  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

TRACK, AXLE, TYRE = 1.08, 1.62, 0.56
RIM = TYRE - 0.17  # VehicleBody.TYRE
SEAT_X = 0.5
STEERING_HUB = (SEAT_X, 1.46, 0.56)
STEERING_TILT = 32.0
SQUASH = 0.58

OLIVE, DARK_OLIVE = "5e6748", "474f37"
STEEL, RUBBER, CANVAS = "3a3d3e", "242526", "4a4a38"


def paint() -> Sheet:
    s = Sheet(4471, 256)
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
            dash.rect(round(cx + math.cos(math.radians(a)) * (r - 3) * SQUASH),
                      round(15 + math.sin(math.radians(a)) * (r - 3)), 1, 1, "d9dccb")
        for k in range(6):
            dash.rect(round(cx + tip[0] * SQUASH * k / 5), round(15 + tip[1] * k / 5), 1, 1, "d8622c")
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
    return s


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


def body(s: Sheet, name: str = "utility_truck", burnt: bool = False) -> Part:
    p = Part(name, s)
    # Frame and running boards
    p.box((-0.72, 0.52, -2.5), (0.72, 0.76, 2.45), "chassis")
    for side in (1, -1):
        x0, x1 = sorted((side * 0.72, side * 1.2))
        p.box((x0, 0.66, -0.86), (x1, 0.78, 0.98), "edge")
        # Door, with a sill and frame above it
        a, b = sorted((side * 1.1, side * 1.18))
        p.box((a, 0.78, -0.75), (b, 1.52, 1.0), "door", "edge")
        for z0, z1 in ((-0.75, -0.65), (0.92, 1.0)):
            p.box((a, 1.52, z0), (b, 2.28, z1), "edge")
        p.box((a, 2.2, -0.65), (b, 2.28, 0.92), "edge")
        # Wing over the front wheel
        c, d = sorted((side * 0.74, side * 1.24))
        p.box((c, 1.42, 1.0), (d, 1.5, 2.5), "plain")
        p.box((c, 0.95, 2.42), (d, 1.42, 2.5), "plain")
        # Mirror, hinges, bed side, bench
        e, f = sorted((side * 1.2, side * 1.42))
        p.box((e, 1.62, 0.93), (f, 1.92, 0.98), "rubber")
        g, h = sorted((side * 1.12, side * 1.2))
        p.box((g, 1.44, -2.55), (h, 1.95, -0.82), "bed", "edge")
        m, n = sorted((side * 0.78, side * 1.12))
        p.box((m, 1.7, -2.5), (n, 1.76, -0.85), "bench")
        for z in (-2.35, -1.65, -0.98):
            p.box((m + 0.04, 1.5, z), (m + 0.1, 1.7, z + 0.06), "edge")
        p.box((min(c, d), 1.36, -2.58), (max(c, d), 1.44, -0.8), "edge")
    # Bonnet, nose, bumper
    p.box((-0.74, 0.76, 1.0), (0.74, 1.5, 2.48), "plain", "hood")
    p.box((-0.72, 1.5, 1.02), (0.72, 1.56, 2.44), "edge", "hood", 0.05)
    p.face([(-0.74, 0.76, 2.482), (0.74, 0.76, 2.482), (0.74, 1.5, 2.482), (-0.74, 1.5, 2.482)],
           [(0, 1), (1, 1), (1, 0), (0, 0)], "nose", Matrix.Identity(4))
    p.box((-1.2, 0.68, 2.48), (1.2, 0.92, 2.6), "chassis")
    for x in (-0.98, 0.98):
        p.lathe([("rubber", [(0.15, 0), (0.15, 0.05)])], frame((x, 1.2, 2.5), "z"), 12)
        p.disc("lamp", 0.15, 0.05, frame((x, 1.2, 2.5), "z"), 12, bulge=0.02)
    # Cab: floor, bulkheads, roof, windscreen frame
    p.box((-1.1, 0.76, -0.75), (1.1, 0.8, 1.0), "floor")
    p.box((-1.1, 0.8, -0.82), (1.1, 1.52, -0.75), "trim")
    p.box((-1.18, 1.52, -0.82), (-1.0, 2.28, -0.75), "edge")
    p.box((1.0, 1.52, -0.82), (1.18, 2.28, -0.75), "edge")
    p.box((-1.0, 2.1, -0.82), (1.0, 2.28, -0.75), "edge")
    p.box((-1.0, 1.52, -0.82), (1.0, 1.62, -0.75), "edge")
    p.box((-1.2, 2.28, -0.84), (1.2, 2.36, 1.04), "plain", "plain")
    p.box((-1.1, 2.36, -0.74), (1.1, 2.4, 0.94), "plain", "plain", 0.06)
    p.box((-1.1, 0.8, 0.94), (1.1, 1.56, 1.0), "trim")
    for x0, x1 in ((-1.18, -1.08), (-0.035, 0.035), (1.08, 1.18)):
        p.box((x0, 1.56, 0.94), (x1, 2.28, 1.0), "edge")
    p.box((-1.08, 2.18, 0.94), (1.08, 2.28, 1.0), "edge")
    # Dashboard, pushed out towards the crew
    p.box((-1.1, 1.18, 0.7), (1.1, 1.5, 0.94), "trim", "rubber")
    p.face([(1.1, 1.18, 0.698), (-1.1, 1.18, 0.698), (-1.1, 1.5, 0.698), (1.1, 1.5, 0.698)],
           [(1, 1), (0, 1), (0, 0), (1, 0)], "dash", Matrix.Identity(4))
    # Steering column, gear lever, pedals, grab handle
    tilt = Matrix.Translation(STEERING_HUB) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X")
    p.lathe([("rubber", [(0.03, -0.02), (0.03, 0.0)])], tilt @ frame((0, 0, 0), "z"), 6)
    p.lathe([("rubber", [(0.045, 0.02), (0.045, 0.34)])], tilt @ frame((0, 0, 0), "z"), 8)
    lever = Matrix.Translation((0.08, 0.8, 0.42)) @ Matrix.Rotation(math.radians(-14), 4, "X")
    p.lathe([("chassis", [(0.018, 0), (0.018, 0.5)]), ("rubber", [(0.045, 0.5), (0.045, 0.56), (0.0, 0.6)])], lever, 8)
    for x in (0.34, 0.5, 0.66):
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
    # Load bed
    p.box((-1.12, 1.4, -2.55), (1.12, 1.46, -0.82), "chassis", "floor")
    p.box((-1.2, 1.44, -2.62), (1.2, 1.95, -2.55), "bed", "edge")
    p.box((-1.12, 1.46, -0.9), (1.12, 1.95, -0.82), "bed", "edge")
    p.box((-1.2, 0.72, -2.68), (1.2, 0.9, -2.56), "chassis")
    for x in (-1.05, 1.05):
        p.box((x - 0.1, 1.0, -2.62), (x + 0.1, 1.2, -2.56), "tail")
        p.box((x - 0.03, 1.2, -2.6), (x + 0.03, 1.4, -2.57), "edge")
    p.box((-1.0, 1.46, -1.22), (-0.8, 1.7, -0.92), "can")
    p.lathe([("chassis", [(0.05, 0), (0.05, 0.3)]), ("rubber", [(0.05, 0.3), (0.035, 0.3), (0.035, 0.1)])],
            frame((0.62, 0.6, -2.45), "-z"), 8)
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
    panes = {f"windscreen_{side}": [(x0, 1.56, 0.97), (x1, 1.56, 0.97), (x1, 2.18, 0.97), (x0, 2.18, 0.97)]
             for side, x0, x1 in (("right", -1.08, -0.035), ("left", 0.035, 1.08))}
    panes["window_rear"] = [(-1.0, 1.62, -0.785), (1.0, 1.62, -0.785), (1.0, 2.1, -0.785), (-1.0, 2.1, -0.785)]
    for side, x in (("right", -1.14), ("left", 1.14)):
        panes[f"window_{side}"] = [(x, 1.52, -0.65), (x, 1.52, 0.92), (x, 2.2, 0.92), (x, 2.2, -0.65)]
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
    """Turns about X. The dished face looks along +X."""
    p = Part("utility_truck_wheel", s)
    at = frame((0, 0, 0), "x")
    p.lathe([("tread", [(TYRE - 0.05, -0.15), (TYRE, -0.10), (TYRE, 0.10), (TYRE - 0.05, 0.15)])], at, 16, wraps=1)
    p.disc("tyre", TYRE - 0.05, 0.15, at, 16, bulge=-0.05)
    p.disc("tyre", TYRE - 0.05, 0.15, frame((0, 0, 0), "-x"), 16)
    p.lathe([("chassis", [(0.09, 0.10), (0.09, 0.17), (0.0, 0.17)])], at, 8)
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
    for part in parts + windows():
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
        place(parts[2], mat, Matrix.Translation(STEERING_HUB) @ Matrix.Rotation(math.radians(STEERING_TILT), 4, "X"))
        place(parts[4], material(scorched), Matrix.Translation((5.5, -0.17, 0)))
        render("utility_truck", [
            ((5.2, 3.0, 5.6), (0, 1.1, 0), 40), ((SEAT_X, 1.86, 0.0), (SEAT_X, 1.55, 1.0), 18),
            ((10.2, 3.0, 5.6), (5.5, 0.9, 0), 40), ((0.6, 3.4, -5.4), (5.5, 0.9, 0), 40)])


main()
