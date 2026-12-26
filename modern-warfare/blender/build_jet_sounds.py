"""
Synthesises a jet fighter as five loops: the roar behind it, its rumble from far away, the whine of the compressor in front,
the afterburner, and the wind over the canopy for whoever sits inside. JetSound mixes them.

A jet is noise from end to end. Nothing here repeats at a steady beat and nothing is a tap: the afterburner's crackle comes
from squeezing the noise so that its pushes are short and hard and its pulls long and soft, as measured behind real ones.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_jet_sounds.py
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402

from build_truck_sounds import N, RATE, filtered, level, save, shaped  # noqa: E402

T = np.arange(N) / N
RNG = np.random.default_rng(39)


def noise(lo: float, hi: float) -> np.ndarray:
    return shaped(RNG.standard_normal(N), lo, hi)


def drift(slowest: int, quickest: int, depth: float) -> np.ndarray:
    """Something that swells and sinks without a pattern. Whole turns of each wave fit the loop, so it has no seam."""
    waves = sum(np.sin(2 * np.pi * (k * T + RNG.random())) / np.sqrt(k) for k in range(slowest, quickest))
    return 1 + depth * waves / np.max(np.abs(waves))


def falling(signal: np.ndarray, corner: float) -> np.ndarray:
    """Loses its high notes gently, as big and distant noises do."""
    return level(filtered(signal, lambda f: 1 / (1 + (f / corner) ** 1.6)))


def finish(name: str, wave: np.ndarray, drive: float = 0.6) -> None:
    wave = np.tanh(level(wave - np.mean(wave)) * drive)
    save(name, wave / np.max(np.abs(wave)) * 0.9)


def main() -> None:
    seconds = N / RATE
    roar = falling(noise(55, 5200), 420) * drift(1, 9, 0.22) + noise(45, 170) * 0.55 * drift(2, 14, 0.35) + noise(900, 3600) * 0.13
    finish("jet_roar", roar)

    finish("jet_far", falling(noise(32, 700), 150) * drift(1, 7, 0.45) + noise(28, 90) * 0.5 * drift(1, 6, 0.5))

    # The fan's note and those beside it lie close together and are never quite steady, over a wash of air
    whine = np.zeros(N)
    for hertz, loud in ((1240, 0.6), (1251, 0.4), (2480, 0.5), (2497, 0.35), (3725, 0.22), (4960, 0.12)):
        sway = sum(np.sin(2 * np.pi * (k * T + RNG.random())) / k for k in (1, 2, 3))
        whine += loud * np.sin(2 * np.pi * round(hertz * seconds) * T + 1.5 * sway)
    finish("jet_whine", level(whine) * 0.55 + noise(1500, 6500) * 0.75 + noise(300, 1200) * 0.45)

    deep = falling(noise(30, 2600), 240) * drift(3, 30, 0.30)
    squeezed = np.exp(0.55 * level(falling(noise(40, 3000), 500)))
    finish("jet_burner", deep + level(squeezed - np.mean(squeezed)) * 0.8 + noise(25, 80) * 0.5 * drift(2, 12, 0.4), 0.8)

    finish("jet_wind", falling(noise(160, 5000), 700) * drift(1, 11, 0.25) + noise(1800, 5200) * 0.10)


main()
