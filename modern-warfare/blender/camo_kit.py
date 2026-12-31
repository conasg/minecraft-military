"""
The three camouflage patterns, for whatever wears them: uniforms, helmets and vehicles.

A pattern is a function of place, so that it runs on round corners and from one panel to the next. ``size`` is how large its
blotches are, in blocks. Nothing here is copied from a real country's pattern.
"""

import math
from statistics import NormalDist

import numpy as np

from mesh_kit import rgb

# The base colour, then what is laid over it: colour, how much of the surface it takes, and how large its blotches are
PATTERNS = {
    "woodland": ("626d47", [("7d8259", 0.20, 0.8), ("414c31", 0.32, 1.0), ("5d4932", 0.20, 0.9), ("2a2d23", 0.09, 0.55)]),
    "desert": ("b9a47d", [("cdbd98", 0.26, 1.0), ("9c855d", 0.26, 0.9), ("8a7048", 0.13, 0.7), ("6d573b", 0.05, 0.45)]),
    "arctic": ("e3e7e8", [("d0d6d8", 0.30, 1.1), ("aeb8bc", 0.17, 0.8), ("828d92", 0.06, 0.5)]),
}

# What goes with each: straps and pouches, boots, soles
WEBBING = {"woodland": "565b40", "desert": "a18b64", "arctic": "c6cbcb"}
BOOTS = {"woodland": "4b3b2b", "desert": "97794f", "arctic": "a3a8a6"}
SOLES = {"woodland": "25221e", "desert": "4f4230", "arctic": "565a5b"}

# Vehicles wear broad strokes of paint instead: the coat, and the two colours sprayed over it
STROKES = {"woodland": ("59633f", "57442f", "2a2b27"), "desert": ("b39d74", "86693f", "d0c09a"), "arctic": ("dfe4e5", "9ba6ab", "5f6b70")}


def pattern(name: str, seed: int, size: float, stretch=(1.0, 1.0, 1.0)):
    """The colour at each place. ``stretch`` makes the blotches longer along an axis."""
    rng = np.random.default_rng(seed)
    base, layers = PATTERNS[name]
    fields = []
    for colour, share, scale in layers:
        waves = []
        for strength, finer, count in ((1.0, 1.0, 9), (0.55, 2.3, 7)):
            for _ in range(count):
                way = rng.normal(size=3)
                way *= math.tau * finer * rng.uniform(0.6, 1.3) / (np.linalg.norm(way) * 2.2 * size * scale)
                waves.append((strength, way / np.array(stretch), rng.uniform(0, math.tau)))
        # A sum of waves is spread like a bell curve, so its share of the surface is known
        spread = math.sqrt(sum(s * s for s, _, _ in waves) / 2)
        fields.append((rgb(colour), waves, NormalDist(0, spread).inv_cdf(1 - share)))

    def at(x, y, z):
        x, y, z = np.broadcast_arrays(x, y, z)
        out = np.empty(x.shape + (3,), np.float32)
        out[:] = rgb(base)
        for colour, waves, least in fields:
            out[sum(s * np.sin(k[0] * x + k[1] * y + k[2] * z + p) for s, k, p in waves) > least] = colour
        return out
    return at
