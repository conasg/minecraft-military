"""
Builds what can be put on guns at the weapon bench: a red dot, two scopes, a thermal camera, a suppressor, stocks, grips, a bipod, and
the iron sights that each gun has under them. Magazines come from the script of their gun. Then it draws the pictures of the guns: one of each setup for the inventory, with the files that choose
between them, and for the bench layers that the game lays over each other.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \\
        --python modern-warfare/blender/build_gun_attachments.py [-- preview]

A sight stands on a rail whose top is at y 0, with its place on the rail at z 0. The thermal camera begins at z 0 and reaches forward.
The suppressor begins at z 0 too, with the barrel along its middle, and so does a stock, which reaches back. Grips for the trigger hand have
the same origin as the guns. A foregrip hangs below y 0, and a bipod turns on a pin at the origin, with its legs folded back. The numbers in capitals must match GunFittings in the game's core.
"""

import json
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
from mathutils import Matrix  # noqa: E402

import build_machine_gun  # noqa: E402
import build_marksman_rifle  # noqa: E402
import build_rifle  # noqa: E402
from build_rifle import along, barrel, iron_sights, picture, red_dot, slab  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import icon, write_png  # noqa: E402

BORE = build_rifle.BORE
DOT_HIGH = 0.0395        # the middle of the red dot above the rail
SCOPE_HIGH = 0.0465      # the same for everything one looks through lengthwise
LONG_BACK, LONG_FRONT = 0.085, -0.201
SHORT_BACK, SHORT_FRONT = 0.052, -0.078
GAP = 0.009              # between a scope and the camera before it
SUPPRESSOR = 0.170       # how much longer it makes a gun
# For each gun: the height of its rail and where a sight sits on it, and where its barrel ends
RAIL = {"assault_rifle": (0.0805, -0.035), "marksman_rifle": (0.0815, -0.035), "light_machine_gun": (0.1045, -0.085)}
MUZZLE = {"assault_rifle": build_rifle.MUZZLE, "marksman_rifle": build_marksman_rifle.MUZZLE, "light_machine_gun": build_machine_gun.MUZZLE}
STOCK = {"assault_rifle": 0.075, "marksman_rifle": 0.080, "light_machine_gun": 0.105}
LOWER_RAIL = {"assault_rifle": (0.0165, -0.300), "marksman_rifle": (0.0205, -0.330), "light_machine_gun": (-0.0060, -0.305)}
BIPOD = {"assault_rifle": (0.0125, -0.385), "marksman_rifle": (0.0165, -0.495), "light_machine_gun": (0.0220, -0.425)}
SIDE_RAIL = {"assault_rifle": (-0.0290, 0.0460, -0.345), "marksman_rifle": (-0.0245, 0.0455, -0.400), "light_machine_gun": (-0.0250, 0.0300, -0.320)}
# Its iron sights: where the ring and the post stand, and the height of the line of sight. The machine gun's post is part of the gun,
# as the ring moves with the cover and the post does not
IRON = {"assault_rifle": (0.044, -0.386, 0.1150), "marksman_rifle": (0.030, -0.480, 0.1160), "light_machine_gun": (-0.030, None, build_machine_gun.IRON_LINE)}
FIRST = {"assault_rifle": "red_dot", "marksman_rifle": "long_scope", "light_machine_gun": "red_dot"}


def paint() -> Sheet:
    s = Sheet(5150)
    s.region("optic", 0, 0, 32, 16, "26292b", 0.035).rows((0, 15), 1.4).rows((6, 7), 0.7)
    s.region("knob", 32, 0, 16, 16, "2f3335", 0.04).radial([(1.0, "3a3e41"), (0.7, "2a2d2f"), (0.2, "15171a")])
    s.region("dark", 48, 0, 16, 16, "0d0e0f", 0.03)
    s.region("steel", 64, 0, 16, 32, "53585c", 0.05).cols((3, 11), 1.2)
    s.region("scope", 0, 16, 64, 28, "2b2d2e", 0.03).rows((0, 27), 0.7).cols((14, 15, 48, 49), 1.35).cols((16, 47), 0.6)
    s.region("glass", 80, 0, 16, 16, "27405a", 0.02).radial([(1.0, "16202b"), (0.8, "2f5478"), (0.45, "4a7fa8"), (0.2, "8fc0da")])
    s.region("germanium", 96, 0, 16, 16, "3a2a24", 0.02).radial([(1.0, "17110f"), (0.85, "4a3029"), (0.5, "7a4a3a"), (0.2, "b07a5e")])
    s.region("can", 0, 48, 64, 32, "303335", 0.035).cols((6, 7), 0.55).cols((56, 57), 1.35).rows((0, 16), 1.15)
    s.region("green", 64, 48, 32, 24, "4d5140", 0.04).rows((0,), 1.3).rows((23,), 0.65)
    s.region("polymer", 0, 84, 40, 28, build_rifle.POLYMER, 0.045).rows((0,), 1.3).rows((27,), 0.65)
    s.region("rubber", 40, 84, 32, 32, "1d1f21", 0.05).rows(range(5, 30, 4), 1.9).rows(range(6, 30, 4), 0.5)
    s.region("frame", 72, 84, 40, 24, "3b3f42", 0.035).rows((0,), 1.35).rows((23,), 0.6)
    s.region("butt", 96, 48, 24, 24, "1a1c1e", 0.05).rows(range(2, 24, 3), 0.6)
    s.region("lamp", 112, 0, 16, 16, "dfe9ee", 0.02).radial([(1.0, "4c5256"), (0.86, "aebbc2"), (0.55, "e6eff3"), (0.25, "ffffff")])
    s.region("red", 112, 16, 16, 16, "8a1610", 0.03).radial([(1.0, "1a0c0b"), (0.7, "6a130d"), (0.4, "d8281a")])
    return s


def dot(s: Sheet) -> Part:
    p = Part("gun_red_dot", s)
    red_dot(p, DOT_HIGH, 0, 0)
    return p


def mounts(p: Part, *places: float) -> None:
    for z in places:
        along(p, -0.0125, 0, 0.0125, 0.0115, z + 0.010, z - 0.010, "optic")
        along(p, -0.0175, 0.0115, 0.0175, SCOPE_HIGH + 0.0175, z + 0.007, z - 0.007, "optic", "optic", chamfer=0.007)


def knobs(p: Part, z: float, out: float) -> None:
    for axis in ("y", "x"):
        knob = Matrix.Translation((0, SCOPE_HIGH, z)) @ frame(axis=axis)
        p.lathe([("knob", [(0.0100, out - 0.018), (0.0100, out)])], knob, 10)
        p.disc("knob", 0.0100, out, knob, 10)


def lenses(p: Part, back: float, front: float, eye: float, wide: float) -> None:
    line = Matrix.Translation((0, SCOPE_HIGH, 0)) @ frame(axis="-z")
    p.disc("glass", wide - 0.001, -front - 0.010, line, 14)
    p.lathe([("dark", [(wide, -front), (wide - 0.001, -front - 0.010)])], line, 14)
    behind = Matrix.Translation((0, SCOPE_HIGH, 0)) @ frame(axis="z")
    p.disc("glass", eye - 0.0025, back - 0.004, behind, 14)
    p.lathe([("dark", [(eye, back), (eye - 0.0025, back - 0.004)])], behind, 14)


def long_scope(s: Sheet) -> Part:
    """Eyepiece, tube with its two knobs, and the wide end in front."""
    p = Part("gun_long_scope", s)
    b = LONG_BACK
    p.lathe([("scope", [(0.0200, -b), (0.0215, -b + 0.006), (0.0215, -b + 0.050), (0.0150, -b + 0.072), (0.0150, -b + 0.178), (0.0265, -b + 0.218), (0.0265, -b + 0.282),
                        (0.0245, -LONG_FRONT)])], Matrix.Translation((0, SCOPE_HIGH, 0)) @ frame(axis="-z"), 14)
    lenses(p, LONG_BACK, LONG_FRONT, 0.0200, 0.0245)
    knobs(p, b - 0.124, 0.030)
    mounts(p, b - 0.085, b - 0.162)
    return p


def short_scope(s: Sheet) -> Part:
    """A stubby prism scope: one housing with a wide front."""
    p = Part("gun_scope", s)
    b = SHORT_BACK
    p.lathe([("scope", [(0.0185, -b), (0.0195, -b + 0.005), (0.0195, -b + 0.030), (0.0165, -b + 0.038), (0.0165, -b + 0.062), (0.0225, -b + 0.086), (0.0225, -SHORT_FRONT)])],
            Matrix.Translation((0, SCOPE_HIGH, 0)) @ frame(axis="-z"), 14)
    along(p, -0.0165, 0.0, 0.0165, 0.0100, 0.026, -0.044, "optic")
    along(p, -0.0120, 0.0100, 0.0120, SCOPE_HIGH - 0.010, 0.020, -0.040, "green")
    along(p, -0.0200, SCOPE_HIGH - 0.014, 0.0200, SCOPE_HIGH + 0.0195, 0.016, -0.014, "green", "optic", chamfer=0.006)
    lenses(p, SHORT_BACK, SHORT_FRONT, 0.0185, 0.0225)
    knobs(p, 0.001, 0.0265)
    return p


def thermal(s: Sheet) -> Part:
    """A thermal camera that clips onto the rail in front of a scope, which looks at the little screen in its back."""
    p = Part("gun_thermal_optics", s)
    along(p, -0.0150, -0.0025, 0.0150, 0.0145, -0.032, -0.126, "steel", "steel", chamfer=0.003)
    along(p, -0.0310, 0.0125, 0.0310, 0.0805, -0.016, -0.139, "optic", "optic", chamfer=0.009)
    line = Matrix.Translation((0, SCOPE_HIGH, 0)) @ frame(axis="-z")
    p.lathe([("knob", [(0.0270, 0.138), (0.0285, 0.142), (0.0285, 0.160), (0.0250, 0.160)]), ("dark", [(0.0250, 0.160), (0.0240, 0.148)])], line, 14)
    p.disc("germanium", 0.0240, 0.148, line, 14)
    back = Matrix.Translation((0, SCOPE_HIGH, 0)) @ frame(axis="z")
    p.lathe([("dark", [(0.0250, -0.017), (0.0250, 0.0), (0.0225, 0.0), (0.0225, -0.012)])], back, 14)
    p.disc("glass", 0.0225, -0.012, back, 14)
    # Its battery on the right, and three buttons on top
    p.box((0.0300, 0.0225, -0.110), (0.0400, 0.0505, -0.044), "steel")
    for z in (-0.054, -0.072, -0.090):
        p.box((-0.0050, 0.0795, z - 0.005), (0.0050, 0.0835, z + 0.005), "knob")
    return p


def suppressor(s: Sheet) -> Part:
    """It goes over the flash hider, so it begins a little behind the end of the barrel."""
    p = Part("gun_suppressor", s)
    line = Matrix.Identity(4) @ frame(axis="-z")
    p.lathe([("steel", [(0.0120, -0.045), (0.0170, -0.040), (0.0170, -0.022), (0.0205, -0.018)]),
             ("can", [(0.0205, -0.018), (0.0205, SUPPRESSOR - 0.004), (0.0180, SUPPRESSOR)])], line, 12)
    p.disc("dark", 0.0120, 0.045, frame(axis="z"), 12)
    p.disc("steel", 0.0180, SUPPRESSOR, line, 12)
    p.disc("dark", 0.0055, SUPPRESSOR + 0.0006, line, 8)
    return p


def light_stock(s: Sheet) -> Part:
    """The tube, a bar and a strut, and a thin plate for the shoulder."""
    p = Part("gun_light_stock", s)
    barrel(p, "steel", 0.0135, 0.180, 0.0, 10)
    slab(p, [(0.110, 0.066), (0.214, 0.066), (0.214, 0.048), (0.110, 0.030)], 0.0150, "frame")
    slab(p, [(0.106, 0.031), (0.132, 0.031), (0.214, -0.032), (0.214, -0.054)], 0.0085, "frame")
    slab(p, [(0.206, 0.066), (0.220, 0.066), (0.220, -0.058), (0.206, -0.052)], 0.0110, "frame")
    slab(p, [(0.220, 0.070), (0.229, 0.067), (0.229, -0.059), (0.220, -0.062)], 0.0165, "butt")
    return p


def heavy_stock(s: Sheet) -> Part:
    """Solid, with a raised rest for the cheek."""
    p = Part("gun_heavy_stock", s)
    barrel(p, "steel", 0.0160, 0.060, 0.0, 10)
    slab(p, [(0.032, 0.070), (0.242, 0.074), (0.242, -0.070), (0.222, -0.076), (0.168, -0.046), (0.126, 0.000), (0.032, 0.014)], 0.0215, "polymer")
    slab(p, [(0.060, 0.071), (0.072, 0.087), (0.186, 0.087), (0.198, 0.073)], 0.0170, "rubber")
    slab(p, [(0.242, 0.080), (0.260, 0.075), (0.260, -0.073), (0.242, -0.078)], 0.0225, "butt")
    return p


def rubber_grip(s: Sheet) -> Part:
    """As thick as a hand likes it, with a wide foot."""
    p = Part("gun_rubber_grip", s)
    slab(p, [(0.000, -0.003), (0.050, -0.003), (0.082, -0.094), (0.039, -0.104), (0.020, -0.060)], 0.0178, "rubber")
    slab(p, [(0.036, -0.101), (0.085, -0.089), (0.089, -0.098), (0.038, -0.112)], 0.0195, "polymer")
    return p


def slim_grip(s: Sheet) -> Part:
    p = Part("gun_slim_grip", s)
    slab(p, [(0.004, -0.003), (0.034, -0.003), (0.062, -0.094), (0.036, -0.103), (0.020, -0.058)], 0.0105, "frame")
    return p


def foregrip(s: Sheet) -> Part:
    """A stubby upright grip."""
    p = Part("gun_foregrip", s)
    down = frame(axis="-y")
    p.lathe([("polymer", [(0.0125, 0.0), (0.0150, 0.012), (0.0135, 0.050), (0.0160, 0.066)])], down, 8)
    p.disc("dark", 0.0160, 0.066, down, 8)
    return p


def bipod(s: Sheet) -> Part:
    p = Part("gun_bipod", s)
    p.box((-0.022, -0.012, -0.010), (0.022, 0.004, 0.010), "steel")
    for side in (-1, 1):
        a, b = sorted((side * 0.0300, side * 0.0200))
        p.box((a, -0.013, 0), (b, -0.003, 0.205), "steel")
        a, b = sorted((side * 0.0340, side * 0.0160))
        p.box((a, -0.017, 0.200), (b, 0.002, 0.216), "polymer")
    return p


def torch(s: Sheet) -> Part:
    """On the left of a gun, which is at x 0. It reaches forward from z 0."""
    p = Part("gun_torch", s)
    p.box((-0.0080, -0.0080, -0.052), (0.0010, 0.0080, -0.022), "optic")
    line = Matrix.Translation((-0.0190, 0, 0)) @ frame(axis="-z")
    p.lathe([("scope", [(0.0100, 0.0), (0.0118, 0.004), (0.0118, 0.058), (0.0165, 0.070), (0.0165, 0.090), (0.0145, 0.090)]), ("dark", [(0.0145, 0.090), (0.0138, 0.085)])], line, 10)
    p.disc("lamp", 0.0138, 0.085, line, 10)
    p.disc("knob", 0.0100, 0.0, Matrix.Translation((-0.0190, 0, 0)) @ frame(axis="z"), 10)
    return p


def laser(s: Sheet) -> Part:
    """A small box with its window in front and a button on top."""
    p = Part("gun_laser", s)
    along(p, -0.0250, -0.0130, 0.0010, 0.0130, 0.0, -0.072, "optic", "optic", chamfer=0.003)
    line = Matrix.Translation((-0.0130, 0.0010, 0)) @ frame(axis="-z")
    p.lathe([("steel", [(0.0070, 0.072), (0.0070, 0.077), (0.0050, 0.077)])], line, 10)
    p.disc("red", 0.0050, 0.077, line, 10)
    p.box((-0.0170, 0.0125, -0.030), (-0.0070, 0.0155, -0.016), "red")
    return p


def moved(p: Part, y: float, z: float, x: float = 0.0) -> Part:
    out = Part(p.name, p.sheet)
    by = Matrix.Translation((x, y, z))
    out.faces = [([by @ v for v in face], uvs) for face, uvs in p.faces]
    return out


def drawn(parts, turn: Matrix, wide: int, high: int, scale: float, left: float, top: float, fine: int = 6):
    """What is seen of some parts from one side: the colour of each fine dot, and which part it belongs to."""
    w, h = wide * fine, high * fine
    depth = np.full((h, w), -1e9)
    colour = np.zeros((h, w, 3))
    owner = np.full((h, w), -1)
    for n, p in enumerate(parts):
        px = p.sheet.px
        for face, uvs in p.faces:
            v = [turn @ q for q in face]
            pts = [((q.x - left) * scale * fine, (top - q.y) * scale * fine, q.z) for q in v]
            shade = 0.85 + 0.75 * max(0.0, ((v[1] - v[0]).cross(v[2] - v[0])).normalized().y)
            x0, x1 = max(0, int(min(q[0] for q in pts))), min(w, int(max(q[0] for q in pts)) + 2)
            y0, y1 = max(0, int(min(q[1] for q in pts))), min(h, int(max(q[1] for q in pts)) + 2)
            if x0 >= x1 or y0 >= y1:
                continue
            yy, xx = np.mgrid[y0:y1, x0:x1] + 0.5
            here = np.s_[y0:y1, x0:x1]
            for k in range(1, len(pts) - 1):
                (ax, ay, az), (bx, by, bz), (cx, cy, cz) = pts[0], pts[k], pts[k + 1]
                area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay)
                if abs(area) < 1e-9:
                    continue
                w1 = ((xx - ax) * (cy - ay) - (cx - ax) * (yy - ay)) / area
                w2 = ((bx - ax) * (yy - ay) - (xx - ax) * (by - ay)) / area
                z = az + w1 * (bz - az) + w2 * (cz - az)
                on = (w1 >= 0) & (w2 >= 0) & (w1 + w2 <= 1) & (z > depth[here])
                if not on.any():
                    continue
                u = uvs[0][0] + w1[on] * (uvs[k][0] - uvs[0][0]) + w2[on] * (uvs[k + 1][0] - uvs[0][0])
                t = uvs[0][1] + w1[on] * (uvs[k][1] - uvs[0][1]) + w2[on] * (uvs[k + 1][1] - uvs[0][1])
                size = p.sheet.size
                col, row = np.clip((u * size).astype(int), 0, size - 1), np.clip(((1 - t) * size).astype(int), 0, size - 1)
                depth[here][on] = z[on]
                colour[here][on] = px[row, col] * shade
                owner[here][on] = n
    return colour, owner


def write(path: Path, colour, there, wide: int, high: int, bright: float, fine: int = 6, least: float = 0.30) -> None:
    """Each dot takes what most of it covers, so that the outline stays crisp."""
    pixels = []
    for r in reversed(range(high)):
        for c in range(wide):
            cell = np.s_[r * fine:(r + 1) * fine, c * fine:(c + 1) * fine]
            if there[cell].mean() > least:
                pixels += [*np.clip(colour[cell][there[cell]].mean(0) * bright + 0.03, 0, 1).tolist(), 1.0]
            else:
                pixels += [0.0] * 4
    write_png(path, wide, high, pixels)


def layers(kind: str, gun: list, back: float, extras: dict) -> None:
    """For the bench: the bare gun, and each thing that may be on it as it shows in front of or behind the gun."""
    left = -back - BENCH_LEFT / BENCH_SCALE
    assert SUPPRESSOR - MUZZLE[kind] < left + BENCH_WIDE / BENCH_SCALE, kind
    print(f"{kind}: back at {back:.3f}")
    upright = Matrix.Rotation(math.radians(-90), 4, "Y")
    folder = ASSETS / "textures" / "gui" / "gun_bench"
    folder.mkdir(parents=True, exist_ok=True)
    colour, owner = drawn(gun, upright, BENCH_WIDE, BENCH_HIGH, BENCH_SCALE, left, BENCH_TOP)
    write(folder / f"{kind}.png", colour, owner >= 0, BENCH_WIDE, BENCH_HIGH, 1.75)
    for name, part in extras.items():
        colour, owner = drawn([*gun, part], upright, BENCH_WIDE, BENCH_HIGH, BENCH_SCALE, left, BENCH_TOP)
        write(folder / f"{kind}_{name}.png", colour, owner == len(gun), BENCH_WIDE, BENCH_HIGH, 1.75, least=0.12 if name == "iron_sights" else 0.30)  # thin as they are


def small_pictures(kind: str, gun: list, extras: dict) -> None:
    """One picture for the inventory for everything that can be on a gun, and the files that tell the game when to show which."""
    cases = []
    for sight in ("iron_sights", "red_dot", "scope", "scope_thermal", "long_scope", "long_scope_thermal"):
        if sight not in extras:
            continue
        for end in ("", "_suppressed"):
            what = sight + end
            name = kind if what == FIRST[kind] else f"{kind}_{what}"
            parts = [*gun, extras[sight]] + ([extras[sight.removesuffix("_thermal")]] if sight.endswith("_thermal") else []) + ([extras["suppressor"]] if end else [])
            picture(name, parts)
            (ASSETS / "models" / "item" / f"{name}.json").write_text(json.dumps({"parent": "minecraft:item/generated", "textures": {"layer0": f"modern_warfare:item/{name}"}}, indent=2) + "\n")
            if name != kind:
                cases.append({"when": what, "model": {"type": "minecraft:model", "model": f"modern_warfare:item/{name}"}})
    shown = {"type": "minecraft:select", "property": "modern_warfare:gun_setup", "cases": cases, "fallback": {"type": "minecraft:model", "model": f"modern_warfare:item/{kind}"}}
    held = {"type": "minecraft:special", "base": f"modern_warfare:item/{kind}_held", "model": {"type": "modern_warfare:gun", "kind": kind}}
    model = {"type": "minecraft:select", "property": "minecraft:display_context", "cases": [{"when": "gui", "model": shown}], "fallback": held}
    (ASSETS / "items" / f"{kind}.json").write_text(json.dumps({"model": model}, indent=2) + "\n")


def item(name: str, part: Part | None, tilt: float = 0, span: float = 0) -> None:
    """Its picture in the inventory unless it has one, and the files that show it."""
    if part is not None:
        picture(name, [part], size=16, tilt=tilt, span=span)
    (ASSETS / "models" / "item" / f"{name}.json").write_text(json.dumps({"parent": "minecraft:item/generated", "textures": {"layer0": f"modern_warfare:item/{name}"}}, indent=2) + "\n")
    (ASSETS / "items" / f"{name}.json").write_text(json.dumps({"model": {"type": "minecraft:model", "model": f"modern_warfare:item/{name}"}}, indent=2) + "\n")


BENCH_WIDE, BENCH_HIGH = 300, 98     # one dot of the bench's picture is one of the menus
BENCH_SCALE = 212                    # dots for each block
BENCH_LEFT = 6                       # dots behind the stock
BENCH_TOP = 0.205                    # blocks above the grip


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "gun_attachments.png"))
    made = {"red_dot": dot(s), "scope": short_scope(s), "long_scope": long_scope(s), "thermal_optics": thermal(s), "suppressor": suppressor(s), "light_stock": light_stock(s),
            "heavy_stock": heavy_stock(s), "rubber_grip": rubber_grip(s), "slim_grip": slim_grip(s), "foregrip": foregrip(s), "bipod": bipod(s),
            "torch": torch(s), "laser": laser(s)}
    for i, (name, part) in enumerate(made.items()):
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        place(part, image, Matrix.Translation((i * 0.11 - 0.66, 0.12, 0)))
        print(part.name, len(part.faces), "faces")
        if name != "thermal_optics":  # it is an item of its own already
            item(f"gun_{name}", None if name in ("red_dot", "foregrip", "bipod") else part, 0 if name in ("rubber_grip", "slim_grip") else 25)
    icon("gun_foregrip", ["................", "...kkkkkkkkkk...", "...kggggggggk...", "...kkkkkkkkkk...", ".....kpPPpk.....", ".....kpPPpk.....", "......kPpk......", "......kPpk......",
                          "......kPpk......", "......kPpk......", ".....kpPPpk.....", ".....kpPPpk.....", "....kpPPPPpk....", "....kpPPPPpk....", "....kkkkkkkk....", "................"],
         {"k": "1d1e1b", "g": "63696d", "P": "75766a", "p": "585a4e"})
    icon("gun_bipod", ["................", "....kkkkkkkk....", "....kggggggk....", "....kkkkkkkk....", "....kgk..kgk....", "....kgk..kgk....", "...kgk....kgk...", "...kgk....kgk...",
                       "...kgk....kgk...", "..kgk......kgk..", "..kgk......kgk..", "..kgk......kgk..", ".kgk........kgk.", ".kpk........kpk.", "kpppk......kpppk", "kkkkk......kkkkk"],
         {"k": "1d1f21", "g": "7b8287", "p": "66675b"})
    icon("gun_red_dot", ["................", "....kkkkkkk.....", "...kmmmmmmmk....", "..kmkkkkkkkmk...", "..kmkbbbbbkmk...", "..kmkbbbbbkmkk..", "..kmkbbrbbkmkgk.", "..kmkbbbbbkmkgk.",
                         "..kmkbbbbbkmkk..", "..kmkkkkkkkmk...", "...kmmmmmmmk....", "....kkgggkk.....", ".....kgggk......", "...kkmmmmmkk....", "...kmggmggmk....", "...kkkkkkkkk...."],
         {"k": "17191a", "m": "3a3f42", "b": "4a6a84", "r": "ff3a24", "g": "565c60"})
    guns = {"assault_rifle": (build_rifle, lambda m, t: [m.rifle(t)]), "marksman_rifle": (build_marksman_rifle, lambda m, t: [m.rifle(t)]),
            "light_machine_gun": (build_machine_gun, lambda m, t: [m.gun(t), m.cover(t)])}
    for kind, (module, parts) in guns.items():
        sheet = module.paint()
        y, z = RAIL[kind]
        bare = parts(module, sheet)
        iron = iron_sights(f"{kind}_iron_sights", sheet, y, *IRON[kind])
        iron.export(ASSETS / "models" / "entity" / f"{iron.name}.obj")
        extras = {"iron_sights": iron, "red_dot": moved(made["red_dot"], y, z), "scope": moved(made["scope"], y, z), "suppressor": moved(made["suppressor"], BORE, MUZZLE[kind])}
        if kind != "light_machine_gun":
            extras |= {"long_scope": moved(made["long_scope"], y, z), "scope_thermal": moved(made["thermal_optics"], y, z + SHORT_FRONT - GAP),
                       "long_scope_thermal": moved(made["thermal_optics"], y, z + LONG_FRONT - GAP)}
        plain, large, small = (module.boxes if kind == "light_machine_gun" else module.magazines)(sheet)
        for part in (large, small):
            item(f"gun_{part.name}", part, 0, span=0.22)
        extras |= {"stock": module.stock(sheet), "rear_grip": module.rear_grip(sheet), "magazine": plain, "extended_magazine": large, "short_magazine": small,
                   "light_stock": moved(made["light_stock"], 0, STOCK[kind]), "heavy_stock": moved(made["heavy_stock"], 0, STOCK[kind]), "rubber_grip": made["rubber_grip"],
                   "slim_grip": made["slim_grip"], "foregrip": moved(made["foregrip"], *LOWER_RAIL[kind]), "bipod": moved(made["bipod"], *BIPOD[kind])}
        right, up, back = SIDE_RAIL[kind]
        # The bench shows the other side of the gun, so there they are on that one
        half_round = Matrix.Rotation(math.pi, 4, "Z")
        for name in ("torch", "laser"):
            other = Part(name, s)
            other.faces = [([half_round @ v for v in face], uvs) for face, uvs in made[name].faces]
            extras[name] = moved(other, up, back, -right)
        layers(kind, bare, max(v.z for f, _ in extras["stock"].faces for v in f), extras)
        small_pictures(kind, [*bare, *(extras[name] for name in ("stock", "rear_grip", "magazine", "foregrip" if kind == "assault_rifle" else "bipod"))], extras)
    if "preview" in sys.argv:
        render("gun_attachments", [((-0.55, 0.35, -0.60), (0, 0.08, -0.03), 45), ((0.50, 0.30, 0.60), (0, 0.08, -0.03), 45), ((-0.9, 0.10, 0.0), (0, 0.08, -0.03), 30)])


if __name__ == "__main__":
    main()
