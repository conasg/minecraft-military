"""
The Vehicle Paint Kits, as pictures for the inventory: a spray gun with its cup painted in what it holds.

Usage:
    /Applications/Blender.app/Contents/MacOS/Blender --background --factory-startup \
        --python modern-warfare/blender/build_paint_kits.py
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
from mathutils import Matrix  # noqa: E402

from build_rifle import dimmed, picture  # noqa: E402
from camo_kit import STROKES  # noqa: E402
from mesh_kit import Part, Sheet, frame, new_scene, rgb  # noqa: E402


def cup(s: Sheet, name: str) -> None:
    """Broad blotches of the three colours, or one plain coat."""
    s.region("cup", 0, 0, 48, 24, "8b9298", 0.02)
    if name in STROKES:
        coat, broad, fine = (rgb(c) for c in STROKES[name])
        v, u = np.mgrid[0:24, 0:48] / 24
        view = s.px[0:24, 0:48]
        view[:] = coat
        view[np.sin(u * 7 + v * 3) + np.sin(v * 8 - u * 5 + 1) > 0.75] = broad
        view[np.sin(u * 6 - v * 5 + 3) + np.sin(v * 7 + u * 6 + 2) > 0.95] = fine


def gun(name: str) -> Part:
    s = Sheet(5, 64)
    cup(s, name)
    s.region("metal", 0, 24, 24, 24, "a4aaad", 0.03)
    s.region("dark", 24, 24, 24, 24, "3a3d40", 0.04)
    s.region("brass", 48, 24, 16, 16, "c09a45", 0.04)
    p = Part("kit", s)
    # The barrel points along -X, the cup stands on it and the grip leans back below
    p.lathe([("metal", [(0.0, -0.20), (0.06, -0.20), (0.06, 0.20), (0.0, 0.20)])], frame((0, 0, 0), "x"), 10)
    p.lathe([("brass", [(0.045, 0.0), (0.045, 0.07), (0.0, 0.07)])], frame((-0.19, 0, 0), "-x"), 10)
    p.lathe([("metal", [(0.035, 0.0), (0.035, 0.10)]), ("cup", [(0.06, 0.09), (0.15, 0.17), (0.15, 0.42)]), ("dark", [(0.16, 0.42), (0.16, 0.46), (0.0, 0.48)])], frame((-0.05, 0.03, 0), "y"), 12)
    lean = Matrix.Translation((0.13, -0.02, 0)) @ Matrix.Rotation(math.radians(14), 4, "Z")
    p.box((-0.045, -0.36, -0.04), (0.045, 0.0, 0.04), "dark", at=lean)
    p.box((-0.03, -0.42, -0.03), (0.03, -0.36, 0.03), "brass", at=lean)
    p.box((-0.10, -0.20, -0.015), (-0.075, -0.02, 0.015), "metal", at=lean)
    return p


def main() -> None:
    new_scene()
    look = Matrix.Rotation(math.radians(14), 4, "X") @ Matrix.Rotation(math.radians(-18), 4, "Y")
    for name in ("factory", *STROKES):
        picture(f"{name}_paint_kit", [dimmed(gun(name), 0.72)], size=32, turn=look)


main()
