"""
Builds the surveillance drone that stands on its tail: a slim body on a fan in a ring, two straight wings, and a camera
near the nose. Also the pad it lands on.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_vbat.py [-- preview]

It stands with its nose up (+Y) and its belly to the front (+Z), +X is its left, origin under the middle of the ring.
Flying, it lies on that belly. The numbers must match VBAT in core/vehicle/Vehicles.java, FAN_Y the one in FanMeshes and
EYE the one in SurveyDrone.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix, Vector  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import finishes, buckle, burn, icon  # noqa: E402

FAN_Y = 0.24
RING, BORE, TALL = 0.50, 0.44, 0.40
SPAN, ROOT_Y, TIP_Y = 1.90, (1.05, 1.50), (1.16, 1.46)
EYE = (0.0, 3.02, 0.27)


def paint() -> Sheet:
    s = Sheet(7731, 256)
    skin = s.region("skin", 0, 0, 128, 128, "4b5054", 0.022, 2)
    # Around the body from its back: hatches, seams and screws. The front is in the middle
    skin.rows((22, 52, 86, 110), 0.66).rows((23, 53, 87, 111), 1.12)
    skin.panel(50, 26, 28, 22, 0.96, 0.62).panel(8, 57, 22, 24, 0.97, 0.7).panel(98, 57, 22, 24, 0.97, 0.7)
    skin.panel(52, 90, 24, 16, 0.92, 0.62)
    skin.dots([(x, y) for y in (19, 25, 49, 55, 83, 89) for x in range(3, 128, 9)], 0.62)
    s.region("nose", 128, 0, 64, 32, "40454a", 0.02, 1).rows((27,), 0.65)
    s.region("ring", 0, 128, 128, 32, "44494d", 0.022, 2).rows((3, 27), 0.7).cols(range(0, 128, 32), 0.6).cols(range(1, 128, 32), 1.15)
    s.region("bore", 0, 160, 128, 24, "2b2e31", 0.03, 1).rows((8, 9), 0.6)
    s.region("lip", 128, 32, 64, 8, "5a6064", 0.03, 1)
    wing = s.region("wing", 128, 40, 96, 32, "4d5256", 0.02, 2)
    wing.rows((23,), 0.55).cols((30, 62), 0.75).panel(8, 5, 14, 12, 0.96, 0.7)
    s.region("tip", 224, 40, 24, 32, "3d4246", 0.03, 1).rows((8,), 0.8)
    s.region("vane", 192, 0, 32, 32, "383c40", 0.03, 1).rows((6,), 0.6)
    s.region("dark", 224, 0, 32, 32, "1b1d1f", 0.05, 1)
    s.region("rubber", 128, 72, 24, 16, "151617", 0.06, 1)
    s.region("metal", 152, 72, 24, 16, "9aa1a4", 0.05, 1).rows((5,), 1.15)
    s.region("ball", 176, 72, 32, 16, "24272a", 0.03, 1).rows((3, 12), 0.7)
    s.region("lens", 208, 72, 16, 16, "101214", 0).radial([(1.0, "26292c"), (0.8, "0b1220"), (0.55, "1d3a5e"), (0.25, "5b87b4")])
    s.region("blade", 128, 88, 48, 12, "202326", 0.03, 1).rows((1,), 1.6).cols((44, 45, 46), 1.0).rect(43, 0, 3, 12, "b9a23a")
    s.region("grille", 176, 88, 32, 24, "17191b", 0).louvres(0, 0, 32, 24, "121416", "2f3437")
    # The pad
    pad = s.region("pad", 0, 184, 64, 64, "4a4d4e", 0.03, 1)
    for i in range(64):
        for j in range(64):
            r = math.hypot(i - 31.5, j - 31.5)
            if 24 <= r < 26.5:
                pad.rect(i, j, 1, 1, "d8d3bd" if (i * 7 + j * 3) % 11 else "a9a595")
            if min(i, j, 63 - i, 63 - j) < 2:
                pad.rect(i, j, 1, 1, "c79a2c" if (i + j) // 4 % 2 else "35383a")
    pad.rect(22, 20, 4, 24, "d8d3bd").rect(38, 20, 4, 24, "d8d3bd").rect(26, 30, 12, 4, "d8d3bd")
    for i, name in enumerate(("pad_a", "pad_b")):
        s.regions[name] = (32 * i, 184, 32, 32)  # its north-west and north-east quarters
    edge = s.region("pad_edge", 64, 184, 64, 12, "35383a", 0.03, 1)
    for i in range(0, 64, 8):
        edge.rect(i, 2, 4, 5, "c79a2c")
    s.region("pad_side", 64, 200, 32, 32, "35383a", 0.03, 1)
    s.region("green", 128, 104, 8, 8, "57d06a", 0.0)
    return s


def oblong(half_x: float, half_z: float, y: float, sides: int = 12):
    """A rounded box seen from the nose: rounder than square, squarer than round."""
    out = []
    for i in range(sides):
        a = (i + 0.5) / sides * math.tau
        c, d = math.sin(a), -math.cos(a)
        out.append(Vector((half_x * math.copysign(abs(c) ** 0.72, c), y, half_z * math.copysign(abs(d) ** 0.72, d))))
    return out


def hull(p: Part, sections, region: str, middle: float = 0.0) -> None:
    """A skin through sections of (y, half width, half depth), bottom to top."""
    low, high = sections[0][0], sections[-1][0]
    for (ya, *a), (yb, *b) in zip(sections, sections[1:]):
        ra, rb = oblong(*a, ya), oblong(*b, yb)
        n = len(ra)
        for i in range(n):
            j = (i + 1) % n
            pts = [ra[i], ra[j], rb[j], rb[i]]
            uvs = [((i + (k in (1, 2))) / n, 1 - (q.y - low) / (high - low)) for k, q in enumerate(pts)]
            out = (ra[i] + ra[j] + rb[i] + rb[j]) / 4
            normal = (pts[1] - pts[0]).cross(pts[2] - pts[0]) + (pts[2] - pts[0]).cross(pts[3] - pts[0])
            if normal.dot(Vector((out.x, 0.0, out.z))) < 0:
                pts, uvs = pts[::-1], uvs[::-1]
            p.face(pts, uvs, region, Matrix.Translation((0, 0, middle)))


def aerofoil(p: Part, x0: float, x1: float, root, tip, thick0: float, thick1: float, region: str) -> None:
    """Half a wing between two values of x. ``root`` and ``tip`` are (rear y, front y). Lift points to -Z."""
    def ring(x, ys, t):
        lo, hi = ys
        chord = hi - lo
        return [Vector((x, lo, 0)), Vector((x, lo + chord * 0.62, t * 0.55)), Vector((x, hi - chord * 0.08, t * 0.4)), Vector((x, hi, 0)),
                Vector((x, hi - chord * 0.08, -t * 0.6)), Vector((x, lo + chord * 0.62, -t))]
    a, b = ring(x0, root, thick0), ring(x1, tip, thick1)
    along = [0, 0.62, 0.92, 1, 0.92, 0.62]
    for i in range(6):
        j = (i + 1) % 6
        pts = [a[i], a[j], b[j], b[i]]
        uvs = [(0, 1 - along[i]), (0, 1 - along[j]), (1, 1 - along[j]), (1, 1 - along[i])]
        middle = sum((q for q in pts), Vector()) / 4
        core = Vector((middle.x, (root[0] + root[1]) / 2, 0))
        normal = (pts[1] - pts[0]).cross(pts[2] - pts[0]) + (pts[2] - pts[0]).cross(pts[3] - pts[0])
        if normal.dot(middle - core) < 0:
            pts, uvs = pts[::-1], uvs[::-1]
        p.face(pts, uvs, region, Matrix.Identity(4))
    for r, way in ((a, -1), (b, 1)):
        way *= 1 if x1 > x0 else -1
        for i in range(1, 5):
            pts = [r[0], r[i], r[i + 1]]
            if (pts[1] - pts[0]).cross(pts[2] - pts[0]).x * way < 0:
                pts = pts[::-1]
            p.face(pts, [(0.1, 0.1), (0.9, 0.1), (0.9, 0.9)], region, Matrix.Identity(4))


def wing(p: Part, side: int) -> None:
    aerofoil(p, side * 0.16, side * SPAN, ROOT_Y, TIP_Y, 0.075, 0.045, "wing")
    # A small fin across the tip
    lo, hi = TIP_Y
    x = side * SPAN
    p.box((min(x, x + side * 0.03), lo - 0.06, -0.20), (max(x, x + side * 0.03), hi + 0.02, 0.12), "tip", "tip", 0.0)


def body(s: Sheet, name: str = "vbat", wings: bool = True) -> Part:
    p = Part(name, s)
    # The ring, drawn up its outside, over the lip and down its inside
    p.lathe([("ring", [(RING - 0.02, 0.0), (RING, 0.03), (RING, TALL - 0.09), (RING - 0.015, TALL - 0.03)]),
             ("lip", [(RING - 0.015, TALL - 0.03), (RING - 0.035, TALL), (BORE, TALL - 0.04)]),
             ("bore", [(BORE, TALL - 0.04), (BORE - 0.01, FAN_Y), (BORE + 0.01, 0.0)]),
             ("rubber", [(BORE + 0.01, 0.0), (RING - 0.02, 0.0)])], sides=20)
    # The hub with what the fan sits on, and the stators that hold it
    p.lathe([("dark", [(0.0, 0.05), (0.07, 0.07), (0.10, 0.14), (0.10, FAN_Y - 0.03)])], sides=10)
    for i in range(6):
        turn = Matrix.Rotation(math.radians(60 * i + 30), 4, "Y")
        p.box((-0.012, 0.10, 0.08), (0.012, 0.20, BORE), "vane", "vane", at=turn)
    # Four vanes under them, which steer it
    for i in range(4):
        turn = Matrix.Rotation(math.radians(90 * i + 45), 4, "Y")
        p.box((-0.008, 0.015, 0.10), (0.008, 0.095, BORE - 0.03), "vane", "vane", at=turn)
    # Struts from the body down to the ring's lip
    for i in range(4):
        turn = Matrix.Rotation(math.radians(90 * i + 45), 4, "Y")
        a, b = Vector((0, 0.60, 0.17)), Vector((0, TALL - 0.03, RING - 0.035))
        lean = (b - a).to_track_quat("Y", "Z").to_matrix().to_4x4()
        p.box((-0.014, 0, -0.028), (0.014, (b - a).length, 0.028), "ring", "ring", at=turn @ Matrix.Translation(a) @ lean)
    hull(p, [(FAN_Y + 0.05, 0.09, 0.09), (0.46, 0.15, 0.16), (0.62, 0.20, 0.21), (0.95, 0.215, 0.225), (1.65, 0.215, 0.225), (2.10, 0.195, 0.20),
             (2.45, 0.175, 0.175), (3.05, 0.170, 0.170)], "skin")
    hull(p, [(3.05, 0.170, 0.170), (3.24, 0.150, 0.150), (3.37, 0.108, 0.108), (3.43, 0.055, 0.055), (3.45, 0.008, 0.008)], "nose")
    # The engine breathes through a scoop on its belly
    p.box((-0.10, 1.62, 0.20), (0.10, 1.98, 0.30), "skin", "skin", 0.03)
    p.box((-0.075, 1.985, 0.215), (0.075, 1.99, 0.285), "dark", "dark")
    p.box((-0.09, 0.62, 0.195), (0.09, 0.86, 0.232), "grille", "grille")
    # An exhaust on its left, and two blade aerials on its back
    p.lathe([("metal", [(0.028, 0.0), (0.028, 0.10)]), ("dark", [(0.022, 0.10), (0.0, 0.08)])], frame((0.19, 0.78, -0.06), "x"), sides=8)
    for y in (2.2, 2.62):
        p.prism([(-0.008, -0.30), (0.008, -0.30), (0.008, -0.15), (-0.008, -0.15)], y, y + 0.10, "dark", "dark")
    # The camera, a ball in a collar
    x, y, z = EYE
    p.lathe([("ball", [(0.115, 0.0), (0.115, 0.05), (0.10, 0.06)])], frame((x, y, 0.14), "z"), sides=12)
    p.lathe([("ball", [(0.095, -0.05), (0.095, 0.02), (0.075, 0.065), (0.052, 0.085)]), ("lens", [(0.052, 0.085), (0.0, 0.080)])], frame((x, y, 0.19), "z"), sides=12)
    if wings:
        wing(p, 1)
        wing(p, -1)
    return p


def blades(s: Sheet) -> Part:
    """Five blades about the origin. Each is thicker and steeper near the hub."""
    p = Part("vbat_fan", s)
    p.lathe([("dark", [(0.10, -0.03), (0.10, 0.03), (0.06, 0.06), (0.0, 0.07)])], sides=10)
    for i in range(5):
        at = Matrix.Rotation(math.radians(72 * i), 4, "Y")
        root, tip = Matrix.Rotation(math.radians(38), 4, "X"), Matrix.Rotation(math.radians(20), 4, "X")
        def row(x, turn, half):
            return Vector((x, 0, 0)) + turn @ Vector((0, 0, -half)), Vector((x, 0, 0)) + turn @ Vector((0, 0, half))
        (a, b), (c, d) = row(0.08, root, 0.055), row(BORE - 0.025, tip, 0.042)
        for pts, uvs in (([a, b, d, c], [(0, 0), (0, 1), (1, 1), (1, 0)]), ([c, d, b, a], [(1, 0), (1, 1), (0, 1), (0, 0)])):
            p.face(pts, uvs, "blade", at)
    return p


def wreck(s: Sheet) -> Part:
    p = body(s, "vbat_wreck", False)
    # Broken off its tail, it lies on its belly with what is left of the wings
    for i, (pts, uvs) in enumerate(p.faces):
        p.faces[i] = ([Matrix.Translation((0, 0.21, -1.6)) @ Matrix.Rotation(math.radians(90), 4, "X") @ q for q in pts], uvs)
    stub = Part("stub", s)
    aerofoil(stub, 0.16, 0.95, ROOT_Y, (1.10, 1.48), 0.075, 0.06, "wing")
    aerofoil(stub, -0.16, -0.60, ROOT_Y, (1.08, 1.49), 0.075, 0.065, "wing")
    for pts, uvs in stub.faces:
        p.faces.append(([Matrix.Translation((0, 0.21, -1.6)) @ Matrix.Rotation(math.radians(90), 4, "X") @ q for q in pts], uvs))
    buckle(p, 11, lambda v: 0.0)
    return p


def pad(s: Sheet, name: str, sunk: bool) -> Part:
    """A quarter of the pad, with its corner at the origin, as block models have it. The other half is the same turned round."""
    p = Part(f"landing_pad_{'sunk_' if sunk else ''}{name}", s)
    top = 1.0 if sunk else 0.125
    p.box((0.0, 0.0, 0.0), (1.0, top, 1.0), "pad_side" if sunk else "pad_edge", f"pad_{name}")
    x = 0.09 if name == "a" else 0.91
    p.box((x - 0.03, top, 0.06), (x + 0.03, top + 0.016, 0.12), "green", "green")
    return p


def main() -> None:
    sheet = paint()
    burnt = burn(sheet)
    parts = [body(sheet), blades(sheet), wreck(burnt)]
    for part in parts:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    stand = [pad(sheet, name, sunk) for sunk in (False, True) for name in ("a", "b")]
    for part in stand:
        part.export(ASSETS / "models" / "block" / f"{part.name}.obj")
    if "preview" in sys.argv:
        new_scene()
    icon("landing_pad", ["................", "................", "................", "......dddd......", "....ddwwwwdd....", "..ddwwdwdwwwdd..", "dddwwddwwddwwddd", "gddwdwwdwwddwddg",
                         "ddddwwwwddwwdddd", "kkddddwwwwddddkk", "ykykddddddddkyky", "kykykkddddkkykyk", "..kykyykkykyky..", "....kykyykyk....", "......kykk......", "................"],
         {"d": "4a4d4e", "w": "d8d3bd", "g": "57d06a", "k": "35383a", "y": "c79a2c"})
    # A wall screen like the other monitors: a route with the drone on it
    icon("drone_terminal", ["................", "................", ".ffffffffffffff.", ".fooooooooooook.", ".foooooggggoook.", ".foooggoooogook.", ".foogooooooogok.", ".foogoooooowwwk.",
                            ".foogooooooowok.", ".fooogoooooogok.", ".foooogggoogook.", ".fooooooogggook.", ".fooooooooooook.", ".fkGkkkkkkkkkkk.", "................", "................"],
         {"f": "4e5854", "o": "0a140f", "k": "222826", "g": "2f9a5a", "G": "5ff08a", "w": "e8eee8"})
    image = sheet.save(ASSETS / "textures" / "entity" / "vbat.png")
    finishes("vbat", paint, swap={}, patterned={"skin": ("4b5054", 44), "nose": ("40454a", 44), "ring": ("44494d", 44), "wing": ("4d5256", 44), "tip": ("3d4246", 44), "vane": ("383c40", 44)})
    sheet.save(ASSETS / "textures" / "block" / "landing_pad.png")
    scorched = burnt.save(ASSETS / "textures" / "entity" / "vbat_wreck.png")
    if "preview" in sys.argv:
        mat = material(image)
        lift = Matrix.Translation((0, 0.125, 0))
        place(parts[0], mat, lift)
        place(parts[1], mat, lift @ Matrix.Translation((0, FAN_Y, 0)))
        for turn in (0, 180):
            for i in range(2):
                place(stand[i], mat, Matrix.Rotation(math.radians(turn), 4, "Y") @ Matrix.Translation((i - 1, 0, -1)))
        flying = Matrix.Translation((4.5, 1.6, -1.5)) @ Matrix.Rotation(math.radians(90), 4, "X")
        place(parts[0], mat, flying)
        place(parts[1], mat, flying @ Matrix.Translation((0, FAN_Y, 0)))
        place(parts[2], material(scorched), Matrix.Translation((-4.5, 0, 0)))
        render("vbat", [((3.0, 2.2, 6.2), (0, 1.8, 0), 40), ((-3.0, 2.6, -6.2), (0, 1.8, 0), 40), ((1.0, 3.3, 1.7), (0, 3.0, 0), 45), ((1.4, 1.1, 1.6), (0, 0.4, 0), 45), ((1.3, 1.5, 5.2), (1.1, 0.7, 2.6), 45),
                        ((8.5, 3.0, 4.5), (4.5, 1.6, 0), 40), ((-7.5, 2.5, 4.0), (-4.5, 0.2, 0), 40)])


main()
