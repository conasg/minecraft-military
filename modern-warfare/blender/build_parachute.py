"""
Builds the parachute, the ejection seat it can come out of and the pack on somebody's back.
Run from the repository root:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_parachute.py [-- preview]

The origin of the canopy and of the seat is where the feet of whoever hangs or sits there are. A seat's numbers are those of
the Gripen's, whose hips are SITTING_HIPS above the feet in the game.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix, Vector  # noqa: E402

from aircraft_kit import armchair  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, material, new_scene, place, render  # noqa: E402
from vehicle_kit import icon  # noqa: E402

GORES = 20
SKIRT = 5.6  # above the feet
RADIUS = 3.1
RISER = Vector((0.17, 1.38, 0.0))  # at each shoulder
# Share of the radius, and height above the skirt
PROFILE = [(0.93, 0.0), (1.0, 0.45), (0.95, 0.98), (0.80, 1.45), (0.55, 1.80), (0.26, 1.98), (0.06, 2.02)]
HIPS = 0.60


def paint() -> Sheet:
    s = Sheet(7301)
    for i, (name, colour) in enumerate((("orange", "d8642a"), ("white", "e4e2d8"), ("sand", "b99c68"), ("olive", "5d6640"))):
        s.region(name, i * 16, 0, 14, 40, colour, 0.02).cols((0, 13), 0.80).rows((8, 20, 31), 0.88)
        s.region(name + "_in", i * 16, 42, 14, 40, colour, 0.02).tint(0, 0, 14, 40, 0.74).cols((0, 13), 0.80).rows((8, 20, 31), 0.88)
    s.region("line", 0, 84, 8, 32, "d9d5c4", 0.02)
    s.region("riser", 10, 84, 8, 32, "6a6b4c", 0.05).rows(range(0, 32, 5), 0.8)
    s.region("seat", 66, 0, 24, 24, "4f5a38", 0.06).rows((8, 16), 0.8)
    s.region("edge", 92, 0, 24, 24, "3b3f42", 0.04)
    s.region("cushion", 66, 26, 16, 16, "2c2e2c", 0.05)
    s.region("cable", 84, 26, 8, 16, "a39b78", 0.04)
    s.region("bright", 94, 26, 8, 8, "d9b52c", 0.03)
    s.region("chassis", 104, 26, 16, 16, "70767a", 0.04)
    s.region("scorched", 66, 44, 16, 16, "221f1d", 0.1)
    return s


def canopy(s: Sheet) -> Part:
    p = Part("parachute", s)
    names = ("orange", "white", "sand", "olive")
    here = Matrix.Identity(4)
    total = sum(math.dist((a[0] * RADIUS, a[1]), (b[0] * RADIUS, b[1])) for a, b in zip(PROFILE, PROFILE[1:]))
    for g in range(GORES):
        a, b = g / GORES * math.tau, (g + 1) / GORES * math.tau
        middle = (a + b) / 2
        run = 0.0
        for (r0, y0), (r1, y1) in zip(PROFILE, PROFILE[1:]):
            length = math.dist((r0 * RADIUS, y0), (r1 * RADIUS, y1))
            v0, v1 = 1 - run / total, 1 - (run + length) / total
            run += length

            # Each gore swells out between two lines, so it is drawn in two halves
            def at(angle, r, y, swell=1.0):
                return r * RADIUS * swell * math.sin(angle), SKIRT + y, r * RADIUS * swell * math.cos(angle)

            for lo, hi, u0, u1, s0, s1 in ((a, middle, 0, 0.5, 1, 1.045), (middle, b, 0.5, 1, 1.045, 1)):
                pts = [at(lo, r0, y0, s0), at(hi, r0, y0, s1), at(hi, r1, y1, s1), at(lo, r1, y1, s0)]
                uvs = [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
                p.face(pts, uvs, names[g % 4], here)
                p.face(pts[::-1], uvs[::-1], names[g % 4] + "_in", here)
        # A line from the skirt to the shoulder on its side
        r, y = PROFILE[0]
        top = Vector((r * RADIUS * math.sin(a), SKIRT + y, r * RADIUS * math.cos(a)))
        side = 1 if top.x > 0.01 or (abs(top.x) <= 0.01 and top.z > 0) else -1
        foot = Vector((RISER.x * side, RISER.y + 0.62, RISER.z))
        strip(p, foot, top, 0.011, "line")
    for side in (1, -1):
        strip(p, Vector((RISER.x * side, RISER.y, 0)), Vector((RISER.x * side, RISER.y + 0.64, 0)), 0.03, "riser")
    return p


def strip(p: Part, a: Vector, b: Vector, half: float, region: str) -> None:
    """Two crossed ribbons, so that it is seen from every side."""
    way = (b - a).normalized()
    one = way.cross(Vector((0, 1, 0)) if abs(way.y) < 0.95 else Vector((1, 0, 0))).normalized() * half
    for across in (one, way.cross(one)):
        pts = [a - across, a + across, b + across, b - across]
        uvs = [(0, 1), (1, 1), (1, 0), (0, 0)]
        p.face(pts, uvs, region, Matrix.Identity(4))
        p.face(pts[::-1], uvs[::-1], region, Matrix.Identity(4))


def seat(s: Sheet) -> Part:
    p = Part("ejection_seat", s)
    armchair(p, 0, HIPS, 0)
    del p.faces[-6:]  # the block it stands on in a cockpit
    for k in (0.15, -0.15):
        p.box((k - 0.03, 0.10, -0.42), (k + 0.03, 1.62, -0.35), "chassis", "chassis")
    p.box((-0.19, 1.28, -0.36), (0.19, 1.62, -0.24), "edge", "edge", 0.03)
    # The rocket under the pan
    p.box((-0.20, 0.10, -0.22), (0.20, HIPS - 0.13, 0.16), "scorched", "scorched", 0.05)
    p.box((-0.10, HIPS - 0.02, 0.20), (0.10, HIPS + 0.02, 0.26), "edge", "edge")
    for k in range(5):
        a = -0.05 + k * 0.02
        p.box((a, HIPS + 0.02, 0.22), (a + 0.02, HIPS + 0.075, 0.24), "seat" if k % 2 else "bright", "bright")
    return p


def pack(s: Sheet) -> None:
    """The texture of the pack, which the game itself builds from boxes (ParachuteLayer)."""
    t = Sheet(7302, 64)
    t.region("pack", 0, 0, 64, 64, "59613d", 0.05)
    bag = t.region  # noqa: F841 - only the one region: every box wears the same cloth
    t.px[0:16, 28:64] *= 0.82
    t.px[3:5, 0:28] *= 0.72
    t.px[9:11, 0:28] *= 0.72
    t.px[32:40, 0:24] = [0.20, 0.21, 0.17]
    t.px[40:44, 0:8] = [0.80, 0.18, 0.12]
    t.save(ASSETS / "textures" / "entity" / "parachute_pack.png")


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "parachute.png"))
    parts = [canopy(s), seat(s)]
    for part in parts:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
    pack(s)
    icon("parachute", ["................", "...ddd....ddd...", "..d..d....d..d..", "..d.gggggggg.d..", "..dgglllllgggd..", "...glllllllgg...",
                       "...gkkkkkkkkg...", "...glllllggggr..", "...gggggggggrr..", "...gkkkkkkkkr...", "...ggggggggggd..", "...dggggggggdd..",
                       "...dkkkkkkkkd...", "....dddddddd....", "................", "................"],
         {"g": "59613d", "l": "6f7950", "d": "3a4028", "k": "2c301f", "r": "cc2e1e"})
    if "preview" in sys.argv:
        place(parts[0], image)
        place(parts[1], image, Matrix.Translation((4.6, 0, 0)))
        render("parachute", [((9, 3.0, 11), (0.6, 4.2, 0), 34), ((0.3, 1.6, 0.9), (0, 7.0, -0.2), 20), ((6.3, 1.7, 2.4), (4.6, 0.8, 0), 45)])


if __name__ == "__main__":
    main()
