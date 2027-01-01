"""
Builds the assault rifle, a short 5.56 mm gun of the kind many European armies carry: its model, its magazine and the
picture of its rounds in the inventory. Its sights and its own picture come from build_gun_attachments.py. Its sounds come from build_gun_sounds.py.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_rifle.py [-- preview]

The muzzle points along -Z, +Y is up and the origin is where the grip meets the receiver. The numbers in capitals must
match GunView, which looks through the sight and draws the magazine coming out.
"""

import copy
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
from mathutils import Matrix  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import icon, write_png  # noqa: E402

BORE = 0.046
SIGHT = 0.120          # height of the middle of the red dot's glass
SIGHT_Z = -0.035       # where that glass is
GLASS = 0.0175         # its radius
MUZZLE = -0.60

BLACK, DARK, METAL, POLYMER = "393c3f", "1f2123", "53585c", "4e4f45"


def paint(size: int = 128) -> Sheet:
    s = Sheet(416, size)
    upper = s.region("upper", 0, 0, 64, 20, BLACK, 0.04)
    upper.rows((0,), 1.35).rows((19,), 0.6)
    upper.rect(26, 7, 16, 6, DARK).rect(27, 8, 14, 1, "4a4f52").rect(48, 9, 3, 3, METAL)
    lower = s.region("lower", 0, 20, 64, 24, BLACK, 0.04)
    lower.rows((0,), 0.55).rect(20, 8, 3, 3, METAL).rect(44, 12, 3, 3, METAL).rect(32, 10, 5, 2, METAL).dots(((34, 13),), 2.2)
    s.region("guard", 64, 0, 32, 64, BLACK, 0.035).rows(range(2, 64, 4), 0.55).rows(range(3, 64, 4), 1.25)
    s.region("slots", 96, 0, 16, 64, BLACK, 0.03)
    for y in range(3, 60, 10):
        s.px[y:y + 6, 101:107] = np.array([0.045, 0.05, 0.055])
    s.region("steel", 112, 0, 16, 32, METAL, 0.05).cols((3, 11), 1.2)
    s.region("hider", 112, 32, 16, 16, DARK, 0.04).rows((3, 4, 8, 9), 0.4)
    s.region("dark", 112, 48, 16, 16, "0d0e0f", 0.03)
    s.region("polymer", 0, 44, 32, 32, POLYMER, 0.045).rows((0,), 1.3)
    grip = s.region("grip", 32, 44, 32, 32, POLYMER, 0.04)
    for y in range(6, 28, 3):
        grip.rect(4, y, 24, 1, "37382f")
    s.region("butt", 0, 76, 24, 24, "1a1c1e", 0.05).rows(range(2, 24, 3), 0.6)
    s.region("stock", 24, 76, 40, 24, POLYMER, 0.04).rows((0,), 1.3).rows((23,), 0.6).rect(6, 9, 22, 2, "33342c").rect(30, 6, 4, 12, "3a3b33")
    mag = s.region("magazine", 64, 64, 32, 48, "44484b", 0.04)
    mag.cols((8, 9, 22, 23), 0.62).cols((10, 24), 1.3).rows((0, 47), 0.6)
    s.region("brass", 96, 64, 16, 16, "b98f3e", 0.06).rows((3,), 1.3)
    s.region("copper", 112, 64, 16, 16, "a8623a", 0.05)
    s.region("optic", 96, 80, 32, 16, "26292b", 0.035).rows((0, 15), 1.4).rows((6, 7), 0.7)
    s.region("knob", 96, 96, 16, 16, "2f3335", 0.04).radial([(1.0, "3a3e41"), (0.7, "2a2d2f"), (0.2, "15171a")])
    return s


def slab(p: Part, profile, half: float, region: str, cap: str | None = None, x: float = 0.0) -> None:
    """A side view [(z, y), ...], as thick as twice ``half``. The picture is laid over its flat sides."""
    at = Matrix.Translation((x - half, 0, 0)) @ frame(axis="x")
    p.prism([(-y, z) for z, y in profile], 0, 2 * half, cap or region, region, at)


def along(p: Part, x0: float, y0: float, x1: float, y1: float, back: float, front: float, region: str, end: str = "dark", chamfer: float = 0.0) -> None:
    """A bar that runs along the barrel. The top of its picture is the front end."""
    outline = [(x0, y0), (x1, y0), (x1, y1), (x0, y1)]
    if chamfer:
        outline = [(x0 + chamfer, y0), (x1 - chamfer, y0), (x1, y0 + chamfer), (x1, y1 - chamfer), (x1 - chamfer, y1), (x0 + chamfer, y1),
                   (x0, y1 - chamfer), (x0, y0 + chamfer)]
    p.prism(outline, -back, -front, region, end, Matrix(((1, 0, 0, 0), (0, 0, 1, 0), (0, -1, 0, 0), (0, 0, 0, 1))))


def barrel(p: Part, region: str, radius: float, back: float, front: float, sides: int = 8) -> None:
    p.lathe([(region, [(radius, -back), (radius, -front)])], Matrix.Translation((0, BORE, 0)) @ frame(axis="-z"), sides)


def rifle(s: Sheet) -> Part:
    p = Part("assault_rifle", s)
    # Upper and lower receiver
    slab(p, [(0.075, 0.030), (0.075, 0.066), (0.068, 0.073), (-0.130, 0.073), (-0.130, 0.024), (0.060, 0.024)], 0.0185, "upper")
    slab(p, [(0.070, 0.026), (-0.125, 0.026), (-0.125, -0.034), (-0.058, -0.030), (-0.052, -0.004), (0.050, -0.004), (0.070, 0.012)], 0.0165, "lower")
    slab(p, [(0.082, 0.058), (0.082, 0.070), (0.060, 0.070), (0.060, 0.058)], 0.024, "steel")     # charging handle
    p.box((0.0185, 0.034, -0.040), (0.026, 0.046, -0.030), "steel")                               # bolt catch and brass deflector
    p.box((0.0165, 0.004, 0.022), (0.022, 0.011, 0.040), "steel")                                 # selector, both sides
    p.box((-0.022, 0.004, 0.022), (-0.0165, 0.011, 0.040), "steel")
    # Trigger and its guard
    slab(p, [(-0.052, -0.030), (-0.052, -0.035), (0.004, -0.035), (0.004, -0.030)], 0.0065, "steel")
    slab(p, [(-0.022, -0.003), (-0.016, -0.003), (-0.020, -0.022), (-0.026, -0.024)], 0.0035, "steel")
    # Handguard with rails on all four sides, and the teeth of the top one
    along(p, -0.0235, 0.0225, 0.0235, 0.0695, -0.130, -0.410, "slots", chamfer=0.009)
    for lo, hi in (((-0.0105, 0.0695), (0.0105, 0.0755)), ((-0.0105, 0.0165), (0.0105, 0.0225)),
                   ((0.0235, 0.0355), (0.0290, 0.0565)), ((-0.0290, 0.0355), (-0.0235, 0.0565))):
        along(p, lo[0], lo[1], hi[0], hi[1], -0.134, -0.406, "guard")
    along(p, -0.0085, 0.073, 0.0085, 0.0765, 0.066, -0.406, "upper")
    for i in range(24):
        z = 0.060 - i * 0.0196
        p.box((-0.0105, 0.0765, z - 0.0055), (0.0105, 0.0805, z + 0.0055), "guard")
    # Folded sights, front and rear
    p.box((-0.010, 0.0805, -0.400), (0.010, 0.090, -0.372), "polymer")
    p.box((-0.010, 0.0805, 0.030), (0.010, 0.089, 0.058), "polymer")
    # Barrel, gas block and flash hider
    barrel(p, "steel", 0.0095, -0.405, -0.560)
    p.box((-0.0125, BORE - 0.012, -0.440), (0.0125, 0.074, -0.414), "steel")
    barrel(p, "hider", 0.0135, -0.550, MUZZLE)
    p.disc("dark", 0.0135, -MUZZLE, Matrix.Translation((0, BORE, 0)) @ frame(axis="-z"), 8)
    return p


def stock(s: Sheet) -> Part:
    """A tube with the spring of the bolt in it, and the part that slides on it."""
    p = Part("assault_rifle_stock", s)
    barrel(p, "steel", 0.0155, 0.235, 0.070, 10)
    slab(p, [(0.135, 0.068), (0.290, 0.074), (0.300, 0.070), (0.300, -0.058), (0.288, -0.062), (0.262, -0.040), (0.220, 0.012), (0.135, 0.024)], 0.0195, "stock")
    slab(p, [(0.300, 0.076), (0.312, 0.072), (0.312, -0.060), (0.300, -0.064)], 0.0205, "butt")
    return p


def rear_grip(s: Sheet) -> Part:
    p = Part("assault_rifle_rear_grip", s)
    slab(p, [(0.002, -0.003), (0.046, -0.003), (0.078, -0.098), (0.040, -0.108), (0.022, -0.060)], 0.0145, "grip")
    return p


def red_dot(p: Part, height: float = SIGHT, z: float = SIGHT_Z, rail: float = 0.0805) -> None:
    """A short tube on a raised mount, open to look through."""
    front, back = z - 0.026, z + 0.026
    along(p, -0.0125, rail, 0.0125, rail + 0.0095, back - 0.004, front + 0.004, "optic")
    along(p, -0.0070, rail + 0.0095, 0.0070, height - GLASS - 0.002, back - 0.010, front + 0.010, "optic")
    p.lathe([("optic", [(GLASS, front - 0.0), (GLASS + 0.0045, front), (GLASS + 0.0045, back), (GLASS, back)]),
             ("dark", [(GLASS, back), (GLASS, front)])], Matrix.Translation((0, height, 0)) @ frame(axis="z"), 14)
    turret = Matrix.Translation((GLASS + 0.003, height, z)) @ frame(axis="x")
    p.lathe([("knob", [(0.0085, 0.0), (0.0085, 0.009)])], turret, 8)
    p.disc("knob", 0.0085, 0.009, turret, 8)


def iron_sights(name: str, s: Sheet, rail: float, rear: float, front: float | None, line: float) -> Part:
    """
    A ring to look through and a post to put on the target, both folded up on the rail.

    rail: height of the rail; rear, front: where they stand; line: height of the line of sight. Without a front there is
    only the ring, for a gun whose post is always up
    """
    p = Part(name, s)
    p.box((-0.0100, rail, rear - 0.012), (0.0100, rail + 0.009, rear + 0.012), "polymer")
    for side in (-1, 1):
        a, b = sorted((side * 0.0100, side * 0.0068))
        p.box((a, rail + 0.009, rear - 0.003), (b, line - 0.006, rear + 0.003), "steel")
    p.lathe([("steel", [(0.0062, rear - 0.0025), (0.0100, rear - 0.0025), (0.0100, rear + 0.0025), (0.0062, rear + 0.0025)]),
             ("dark", [(0.0062, rear + 0.0025), (0.0062, rear - 0.0025)])], Matrix.Translation((0, line, 0)) @ frame(axis="z"), 12)
    if front is not None:
        post(p, rail, front, line)
    return p


def post(p: Part, foot: float, front: float, line: float) -> None:
    p.box((-0.0100, foot, front - 0.010), (0.0100, foot + 0.009, front + 0.010), "polymer" if "polymer" in p.sheet.regions else "steel")
    p.box((-0.0028, foot + 0.009, front - 0.0020), (0.0028, line, front + 0.0020), "steel")
    for side in (-1, 1):  # ears that keep it from being knocked
        a, b = sorted((side * 0.0130, side * 0.0108))
        p.box((a, foot, front - 0.004), (b, line + 0.003, front + 0.004), "steel")


def magazine(s: Sheet, name: str = "assault_rifle_magazine", long: float = 0.165) -> Part:
    """Curved forwards, with the top round showing. In place, its top is inside the receiver. All lengths have the same curve."""
    p = Part(name, s)
    back, front = [], []
    steps = max(3, round(long / 0.033))
    for i in range(steps + 1):
        t = i / steps * long / 0.165
        y = 0.010 - 0.165 * t
        lean = -0.034 * t * t
        back.append((-0.064 + lean, y))
        front.append((-0.121 + lean, y - 0.006 * t))
    for (b0, b1), (f0, f1) in zip(zip(back, back[1:]), zip(front, front[1:])):
        slab(p, [f0, b0, b1, f1], 0.0115, "magazine")
    slab(p, [front[-1], back[-1], (back[-1][0] + 0.003, back[-1][1] - 0.009), (front[-1][0] - 0.003, front[-1][1] - 0.009)], 0.0140, "polymer")
    round_at = Matrix.Translation((0, 0.014, -0.066)) @ frame(axis="-z")
    p.lathe([("brass", [(0.0048, 0.0), (0.0048, 0.034), (0.0030, 0.039)]), ("copper", [(0.0030, 0.039), (0.0004, 0.055)])], round_at, 6)
    return p


def magazines(s: Sheet) -> list:
    """Its own, for 30 rounds, and the ones for 45 and for 20."""
    return [magazine(s), magazine(s, "assault_rifle_extended_magazine", 0.232), magazine(s, "assault_rifle_short_magazine", 0.112)]


def picture(name: str, parts, size: int = 32, tilt: float = 40.0, turn: Matrix | None = None, span: float = 0.0) -> None:
    """The gun from its left side, or ``turn``ed otherwise, drawn small, as if it were at least ``span`` long. Each dot takes what most of it covers, so that the outline stays crisp."""
    fine = 8
    n = size * fine
    turn = turn or Matrix.Rotation(math.radians(tilt), 4, "Z") @ Matrix.Rotation(math.radians(-90), 4, "Y")
    corners = [turn @ v for p in parts for f, _ in p.faces for v in f]
    lo = [min(c[i] for c in corners) for i in (0, 1)]
    hi = [max(c[i] for c in corners) for i in (0, 1)]
    # Thicker than it is, or a barrel would be thinner than a dot
    scale = (n - 2 * fine) / max(hi[0] - lo[0], hi[1] - lo[1], span)
    mid = [(lo[i] + hi[i]) / 2 for i in (0, 1)]
    depth = np.full((n, n), -1e9)
    colour = np.zeros((n, n, 3))
    yy, xx = np.mgrid[0:n, 0:n] + 0.5
    for p in parts:
        px = p.sheet.px
        for face, uvs in p.faces:
            v = [turn @ q for q in face]
            pts = [((q.x - mid[0]) * scale + n / 2, n / 2 - (q.y - mid[1]) * scale, q.z) for q in v]
            shade = 0.85 + 0.75 * max(0.0, ((v[1] - v[0]).cross(v[2] - v[0])).normalized().y)
            for k in range(1, len(pts) - 1):
                (ax, ay, az), (bx, by, bz), (cx, cy, cz) = pts[0], pts[k], pts[k + 1]
                area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay)
                if abs(area) < 1e-9:
                    continue
                w1 = ((xx - ax) * (cy - ay) - (cx - ax) * (yy - ay)) / area
                w2 = ((bx - ax) * (yy - ay) - (xx - ax) * (by - ay)) / area
                z = az + w1 * (bz - az) + w2 * (cz - az)
                on = (w1 >= 0) & (w2 >= 0) & (w1 + w2 <= 1) & (z > depth)
                if not on.any():
                    continue
                u = uvs[0][0] + w1[on] * (uvs[k][0] - uvs[0][0]) + w2[on] * (uvs[k + 1][0] - uvs[0][0])
                t = uvs[0][1] + w1[on] * (uvs[k][1] - uvs[0][1]) + w2[on] * (uvs[k + 1][1] - uvs[0][1])
                col = np.clip((u * p.sheet.size).astype(int), 0, p.sheet.size - 1)
                row = np.clip(((1 - t) * p.sheet.size).astype(int), 0, p.sheet.size - 1)
                depth[on] = z[on]
                colour[on] = px[row, col] * shade
    there = depth > -1e8
    pixels = []
    for r in reversed(range(size)):
        for c in range(size):
            cell = np.s_[r * fine:(r + 1) * fine, c * fine:(c + 1) * fine]
            if there[cell].mean() > 0.30:
                shown = np.clip(colour[cell][there[cell]].mean(0) * 1.55 + 0.03, 0, 1)
                pixels += [*shown.tolist(), 1.0]
            else:
                pixels += [0.0] * 4
    write_png(ASSETS / "textures" / "item" / f"{name}.png", size, size, pixels)


def dimmed(p: Part, by: float) -> Part:
    """For its picture, which comes out brighter than the model."""
    p.sheet = copy.copy(p.sheet)
    p.sheet.px = p.sheet.px.copy()
    p.sheet.px[..., :3] *= by
    return p


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "assault_rifle.png"))
    parts = [rifle(s), stock(s), rear_grip(s), *magazines(s)]
    for part in parts:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        if "_extended_" not in part.name and "_short_" not in part.name:
            place(part, image, Matrix.Translation((0, 0.17, 0)))
        print(part.name, len(part.faces), "faces")
    icon("rifle_rounds", ["................", "..c...c...c.....", "..c...c...c.....", ".cCc.cCc.cCc....", ".cCc.cCc.cCc....", ".bBd.bBd.bBd....", ".bBd.bBd.bBd....",
                          ".bBd.bBd.bBd....", "gggggggggggggg..", "gGGGGGGGGGGGGh..", "gGwwwwwwwwwGGh..", "gGGGGGGGGGGGGh..", "gGGyyyyyyGGGGh..", "gGGGGGGGGGGGGh..",
                          "hhhhhhhhhhhhhh..", "................"],
         {"c": "8f5230", "C": "c27a4c", "b": "a37c33", "B": "dcb45c", "d": "77591f", "g": "5a6243", "G": "4a5236", "h": "31371f", "w": "cfd2c4", "y": "c9a63c"})
    if "preview" in sys.argv:
        render("rifle", [((-1.15, 0.45, -0.75), (0, 0.17, -0.14), 60), ((1.05, 0.50, 0.75), (0, 0.17, -0.14), 60),
                         ((-1.5, 0.17, -0.14), (0, 0.17, -0.14), 60), ((0, 0.17 + SIGHT, 0.55), (0, 0.17 + SIGHT, -1), 35)])


if __name__ == "__main__":
    main()
