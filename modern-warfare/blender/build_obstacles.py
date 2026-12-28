"""
Builds what stands in the way: barbed wire, upright and rolled flat, the steel hedgehog and the dragon's tooth, with their
pictures in the inventory. Run from the repository root:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_obstacles.py [-- preview]

Wire runs along Z and joins up with the next block of it. BarbedWireBlock and TankTrapBlock hold the shapes one can touch.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix, Vector  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, face_normal, material, new_scene, place, render  # noqa: E402
from vehicle_kit import icon  # noqa: E402

HERE = Matrix.Identity(4)
COIL, THICK = 0.40, 0.013
TURNS, STEPS = 2, 14
BEAM = 2.0


def wire_sheet() -> Sheet:
    s = Sheet(5120, 32)
    s.region("wire", 0, 0, 16, 32, "8d9294", 0.10, 1).dots([(3, 5), (9, 11), (12, 22), (5, 27)], 0.72)
    s.region("barb", 16, 0, 16, 16, "b4b9ba", 0.06, 1)
    return s


def rod(p: Part, a: Vector, b: Vector, region: str) -> None:
    """Three-sided, which is round enough for a wire."""
    along = (b - a).normalized()
    side = along.cross(Vector((0.3, 0.9, 0.2))).normalized()
    up = side.cross(along)
    ring = [side * math.cos(t) + up * math.sin(t) for t in (0.5, 0.5 + math.tau / 3, 0.5 + math.tau * 2 / 3)]
    for i in range(3):
        u, v = ring[i] * THICK, ring[(i + 1) % 3] * THICK
        pts = [a + u, a + v, b + v, b + u]
        if face_normal(pts).dot(u + v) < 0:
            pts.reverse()
        p.face(pts, [(0, 1), (1, 1), (1, 0), (0, 0)], region, HERE)


def barb(p: Part, at: Vector, along: Vector) -> None:
    """Two sharp ends that stick out, seen from both sides."""
    out = along.cross(Vector((0.2, 0.4, 0.9))).normalized()
    for way in (out, along.cross(out).normalized()):
        pts = [at - way * 0.055, at + along * 0.011, at + way * 0.055, at - along * 0.011]
        for order in (1, -1):
            p.face(pts[::order], [(0, 0.5), (0.5, 0), (1, 0.5), (0.5, 1)], "barb", HERE)


def wire(name: str, s: Sheet, wide: float, tall: float, middle: float) -> Part:
    p = Part(name, s)
    for way, start in ((1, 0.0), (-1, math.pi)):
        def at(i):
            turn = start + way * math.tau * TURNS * i / (TURNS * STEPS)
            return Vector((COIL * wide * math.sin(turn), middle + COIL * tall * math.cos(turn), i / (TURNS * STEPS) - 0.5))

        for i in range(TURNS * STEPS):
            rod(p, at(i), at(i + 1), "wire")
            if i % 2 == (way > 0):
                barb(p, (at(i) + at(i + 1)) / 2, (at(i + 1) - at(i)).normalized())
    return p


def hedgehog() -> tuple[Part, Sheet]:
    s = Sheet(5121, 64)
    face = s.region("flange", 0, 0, 16, 64, "6b5a4c", 0.07)
    face.rows((0, 63), 1.25).dots([(4, 9), (11, 20), (6, 37), (12, 51), (3, 58)], 0.7)
    web = s.region("web", 16, 0, 16, 64, "57483d", 0.08)
    web.cols((0, 15), 0.72)
    s.region("end", 32, 0, 16, 16, "85817c", 0.05)
    s.region("plate", 32, 16, 24, 24, "6f6257", 0.05).dots([(4, 4), (19, 4), (4, 19), (19, 19)], 0.45)
    p = Part("steel_hedgehog", s)
    flat, rise = math.sqrt(2 / 3), 1 / math.sqrt(3)
    middle = BEAM / 2 * rise + 0.055
    for i in range(3):
        a = math.tau * i / 3 + 0.35
        way = Vector((flat * math.cos(a), rise, flat * math.sin(a)))
        round_ = Vector((-math.sin(a), 0, math.cos(a)))
        third = round_.cross(way)
        turn = Matrix((round_, way, third)).transposed().to_4x4()
        # Side by side at the middle, where plates hold them together
        m = Matrix.Translation(Vector((0, middle, 0)) + round_ * 0.045) @ turn
        for z in (-0.085, 0.063):
            p.box((-0.085, -BEAM / 2, z), (0.085, BEAM / 2, z + 0.022), "flange", "end", at=m)
        p.box((-0.012, -BEAM / 2, -0.063), (0.012, BEAM / 2, 0.063), "web", "end", at=m)
        p.box((-0.15, -0.15, 0.085), (0.15, 0.15, 0.105), "plate", at=m)
    return p, s


def tooth() -> tuple[Part, Sheet]:
    s = Sheet(5122, 64)
    side = s.region("side", 0, 0, 40, 48, "9a9a93", 0.045)
    side.rows((14, 30), 0.88).rect(6, 38, 9, 3, "85857d").rect(25, 20, 6, 2, "87877f")
    side.dots([(9, 6), (28, 9), (17, 25), (33, 34), (7, 43), (22, 41)], 0.72)
    s.region("foot", 0, 50, 48, 10, "87877f", 0.05).rows((0,), 1.12).rows((9,), 0.75)
    s.region("top", 40, 0, 24, 24, "a6a69f", 0.04).rect(10, 10, 4, 4, "5d4a3e")
    p = Part("dragons_tooth", s)
    p.box((-0.47, 0, -0.47), (0.47, 0.14, 0.47), "foot", "top")
    outline = [(-0.40, -0.40), (0.40, -0.40), (0.40, 0.40), (-0.40, 0.40)]
    p.prism(outline, 0.14, 1.12, "side", "top", shrink=0.52)
    p.prism([(x * 0.52, z * 0.52) for x, z in outline], 1.12, 1.20, "side", "top", shrink=0.76)
    return p, s


def main() -> None:
    new_scene()
    textures, models = ASSETS / "textures" / "block", ASSETS / "models" / "block"
    s = wire_sheet()
    image = material(s.save(textures / "barbed_wire.png"))
    up, flat = wire("barbed_wire", s, 1.0, 1.0, COIL + 0.02), wire("barbed_wire_flat", s, 1.18, 0.13, 0.075)
    for part, x in ((up, -1.6), (flat, -2.9)):
        part.export(models / f"{part.name}.obj", offset=(0.5, 0.0, 0.5))
        for z in (-1, 0, 1):
            place(part, image, Matrix.Translation((x, 0, z)))
    for (part, sheet), x in ((hedgehog(), 0.2), (tooth(), 2.0)):
        part.export(models / f"{part.name}.obj", offset=(0.5, 0.0, 0.5))
        place(part, material(sheet.save(textures / f"{part.name}.png")), Matrix.Translation((x, 0, 0)))
    icon("barbed_wire", ["................", "................", ".....wwwwww.....", "..b.w..ww..w.b..", "...w..w..w..w...", "..w..w.bb.w..w..",
                         "..w.w......w.w..", ".bw.w......w.wb.", "..w.w......w.w..", "..w.w......w.w..", ".bw..w....w..wb.", "...w..w..w..w...",
                         "...bw..dd..wb...", ".....dddddd.....", "................", "................"],
         {"w": "8d9294", "b": "d0d5d6", "d": "5c6163"})
    icon("steel_hedgehog", ["................", "..r..........r..", "..rr........rr..", "...rr..hh..rr...", "....rr.hh.rr....", ".....rrhhrr.....",
                       "......rhhr......", "......ppppd.....", "......ppppd.....", ".....rrhhrr.....", "....rr.hh.rr....", "...rr..hh..rr...",
                       "..rr...hh...rr..", ".dd....dd....dd.", "................", "................"],
         {"r": "6b5a4c", "h": "85705f", "p": "9a8a7b", "d": "453830"})
    icon("dragons_tooth", ["................", "................", "......tttt......", "......aaab......", ".....aaaabb.....", ".....acaabb.....",
                           "....aaaaabbb....", "....aaaaabbb....", "....aaacabbb....", "...aaaaaabbbb...", "...acaaaabbbb...", "..aaaaaaabbbbb..",
                           "..ffffffffgggg..", "..ffffffffgggg..", "................", "................"],
         {"t": "b9b9b2", "a": "9a9a93", "b": "7c7c75", "c": "85857d", "f": "87877f", "g": "6a6a63"})
    if "preview" in sys.argv:
        render("obstacles", [((0.6, 1.9, 4.6), (-0.3, 0.45, 0), 32), ((-1.6, 1.4, 2.8), (-2.1, 0.2, 0), 35), ((2.2, 1.0, 2.8), (1.0, 0.6, 0), 40)])


main()
