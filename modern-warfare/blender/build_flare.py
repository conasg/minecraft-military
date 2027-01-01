"""
Builds the flare that an illumination shell lets out: a burning canister under a small parachute.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_flare.py [-- preview]

The origin is the flame, at the lower end of the canister. Larger than a real one, or nobody would see it up there.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix, Vector  # noqa: E402

from build_parachute import strip  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

GORES = 10
SKIRT, RADIUS = 3.3, 1.45
PROFILE = [(0.95, 0.0), (1.0, 0.22), (0.86, 0.55), (0.55, 0.82), (0.10, 0.95)]


def paint() -> Sheet:
    s = Sheet(7311, 64)
    for i, (name, colour) in enumerate((("light", "e6e0cc"), ("dark", "cfc6a8"))):
        s.region(name, i * 16, 0, 14, 24, colour, 0.02).cols((0, 13), 0.82)
        s.region(name + "_in", i * 16, 26, 14, 24, colour, 0.02).cols((0, 13), 0.86)
    s.region("line", 34, 0, 6, 24, "d9d5c4", 0.02)
    s.region("can", 42, 0, 20, 16, "c7c9c2", 0.03).rows((4, 5), 0.3)
    s.region("burnt", 42, 18, 20, 8, "6b5a45", 0.08)
    s.region("flame", 42, 28, 16, 16, "fff6de", 0.01)
    return s


def flare(s: Sheet) -> Part:
    p = Part("flare", s)
    here = Matrix.Identity(4)
    up = frame((0, 0, 0), "y")
    p.disc("flame", 0.085, 0.0, frame((0, 0, 0), "-y"), 8)
    p.lathe([("burnt", [(0.085, 0.0), (0.09, 0.14)]), ("can", [(0.09, 0.14), (0.09, 0.50), (0.05, 0.55), (0.0, 0.55)])], up, 8)
    for g in range(GORES):
        a, b = g / GORES * math.tau, (g + 1) / GORES * math.tau
        for i, ((r0, y0), (r1, y1)) in enumerate(zip(PROFILE, PROFILE[1:])):
            v0, v1 = 1 - i / 4, 1 - (i + 1) / 4
            pts = [(r * RADIUS * math.sin(t), SKIRT + y, r * RADIUS * math.cos(t)) for t, r, y in ((a, r0, y0), (b, r0, y0), (b, r1, y1), (a, r1, y1))]
            uvs = [(0, v0), (1, v0), (1, v1), (0, v1)]
            name = "dark" if g % 2 else "light"
            p.face(pts, uvs, name, here)
            p.face(pts[::-1], uvs[::-1], name + "_in", here)
        r, y = PROFILE[0]
        strip(p, Vector((0, 0.54, 0)), Vector((r * RADIUS * math.sin(a), SKIRT + y, r * RADIUS * math.cos(a))), 0.012, "line")
    return p


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "flare.png"))
    whole = flare(s)
    whole.export(ASSETS / "models" / "entity" / "flare.obj")
    print(whole.name, len(whole.faces), "faces")
    if "preview" in sys.argv:
        place(whole, image)
        render("flare", [((5, 1.0, 6), (0, 2.1, 0), 40), ((0.6, -3.5, 1.5), (0, 2.1, 0), 40)])


main()
