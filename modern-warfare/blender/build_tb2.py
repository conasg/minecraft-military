"""
Builds the strike drone: a plump body with a propeller at its back, long thin wings, and two booms that carry a tail
like a roof. Also the small bomb it carries.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_tb2.py [-- preview]

+Z is ahead, +X its left, the origin on the ground. The numbers must match TB2 in core/vehicle/Vehicles.java, and PROP the
one in PropMeshes.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix, Vector  # noqa: E402

from aircraft_kit import beam, smooth_wheel  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import finishes, buckle, burn, icon  # noqa: E402

PROP = (0.0, 1.15, -1.72)
PROP_RADIUS = 0.72
SPAN, WING_Y = 4.80, 1.38
BOOM, BOOM_Y, TAIL = 1.12, 1.34, (-3.65, -3.10)
RIDGE = 2.28
EYE = (0.0, 0.60, 2.36)
WHEELS = {"nose": (0.0, 0.20, 1.75), "left": (0.80, 0.24, -0.60), "right": (-0.80, 0.24, -0.60)}
PYLONS = (1.62, 2.40)
HANGS = (1.12, -0.05)
# z, half width, bottom, top
BODY = [(-1.60, 0.15, 1.00, 1.30), (-1.45, 0.22, 0.93, 1.37), (-1.00, 0.30, 0.82, 1.46), (-0.20, 0.34, 0.77, 1.50), (1.00, 0.35, 0.75, 1.50),
        (1.90, 0.33, 0.77, 1.47), (2.45, 0.255, 0.83, 1.33), (2.76, 0.145, 0.92, 1.19), (2.90, 0.03, 1.02, 1.08)]


def paint() -> Sheet:
    s = Sheet(4417, 256)
    # Round the body: u from its belly by the right side over the top and down the left, v from the nose back
    skin = s.region("skin", 0, 0, 128, 128, "8f979b", 0.016, 2)
    skin.tint(0, 0, 26, 128, 1.10).tint(102, 0, 26, 128, 1.10)
    skin.rows((16, 40, 70, 98, 116), 0.74).rows((17, 41, 71, 99, 117), 1.08)
    skin.panel(52, 22, 24, 14, 0.96, 0.7).panel(50, 76, 28, 18, 0.95, 0.68).panel(30, 46, 16, 18, 0.97, 0.74).panel(82, 46, 16, 18, 0.97, 0.74)
    skin.dots([(x, y) for y in (13, 43, 67, 101) for x in range(3, 128, 8)], 0.7)
    skin.louvres(34, 102, 14, 10, "34393c", "6d7579").louvres(80, 102, 14, 10, "34393c", "6d7579")
    wing = s.region("wing", 128, 0, 128, 40, "959da1", 0.015, 2)
    wing.rows((29,), 0.55).rows((6,), 0.86).cols((20, 44, 82, 104), 0.8).panel(50, 10, 20, 12, 0.97, 0.76)
    wing.cols((96, 97, 98), 1.0)
    s.region("belly", 128, 40, 128, 24, "a9b0b3", 0.015, 2).rows((17,), 0.65).cols((20, 44, 82, 104), 0.84)
    s.region("tail", 128, 64, 64, 32, "8b9397", 0.018, 2).rows((23,), 0.55).cols((30, 31), 0.8)
    s.region("boom", 192, 64, 64, 16, "899195", 0.018, 2).cols((12, 40), 0.72)
    s.region("dark", 192, 80, 24, 16, "1d2022", 0.05, 1)
    s.region("chassis", 216, 80, 24, 16, "4a5053", 0.04, 1)
    s.region("dome", 128, 96, 32, 24, "c3c8c8", 0.012, 1).rows((20,), 0.7)
    s.region("ball", 160, 96, 32, 16, "2a2e31", 0.03, 1).rows((3, 12), 0.7)
    s.region("lens", 192, 96, 16, 16, "101214", 0).radial([(1.0, "26292c"), (0.8, "0b1220"), (0.55, "1d3a5e"), (0.25, "5b87b4")])
    s.region("metal", 208, 96, 24, 16, "9aa1a4", 0.05, 1).rows((5,), 1.15)
    blade = s.region("blade", 128, 124, 64, 12, "1f2224", 0.03, 1)
    blade.rows((1,), 1.7).rect(56, 0, 5, 12, "c9b03a")
    s.region("tread", 0, 128, 32, 16, "17181a", 0.05, 1).rows((4, 8, 12), 0.6)
    s.region("tyre", 32, 128, 24, 24, "17181a", 0).radial([(1.0, "1c1d1f"), (0.55, "17181a"), (0.52, "8d9497"), (0.2, "5d6467"), (0.1, "3a3f41")])
    olive = s.region("olive", 0, 152, 64, 16, "7c8586", 0.02, 1)
    olive.cols((14, 46), 0.65)
    s.region("yellow", 64, 152, 16, 8, "d9b23a", 0.02, 1)
    s.region("seeker", 80, 152, 24, 16, "2b2f33", 0.03, 1)
    return s


def loop(half: float, low: float, high: float, z: float, sides: int = 12):
    """Rounder than a box, squarer than an egg. From the belly round by the right side."""
    out = []
    for i in range(sides):
        a = (i + 0.5) / sides * math.tau
        c, d = -math.sin(a), -math.cos(a)
        out.append(Vector((half * math.copysign(abs(c) ** 0.75, c), (low + high) / 2 + (high - low) / 2 * math.copysign(abs(d) ** 0.75, d), z)))
    return out


def facing(p: Part, pts, uvs, region: str, out: Vector) -> None:
    normal = (pts[1] - pts[0]).cross(pts[2] - pts[0]) + (pts[2] - pts[0]).cross(pts[-1] - pts[0])
    if normal.dot(out) < 0:
        pts, uvs = pts[::-1], uvs[::-1]
    p.face(pts, uvs, region, Matrix.Identity(4))


def loft(p: Part, sections, region: str) -> None:
    first, last = sections[0][0], sections[-1][0]
    for (za, *a), (zb, *b) in zip(sections, sections[1:]):
        ra, rb = loop(*a, za), loop(*b, zb)
        n = len(ra)
        middle = Vector((0, (a[1] + a[2] + b[1] + b[2]) / 4, 0))
        for i in range(n):
            j = (i + 1) % n
            pts = [ra[i], ra[j], rb[j], rb[i]]
            uvs = [((i + (k in (1, 2))) / n, (last - q.z) / (last - first)) for k, q in enumerate(pts)]
            out = sum(pts, Vector()) / 4 - middle
            out.z = 0
            facing(p, pts, uvs, region, out)
    ends = loop(*sections[0][1:], first)
    for i in range(1, len(ends) - 1):
        facing(p, [ends[0], ends[i], ends[i + 1]], [(0.1, 0.1), (0.9, 0.1), (0.9, 0.9)], "dark", Vector((0, 0, -1)))


def blade(p: Part, a, b, up: Vector, over: str, under: str) -> None:
    """Something thin with a round front, from a to b: each is (middle of its front edge, chord back, thickness)."""
    def row(front, chord, thick):
        front = Vector(front)
        back = Vector((0, 0, -1))
        return [front, front + back * chord * 0.10 + up * thick * 0.42, front + back * chord * 0.34 + up * thick * 0.62, front + back * chord,
                front + back * chord * 0.34 - up * thick * 0.38, front + back * chord * 0.10 - up * thick * 0.30]
    ra, rb = row(*a), row(*b)
    along = [0, 0.10, 0.34, 1, 0.34, 0.10]
    for i in range(6):
        j = (i + 1) % 6
        uvs = [(0, along[i]), (0, along[j]), (1, along[j]), (1, along[i])]
        facing(p, [ra[i], ra[j], rb[j], rb[i]], uvs, over if i < 3 else under, up if i < 3 else -up)
    away = (Vector(b[0]) - Vector(a[0]))
    for r, way in ((ra, -away), (rb, away)):
        for i in range(1, 5):
            facing(p, [r[0], r[i], r[i + 1]], [(0.1, 0.1), (0.5, 0.1), (0.9, 0.9)], over, way)


def wing(s: Sheet, name: str, side: int, far: float = SPAN) -> Part:
    p = Part(name, s)
    share = (far - 0.28) / (SPAN - 0.28)
    blade(p, ((side * 0.28, WING_Y, 0.36), 1.02, 0.17), ((side * far, WING_Y + 0.05 * share, 0.36 - 0.24 * share), 1.02 - 0.46 * share, 0.17 - 0.09 * share), Vector((0, 1, 0)), "wing", "belly")
    for x in PYLONS:
        if x < far:
            p.box((side * x - 0.022, HANGS[0] + 0.05, -0.28), (side * x + 0.022, WING_Y - 0.03, 0.16), "chassis", "chassis")
    return p


def body(s: Sheet, name: str = "tb2") -> Part:
    p = Part(name, s)
    loft(p, BODY, "skin")
    # The tail: two booms from under the wings, and a roof between their ends
    for side in (1, -1):
        x = side * BOOM
        p.lathe([("dark", [(0.0, TAIL[0] - 0.02), (0.05, TAIL[0] - 0.02)]), ("boom", [(0.055, TAIL[0] - 0.02), (0.075, -2.2), (0.09, -0.6), (0.085, 0.02), (0.05, 0.20), (0.0, 0.25)])],
                frame((x, BOOM_Y, 0), "z"), 8)
        up = Vector((side * 0.62, 0.78, 0)).normalized()
        blade(p, ((x, BOOM_Y, TAIL[1]), 0.55, 0.075), ((0, RIDGE, TAIL[1] - 0.10), 0.45, 0.06), up, "tail", "tail")
    # Its legs
    x, y, z = WHEELS["nose"]
    beam(p, (0, 0.80, z + 0.04), (0, y + 0.23, z), 0.03, "metal")
    for side in (1, -1):
        beam(p, (side * 0.085, y, z), (side * 0.085, y + 0.24, z), 0.016, "chassis")
    p.box((-0.10, y + 0.22, z - 0.03), (0.10, y + 0.26, z + 0.03), "chassis", "chassis")
    x, y, z = WHEELS["left"]
    for side in (1, -1):
        beam(p, (side * 0.22, 0.84, z + 0.05), (side * (x - 0.09), y + 0.02, z), 0.032, "metal")
        beam(p, (side * (x - 0.10), y, z), (side * x, y, z), 0.022, "chassis")
    # The radio dome on its back, blade aerials, a scoop for the engine and its exhausts
    p.lathe([("dome", [(0.20, -0.06), (0.19, 0.04), (0.14, 0.11), (0.07, 0.145), (0.0, 0.15)])], Matrix.Translation((0, 1.47, 1.45)), 12)
    for z in (0.35, -0.35):
        p.box((-0.008, 1.48, z - 0.07), (0.008, 1.66, z + 0.07), "dark", "dark")
    p.box((-0.12, 1.43, -1.02), (0.12, 1.57, -0.62), "skin", "skin", 0.03)
    p.box((-0.09, 1.455, -0.622), (0.09, 1.55, -0.615), "dark", "dark")
    for side in (1, -1):
        p.lathe([("metal", [(0.032, 0.0), (0.032, 0.12)]), ("dark", [(0.024, 0.12), (0.0, 0.10)])], frame((side * 0.24, 0.93, -1.10), "x" if side > 0 else "-x"), 8)
    p.lathe([("metal", [(0.012, 0.0), (0.008, 0.24), (0.0, 0.25)])], frame((0.0, 1.05, 2.87), "z"), 6)
    # Two eyes in the nose for whoever flies it, and the ball under the chin
    p.box((-0.05, 1.18, 2.62), (0.05, 1.26, 2.735), "dark", "dark", 0.01)
    x, y, z = EYE
    p.lathe([("chassis", [(0.10, 0.0), (0.12, 0.10), (0.12, 0.26)])], Matrix.Translation((x, y + 0.08, z)), 12)
    p.lathe([("ball", [(0.0, -0.13), (0.07, -0.11), (0.125, -0.04), (0.13, 0.03), (0.10, 0.10)])], Matrix.Translation((x, y, z)), 12)
    p.lathe([("lens", [(0.052, 0.128), (0.0, 0.122)])], frame((x, y - 0.01, z), "z"), 10)
    return p


def propeller(s: Sheet) -> Part:
    """About the origin, turning about Z, its spinner to the back."""
    p = Part("tb2_fan", s)
    p.lathe([("dark", [(0.12, 0.07), (0.125, 0.0), (0.10, -0.10), (0.05, -0.17), (0.0, -0.19)][::-1])], frame((0, 0, 0), "z"), 10)
    for i in range(2):
        turn = Matrix.Rotation(math.radians(180 * i), 4, "Z")
        rows = []
        for x, half, twist in ((0.08, 0.045, 52), (0.34, 0.066, 32), (PROP_RADIUS, 0.036, 18)):
            tilt = Matrix.Rotation(math.radians(twist), 4, "X")
            rows.append((Vector((x, 0, 0)) + tilt @ Vector((0, -half, 0)), Vector((x, 0, 0)) + tilt @ Vector((0, half, 0)), x / PROP_RADIUS))
        for (a, b, u), (c, d, w) in zip(rows, rows[1:]):
            for pts, uvs in (([a, b, d, c], [(u, 0), (u, 1), (w, 1), (w, 0)]), ([c, d, b, a], [(w, 0), (w, 1), (u, 1), (u, 0)])):
                p.face(pts, uvs, "blade", turn)
    return p


def bomb(s: Sheet) -> Part:
    p = Part("guided_bomb", s)
    r = 0.062
    p.lathe([("olive", [(0.05, -0.42), (r, -0.38), (r, 0.12)]), ("yellow", [(r + 0.001, 0.12), (r + 0.001, 0.15)]), ("olive", [(r, 0.15), (r, 0.27)]),
             ("seeker", [(r, 0.27), (0.055, 0.35), (0.034, 0.41), (0.0, 0.43)])], frame((0, 0, 0), "z"), 10)
    p.disc("dark", 0.05, 0.0, frame((0, 0, -0.42), "-z"), 10)
    for i in range(4):
        turn = Matrix.Rotation(math.radians(45 + 90 * i), 4, "Z")
        p.box((r - 0.01, -0.005, -0.41), (0.135, 0.005, -0.28), "chassis", "chassis", at=turn)
        p.box((r - 0.01, -0.005, 0.02), (0.115, 0.005, 0.10), "chassis", "chassis", at=turn)
    return p


def wreck(s: Sheet) -> Part:
    """On its belly, with one wing torn off and the tail hanging from one boom."""
    p = body(s, "tb2_wreck")
    p.faces += wing(s, "", 1, 3.6).faces + wing(s, "", -1, 1.9).faces
    p.faces = [f for f in p.faces if max(v.y for v in f[0]) > 0.70]

    def sag(v: Vector) -> None:
        v.y -= 0.72
        if v.x > 1.4:
            v.y -= min(0.5, (v.x - 1.4) * 0.24)
        if v.z < -1.8:
            v.y -= min(0.42, (-1.8 - v.z) * 0.26)
    for i, (pts, uvs) in enumerate(p.faces):
        moved = [q.copy() for q in pts]
        for q in moved:
            sag(q)
            q.y = max(q.y, 0.02)
        p.faces[i] = (moved, uvs)
    buckle(p, 23, lambda v: 0.0)
    return p


def main() -> None:
    sheet = paint()
    burnt = burn(sheet)
    wheel = smooth_wheel(sheet, "tb2_wheel", 0.20, 0.06)
    parts = [body(sheet), wing(sheet, "tb2_wing_left", 1), wing(sheet, "tb2_wing_right", -1), propeller(sheet), wheel, bomb(sheet), wreck(burnt)]
    for part in parts:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    if "preview" in sys.argv:
        new_scene()
    icon("guided_bomb", ["................", "............kk..", "...........kssk.", "..........kssk..", ".........aobk...", "......c.aoob....", ".....caoyyb.....", ".....aooyb......",
                         "....aooobc......", "...aooob.cc.....", ".ccaoob.........", "..caob..........", ".cabkcc.........", ".ccc..c.........", "..c.............", "................"],
         {"k": "23272a", "s": "4a5358", "a": "a3abab", "o": "7c8586", "b": "5b6364", "y": "d9b23a", "c": "4a5053"})
    icon("combat_drone_monitor", ["................", "................", ".ffffffffffffff.", ".foooooggooooof.", ".foooooggooooof.", ".foooooooooooof.", ".fooorrrrroooof.", ".fggorooorogg0f.".replace("0", "g"),
                            ".fggorooorogggf.", ".fooorrrrroooof.", ".foooooooooooof.", ".foooooggooooof.", ".foooooggooooof.", ".fkGkkkkkkkkkkf.", "................", "................"],
         {"f": "4e5854", "o": "0a140f", "k": "222826", "g": "5ff08a", "G": "5ff08a", "r": "ff6a50"})
    image = sheet.save(ASSETS / "textures" / "entity" / "tb2.png")
    finishes("tb2", paint, swap={}, patterned={"skin": ("8f979b", 34, 26, 102), "wing": ("959da1", 34), "tail": ("8b9397", 34), "boom": ("899195", 34)}, broad=1.2)
    scorched = burnt.save(ASSETS / "textures" / "entity" / "tb2_wreck.png")
    if "preview" in sys.argv:
        mat = material(image)
        for part in parts[:3]:
            place(part, mat)
        place(parts[3], mat, Matrix.Translation(PROP) @ Matrix.Rotation(math.radians(25), 4, "Z"))
        for name, (x, y, z) in WHEELS.items():
            size = y / 0.20
            place(wheel, mat, Matrix.Translation((x, y, z)) @ Matrix.Rotation(math.pi if x < 0 else 0, 4, "Y") @ Matrix.Scale(size, 4))
        for x in PYLONS:
            for side in (1, -1):
                place(parts[5], mat, Matrix.Translation((side * x, *HANGS)))
        place(parts[6], material(scorched), Matrix.Translation((0, 0, -9)))
        render("tb2", [((6.0, 3.2, 7.0), (0, 1.0, -0.3), 45), ((-5.0, 3.6, -7.0), (0, 1.1, -0.8), 45), ((2.4, 0.9, 4.6), (0, 0.95, 1.4), 40), ((0.0, 9.5, 0.4), (0, 0, -0.4), 60),
                       ((3.4, 0.7, 1.6), (1.6, 1.15, -0.1), 40), ((4.5, 3.0, -4.0), (0, 0.3, -9), 50)])


main()
