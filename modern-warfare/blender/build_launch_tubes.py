"""
Builds the launch tubes (cruise, ballistic, SAM, ABM and rocket artillery), the nose of the round that
shows in each loaded tube, and the silo hatch. Run from the repository root:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_launch_tubes.py [-- preview]

A tube is one block: an armoured box with open bores in its deck, and corner posts that a hatch rests on.
Each round is a mesh of its own, so the block state can add one to the tube.
"""

import json
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, material, new_scene, place, render  # noqa: E402

DECK = 0.75
RIM = 0.80
BORE_FLOOR = 0.14
NOSE_TOP = 0.985  # just under a hatch
BODY = 0.45
CENTRE = (0.5, 0.0, 0.5)
QUAD = [(-0.2, -0.2), (0.2, -0.2), (-0.2, 0.2), (0.2, 0.2)]
RACK = [(-0.285 + 0.19 * i, -0.24 + 0.24 * j) for j in range(3) for i in range(4)]


# --- Paint ---------------------------------------------------------------------------------

def tube_sheet(seed: int, body: str, dark: str, rim: str, lamps: int, hazard: bool = False) -> Sheet:
    s = Sheet(seed)
    side = s.region("side", 0, 0, 40, 32, body, 0.05).rows((0, 31), 0.6).cols((0, 39), 0.75)
    side.panel(4, 12, 14, 15).panel(22, 12, 14, 15).rows((9,), 0.7)
    side.louvres(24, 18, 10, 6, "1c1f1d", dark).dots([(5, 13), (16, 13), (5, 25), (16, 25)], 0.45)
    side.rect(4, 3, 9, 2, "c9a23a")
    for i in range(lamps):
        side.rect(35 - 3 * i, 3, 2, 3, "1a1d1b")
    s.region("deck", 40, 0, 32, 32, body, 0.05).rows((0, 31), 0.65).cols((0, 31), 0.65) \
        .dots([(x, y) for x in (4, 27) for y in (4, 27)], 0.45)
    ring = s.region("rim", 72, 0, 48, 8, rim, 0.04).rows((7,), 0.7)
    if hazard:
        for x in range(0, 48, 6):
            ring.rect(x, 0, 3, 6, "d9a92a").rect(x + 3, 0, 3, 6, "1d1e1f")
    bore = s.region("bore", 72, 8, 48, 24, "2c2f31", 0.08).cols(range(0, 48, 12), 1.6)
    for y in range(24):  # darker the deeper you look
        bore.tint(0, y, 48, 1, max(0.12, 1.0 - y / 16))
    s.region("floor", 72, 32, 16, 16, "060707")
    s.region("post", 0, 32, 8, 32, dark, 0.05).rows((0, 31), 1.35).dots([(3, 5), (3, 26)], 1.8)
    s.region("base", 8, 32, 40, 8, dark, 0.05).rows((0,), 1.35).dots([(x, 4) for x in range(3, 40, 6)], 0.5)
    s.region("under", 8, 40, 16, 16, "202321")
    s.region("lamp", 24, 40, 4, 4, "58e070").rect(1, 1, 2, 2, "b8ffc4")
    return s


def nose_paint(s: Sheet, name: str, colour: str, tip: str, band: str | None = None) -> None:
    """The three regions every nose uses, stacked in the lower half of the sheet."""
    row = 64 + 20 * sum(1 for r in s.regions if r.endswith("_skin"))
    skin = s.region(f"{name}_skin", 0, row, 48, 20, colour, 0.02).rows((10,), 0.75).cols((0, 24), 0.85)
    if band:
        skin.rect(0, 13, 48, 3, band)
    s.region(f"{name}_tip", 48, row, 16, 8, tip).rows((7,), 0.75)


# --- Tubes ---------------------------------------------------------------------------------

def deck_with_bores(part: Part, cells, radius: float, half, sides: int) -> None:
    """The deck, cut into one rectangle per cell with a round hole in each."""
    hx, hz = half
    for cx, cz in cells:
        # each cell's rectangle reaches halfway to its neighbours, and to the edge on the outside
        x0, x1 = reach(cx, sorted({c[0] for c in cells}), hx)
        z0, z1 = reach(cz, sorted({c[1] for c in cells}), hz)

        def edge(angle):
            dx, dz = math.sin(angle), math.cos(angle)
            tx = (x1 - cx if dx > 0 else x0 - cx) / dx if abs(dx) > 1e-9 else math.inf
            tz = (z1 - cz if dz > 0 else z0 - cz) / dz if abs(dz) > 1e-9 else math.inf
            t = min(tx, tz)
            return cx + dx * t, cz + dz * t

        corners = [math.atan2(x - cx, z - cz) % math.tau for x in (x0, x1) for z in (z0, z1)]
        turns = [i / sides * math.tau for i in range(sides + 1)]
        for a, b in zip(turns, turns[1:]):
            outer = [edge(a)] + [edge(c) for c in sorted(corners) if a + 1e-6 < c < b - 1e-6] + [edge(b)]
            inner = [(cx + radius * math.sin(t), cz + radius * math.cos(t)) for t in (b, a)]
            points = [(x, DECK, z) for x, z in outer + inner]
            part.face(points, [(p[0] + 0.5, p[2] + 0.5) for p in points], "deck", Matrix.Identity(4))


def reach(at: float, line: list[float], half: float) -> tuple[float, float]:
    i = line.index(at)
    return (-half if i == 0 else (line[i - 1] + at) / 2,
            half if i == len(line) - 1 else (line[i + 1] + at) / 2)


def tube(name: str, sheet: Sheet, cells, radius: float, sides: int) -> Part:
    m = Part(name, sheet)
    m.box((-0.5, 0.0, -0.5), (0.5, 0.16, 0.5), "base", "under")
    before = len(m.faces)
    m.box((-BODY, 0.16, -BODY), (BODY, DECK, BODY), "side")
    del m.faces[before + 4:]  # the deck has holes in it, so no plain lid
    deck_with_bores(m, cells, radius + 0.03, (BODY, BODY), sides)
    for cx, cz in cells:
        at = Matrix.Translation((cx, 0, cz))
        m.lathe([("rim", [(radius + 0.03, DECK), (radius + 0.03, RIM), (radius, RIM)]),
                 ("bore", [(radius, BORE_FLOOR), (radius, RIM)][::-1])], at, sides=sides, turn=0.0)
        m.disc("floor", radius, BORE_FLOOR, at, sides=sides, turn=0.0)
    for x in (-1, 1):
        for z in (-1, 1):
            m.box((min(x * 0.5, x * 0.40), 0.16, min(z * 0.5, z * 0.40)),
                  (max(x * 0.5, x * 0.40), 1.0, max(z * 0.5, z * 0.40)), "post", "under")
    return m


def lamp(part: Part, slot: int) -> None:
    """The light on every side of the tube that says round ``slot`` is loaded."""
    u, v, size = (36 - 3 * slot) / 40, 4.5 / 32, 0.030
    x, y = -BODY + 2 * BODY * u, DECK - (DECK - 0.16) * v
    z = BODY + 0.006
    for turn in range(4):
        part.face([(x - size, y - size, z), (x + size, y - size, z), (x + size, y + size, z), (x - size, y + size, z)],
                  [(0, 1), (1, 1), (1, 0), (0, 0)], "lamp", Matrix.Rotation(turn * math.pi / 2, 4, "Y"))


def nose(name: str, sheet: Sheet, skin: str, cell, slot: int | None, radius: float, length: float, power: float,
         sides: int, squash: float = 1.0) -> Part:
    """The top of a round, from inside the bore to its tip."""
    m = Part(name, sheet)
    base, start = BORE_FLOOR + 0.12, NOSE_TOP - length
    curve = [(radius * (1 - (i / 6)) ** power if i < 6 else 0.0, start + length * i / 6) for i in range(7)]
    at = Matrix.Translation((cell[0], 0, cell[1])) @ Matrix.Diagonal((1.0, 1.0, squash, 1.0))
    m.lathe([(f"{skin}_skin", [(radius, base), *curve[:5]]), (f"{skin}_tip", curve[4:])], at, sides=sides)
    if slot is not None:
        lamp(m, slot)
    return m


# --- Hatch ---------------------------------------------------------------------------------

def hatch_sheet() -> Sheet:
    s = Sheet(7301)
    steel, dark = "737a7f", "3c4246"
    top = s.region("lid", 0, 0, 48, 48, steel, 0.04).panel(6, 6, 36, 36, 0.95, 0.65)
    for i in range(48):  # hazard border, slanted
        for j in list(range(0, 4)) + list(range(44, 48)):
            for x, y in ((i, j), (j, i)):
                top.rect(x, y, 1, 1, "d9a92a" if (x + y) % 8 < 4 else "1d1e1f")
    top.rows((24,), 0.8).cols((24,), 0.8).dots([(x, y) for x in (9, 38) for y in (9, 24, 38)], 0.45)
    top.rect(20, 34, 8, 4, dark).rect(21, 35, 6, 1, "a8b0b4")
    s.region("lid_side", 48, 0, 48, 6, steel, 0.04).rows((5,), 0.6)
    under = s.region("lid_under", 48, 8, 48, 48, "4a4f4c", 0.06).panel(4, 4, 40, 40, 0.85, 0.6)
    for k in (14, 24, 34):
        under.rows((k,), 0.65).cols((k,), 0.65)
    under.radial([(0.42, "2b2c2b"), (0.30, "35322e")])
    s.region("frame", 0, 48, 48, 6, dark, 0.05).rows((0,), 1.35).dots([(x, 3) for x in range(4, 48, 8)], 1.7)
    s.region("frame_top", 0, 56, 48, 8, "565d62", 0.05).dots([(x, 4) for x in range(4, 48, 10)], 0.5)
    s.region("hinge", 0, 64, 24, 8, "9aa2a6", 0.03).cols(range(0, 24, 6), 0.65)
    return s


HINGE_Y, HINGE_Z = 0.13, 0.43
THICK = 0.1875


def hatch_frame(sheet: Sheet, name: str = "silo_hatch") -> Part:
    m = Part(name, sheet)
    inner = 0.42
    m.box((-0.5, 0, -0.5), (0.5, THICK - 0.02, -inner), "frame", "frame_top")
    m.box((-0.5, 0, inner), (0.5, THICK - 0.06, 0.5), "frame", "frame_top")
    for x in (-1, 1):
        m.box((min(x * 0.5, x * inner), 0, -inner), (max(x * 0.5, x * inner), THICK - 0.02, inner), "frame", "frame_top")
    for x in (-0.25, 0.25):
        m.box((x - 0.09, HINGE_Y - 0.05, HINGE_Z), (x + 0.09, THICK, 0.5), "hinge")
    return m


def hatch_lid(sheet: Sheet) -> Part:
    """Modelled about its hinge line, lying shut towards -Z."""
    m = Part("silo_hatch_lid", sheet)
    lo, hi, back = 0.05 - HINGE_Y, THICK - HINGE_Y, -0.84
    m.box((-0.41, lo, back), (0.41, hi, -0.02), "lid_side", "lid")
    m.faces.pop()  # the underside looks different
    m.face([(-0.41, lo, back), (0.41, lo, back), (0.41, lo, -0.02), (-0.41, lo, -0.02)],
           [(0, 0), (1, 0), (1, 1), (0, 1)], "lid_under", Matrix.Identity(4))
    return m


# --- Export --------------------------------------------------------------------------------

def write_json(kind: str, name: str, content: dict) -> None:
    path = ASSETS / kind / f"{name}.json"
    path.write_text(json.dumps(content, indent=2) + "\n", encoding="utf-8")


def block_model(part: Part, texture: str, lift: float = 0.0) -> None:
    part.export(ASSETS / "models" / "block" / f"{part.name}.obj", (0.5, lift, 0.5))
    skin = f"modern_warfare:block/{texture}"
    write_json("models/block", part.name, {
        "parent": "minecraft:block/block", "textures": {"particle": skin, "all": skin}, "elements": []})


def part_of(name: str, **when: str) -> dict:
    entry: dict = {"apply": {"model": f"modern_warfare:block/{name}"}}
    return {"when": when, **entry} if when else entry


def main() -> None:
    new_scene()
    textures = ASSETS / "textures" / "block"
    row = 0

    def show(parts, sheet, texture):
        nonlocal row
        image = material(sheet.save(textures / f"{texture}.png"))
        for loaded in (False, True):
            for p in parts if loaded else parts[:1]:
                place(p, image, Matrix.Translation((row * 1.5 - 3.0, 0, -0.8 if loaded else 0.8)))
        row += 1

    s = tube_sheet(7101, "5d6749", "3b4230", "8d9296", 1)
    nose_paint(s, "cruise", "8b939a", "3a3f45")
    nose_paint(s, "drone", "c4c6bf", "2e3134", "4a4d4c")
    base = tube("launcher", s, [(0, 0)], 0.30, 16)
    cruise = nose("launcher_cruise", s, "cruise", (0, 0), 0, 0.25, 0.42, 0.72, 8, 0.8)
    drone = nose("launcher_drone", s, "drone", (0, 0), 0, 0.22, 0.30, 0.5, 14)
    for p in (base, cruise, drone):
        block_model(p, "launcher")
    write_json("blockstates", "launcher", {"multipart": [
        part_of("launcher"), part_of("launcher_cruise", round="cruise"), part_of("launcher_drone", round="drone")]})
    show([base, cruise], s, "launcher")

    s = tube_sheet(7102, "474c48", "2a2e2c", "8d9296", 1, hazard=True)
    nose_paint(s, "round", "57534d", "8c857a", "8c2f29")
    base = tube("ballistic_launcher", s, [(0, 0)], 0.34, 16)
    loaded = nose("ballistic_launcher_round", s, "round", (0, 0), 0, 0.28, 0.55, 0.78, 16)
    for p in (base, loaded):
        block_model(p, "ballistic_launcher")
    write_json("blockstates", "ballistic_launcher", {"multipart": [
        part_of("ballistic_launcher"), part_of("ballistic_launcher_round", loaded="true")]})
    show([base, loaded], s, "ballistic_launcher")

    many = [("battery", 7103, ("5d6749", "3b4230", "8d9296"), ("d6d5c4", "5a5c5a", "b99a34"), QUAD, 0.135, 12, 0.10, 0.36, 0.62),
            ("abm_battery", 7104, ("344261", "1f2940", "7d8fc4"), ("dfe2e4", "33383f", "2b3a55"), QUAD, 0.145, 12, 0.115, 0.44, 0.72),
            ("mlrs", 7105, ("5a5744", "35331f", "7a7868"), ("8f8a70", "b9bbb6", "b99a34"), RACK, 0.075, 8, 0.055, 0.28, 0.70)]
    for name, seed, metal, paint, cells, bore, sides, radius, length, power in many:
        s = tube_sheet(seed, *metal, 4)
        nose_paint(s, "round", *paint)
        parts = [tube(name, s, cells, bore, sides)]
        for i, cell in enumerate(cells):
            slot = i if len(cells) == 4 else (i // 3 if i % 3 == 0 else None)
            parts.append(nose(f"{name}_round_{i + 1}", s, "round", cell, slot, radius, length, power, sides))
        for p in parts:
            block_model(p, name)
        states = [part_of(name)]
        for i in range(1, len(cells) + 1):
            states.append(part_of(f"{name}_round_{i}", rounds="|".join(str(n) for n in range(i, len(cells) + 1))))
        write_json("blockstates", name, {"multipart": states})
        show(parts, s, name)

    s = hatch_sheet()
    frame_part, lid = hatch_frame(s), hatch_lid(s)
    shut = hatch_frame(s, "silo_hatch_item")
    hinge = Matrix.Translation((0, HINGE_Y, HINGE_Z))
    shut.faces += [([hinge @ p for p in pts], uvs) for pts, uvs in lid.faces]
    block_model(frame_part, "silo_hatch")
    block_model(shut, "silo_hatch", 0.4)
    raised = hatch_frame(s, "silo_hatch_top")
    block_model(raised, "silo_hatch", 1.0 - THICK)
    lid.export(ASSETS / "models" / "entity" / "silo_hatch_lid.obj")
    variants = {}
    for half, model in (("bottom", "silo_hatch"), ("top", "silo_hatch_top")):
        for turn, facing in enumerate(("north", "east", "south", "west")):
            entry: dict = {"model": f"modern_warfare:block/{model}"}
            if turn:
                entry["y"] = turn * 90
            variants[f"facing={facing},half={half}"] = entry
    write_json("blockstates", "silo_hatch", {"variants": variants})
    image = material(s.save(textures / "silo_hatch.png"))
    for x, angle in ((-1.5, 0.0), (0.0, 100.0)):
        at = Matrix.Translation((x, 1.0, -0.8))
        place(frame_part, image, at)
        place(lid, image, at @ hinge @ Matrix.Rotation(math.radians(angle), 4, "X"))

    if "preview" in sys.argv:
        render("launch_tubes", [
            ((-1.6, 3.4, 3.6), (0.0, 0.5, 0.0), 32),
            ((1.6, 2.2, -4.6), (0.4, 0.7, -0.4), 34),
            ((-3.0, 2.5, 0.6), (-3.0, 0.7, -0.8), 40),
        ])


main()
