"""
What a soldier wears: helmet with or without night vision, body armour over a shirt, trousers and boots, in three patterns.

Everything is measured in sixteenths of a block, like the player's own model, and is one mesh for each limb. +Y is up,
the wearer looks along -Z and has their right hand at +X. ``UniformMeshes`` turns that round into the game's space, and
the places in it for the patches and the goggles' hinge must match those here.

    blender --background --factory-startup --python build_uniform.py -- preview
"""

import copy
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bpy  # noqa: E402
import numpy as np  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from build_rifle import dimmed, picture  # noqa: E402
from camo_kit import BOOTS, PATTERNS, SOLES, WEBBING, pattern  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, material, new_scene, place, render, rgb  # noqa: E402

PX = 1 / 16
#: Dots of the texture for each sixteenth of a block
FINE = 4
HINGE = (0.0, 6.6, -5.35)


# --- Texture ------------------------------------------------------------------------------------

def paint(name: str) -> Sheet:
    s = Sheet(71, 256)
    web, boot, sole = WEBBING[name], BOOTS[name], SOLES[name]
    camo = pattern(name, 12, 0.115, (1.35, 0.9, 1.0))

    def cloth(region, x, y, w, h, shift):
        p = s.region(region, x, y, w, h, "808080", 0.0)
        # Two dots at a time, or it would be finer than the rest of the game
        u, v = np.meshgrid(np.arange(w) // 2 * 2 / (16 * FINE), np.arange(h) // 2 * 2 / (16 * FINE))
        grain = np.repeat(np.repeat(s.rng.uniform(0.96, 1.04, (h // 2 + 1, w // 2 + 1)), 2, 0), 2, 1)[:h, :w, None]
        p.view[:] = np.clip(camo(u, v, np.full(u.shape, shift)) * grain, 0, 1)
        return p

    cloth("helmet", 0, 0, 152, 24, 0.0).rows([21], 0.82)
    crown = cloth("crown", 152, 0, 44, 44, 0.7)
    crown.tint(20, 2, 4, 40, 0.9)
    shirt = cloth("shirt", 0, 24, 112, 56, 1.4)
    shirt.rows([46], 0.75).tint(0, 47, 112, 9, 0.88)
    sleeve = cloth("sleeve", 0, 80, 76, 52, 2.1)
    sleeve.rows([44], 0.70).tint(0, 45, 76, 7, 0.86)
    sleeve.tint(26, 24, 24, 12, 0.90)
    for y in (17, 21, 38):
        sleeve.tint(6, y, 26, 1, 0.86)
        sleeve.tint(44, y + 1, 24, 1, 0.86)
    leg = cloth("leg", 76, 80, 76, 52, 2.8)
    for y in (6, 11, 33, 38, 42):
        leg.tint(4, y, 30, 1, 0.86)
        leg.tint(40, y + 2, 28, 1, 0.86)
    leg.tint(18, 0, 1, 52, 0.80).tint(56, 0, 1, 52, 0.80)
    pocket = cloth("pocket", 226, 44, 30, 28, 3.5)
    pocket.panel(0, 0, 30, 28, 1.0, 0.74).tint(1, 8, 28, 1, 0.66).tint(1, 1, 28, 7, 1.07)

    # The plates' carrier, with the rows of loops that pouches hang from
    for region, x, y, w, h, z in (("vest", 112, 24, 40, 44, 4.2), ("back", 152, 44, 44, 44, 4.9)):
        p = cloth(region, x, y, w, h, z)
        p.view[:] = np.clip(p.view * 0.55 + rgb(web) * 0.45, 0, 1)
        for row in range(14 if region == "vest" else 8, h - 3, 6):
            p.rect(2, row, w - 4, 2, rgb(web) * 0.86)
            for c in range(5, w - 3, 7):
                p.tint(c, row, 1, 2, 0.62)
        p.panel(0, 0, w, h, 1.0, 0.72)
    pouch = s.region("pouch", 196, 44, 30, 28, web, 0.05)
    pouch.panel(0, 0, 30, 28, 1.0, 0.70).tint(1, 9, 28, 1, 0.62).tint(1, 1, 28, 8, 1.08).tint(13, 3, 4, 9, 0.80)
    belt = s.region("webbing", 196, 0, 60, 44, web, 0.05)
    belt.rows(range(5, 44, 6), 0.80)

    s.region("belt", 60, 168, 112, 4, rgb(web) * 0.72, 0.04).rect(53, 0, 6, 4, "3a3c3a")
    b = s.region("boot", 152, 88, 76, 32, boot, 0.05)
    b.rows([3], 0.72)
    b.tint(0, 0, 76, 3, 1.12)
    s.region("lace", 228, 88, 24, 32, boot, 0.03)
    lace = s.region("tongue", 0, 132, 20, 24, boot, 0.03)
    for y in range(3, 23, 4):
        lace.rect(4, y, 12, 1, rgb(sole) * 1.25)
    s.region("sole", 152, 120, 76, 12, sole, 0.05).cols(range(3, 76, 5), 0.7)

    s.region("white", 20, 132, 16, 16, "ffffff", 0.0)
    s.region("tape", 36, 132, 40, 8, "dedede", 0.05)
    s.region("black", 76, 132, 32, 24, "26282a", 0.05)
    s.region("rubber", 108, 132, 24, 24, "1b1c1d", 0.05)
    s.region("rail", 132, 132, 32, 8, "2d2f30", 0.03).cols(range(3, 32, 5), 0.6)
    s.region("metal", 164, 132, 16, 16, "5d6162", 0.05)
    s.region("strap", 180, 132, 16, 32, rgb(web) * 0.80, 0.04).cols([0, 15], 0.75)
    radio = s.region("radio", 196, 132, 24, 32, "33372f", 0.03)
    radio.panel(1, 1, 22, 30).rect(5, 4, 14, 7, "141a16").rect(6, 5, 9, 1, "6f9a62").rect(6, 7, 6, 1, "6f9a62")
    for i in range(6):
        radio.rect(6 + 5 * (i % 3), 15 + 5 * (i // 3), 3, 3, "5a5f55")
    radio.rect(16, 27, 3, 2, "b8402c")
    s.region("lens", 220, 132, 24, 24, "101312", 0.0).radial([(1.0, "202426"), (0.82, "0c1412"), (0.62, "173a33"), (0.34, "2c6a5b")])
    pad = s.region("pad", 0, 156, 32, 28, web, 0.05)
    pad.panel(0, 0, 32, 28, 1.0, 0.70).panel(5, 5, 22, 18, 0.92, 0.75)
    s.region("cup", 32, 156, 24, 24, web, 0.03).radial([(1.0, rgb(web) * 0.62), (0.80, rgb(web) * 0.95), (0.42, rgb(web) * 0.75)])

    # The CBRN suit: its hood and hem of the same cloth, everything else rubber
    hood = cloth("hood", 0, 184, 144, 36, 5.6)
    hood.tint(0, 30, 144, 1, 0.74).tint(0, 31, 144, 5, 0.90).cols((36, 108), 0.84)
    hem = cloth("hem", 0, 220, 128, 14, 6.3)
    hem.tint(0, 10, 128, 1, 0.72).cols(range(8, 128, 16), 0.86)
    glove = s.region("glove", 144, 184, 86, 16, "202223", 0.05)
    glove.rows((1,), 1.7).rows((8,), 0.7)
    over = s.region("overboot", 144, 200, 88, 18, "242524", 0.05)
    over.rows((1,), 1.6).rows((12,), 0.65)
    mask = s.region("mask", 128, 220, 32, 28, "2a2c2d", 0.04)
    mask.panel(1, 1, 30, 26, 1.0, 0.72).tint(15, 2, 2, 12, 1.25)
    s.region("eyepiece", 160, 220, 24, 24, "101214", 0.0).radial([(1.0, "3a3d3e"), (0.86, "23303a"), (0.66, "37505f"), (0.30, "6d8c9c")])
    can = s.region("filter", 184, 220, 40, 10, "4d5347", 0.04)
    can.rows((0, 9), 0.6).rows((3,), 1.25).rect(4, 5, 10, 2, "c9c4a8").rect(24, 5, 10, 2, "c9c4a8")
    s.region("filter_face", 184, 230, 20, 20, "4d5347", 0.03).radial([(1.0, "383d34"), (0.86, "5a6154"), (0.52, "2b2f29"), (0.44, "555b4f"), (0.12, "30342e")])
    s.region("valve", 204, 230, 16, 16, "2a2c2d", 0.02).radial([(1.0, "3b3e40"), (0.75, "1a1b1c"), (0.45, "4a4d4f"), (0.2, "1a1b1c")])
    # Paper on the sleeve that shows spots when drops of an agent land on it
    s.region("detector", 224, 220, 16, 10, "b8a77a", 0.04).panel(0, 0, 16, 10, 1.0, 0.8)
    return s


# --- Shapes -------------------------------------------------------------------------------------

def rounded(x0, x1, z0, z1, c):
    """An upright box from above, corners cut, starting at the middle of the back so that the seam is there."""
    m = (x0 + x1) / 2
    return [(m, z1), (x0 + c, z1), (x0, z1 - c), (x0, z0 + c), (x0 + c, z0), (x1 - c, z0), (x1, z0 + c), (x1, z1 - c), (x1 - c, z1)]


def shell(p: Part, region: str, rings, top=None, bottom=None, at=Matrix.Identity(4)) -> None:
    """
    Joins outlines at falling heights: [(height, outline), ...]. The texture goes round once at its own size, so nothing on it
    is stretched. ``top`` and ``bottom`` close it, with a region seen from above.
    """
    _, _, w, h = p.sheet.regions[region]
    around = max((o for _, o in rings), key=lambda o: sum(math.dist(a, b) for a, b in zip(o, o[1:] + o[:1])))
    run = [0.0]
    for a, b in zip(around, around[1:] + around[:1]):
        run.append(run[-1] + math.dist(a, b) * FINE / w)
    assert run[-1] < 1.02, f"{p.name} {region}: {run[-1] * w:.0f} dots round, but has {w}"
    fall = rings[0][0]
    n = len(around)
    for (y0, upper), (y1, lower) in zip(rings, rings[1:]):
        v0, v1 = (fall - y0) * FINE / h, (fall - y1) * FINE / h
        for i in range(n):
            j = (i + 1) % n
            p.face([(upper[i][0] * PX, y0 * PX, upper[i][1] * PX), (upper[j][0] * PX, y0 * PX, upper[j][1] * PX),
                    (lower[j][0] * PX, y1 * PX, lower[j][1] * PX), (lower[i][0] * PX, y1 * PX, lower[i][1] * PX)],
                   [(run[i], v0), (run[i + 1], v0), (run[i + 1], v1), (run[i], v1)], region, at)
    for cap, (y, outline), order in ((top, rings[0], 1), (bottom, rings[-1], -1)):
        if cap is None:
            continue
        _, _, cw, ch = p.sheet.regions[cap]
        mx, mz = (sum(o[k] for o in outline) / n for k in (0, 1))
        for i in range(1, n - 1, 2):
            pts = [outline[0], outline[i], outline[i + 1]] + ([outline[i + 2]] if i + 2 < n else [])
            pts = pts[::-order]
            p.face([(x * PX, y * PX, z * PX) for x, z in pts],
                   [(0.5 + (x - mx) * FINE / cw, 0.5 + (z - mz) * FINE / ch) for x, z in pts], cap, at)


def box(p: Part, lo, hi, side, cap=None, chamfer=0.0, at=Matrix.Identity(4)) -> None:
    p.box([c * PX for c in lo], [c * PX for c in hi], side, cap, chamfer * PX, at)


def slab(p: Part, outline, z0, z1, region, side, shrink=0.93) -> None:
    """A plate on the chest or back: outline [(x, y), ...] from the body at ``z0`` out to ``z1``, its whole face from one region."""
    out = -1 if z1 < z0 else 1
    pts = [Vector((x, y)) for x, y in outline]
    if (sum(a.x * b.y - b.x * a.y for a, b in zip(pts, pts[1:] + pts[:1])) > 0) != (out > 0):
        pts.reverse()
    mid = sum(pts, Vector((0, 0))) / len(pts)
    front = [mid + (q - mid) * shrink for q in pts]
    xs, ys = [q.x for q in pts], [q.y for q in pts]

    def uv(q):
        return (0.5 + (q.x - (min(xs) + max(xs)) / 2) / (max(xs) - min(xs)) * (1 if out > 0 else -1), (max(ys) - q.y) / (max(ys) - min(ys)))

    n = len(pts)
    for i in range(n):
        j = (i + 1) % n
        p.face([(pts[i].x * PX, pts[i].y * PX, z0 * PX), (pts[j].x * PX, pts[j].y * PX, z0 * PX),
                (front[j].x * PX, front[j].y * PX, z1 * PX), (front[i].x * PX, front[i].y * PX, z1 * PX)],
               [(0, 1), (1, 1), (1, 0), (0, 0)], side, Matrix.Identity(4))
    for i in range(1, n - 1, 2):
        some = [front[0], front[i], front[i + 1]] + ([front[i + 2]] if i + 2 < n else [])
        p.face([(q.x * PX, q.y * PX, z1 * PX) for q in some], [uv(q) for q in some], region, Matrix.Identity(4))


# --- Parts --------------------------------------------------------------------------------------

def helmet(s: Sheet) -> Part:
    p = Part("uniform_helmet", s)
    # High over the ears, lower at the back of the head
    shell(p, "helmet", [(9.35, rounded(-3.2, 3.2, -3.3, 3.5, 1.2)), (8.25, rounded(-4.65, 4.65, -4.8, 4.9, 1.2)),
                        (6.4, rounded(-4.95, 4.95, -5.1, 5.15, 1.4)), (4.3, rounded(-5.0, 5.0, -5.15, 5.2, 1.4))], top="crown", bottom="black")
    shell(p, "helmet", [(4.35, rounded(-4.85, 4.85, 1.2, 5.15, 1.2)), (2.0, rounded(-4.75, 4.75, 2.2, 5.0, 1.2))], bottom="black")
    for side in (1, -1):
        x = side * 5.0
        box(p, (min(x, x + side * 0.45), 4.75, -2.6), (max(x, x + side * 0.45), 5.75, 2.6), "rail", "black")
        # Ear defenders below the rail
        turn = Matrix.Translation(Vector((side * 4.55 * PX, 2.75 * PX, -0.1 * PX))) @ Matrix.Rotation(-side * math.pi / 2, 4, "Z")
        p.lathe([("webbing", [(1.75 * PX, 0), (1.75 * PX, 0.75 * PX), (1.25 * PX, 1.15 * PX)])], turn, 8)
        p.disc("cup", 1.25 * PX, 1.15 * PX, turn, 8)
        # Chin strap
        box(p, (min(x * 0.92, x * 0.94), -0.15, -1.6), (max(x * 0.92, x * 0.94), 4.4, -0.9), "strap")
    box(p, (-4.7, -0.3, -1.6), (4.7, -0.12, -0.9), "strap")
    box(p, (-1.35, 5.5, -5.55), (1.35, 7.5, -4.9), "black", "black", 0.25)
    return p


def band(s: Sheet) -> Part:
    """Tape in the team's colour round the helmet."""
    p = Part("uniform_helmet_tape", s)
    ring = lambda out: rounded(-4.97 - out, 4.97 + out, -5.12 - out, 5.17 + out, 1.4)  # noqa: E731
    outline = ring(0.10)
    for (a, b) in zip(outline, outline[1:] + outline[:1]):
        p.face([(a[0] * PX, 6.95 * PX, a[1] * PX * 0.985), (b[0] * PX, 6.95 * PX, b[1] * PX * 0.985), (b[0] * PX, 5.95 * PX, b[1] * PX), (a[0] * PX, 5.95 * PX, a[1] * PX)],
               [(0, 0), (1, 0), (1, 1), (0, 1)], "tape", Matrix.Identity(4))
    return p


def mount(s: Sheet) -> Part:
    """What stays on the helmet of night vision: the battery at the back and the cable to it."""
    p = Part("uniform_nvg_mount", s)
    box(p, (-2.1, 4.6, 5.0), (2.1, 7.0, 6.35), "black", "black", 0.35)
    box(p, (-0.35, 7.0, 4.7), (0.35, 7.8, 5.3), "rubber")
    box(p, (-0.95, 5.9, -5.95), (0.95, 7.1, -5.4), "metal")
    return p


def goggles(s: Sheet) -> Part:
    """Built around their hinge, down in front of the eyes. The eyes are at 4 to 5 sixteenths up the head."""
    p = Part("uniform_goggles", s)
    drop = 3.75 - HINGE[1]
    box(p, (-0.5, drop + 0.6, -1.35), (0.5, 0.35, -0.35), "metal", "metal")
    box(p, (-2.0, drop + 0.45, -1.7), (2.0, drop + 1.35, -0.5), "black", "black", 0.2)
    for x in (-1.72, 1.72):
        tube = Matrix.Translation(Vector((x * PX, drop * PX, 0.35 * PX))) @ Matrix.Rotation(-math.pi / 2, 4, "X")
        p.lathe([("rubber", [(0.85 * PX, 0.0), (1.10 * PX, 0.55 * PX), (1.02 * PX, 0.9 * PX)]),
                 ("black", [(1.02 * PX, 0.9 * PX), (1.02 * PX, 2.5 * PX), (1.28 * PX, 2.8 * PX), (1.28 * PX, 3.9 * PX), (1.02 * PX, 3.9 * PX), (0.98 * PX, 3.6 * PX)])], tube, 8)
        p.disc("lens", 0.98 * PX, 3.6 * PX, tube, 8)
        p.disc("rubber", 0.85 * PX, 0, tube @ Matrix.Rotation(math.pi, 4, "X"), 8)
    return p


def vest(s: Sheet) -> Part:
    p = Part("uniform_vest", s)
    shell(p, "shirt", [(0.32, rounded(-4.32, 4.32, -2.36, 2.36, 0.4)), (-12.2, rounded(-4.32, 4.32, -2.36, 2.36, 0.4))], top="crown", bottom="black")
    # Trouser belt
    shell(p, "belt", [(-10.9, rounded(-4.42, 4.42, -2.46, 2.46, 0.4)), (-11.9, rounded(-4.42, 4.42, -2.46, 2.46, 0.4))])
    plate = [(-2.2, -0.9), (2.2, -0.9), (3.45, -2.7), (3.45, -9.6), (-3.45, -9.6), (-3.45, -2.7)]
    slab(p, plate, -2.3, -3.65, "vest", "webbing")
    slab(p, plate, 2.3, 3.65, "back", "webbing")
    for side in (1, -1):
        lo, hi = sorted((side * 4.30, side * 4.75))
        box(p, (lo, -9.2, -2.9), (hi, -5.4, 2.9), "webbing", "webbing", 0.0)
        for z0, z1 in ((-3.3, -2.35), (2.35, 3.3)):  # round the corner to the plates
            lo, hi = sorted((side * 3.2, side * 4.75))
            box(p, (lo, -9.2, z0), (hi, -5.4, z1), "webbing", "webbing")
        # Over the shoulders
        lo, hi = sorted((side * 1.9, side * 3.5))
        box(p, (lo, 0.15, -2.95), (hi, 0.50, 2.95), "webbing", "webbing")
        for z0, z1 in ((-3.05, -2.3), (2.3, 3.05)):
            box(p, (lo, -2.9, z0), (hi, 0.50, z1), "webbing", "webbing")
    # Magazines in front
    for i in (-1, 0, 1):
        x = i * 2.25
        box(p, (x - 1.02, -9.5, -5.0), (x + 1.02, -5.7, -3.5), "pouch", "webbing", 0.18)
    # A pouch at the left hip, first aid at the right
    box(p, (-5.35, -9.0, -1.3), (-4.6, -5.7, 1.5), "pouch", "webbing", 0.15)
    box(p, (4.6, -8.8, -1.6), (5.3, -5.9, 1.2), "pouch", "webbing", 0.15)
    box(p, (-1.9, -8.6, 3.5), (1.9, -4.6, 4.5), "pouch", "webbing", 0.3)
    return p


def radio(s: Sheet) -> Part:
    """On the back of the left shoulder, with the button to talk on the strap in front."""
    p = Part("uniform_radio", s)
    box(p, (-3.55, -5.6, 3.5), (-2.05, -1.3, 4.75), "radio", "black", 0.1)
    lean = Matrix.Translation(Vector((-3.1 * PX, -1.3 * PX, 4.3 * PX))) @ Matrix.Rotation(math.radians(24), 4, "Z") @ Matrix.Rotation(math.radians(20), 4, "X")
    box(p, (-0.22, 0, -0.22), (0.22, 1.0, 0.22), "metal", at=lean)
    box(p, (-0.13, 1.0, -0.13), (0.13, 5.2, 0.13), "rubber", at=lean)
    box(p, (-3.25, -2.6, -3.75), (-2.15, -1.0, -3.0), "black", "black", 0.15)
    box(p, (-2.95, -2.1, -3.9), (-2.45, -1.55, -3.7), "metal")
    box(p, (-3.15, -1.1, -3.25), (-2.9, 0.70, -3.0), "rubber")
    box(p, (-3.15, 0.45, -3.25), (-2.9, 0.70, 3.3), "rubber")
    box(p, (-3.15, -1.4, 3.05), (-2.9, 0.70, 3.3), "rubber")
    return p


def sleeve(s: Sheet, side: int) -> Part:
    """The right arm hangs from -1 to 3, the left from -3 to 1."""
    p = Part("uniform_sleeve_" + ("right" if side > 0 else "left"), s)
    lo, hi = sorted((side * -1.30, side * 3.32))
    ring = lambda o: rounded(lo - o, hi + o, -2.32 - o, 2.32 + o, 0.45)  # noqa: E731
    shell(p, "sleeve", [(2.33, ring(0)), (-7.7, ring(0)), (-8.0, ring(0.10)), (-8.8, ring(0.06))], top="crown", bottom="black")
    lo, hi = sorted((side * 0.2, side * 3.55))
    box(p, (lo, -4.9, 2.2), (hi, -2.6, 2.62), "pad", "webbing", 0.0)
    return p


def arm_tape(s: Sheet, side: int) -> Part:
    p = Part("uniform_sleeve_tape_" + ("right" if side > 0 else "left"), s)
    lo, hi = sorted((side * -1.42, side * 3.44))
    outline = rounded(lo, hi, -2.44, 2.44, 0.45)
    for a, b in zip(outline, outline[1:] + outline[:1]):
        p.face([(a[0] * PX, -1.35 * PX, a[1] * PX), (b[0] * PX, -1.35 * PX, b[1] * PX), (b[0] * PX, -2.35 * PX, b[1] * PX), (a[0] * PX, -2.35 * PX, a[1] * PX)],
               [(0, 0), (1, 0), (1, 1), (0, 1)], "tape", Matrix.Identity(4))
    return p


def lining(p: Part, side: int, top: float, bottom: float, region: str) -> None:
    """
    Over the inside of the leg, where the skin reaches a hair further than the cloth. Upright it is hidden in the other leg;
    it shows when they part, in a stride or on the ground.
    """
    a, b = sorted((side * -2.04, side * -1.6))
    box(p, (a, bottom, -2.12), (b, top, 2.12), region)


def trousers(s: Sheet, side: int) -> Part:
    """The other leg begins where this one ends, or they would flicker."""
    p = Part("uniform_leg_" + ("right" if side > 0 else "left"), s)
    lo, hi = sorted((side * -1.9, side * 2.34))

    def ring(o):
        """Square on the inside, so that no skin shows between the legs."""
        points = rounded(*sorted((side * -1.9, side * (2.34 + o))), -2.36 - o, 2.36 + o, 0.4)
        return [(side * -1.9 if x * side < -1.4 else x, z) for x, z in points]
    shell(p, "leg", [(0.2, ring(0)), (-7.4, ring(0)), (-8.2, ring(0.12)), (-11.6, ring(0))], top="crown", bottom="black")
    lining(p, side, 0.0, -11.5, "pocket")
    a, b = sorted((side * 2.2, side * 3.0))
    box(p, (a, -6.3, -1.5), (b, -2.6, 1.6), "pocket", "webbing", 0.15)
    a, b = sorted((side * -1.35, side * 1.75))
    slab(p, [(a, -4.7), (b, -4.7), (b, -7.6), (a, -7.6)], -2.3, -3.05, "pad", "webbing", 0.80)
    return p


def boot(s: Sheet, side: int) -> Part:
    p = Part("uniform_boot_" + ("right" if side > 0 else "left"), s)
    lo, hi = sorted((side * -1.9, side * 2.55))
    shaft = rounded(lo, hi, -2.58, 2.58, 0.5)
    shell(p, "boot", [(-7.6, shaft), (-11.3, shaft)], top="black")
    a, b = sorted((side * -2.07, side * -1.6))
    box(p, (a, -12.05, -2.15), (b, -7.7, 2.15), "boot")
    x = side * 0.33
    toe = [(lo + 0.1, -2.4), (hi - 0.1, -2.4), (hi - 0.1, -3.1), (hi - 0.7, -3.65), (lo + 0.7, -3.65), (lo + 0.1, -3.1)]
    p.prism([(a * PX, b * PX) for a, b in toe], -11.3 * PX, -9.9 * PX, "lace", "lace", shrink=0.86)
    box(p, (x - 0.9, -10.1, -2.95), (x + 0.9, -7.9, -2.5), "tongue", "boot")
    ground = [(lo, 2.68), (hi + side * 0.05 * (side > 0), 2.68), (hi, -3.1), (hi - 0.7, -3.78), (lo + 0.7, -3.78), (lo, -3.1)]
    p.prism([(a * PX, b * PX) for a, b in ground], -12.12 * PX, -11.25 * PX, "sole", "sole")
    return p


def hood(s: Sheet) -> Part:
    """Round the head, below the helmet. The mask covers its front."""
    p = Part("uniform_hood", s)
    ring = lambda o, c: rounded(-4.25 - o, 4.25 + o, -4.25 - o, 4.35 + o, c)  # noqa: E731
    shell(p, "hood", [(7.6, ring(0, 0.9)), (5.0, ring(0.12, 0.55)), (0.9, ring(0.12, 0.55)), (-0.35, ring(0.32, 0.9)), (-0.95, ring(0.05, 0.9))],
          top="crown", bottom="black")
    return p


def respirator(s: Sheet) -> Part:
    """Two eyepieces and the filter on the left, out of the way of a rifle's stock."""
    p = Part("uniform_respirator", s)
    slab(p, [(-2.5, 5.2), (2.5, 5.2), (3.6, 3.9), (3.5, 1.7), (1.9, -0.6), (-1.9, -0.6), (-3.5, 1.7), (-3.6, 3.9)], -4.3, -5.1, "mask", "rubber", 0.86)
    for x in (-1, 1):
        # They look a little to each side
        eye = (Matrix.Translation(Vector((x * 1.62 * PX, 3.3 * PX, -4.85 * PX))) @ Matrix.Rotation(-x * math.radians(12), 4, "Y")
               @ Matrix.Rotation(-math.pi / 2, 4, "X"))
        p.lathe([("black", [(1.48 * PX, 0.0), (1.48 * PX, 0.48 * PX), (1.18 * PX, 0.62 * PX), (1.18 * PX, 0.44 * PX)])], eye, 10)
        p.disc("eyepiece", 1.18 * PX, 0.44 * PX, eye, 10)
    slab(p, [(-0.7, 2.5), (0.7, 2.5), (1.65, 1.2), (1.2, -0.35), (-1.2, -0.35), (-1.65, 1.2)], -5.0, -6.0, "black", "rubber", 0.78)
    out = Matrix.Translation(Vector((0, 0.65 * PX, -5.95 * PX))) @ Matrix.Rotation(-math.pi / 2, 4, "X")
    p.lathe([("black", [(0.82 * PX, 0.0), (0.82 * PX, 0.38 * PX), (0.70 * PX, 0.46 * PX)])], out, 8)
    p.disc("valve", 0.70 * PX, 0.46 * PX, out, 8)
    way = Vector((-0.80, -0.16, -0.58)).normalized()
    can = Matrix.Translation(Vector((-2.35 * PX, 0.95 * PX, -4.75 * PX))) @ Vector((0, 1, 0)).rotation_difference(way).to_matrix().to_4x4()
    p.lathe([("black", [(0.75 * PX, 0.0), (0.75 * PX, 0.6 * PX), (1.42 * PX, 0.7 * PX)]), ("filter", [(1.42 * PX, 0.7 * PX), (1.42 * PX, 2.15 * PX), (1.26 * PX, 2.3 * PX)])], can, 10)
    p.disc("filter_face", 1.26 * PX, 2.3 * PX, can, 10)
    return p


def hem(s: Sheet) -> Part:
    """The smock hangs over the trousers."""
    p = Part("uniform_hem", s)
    shell(p, "hem", [(-10.3, rounded(-4.40, 4.40, -2.44, 2.44, 0.4)), (-11.6, rounded(-4.62, 4.62, -2.72, 2.72, 0.4)), (-13.1, rounded(-4.78, 4.78, -2.95, 2.95, 0.4))], bottom="black")
    return p


def glove(s: Sheet, side: int) -> Part:
    p = Part("uniform_glove_" + ("right" if side > 0 else "left"), s)
    lo, hi = sorted((side * -1.16, side * 3.18))
    ring = lambda o: rounded(lo - o, hi + o, -2.18 - o, 2.18 + o, 0.22)  # noqa: E731
    shell(p, "glove", [(-6.9, ring(0.40)), (-8.95, ring(0.32)), (-9.15, ring(0.02)), (-10.2, ring(0.0))], top="black", bottom="black")
    a, b = sorted((side * 3.24, side * 3.50))
    box(p, (a, -6.5, -1.3), (b, -5.2, 1.3), "detector", "detector")
    return p


def overboot(s: Sheet, side: int) -> Part:
    """Pulled over the boots and strapped."""
    p = Part("uniform_overboot_" + ("right" if side > 0 else "left"), s)
    lo, hi = sorted((side * -1.9, side * 2.72))
    shaft = [(side * -1.9 if x * side < -1.4 else x, z) for x, z in rounded(lo, hi, -2.76, 2.76, 0.5)]
    shell(p, "overboot", [(-7.7, shaft), (-11.4, shaft)], top="black")
    a, b = sorted((side * -2.07, side * -1.6))
    box(p, (a, -12.05, -2.15), (b, -7.8, 2.15), "rubber")
    toe = [(lo + 0.05, -2.6), (hi - 0.05, -2.6), (hi - 0.05, -3.3), (hi - 0.7, -3.95), (lo + 0.7, -3.95), (lo + 0.05, -3.3)]
    p.prism([(a * PX, b * PX) for a, b in toe], -11.4 * PX, -9.6 * PX, "rubber", "rubber", shrink=0.84)
    for y in (-9.35, -8.35):
        box(p, (lo + 0.12, y - 0.24, -3.0), (hi - 0.12, y + 0.24, -2.7), "black", "black")
        x = side * 1.5
        box(p, (x - 0.35, y - 0.36, -3.15), (x + 0.35, y + 0.36, -2.95), "metal", "metal")
    ground = [(lo, 2.85), (hi, 2.85), (hi, -3.3), (hi - 0.7, -4.08), (lo + 0.7, -4.08), (lo, -3.3)]
    p.prism([(a * PX, b * PX) for a, b in ground], -12.16 * PX, -11.3 * PX, "rubber", "rubber")
    return p


# --- All of it ----------------------------------------------------------------------------------

BODY, HEAD = Matrix.Translation((0, 24 * PX, 0)), Matrix.Translation((0, 24 * PX, 0))


def limb(side: int, which: str) -> Matrix:
    x, y = (5, 22) if which == "arm" else (1.9, 12)
    return Matrix.Translation((side * x * PX, y * PX, 0))


def outfit(s: Sheet) -> dict:
    parts = {p.name: (p, at) for p, at in (
        (helmet(s), HEAD), (band(s), HEAD), (mount(s), HEAD), (vest(s), BODY), (radio(s), BODY),
        (goggles(s), HEAD @ Matrix.Translation(Vector(HINGE) * PX)),
        *((make(s, side), limb(side, which)) for side in (1, -1) for make, which in
          ((sleeve, "arm"), (arm_tape, "arm"), (trousers, "leg"), (boot, "leg"))))}
    return parts


def suit(s: Sheet) -> dict:
    """What of the CBRN suit is not part of the ordinary uniform."""
    return {p.name: (p, at) for p, at in (
        (hood(s), HEAD), (respirator(s), HEAD), (hem(s), BODY),
        *((make(s, side), limb(side, which)) for side in (1, -1) for make, which in ((glove, "arm"), (overboot, "leg"))))}


def mask_view() -> None:
    """What the wearer sees of the mask: its edge, and where it bulges over the nose. The game stretches it over the screen."""
    w, h = 256, 144
    v, u = np.mgrid[0:h, 0:w]
    x, y = (u + 0.5) / w * 2 - 1, 1 - (v + 0.5) / h * 2
    edge = (np.abs(x / 1.03) ** 5 + np.abs(y / 1.04) ** 5) ** 0.2
    nose = 1.12 - np.hypot(x / 0.34, (y + 1.16) / 0.40) * 0.12
    near = np.maximum(edge, np.where(y < -0.5, nose, 0))
    alpha = np.clip((near - 0.955) / 0.075, 0, 1)
    alpha = np.round(alpha * alpha * (3 - 2 * alpha) * 6) / 6 * 0.96
    px = np.zeros((h, w, 4), np.float32)
    px[..., :3] = np.where(alpha[..., None] > 0.9, 0.055, 0.03)
    px[..., 3] = alpha
    image = bpy.data.images.new("mask_view", w, h, alpha=True)
    image.pixels = px[::-1].ravel()
    image.filepath_raw = str(ASSETS / "textures" / "misc" / "respirator_view.png")
    image.file_format = "PNG"
    image.save()


def dummy() -> Part:
    """Somebody to wear it."""
    s = Sheet(1)
    s.region("skin", 0, 0, 64, 64, "b98a68", 0.02)
    p = Part("dummy", s)
    for lo, hi in (((-4, 24, -4), (4, 32, 4)), ((-4, 12, -2), (4, 24, 2)), ((4, 12, -2), (8, 24, 2)), ((-8, 12, -2), (-4, 24, 2)), ((-3.9, 0, -2), (3.9, 12, 2))):
        box(p, lo, hi, "skin")
    return p


def icons(name: str, s: Sheet) -> None:
    parts = outfit(s) | suit(s)

    def together(*names):
        whole = Part("picture", s)
        for n in names:
            p, at = parts[n]
            whole.faces += [([at @ v for v in pts], uvs) for pts, uvs in p.faces]
        return [dimmed(whole, 0.66)]
    # Seen from the front and a little from the side and above
    look = Matrix.Rotation(math.radians(16), 4, "X") @ Matrix.Rotation(math.radians(180 - 28), 4, "Y")
    for item, names in (("combat_helmet", ["uniform_helmet"]), ("thermal_helmet", ["uniform_helmet", "uniform_nvg_mount", "uniform_goggles"]),
                        ("body_armour", ["uniform_vest"]),
                        ("combat_trousers", ["uniform_leg_right", "uniform_leg_left"]), ("combat_boots", ["uniform_boot_right", "uniform_boot_left"]),
                        ("camo_cbrn_helmet", ["uniform_helmet", "uniform_hood", "uniform_respirator"]),
                        ("camo_cbrn_chestplate", ["uniform_vest", "uniform_hem", "uniform_sleeve_right", "uniform_sleeve_left", "uniform_glove_right", "uniform_glove_left"]),
                        ("camo_cbrn_leggings", ["uniform_leg_right", "uniform_leg_left"]), ("camo_cbrn_boots", ["uniform_overboot_right", "uniform_overboot_left"])):
        picture(f"{item}_{name}", together(*names), size=32, turn=look)
    # The kit: a tin of paint with the pattern round it, and a brush across
    tin = Part("kit", s)
    tin.lathe([("metal", [(0.0, -0.02), (0.20, -0.02), (0.20, 0.02)]), ("helmet", [(0.19, 0.02), (0.19, 0.34)]), ("metal", [(0.205, 0.34), (0.205, 0.38), (0.17, 0.38)])], None, 12)
    tin.disc("black", 0.17, 0.35, None, 12)
    brush = Matrix.Translation((0.05, 0.42, 0.0)) @ Matrix.Rotation(math.radians(72), 4, "Z")
    tin.box((-0.028, -0.20, -0.03), (0.028, 0.10, 0.03), "strap", at=brush)
    tin.box((-0.06, 0.10, -0.035), (0.06, 0.16, 0.035), "metal", at=brush)
    tin.box((-0.055, 0.16, -0.03), (0.055, 0.30, 0.03), "crown", at=brush)
    picture(f"{name}_camo_kit", [dimmed(tin, 0.70)], size=32, turn=look)


def main() -> None:
    new_scene()
    sheets = {name: paint(name) for name in PATTERNS}
    skins = {name: material(s.save(ASSETS / "textures" / "entity" / f"uniform_{name}.png")) for name, s in sheets.items()}
    mask_view()
    for p, _ in (outfit(sheets["woodland"]) | suit(sheets["woodland"])).values():
        p.export(ASSETS / "models" / "entity" / f"{p.name}.obj")
    for name, s in sheets.items():
        icons(name, s)
    if "preview" in sys.argv:
        somebody = dummy()
        skin = material(somebody.sheet.save(Path(__file__).parent / "renders_uniform" / "skin.png"))
        for i, (name, s) in enumerate(sheets.items()):
            at = Matrix.Translation((1.5 * (i - 1), 0, 0))
            place(somebody, skin, at)
            for p, where in outfit(s).values():
                if "tape" in p.name:
                    q = copy.copy(p)
                    place(q, skins[name], at @ where)
                elif i != 1 or p.name not in ("uniform_goggles", "uniform_nvg_mount"):
                    up = Matrix.Rotation(math.radians(98 if i == 2 else 0), 4, "X") if p.name == "uniform_goggles" else Matrix.Identity(4)
                    place(p, skins[name], at @ where @ up)
        for i, (name, s) in enumerate(sheets.items()):
            at = Matrix.Translation((1.5 * (i - 1), 0, 6))
            place(somebody, skin, at)
            for p, where in (outfit(s) | suit(s)).values():
                if not any(n in p.name for n in ("goggles", "nvg", "radio", "_boot")):
                    place(p, skins[name], at @ where)
        render("suit", [((0.6, 1.7, 0.8), (0, 1.0, 6), 45), ((-0.6, 1.9, 11.2), (0, 1.0, 6), 45), ((-2.2, 1.8, 4.3), (-1.5, 1.45, 6), 45), ((0.9, 1.7, 4.4), (0, 1.45, 6), 45),
                        ((1.0, 0.9, 4.2), (0, 0.45, 6), 45), ((-0.9, 1.2, 4.6), (0, 0.9, 6), 45)])
        render("uniform", [((0.6, 1.7, -5.2), (0, 1.0, 0), 45), ((-0.6, 1.9, 5.2), (0, 1.0, 0), 45),
                           ((-0.7, 1.9, -1.9), (-1.5, 1.45, 0), 45), ((-3.1, 1.6, 1.4), (-1.5, 1.35, 0), 45),
                           ((3.6, 1.7, -2.0), (1.5, 1.0, 0), 45), ((-1.1, 0.9, -1.9), (-1.5, 0.45, 0), 45)])


if __name__ == "__main__":
    main()
