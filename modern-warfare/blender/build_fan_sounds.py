"""
Synthesises the surveillance drone as two loops: its fan and small engine close by, and the drone that carries far.
FanSound mixes them and follows the fan's speed.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_fan_sounds.py
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402

from build_rotor_sounds import finish, hum  # noqa: E402
from build_truck_sounds import N, RATE, level, shaped  # noqa: E402

T = np.arange(N) / N
# Turns a second. Five blades go past six struts, and that chord is what one hears of a fan in a ring.
FAN = 62


def wander(rng, per_second: float, much: float) -> np.ndarray:
    """A slow, even drift in loudness, so that a steady note does not sound like a test tone."""
    seconds = N / RATE
    return 1 + much * sum(np.sin(2 * np.pi * round(seconds * per_second * k) * T + rng.uniform(0, 6.28)) for k in (1, 1.7, 2.6)) / 3


def main() -> None:
    rng = np.random.default_rng(300)
    turns = N / RATE * FAN
    chord = hum(turns, ((1, 0.25), (5, 1.0), (6, 0.35), (10, 0.42), (15, 0.2), (20, 0.1)))
    # A two-stroke with two cylinders that fire together, geared to the fan: a low, slightly uneven growl
    growl = hum(turns, ((1, 0.7), (2, 1.0), (3, 0.45), (4, 0.5), (6, 0.25), (8, 0.18)))
    air = level(shaped(rng.standard_normal(N), 350, 2600))
    hiss = level(shaped(rng.standard_normal(N), 2600, 7500))
    finish("fan_near", chord * 0.55 * wander(rng, 0.8, 0.25) + growl * 0.5 * wander(rng, 1.3, 0.3) + air * 0.62 + hiss * 0.22, 0.7)
    finish("fan_far", growl * 0.9 * wander(rng, 0.45, 0.5) + chord * 0.28 * wander(rng, 0.6, 0.5) + level(shaped(rng.standard_normal(N), 70, 420)) * 0.35, 0.65)


main()
