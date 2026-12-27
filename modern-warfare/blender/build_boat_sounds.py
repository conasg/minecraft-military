"""
Synthesises the water rushing along a boat's hull, as one loop that BoatSound makes louder and higher with speed.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_boat_sounds.py
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402

from build_truck_sounds import N, level, save, shaped  # noqa: E402


def swell(rng, lo: float, hi: float, depth: float) -> np.ndarray:
    """Slow changes in loudness, as no two waves are alike."""
    return np.maximum(0.15, 1 + depth * shaped(rng.standard_normal(N), lo, hi))


def main() -> None:
    rng = np.random.default_rng(1852)
    # The hull drumming on the water, the rush along its sides, and the hiss of the spray falling back
    drum = shaped(rng.standard_normal(N), 45, 220) * swell(rng, 1.0, 5.0, 0.45)
    rush = shaped(rng.standard_normal(N), 260, 1500) * swell(rng, 0.8, 4.0, 0.28)
    hiss = shaped(rng.standard_normal(N), 1800, 6500) * swell(rng, 0.8, 6.0, 0.30)
    wave = np.tanh(level(level(drum) * 0.75 + level(rush) * 0.80 + level(hiss) * 0.42) * 0.6)
    save("boat_wash", wave / np.max(np.abs(wave)) * 0.9)


main()
