"""
Shared parts for the insides of vehicles: control panels painted and modelled from core/src/main/resources/cockpits, the
switches and levers that move on them, and the fittings that make a cabin look lived in.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/cockpit_kit.py

Run by itself it exports the moving parts, which every vehicle shares. On a panel x runs to the right, y upwards and z
toward whoever reads it; ``on_panel`` turns that into the vehicle's space.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bpy  # noqa: E402, F401
from mathutils import Matrix, Vector  # noqa: E402

from mesh_kit import ASSETS, BLENDER_DIR, Part, Sheet, frame  # noqa: E402
from vehicle_kit import FLAT, add, quad  # noqa: E402

LAYOUTS = BLENDER_DIR.parent / "core" / "src" / "main" / "resources" / "cockpits"
FINE = 320  # texture pixels to a block on a panel
INK, DIM = "d9dccb", "8f9486"
LENS = {"HEADLIGHTS": "1d3350", "LOADED": "1b3a20", "SMOKE": "1b3a20", "FUEL": "46310f", "TURRET": "46310f", "ENGINE": "431512", "TRACKS": "431512", "BRAKES": "431512", "RAMP": "46310f", "WHEELS": "1b3a20"}
NOTES = (("CAUTION", "GUN RECOIL"), ("KEEP HATCH", "SHUT"), ("GEARS", "R  N  D"), ("PULL TO", "OPEN"))
LOW_IS_BAD = ("FUEL", "ENGINE", "OIL", "VOLTS", "AIR")

GLYPHS = {
    "A": "010101111101101", "B": "110101110101110", "C": "011100100100011", "D": "110101101101110", "E": "111100110100111",
    "F": "111100110100100", "G": "011100101101011", "H": "101101111101101", "I": "111010010010111", "J": "001001001101010",
    "K": "101101110101101", "L": "100100100100111", "M": "101111111101101", "N": "110101101101101", "O": "010101101101010",
    "P": "110101110100100", "Q": "010101101110011", "R": "110101110101101", "S": "011100010001110", "T": "111010010010010",
    "U": "101101101101111", "V": "101101101101010", "W": "101101111111101", "X": "101101010101101", "Y": "101101010010010",
    "Z": "111001010100111", "0": "111101101101111", "1": "010110010010111", "2": "110001010100111", "3": "110001010001110",
    "4": "101101111001001", "5": "111100110001110", "6": "011100111101111", "7": "111001010010010", "8": "111101111101111",
    "9": "111101111001110", " ": "0" * 15, "-": "000000111000000", ".": "000000000000010", "/": "001001010100100"}


def write(patch, x: int, y: int, text: str, colour=INK, centred: bool = True) -> None:
    """Small capitals, three pixels wide and five high."""
    x0 = x - (len(text) * 4 - 1) // 2 if centred else x
    for i, letter in enumerate(text):
        for k, bit in enumerate(GLYPHS[letter]):
            if bit == "1":
                patch.rect(x0 + i * 4 + k % 3, y + k // 3, 1, 1, colour)


def read_layout(vehicle: str) -> tuple[list[dict], list[tuple]]:
    """The panels and the levers of a vehicle, from the same file as the game's."""
    panels, levers = [], []
    for line in (LAYOUTS / f"{vehicle}.txt").read_text(encoding="utf-8").splitlines():
        w = line.split()
        if not w or w[0].startswith("#"):
            continue
        if w[0] == "panel":
            has = dict(item.split("=") for item in w[3:])
            panels.append({"id": w[1], "place": w[2], "at": tuple(map(float, has["at"].split(","))), "yaw": float(has["yaw"]),
                           "tilt": float(has["tilt"]), "size": tuple(map(float, has["size"].split(","))),
                           "screen": [], "dial": [], "light": [], "switch": []})
        elif w[0] == "lever":
            levers.append((w[1], w[2], tuple(map(float, w[3:6]))))
        else:
            words = 2 if w[0] == "switch" else 1
            numbers = [float(q) for q in w[1 + words:] if q.lstrip("-").replace(".", "", 1).isdigit()]
            panels[-1][w[0]].append((w[1:1 + words], numbers, w[-1]))
    return panels, levers


def on_panel(panel: dict) -> Matrix:
    return (Matrix.Translation(panel["at"]) @ Matrix.Rotation(math.radians(180 + panel["yaw"]), 4, "Y")
            @ Matrix.Rotation(math.radians(-panel["tilt"]), 4, "X"))


# --- Paint --------------------------------------------------------------------------------------

def inside_sheet(seed: int, panels: list[dict], white="c6cabf", lining="97a38e", pale="87937f", cloth="3d4236", notes=NOTES) -> Sheet:
    """Everything that is painted inside a vehicle. The names match those that vehicle_kit's rooms and seats ask for."""
    s = Sheet(seed, 512)

    def plates(name, x, y, w, h, colour, across, down):
        """Sheet metal: seams, screws at their corners, and scuffs low down where boots and kit knock against it."""
        r = s.region(name, x, y, w, h, colour, 0.025, 1)
        pw, ph = w // across, h // down
        for i in range(across):
            for j in range(down):
                r.panel(i * pw + 1, j * ph + 1, pw - 2, ph - 2, 0.99, 0.74)
                r.dots([(i * pw + a, j * ph + b) for a in (4, pw - 5) for b in (4, ph - 5)], 0.5)
                r.dots([(i * pw + a, j * ph + b + 1) for a in (4, pw - 5) for b in (4, ph - 5)], 1.18)
        for _ in range(w * h // 300):
            a, b = int(s.rng.integers(2, w - 8)), int(h * (1 - s.rng.random() ** 2 * 0.6)) - 2
            r.tint(a, b, int(s.rng.integers(2, 7)), 1, 0.82 if s.rng.random() < 0.6 else 1.14)
        r.tint(0, h - 3, w, 3, 0.86)
        return r

    plates("white", 0, 0, 160, 64, white, 4, 1)
    plates("lining", 160, 0, 128, 64, lining, 3, 1)
    plates("pale", 288, 0, 96, 48, pale, 2, 1)
    tread = s.region("floor", 384, 0, 96, 96, "484b47", 0.04, 1)
    for y in range(2, 96, 6):
        for x in range(2 + (y // 6 % 2) * 4, 96, 8):
            tread.rect(x, y, 4, 1, "686b65").rect(x, y + 1, 4, 1, "343633")
    s.region("edge", 288, 48, 64, 32, "3b4239", 0.05, 1).rows((0, 31), 1.25)
    s.region("chassis", 0, 64, 64, 32, "33363a", 0.06, 1).rows((8, 24), 0.8)
    s.region("seat", 64, 64, 64, 48, cloth, 0.06, 1).cols((10, 21, 32, 43, 54), 0.62).cols((11, 22, 33, 44, 55), 1.15).rows((2, 45), 0.7)
    s.region("can", 128, 64, 48, 32, "57634a", 0.03, 1).panel(3, 3, 42, 26, 0.94).panel(6, 6, 36, 20, 1.03, 0.85)
    s.region("canvas", 176, 64, 48, 32, "6a664b", 0.08, 1).rows((7, 8, 22), 0.72).cols((14, 33), 0.78)
    s.region("bright", 224, 64, 32, 32, "a9adab", 0.06, 1).cols((4, 21), 0.8)
    s.region("dark", 256, 64, 16, 16, "0c0d0c", 0)
    s.region("rubber", 272, 64, 16, 16, "1c1d1d", 0.08, 1)
    s.region("glow", 256, 80, 16, 16, "f6efd6", 0).radial([(1.0, "d8cfae"), (0.8, "f6efd6")])
    s.region("red", 272, 80, 16, 16, "a3271d", 0.05, 1).rect(0, 6, 16, 3, "d9dccb")
    s.region("cable", 352, 48, 8, 32, "1f211f", 0.1, 1).rows(range(0, 32, 8), 1.5)
    s.region("hose", 360, 48, 8, 32, "5b5f58", 0.05, 1).rows(range(0, 32, 2), 0.7)
    s.region("wire", 368, 48, 8, 32, "7a3a22", 0.05, 1)
    s.region("base", 0, 96, 32, 32, "8d8a80", 0.03, 1).radial([(1.0, "57554e"), (0.88, "a09c90"), (0.30, "6d6a61"), (0.18, "b9a45a")])
    hazard = s.region("hazard", 32, 96, 32, 16, "c9a32e", 0.03, 1)
    for y in range(16):
        for x in range(32):
            if (x + y) // 5 % 2:
                hazard.rect(x, y, 1, 1, "20211f")
    s.region("cushion", 32, 112, 32, 16, "26282a", 0.08, 1)
    fuses(s.region("fuses", 128, 96, 80, 48, "2c302c", 0.03, 1))
    radio(s.region("radio", 208, 96, 80, 64, "3c4438", 0.03, 1))
    aid = s.region("aid", 64, 112, 32, 32, "3c5a3c", 0.03, 1).panel(1, 1, 30, 30, 1.0)
    aid.rect(13, 7, 6, 18, INK).rect(7, 13, 18, 6, INK)
    for i, lines in enumerate(notes):
        plate = s.region(f"note{i}", 288 + i % 2 * 48, 96 + i // 2 * 20, 46, 18, "c9a32e" if i == 0 else "20231f", 0.02, 1)
        plate.panel(0, 0, 46, 18, 1.0, 0.7)
        for k, words in enumerate(lines):
            write(plate, 23, 3 + k * 7 + (3 if len(lines) == 1 else 0), words, "20211f" if i == 0 else INK)
    x, y, tallest = 0, 170, 0
    for panel in panels:
        w, h = (round(q * FINE) for q in panel["size"])
        if x + w > 512:
            x, y, tallest = 0, y + tallest + 2, 0
        paint_panel(s.region("panel_" + panel["id"], x, y, w, h, "2b2f2b", 0.035, 1), panel)
        x, tallest = x + w + 2, max(tallest, h)
    return s


def fuses(r) -> None:
    r.panel(1, 1, 78, 46, 1.0, 0.6)
    write(r, 40, 4, "CIRCUITS", DIM)
    for row in range(3):
        for i in range(8):
            r.rect(5 + i * 9, 12 + row * 12, 6, 7, "121412").rect(6 + i * 9, 13 + row * 12 + (i * 5 + row) % 7 // 6 * 2, 4, 3, "c4c8bd")
            r.rect(6 + i * 9, 20 + row * 12, 4, 1, DIM)


def radio(r) -> None:
    for top, name in ((2, "SET 1"), (33, "SET 2")):
        r.panel(2, top, 76, 28, 0.95, 0.6)
        write(r, 14, top + 3, name, INK)
        r.rect(28, top + 3, 30, 8, "0b1a10")
        write(r, 43, top + 5, "47.250" if top < 9 else "31.800", "68e07a")
        for i in range(4):
            r.rect(6 + i * 11, top + 15, 8, 8, "151715").rect(9 + i * 11, top + 15, 2, 4, INK)
        for i in range(6):
            for k in range(5):
                r.rect(54 + i * 4, top + 14 + k * 2, 2, 1, "151715")
        r.rect(66, top + 4, 4, 4, "2f7d3c")


def paint_panel(r, panel: dict) -> None:
    """The face of a panel: its frame and screws, and under each thing on it a ring and a name."""
    w, h = r.w, r.h
    r.panel(0, 0, w, h, 1.0, 0.55).panel(3, 3, w - 6, h - 6, 1.06, 0.8)
    for a in (5, w - 7):
        for b in (5, h - 7):
            r.rect(a, b, 2, 2, "8b8e88").rect(a, b, 1, 1, "3c3f3b")

    def at(numbers):
        return round(w / 2 + numbers[0] * FINE), round(h / 2 - numbers[1] * FINE)

    for (_, n, _) in panel["screen"]:
        x, y = at(n)
        a, b = round(n[2] * FINE), round(n[3] * FINE)
        r.rect(x - a // 2 - 2, y - b // 2 - 2, a + 4, b + 4, "121412").rect(x - a // 2, y - b // 2, a, b, "060a07")
    for (what, n, name) in panel["dial"]:
        x, y = at(n)
        paint_dial(r, x, y, n[2] * FINE, what[0], name)
    for (what, n, name) in panel["light"]:
        x, y = at(n)
        r.rect(x - 3, y - 3, 6, 6, "121412").rect(x - 2, y - 2, 4, 4, LENS[what[0]]).rect(x - 2, y - 2, 1, 1, "8b8e88")
        write(r, x, y + 5, name, DIM)
    for (what, n, name) in panel["switch"]:
        x, y = at(n)
        r.rect(x - 8, y - 8, 16, 16, "1f221f").panel(x - 8, y - 8, 16, 16, 1.0, 0.7)
        write(r, x, y - 15, name)
        if what[1] == "TOGGLE":
            write(r, x + 13, y - 8, "I", DIM)
            write(r, x + 13, y + 4, "0", DIM)
        if what[0] in ("SMOKE", "FIRE"):
            for k in range(16):
                r.rect(x - 8 + k, y - 8, 1, 2, "c9a32e" if k // 3 % 2 else "20211f").rect(x - 8 + k, y + 6, 1, 2, "c9a32e" if k // 3 % 2 else "20211f")


def paint_dial(r, x: int, y: int, radius: float, what: str, name: str) -> None:
    """Ticks round 240 degrees, like the needles in the game's CockpitMeshes. Bad news is red."""
    reach = math.ceil(radius)
    for b in range(-reach, reach + 1):
        for a in range(-reach, reach + 1):
            d = math.hypot(a, b)
            if d <= radius:
                r.rect(x + a, y + b, 1, 1, "8b8d86" if d > radius - 1.5 else "0e100e")
    big = radius > 20
    ticks = 40 if big else 20
    for i in range(ticks + 1):
        share = i / ticks
        turn = math.radians((share - 0.5) * 240)
        red = share > 0.86 if what == "REVS" else share > 0.8 if what == "TEMP" else share < 0.2 if what in LOW_IS_BAD else False
        long = i % 5 == 0
        for k in range(int(radius * (0.22 if long else 0.1))):
            q = radius - 3 - k
            r.rect(round(x + math.sin(turn) * q), round(y - math.cos(turn) * q), 1, 1, "e0402c" if red else INK if long else DIM)
    if big:
        for i, number in enumerate(("0", "20", "40", "60", "80") if what == "SPEED" else ("0", "1", "2", "3")):
            turn = math.radians((i / (4 if what == "SPEED" else 3) - 0.5) * 240)
            write(r, round(x + math.sin(turn) * radius * 0.55), round(y - math.cos(turn) * radius * 0.55) - 2, number)
    write(r, x, y + round(radius * 0.62) - 2, name, DIM)


# --- Shapes -------------------------------------------------------------------------------------

def panel_mesh(p: Part, panel: dict, deep: float = 0.05) -> None:
    """The panel as a box, with raised rims round its screens, dials and switches."""
    m = on_panel(panel)
    w, h = panel["size"]
    face = "panel_" + panel["id"]
    p.face([(-w / 2, -h / 2, 0), (w / 2, -h / 2, 0), (w / 2, h / 2, 0), (-w / 2, h / 2, 0)], [(0, 1), (1, 1), (1, 0), (0, 0)], face, m)
    t = 0.012
    for lo, hi in (((-w / 2 - t, -h / 2 - t), (w / 2 + t, -h / 2)), ((-w / 2 - t, h / 2), (w / 2 + t, h / 2 + t)),
                   ((-w / 2 - t, -h / 2), (-w / 2, h / 2)), ((w / 2, -h / 2), (w / 2 + t, h / 2))):
        p.box((*lo, -deep), (*hi, 0.008), "edge", "edge", at=m)
    for q in panel["screen"]:
        x, y, a, b = q[1]
        for lo, hi in (((x - a / 2 - 0.008, y - b / 2 - 0.008), (x + a / 2 + 0.008, y - b / 2)), ((x - a / 2 - 0.008, y + b / 2), (x + a / 2 + 0.008, y + b / 2 + 0.008)),
                       ((x - a / 2 - 0.008, y - b / 2), (x - a / 2, y + b / 2)), ((x + a / 2, y - b / 2), (x + a / 2 + 0.008, y + b / 2))):
            p.box((*lo, 0.0), (*hi, 0.010), "rubber", "rubber", at=m)
    for q in panel["dial"]:
        x, y, r = q[1]
        p.lathe([("bright", [(r + 0.005, 0.0), (r + 0.005, 0.009), (r - 0.002, 0.009), (r - 0.002, 0.0)])], m @ frame((x, y, 0), "z"), 20)
    for q in panel["switch"]:
        x, y = q[1]
        p.lathe([("bright", [(0.013, 0.0), (0.013, 0.005), (0.0, 0.005)])], m @ frame((x, y, 0), "z"), 6)


def cable(p: Part, points, radius: float = 0.008, region: str = "cable", sides: int = 5) -> None:
    """A tube through these places, bending smoothly at each."""
    v = [Vector(q) for q in points]
    v = [2 * v[0] - v[1], *v, 2 * v[-1] - v[-2]]
    path = []
    for a, b, c, d in zip(v, v[1:], v[2:], v[3:]):
        for k in range(4):
            t = k / 4
            path.append(0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3))
    path.append(v[-2])
    rings, side = [], None
    for i, at in enumerate(path):
        way = (path[min(i + 1, len(path) - 1)] - path[max(i - 1, 0)]).normalized()
        side = (side - way * side.dot(way)).normalized() if side else way.orthogonal().normalized()
        up = way.cross(side)
        rings.append([at + (side * math.cos(k / sides * math.tau) + up * math.sin(k / sides * math.tau)) * radius for k in range(sides)])
    for i, (a, b) in enumerate(zip(rings, rings[1:])):
        for k in range(sides):
            n = (k + 1) % sides
            p.face([a[k], a[n], b[n], b[k]], [(k / sides, i % 4 / 4), ((k + 1) / sides, i % 4 / 4), ((k + 1) / sides, (i % 4 + 1) / 4), (k / sides, (i % 4 + 1) / 4)], region, FLAT)


def handle(p: Part, a, b, out, region: str = "chassis") -> None:
    """A grab handle from a to b, standing this far off the wall."""
    a, b, out = Vector(a), Vector(b), Vector(out)
    cable(p, [a, a + out * 0.8 + (b - a) * 0.04, a + out + (b - a) * 0.15, b + out + (a - b) * 0.15, b + out * 0.8 + (a - b) * 0.04, b], 0.011, region, 6)


def extinguisher(p: Part, foot, tall: float = 0.30) -> None:
    x, y, z = foot
    p.lathe([("red", [(0.0, 0.0), (0.045, 0.004), (0.048, 0.02), (0.048, tall * 0.78), (0.030, tall * 0.88), (0.014, tall * 0.92)]),
             ("chassis", [(0.014, tall * 0.92), (0.014, tall), (0.0, tall)])], frame((x, y, z), "y"), 10)
    p.box((x - 0.012, y + tall, z - 0.012), (x + 0.012, y + tall + 0.02, z + 0.07), "chassis")
    cable(p, [(x, y + tall * 0.95, z - 0.01), (x, y + tall * 0.9, z - 0.06), (x, y + tall * 0.5, z - 0.062), (x, y + tall * 0.3, z - 0.055)], 0.007, "rubber")
    for h in (0.25, 0.65):
        p.lathe([("bright", [(0.050, tall * h), (0.050, tall * h + 0.015)])], frame((x, y, z), "y"), 10)


def lamp(p: Part, at, way: str, radius: float = 0.055) -> None:
    """A light behind a cage."""
    m = frame(at, way)
    p.lathe([("edge", [(radius + 0.015, 0.0), (radius + 0.015, 0.02), (radius, 0.025)])], m, 12)
    p.disc("glow", radius, 0.018, m, 12, bulge=0.018)
    for a in (0, 90):
        turn = m @ Matrix.Rotation(math.radians(a), 4, "Y")
        p.box((-radius - 0.01, 0.025, -0.004), (radius + 0.01, 0.045, 0.004), "chassis", at=turn)


def note(p: Part, which: int, middle, right, up, wide: float = 0.15) -> None:
    """A small painted notice. ``right`` and ``up`` are the ways its words run, as somebody reads them."""
    middle, right, up = Vector(middle), Vector(right).normalized() * wide / 2, Vector(up).normalized() * wide * 18 / 46 / 2
    p.face([middle - right - up, middle + right - up, middle + right + up, middle - right + up], [(0, 1), (1, 1), (1, 0), (0, 0)], f"note{which}", FLAT)


def plate(p: Part, region: str, lo, hi, out: str, deep: float) -> None:
    """A box on a side wall, with a painted face. ``out`` is x or -x, the way that it faces; lo and hi are (y, z), and ``deep`` is (wall, face)."""
    wall_x, face_x = deep
    (y0, z0), (y1, z1) = lo, hi
    x0, x1 = sorted((wall_x, face_x))
    p.box((x0, y0, z0), (x1, y1, z1), "edge", "edge")
    d = 0.002 if out == "x" else -0.002
    a, b = (z1, z0) if out == "x" else (z0, z1)
    p.face([(face_x + d, y0, a), (face_x + d, y0, b), (face_x + d, y1, b), (face_x + d, y1, a)], [(0, 1), (1, 1), (1, 0), (0, 0)], region, FLAT)


def chair(p: Part, x: float) -> None:
    """A lorry's seat: a tube frame with cushions, and a belt lying across it. The floor is at 0.8, and its front at 0.2."""
    for dx in (-0.22, 0.22):
        for z in (-0.38, 0.12):
            cable(p, [(x + dx, 0.80, z), (x + dx, 0.93, z)], 0.016, "chassis", 6)
        cable(p, [(x + dx, 0.92, 0.14), (x + dx, 0.92, -0.42), (x + dx, 1.06, -0.52), (x + dx, 1.70, -0.62)], 0.016, "chassis", 6)
    p.box((x - 0.27, 0.90, -0.44), (x + 0.27, 0.93, 0.18), "chassis", "chassis")
    p.box((x - 0.21, 0.93, -0.42), (x + 0.21, 1.035, 0.20), "seat", "seat", 0.03)
    for lo, hi in ((-0.285, -0.20), (0.20, 0.285)):
        p.box((x + lo, 0.93, -0.42), (x + hi, 1.065, 0.19), "seat", "seat", 0.025)
    back = Matrix.Translation((x, 1.0, -0.47)) @ Matrix.Rotation(math.radians(-9), 4, "X")
    for y0, y1 in ((0.03, 0.35), (0.36, 0.68)):
        p.box((-0.20, y0, -0.07), (0.20, y1, 0.025), "seat", "seat", 0.025, at=back)
    for lo, hi in ((-0.27, -0.19), (0.19, 0.27)):
        p.box((lo, 0.03, -0.07), (hi, 0.68, 0.045), "seat", "seat", 0.025, at=back)
    # The belt: over one shoulder from the wall behind, and its buckle by the hump
    out = 1 if x > 0 else -1
    strap = [(x + out * 0.17, 1.72, -0.60), (x + out * 0.17, 1.66, -0.515), (x + out * 0.15, 1.30, -0.435), (x + out * 0.24, 1.075, -0.36)]
    for (ax, ay, az), (bx, by, bz) in zip(strap, strap[1:]):
        w = 0.024
        p.face([(ax - w, ay, az), (ax + w, ay, az), (bx + w, by, bz), (bx - w, by, bz)], [(0, 0), (1, 0), (1, 1), (0, 1)], "cable", FLAT)
        p.face([(ax + w, ay, az), (ax - w, ay, az), (bx - w, by, bz), (bx + w, by, bz)], [(0, 0), (1, 0), (1, 1), (0, 1)], "cable", FLAT)
    p.box((x - out * 0.275 - 0.012, 1.03, -0.34), (x - out * 0.275 + 0.012, 1.13, -0.28), "bright", "bright")
    p.box((x - out * 0.275 - 0.014, 1.115, -0.335), (x - out * 0.275 + 0.014, 1.135, -0.285), "red", "red")


def headset(p: Part, at) -> None:
    """Earphones on a hook, seen from -z."""
    x, y, z = at
    p.box((x - 0.012, y, z - 0.05), (x + 0.012, y + 0.014, z), "bright")
    cable(p, [(x - 0.075, y - 0.10, z - 0.04), (x - 0.055, y - 0.01, z - 0.04), (x, y + 0.02, z - 0.04), (x + 0.055, y - 0.01, z - 0.04), (x + 0.075, y - 0.10, z - 0.04)], 0.009, "chassis")
    for side in (1, -1):
        p.lathe([("cushion", [(0.0, -0.022), (0.038, -0.018), (0.042, 0.0), (0.036, 0.02), (0.0, 0.024)])], frame((x + side * 0.078, y - 0.13, z - 0.04), "x"), 10)
    cable(p, [(x - 0.078, y - 0.17, z - 0.04), (x - 0.06, y - 0.23, z - 0.05), (x - 0.12, y - 0.25, z - 0.08), (x - 0.16, y - 0.262, z - 0.06)], 0.005)


def periscope(p: Part, axis: str, at: float, u, v, inward: float) -> None:
    """The housing round a narrow opening that ``wall`` has made, with a pad above it for the forehead."""
    def box(a, b, deep, region, bevel=0.0):
        z0, z1 = sorted((at, at + deep * inward))
        lo, hi = ((a[0], b[0], z0), (a[1], b[1], z1)) if axis == "z" else ((z0, b[0], a[0]), (z1, b[1], a[1]))
        p.box(lo, hi, region, region, bevel)

    a, b, t = u[0] - 0.018, u[1] + 0.018, 0.018
    box((a - 0.018, b + 0.018), (v[1] + t, v[1] + t + 0.055), 0.045, "can")
    box((a, b), (v[1] + t + 0.008, v[1] + t + 0.040), 0.062, "cushion", 0.006)
    box((a - 0.018, b + 0.018), (v[0] - t - 0.035, v[0] - t), 0.045, "can")
    for side in ((a - 0.018, a), (b, b + 0.018)):
        box(side, (v[0] - t, v[1] + t), 0.045, "can")


def handwheel(p: Part, at: Matrix, radius: float = 0.075) -> None:
    """A wheel with a crank, about the matrix's y."""
    ring = [Vector((radius * math.sin(i / 12 * math.tau), 0.05, radius * math.cos(i / 12 * math.tau))) for i in range(13)]
    cable(p, [at @ q for q in ring], 0.010, "chassis")
    for i in range(3):
        a = i / 3 * math.tau
        cable(p, [at @ Vector((0, 0.045, 0)), at @ Vector((radius * math.sin(a), 0.05, radius * math.cos(a)))], 0.007, "chassis", 4)
    p.lathe([("bright", [(0.014, 0.0), (0.014, 0.055), (0.0, 0.06)])], at, 8)
    p.lathe([("rubber", [(0.012, 0.05), (0.014, 0.12), (0.0, 0.125)])], at @ Matrix.Translation((0, 0, radius)), 8)


# --- What moves ---------------------------------------------------------------------------------

def moving_parts() -> tuple[Sheet, dict[str, Part]]:
    """
    Switches turn about the panel's face, with z toward the crew. Levers are in the vehicle's space: the gear lever and the
    grips turn about x, pedals about x at their top, and the breech handle about x too.
    """
    s = Sheet(41, 64)
    s.region("chassis", 0, 0, 32, 16, "33363a", 0.05, 1)
    s.region("bright", 32, 0, 32, 16, "b4b8b5", 0.05, 1)
    s.region("rubber", 0, 16, 32, 16, "1b1c1c", 0.08, 1).rows(range(0, 16, 3), 1.5)
    s.region("SMOKE", 32, 16, 16, 16, "b3271c", 0.04, 1).radial([(1.0, "7c1a13"), (0.8, "c23023")])
    s.region("STOW", 48, 16, 16, 16, "c9ccc2", 0.03, 1).radial([(1.0, "7f8279"), (0.8, "d4d7cc")])
    s.region("needle", 0, 32, 8, 8, "ff7a2c", 0)
    s.region("ink", 8, 32, 8, 8, "f0f2e6", 0)
    s.region("knob", 16, 32, 16, 16, "151716", 0.06, 1)
    s.region("ball", 32, 32, 16, 16, "101111", 0.05, 1).rect(3, 2, 4, 3, "4a4d4a")
    for i, (name, dark, light) in enumerate((("LAY", "1d4a24", "3c9a4a"), ("CRANE", "8a6a12", "e0b02c"), ("FIRE", "7c1a13", "d8281a"), ("JACKS", "8a6a12", "e0b02c"))):
        s.region(name, i * 16, 48, 16, 16, light, 0.03, 1).radial([(1.0, dark), (0.8, light)])
    parts = {name: Part("cockpit_" + name, s) for name in ("toggle", "knob", "button_smoke", "button_stow", "needle", "gear", "pedal", "grips", "breech", "button_horn", "crank", "parking", "collective", "button_lay", "button_crane", "button_fire", "button_jacks")}
    parts["toggle"].lathe([("bright", [(0.0035, 0.0), (0.0050, 0.022), (0.0062, 0.030), (0.0045, 0.036), (0.0, 0.037)])], frame((0, 0, 0.004), "z"), 8)
    knob = parts["knob"]
    knob.lathe([("knob", [(0.021, 0.005), (0.019, 0.022), (0.016, 0.024), (0.0, 0.024)])], frame((0, 0, 0), "z"), 12)
    knob.box((-0.004, -0.020, 0.022), (0.004, 0.020, 0.034), "knob")
    knob.box((-0.0015, 0.004, 0.0335), (0.0015, 0.020, 0.0350), "ink")
    for name in ("SMOKE", "STOW"):
        b = parts["button_" + name.lower()]
        b.lathe([(name, [(0.012, 0.004), (0.012, 0.014), (0.010, 0.016)])], frame((0, 0, 0), "z"), 12)
        b.disc(name, 0.010, 0.016, frame((0, 0, 0), "z"), 12)
    for name, wide in (("LAY", 0.012), ("CRANE", 0.012), ("JACKS", 0.012), ("FIRE", 0.017)):
        b = parts["button_" + name.lower()]
        b.lathe([(name, [(wide, 0.004), (wide, 0.014), (wide - 0.002, 0.017)])], frame((0, 0, 0), "z"), 12)
        b.disc(name, wide - 0.002, 0.017, frame((0, 0, 0), "z"), 12)
    # A dial's needle is made for one a block across and drawn smaller
    parts["needle"].box((-0.030, -0.16, 0.04), (0.030, 0.80, 0.07), "needle")
    parts["needle"].lathe([("chassis", [(0.10, 0.03), (0.10, 0.10), (0.0, 0.11)])], frame((0, 0, 0), "z"), 10)
    gear = parts["gear"]
    gear.lathe([("bright", [(0.009, 0.0), (0.007, 0.19)]), ("ball", [(0.010, 0.18), (0.024, 0.20), (0.026, 0.22), (0.018, 0.24), (0.0, 0.246)])], frame((0, 0, 0), "y"), 10)
    pedal = parts["pedal"]
    pedal.box((-0.010, -0.16, -0.010), (0.010, 0.0, 0.010), "chassis")
    tip = Matrix.Translation((0, -0.17, -0.01)) @ Matrix.Rotation(math.radians(-18), 4, "X")
    pedal.box((-0.05, -0.06, -0.016), (0.05, 0.06, 0.0), "rubber", "rubber", at=tip)
    pedal.box((-0.054, -0.064, 0.0), (0.054, 0.064, 0.008), "chassis", at=tip)
    grips = parts["grips"]
    grips.box((-0.12, -0.014, -0.014), (0.12, 0.014, 0.014), "chassis", "chassis")
    grips.box((-0.03, -0.03, -0.03), (0.03, 0.03, 0.03), "chassis", "chassis")
    for side in (1, -1):
        lean = Matrix.Translation((side * 0.125, 0, 0)) @ Matrix.Rotation(math.radians(side * -8), 4, "Z") @ Matrix.Rotation(math.radians(-15), 4, "X")
        grips.lathe([("rubber", [(0.0, -0.055), (0.017, -0.05), (0.020, 0.0), (0.016, 0.055), (0.018, 0.075), (0.0, 0.08)])], lean, 8)
        grips.box((-0.007, 0.060, -0.026), (0.007, 0.074, -0.012), "SMOKE", at=lean)
    breech = parts["breech"]
    breech.lathe([("chassis", [(0.022, -0.01), (0.022, 0.03), (0.0, 0.03)])], frame((0, 0, 0), "x"), 8)
    breech.box((0.012, -0.012, -0.17), (0.028, 0.012, 0.01), "bright", "bright")
    breech.lathe([("ball", [(0.0, 0.0), (0.014, 0.004), (0.016, 0.07), (0.0, 0.075)])], frame((0.02, 0, -0.165), "x"), 8)
    horn = parts["button_horn"]
    horn.lathe([("rubber", [(0.036, 0.0), (0.036, 0.008), (0.030, 0.013)]), ("knob", [(0.030, 0.013), (0.018, 0.017), (0.0, 0.018)])], frame((0, 0, 0), "z"), 14)
    crank = parts["crank"]
    crank.lathe([("bright", [(0.016, 0.0), (0.016, 0.020), (0.0, 0.022)])], frame((0, 0, 0), "z"), 10)
    crank.box((-0.008, -0.075, 0.018), (0.008, 0.008, 0.027), "bright", "bright")
    crank.lathe([("ball", [(0.007, 0.024), (0.013, 0.030), (0.013, 0.056), (0.0, 0.060)])], frame((0, -0.068, 0), "z"), 10)
    parking = parts["parking"]
    parking.box((-0.012, -0.012, -0.02), (0.012, 0.012, 0.20), "chassis", "chassis")
    parking.lathe([("ball", [(0.016, 0.18), (0.018, 0.20), (0.017, 0.29), (0.0, 0.295)])], frame((0, 0, 0), "z"), 8)
    parking.lathe([("SMOKE", [(0.007, 0.29), (0.007, 0.305), (0.0, 0.307)])], frame((0, 0, 0), "z"), 8)
    parking.lathe([("bright", [(0.0, -0.02), (0.022, -0.02), (0.022, 0.02), (0.0, 0.02)])], frame((0, 0, 0), "x"), 8)
    # A helicopter's lever beside the seat, lying forward from its hinge
    collective = parts["collective"]
    collective.lathe([("bright", [(0.0, -0.03), (0.020, -0.03), (0.020, 0.03), (0.0, 0.03)])], frame((0, 0, 0), "x"), 8)
    collective.lathe([("chassis", [(0.013, 0.0), (0.013, 0.30)]), ("rubber", [(0.019, 0.30), (0.021, 0.42), (0.0, 0.43)])], frame((0, 0, 0), "z"), 8)
    collective.box((-0.024, -0.016, 0.42), (0.024, 0.026, 0.48), "knob", "knob")
    collective.box((-0.006, 0.026, 0.44), (0.006, 0.034, 0.455), "SMOKE")
    return s, parts


def place_moving(parts: dict[str, Part], panels, levers, gun: Matrix, turret: Matrix):
    """Where the moving parts are at rest, for previews: pairs of a part and its matrix."""
    for panel in panels:
        m = (turret if panel["place"] == "turret" else Matrix.Identity(4)) @ on_panel(panel)
        for (what, n, _) in panel["switch"]:
            name = {"TOGGLE": "toggle", "KNOB": "knob", "CRANK": "crank", "BUTTON": "button_" + what[0].lower()}[what[1]]
            lean = Matrix.Rotation(math.radians(25), 4, "X") if name == "toggle" else Matrix.Identity(4)
            yield parts[name], m @ Matrix.Translation((n[0], n[1], 0)) @ lean
        for (_, n, _) in panel["dial"]:
            yield parts["needle"], m @ Matrix.Translation((n[0], n[1], 0)) @ Matrix.Rotation(math.radians(120), 4, "Z") @ Matrix.Diagonal((n[2], n[2], n[2], 1))
    for what, where, at in levers:
        name = {"GEAR": "gear", "THROTTLE": "pedal", "BRAKE": "pedal", "GRIPS": "grips", "BREECH": "breech", "PARKING": "parking", "COLLECTIVE": "collective", "THRUST": "gear"}[what]
        yield parts[name], {"hull": Matrix.Identity(4), "turret": turret, "gun": gun}[where] @ Matrix.Translation(at) @ Matrix.Rotation(math.radians(-38 if what == "PARKING" else 0), 4, "X")


def export_moving() -> tuple:
    s, parts = moving_parts()
    for part in parts.values():
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    plain = Sheet(1, 16)
    plain.region("white", 0, 0, 16, 16, "ffffff", 0)
    plain.save(ASSETS / "textures" / "entity" / "white.png")
    return s.save(ASSETS / "textures" / "entity" / "cockpit.png"), parts


if __name__ == "__main__":
    export_moving()
