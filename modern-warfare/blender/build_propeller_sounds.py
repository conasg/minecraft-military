"""
Synthesises the combat drone as two loops: its propeller and small engine close by, and the drone that carries far.
FanSound mixes them and follows the propeller's speed.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_propeller_sounds.py
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402

from build_rotor_sounds import finish, hum  # noqa: E402
from build_truck_sounds import N, RATE, level, shaped  # noqa: E402

T = np.arange(N) / N
# Turns a second. Two blades, so the propeller hums at twice this. Four cylinders fire twice for each turn of an engine
# that is geared down by about two and a half.
PROP = 37
ENGINE = PROP * 2.43


def wander(rng, per_second: float, much: float) -> np.ndarray:
    """A slow, even drift in loudness, so that a steady note does not sound like a test tone."""
    seconds = N / RATE
    return 1 + much * sum(np.sin(2 * np.pi * round(seconds * per_second * k) * T + rng.uniform(0, 6.28)) for k in (1, 1.7, 2.6)) / 3


def main() -> None:
    rng = np.random.default_rng(912)
    seconds = N / RATE
    blades = hum(seconds * PROP, ((1, 0.12), (2, 1.0), (4, 0.55), (6, 0.30), (8, 0.17), (10, 0.09)))
    engine = hum(seconds * ENGINE, ((0.5, 0.35), (1, 0.45), (2, 1.0), (3, 0.28), (4, 0.42), (6, 0.18), (8, 0.08)))
    # The propeller cuts air that the body and the wings have stirred
    wash = level(shaped(rng.standard_normal(N), 160, 1100)) * (1 + 0.22 * np.sin(2 * np.pi * round(seconds * PROP * 2) * T))
    air = level(shaped(rng.standard_normal(N), 1100, 3600))
    finish("propeller_near", blades * 0.62 * wander(rng, 0.7, 0.2) + engine * 0.55 * wander(rng, 1.1, 0.22) + wash * 0.40 + air * 0.13, 0.72)
    # The A400M: eight long blades on each of four engines, not quite in step, over the whine of the turbines
    turn, blades8 = 13.0, 8
    big = sum(hum(seconds * (turn + d) * blades8, ((1, 1.0), (2, 0.50), (3, 0.24), (4, 0.10))) for d in (0.0, 0.045, 0.11, 0.17)) / 4
    slow = hum(seconds * turn, ((1, 0.5), (2, 0.4), (4, 0.6)))
    whine = hum(seconds * 1130, ((1, 1.0), (1.5, 0.35))) * wander(rng, 0.5, 0.3)
    rush = level(shaped(rng.standard_normal(N), 90, 700)) * (1 + 0.18 * np.sin(2 * np.pi * round(seconds * turn * blades8) * T))
    hiss = level(shaped(rng.standard_normal(N), 900, 3200))
    finish("turboprop_near", big * 0.95 + slow * 0.16 + whine * 0.05 + rush * 0.60 + hiss * 0.16, 0.80)
    finish("turboprop_far", big * 0.90 * wander(rng, 0.3, 0.35) + level(shaped(rng.standard_normal(N), 45, 260)) * 0.55, 0.72)
    finish("propeller_far", blades * 0.75 * wander(rng, 0.35, 0.45) + engine * 0.45 * wander(rng, 0.5, 0.5) + level(shaped(rng.standard_normal(N), 60, 340)) * 0.3, 0.65)


main()
