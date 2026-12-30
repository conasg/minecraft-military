"""
Builds the attack drone's launch rail. Run from the repository root:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_drone_rail.py [-- preview]

One block with a wedge in it, and a pair of rails at 45 degrees that run on beyond it. The drone's cradle rests
on the line FOOT..., so FOOT follows from the mount in DroneRailBlockEntity: the drone's centreline is
0.36 blocks above the rails (RAILS in build_kamikaze_drone.py). It launches towards -Z.
"""

import json
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bpy  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, material, new_scene, place, render, rgb  # noqa: E402

FOOT = (0.0, 1.19, -0.57)
SLOPE = Matrix.Translation(FOOT) @ Matrix.Rotation(math.radians(45), 4, "X")  # local -Z runs up the rails
TAIL, NOSE = 1.10, -0.95
DECK = 0.20  # the wedge's face is this far below the rails
BASE = 0.09


def sheet() -> Sheet:
    s = Sheet(7401)
    olive, dark, steel = "5d6749", "3b4230", "8d9296"
    side = s.region("side", 0, 0, 48, 32, olive, 0.05).rows((0, 31), 0.65).cols((0, 47), 0.75)
    side.panel(6, 12, 16, 14).dots([(7, 13), (20, 13), (7, 24), (20, 24)], 0.45).louvres(28, 16, 12, 8, "1c1f1d", dark)
    face = s.region("face", 48, 0, 32, 48, olive, 0.05).cols((0, 31), 0.65).rows(range(0, 48, 12), 0.7)
    for y in range(36, 48):  # soot where the booster blows
        face.tint(4, y, 24, 1, 1.0 - 0.05 * (y - 35))
    rail = s.region("rail", 80, 0, 8, 64, steel, 0.04).cols((0,), 1.2).cols((7,), 0.65)
    rail.dots([(3, y) for y in range(4, 64, 10)], 0.5)
    s.region("beam", 88, 0, 8, 64, dark, 0.05).cols((0,), 1.35).rows(range(6, 64, 14), 0.7)
    base = s.region("base", 0, 32, 48, 4, dark, 0.04)
    for x in range(0, 48, 8):
        base.rect(x, 0, 4, 4, "d9a92a").rect(x + 4, 0, 4, 4, "1d1e1f")
    s.region("plate", 0, 48, 40, 40, dark, 0.05).rows((0, 39), 1.3).cols((0, 39), 1.3) \
        .dots([(x, y) for x in (3, 36) for y in (3, 36)], 1.9)
    box = s.region("box", 96, 0, 16, 16, "474c48", 0.04).rows((0, 15), 0.7).cols((0, 15), 0.7)
    box.rect(3, 3, 6, 4, "10201a").rect(4, 4, 3, 1, "58e070").rect(11, 3, 2, 2, "c23b2e").rect(3, 10, 9, 2, "c9a23a")
    return s


def beam(part: Part, start, end, thick: float) -> None:
    a, b = Vector(start), Vector(end)
    along = (b - a).normalized()
    x = Vector((1, 0, 0))
    z = x.cross(along).normalized()
    at = Matrix((x, along, z)).transposed().to_4x4()
    at.translation = a
    t = thick / 2
    part.box((-t, 0, -t), (t, (b - a).length, t), "beam", at=at)


def rail_block(s: Sheet) -> Part:
    m = Part("drone_rail", s)
    m.box((-0.5, 0, -0.5), (0.5, BASE, 0.5), "base", "plate")

    drop = DECK * math.sqrt(2)
    top = FOOT[1] + FOOT[2] - drop  # height of the wedge's face at z = 0
    across = Matrix.Rotation(-math.pi / 2, 4, "Z")  # local Y runs along world X, local X runs down
    m.prism([(-BASE, -0.5), (-(top + 0.5), -0.5), (-BASE, top - BASE)], -0.34, 0.34, "side", at=across)
    m.box((-0.37, -DECK - 0.012, 0.29), (0.37, -DECK + 0.012, 1.33), "face", "face", at=SLOPE)

    for side in (-1, 1):
        def span(a, b):
            return min(side * a, side * b), max(side * a, side * b)
        (x0, x1), (f0, f1) = span(0.14, 0.19), span(0.11, 0.22)
        m.box((x0, -0.075, NOSE), (x1, 0.0, TAIL), "rail", "rail", at=SLOPE)
        m.box((f0, -0.105, NOSE), (f1, -0.075, TAIL), "rail", "rail", at=SLOPE)
        for z in (0.42, 0.74, 1.04):
            m.box((x0, -DECK, z - 0.03), (x1, -0.105, z + 0.03), "beam", at=SLOPE)
        beam(m, (side * 0.165, BASE, -0.46), SLOPE @ Vector((side * 0.165, -0.10, -0.62)), 0.07)
        beam(m, (side * 0.165, 0.70, -0.47), SLOPE @ Vector((side * 0.165, -0.10, -0.30)), 0.05)
        m.box((x0, 0.0, TAIL - 0.05), (x1, 0.05, TAIL), "beam", at=SLOPE)  # stops it sliding back
    for z in (-0.90, -0.62, -0.30, 0.02):
        m.box((-0.14, -0.10, z - 0.025), (0.14, -0.05, z + 0.025), "beam", at=SLOPE)

    m.box((0.34, BASE, -0.36), (0.46, 0.44, -0.08), "box", "box")
    return m


ICON = """
............ll..
...........lSs..
..........lSsd..
.........lSsdd..
........lSsd.d..
.......lSsd..d..
......lSsd..dd..
.....lSsddd.d...
....lSsdOod.d...
...lSsdOoood....
..lSsdOooood....
..ssdOoooood....
...dOooooood....
.gggggggggggggg.
.yykkyykkyykkyy.
.kkyykkyykkyykk.
"""
INK = {"l": "c9cdd0", "S": "8d9296", "s": "666b6f", "d": "2b3024", "O": "76825e", "o": "5d6749", "g": "3b4230",
       "y": "d9a92a", "k": "1d1e1f"}


def save_icon() -> None:
    rows = ICON.split()
    image = bpy.data.images.new("drone_rail_icon", 16, 16, alpha=True)
    image.colorspace_settings.name = "sRGB"
    image.pixels.foreach_set([c for row in reversed(rows) for ink in row
                              for c in ((*rgb(INK[ink]), 1.0) if ink in INK else (0.0, 0.0, 0.0, 0.0))])
    image.filepath_raw = str(ASSETS / "textures" / "item" / "drone_rail.png")
    image.file_format = "PNG"
    image.save()


def write_json(kind: str, name: str, content: dict) -> None:
    (ASSETS / kind / f"{name}.json").write_text(json.dumps(content, indent=2) + "\n", encoding="utf-8")


def main() -> None:
    new_scene()
    s = sheet()
    part = rail_block(s)
    skin = "modern_warfare:block/drone_rail"
    part.export(ASSETS / "models" / "block" / "drone_rail.obj", (0.5, 0.0, 0.5))
    write_json("models/block", "drone_rail", {
        "parent": "minecraft:block/block", "textures": {"particle": skin, "all": skin}, "elements": []})
    write_json("models/item", "drone_rail", {
        "parent": "minecraft:item/generated", "textures": {"layer0": "modern_warfare:item/drone_rail"}})
    save_icon()
    variants = {}
    for turn, facing in enumerate(("north", "east", "south", "west")):
        variants[f"facing={facing}"] = {"model": skin, **({"y": turn * 90} if turn else {})}
    write_json("blockstates", "drone_rail", {"variants": variants})
    image = material(s.save(ASSETS / "textures" / "block" / "drone_rail.png"))
    place(part, image)
    if "preview" in sys.argv:
        render("drone_rail", [((2.6, 1.9, 1.6), (0, 0.8, -0.3), 42), ((-2.4, 1.2, -2.4), (0, 0.8, -0.4), 42)])


main()
