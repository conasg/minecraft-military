"""
Synthesises a helicopter at full speed as three loops: the blades close by, their beat from far away, and the engines.
RotorSound mixes them and slows them down with the rotor.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_rotor_sounds.py
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402

from build_truck_sounds import N, RATE, filtered, level, save, shaped  # noqa: E402

# Four blades, 4.7 turns a second. A whole number of turns fits the loop, so it has no seam.
BEATS = 56
T = np.arange(N) / N


def beat(sharp: float, uneven, beats: int = BEATS) -> np.ndarray:
    """A smooth swell each time a blade comes round, never a tap: a tap repeated like this sounds like a motor boat."""
    phase = T * beats
    strength = np.array(uneven)[np.floor(phase).astype(int) % len(uneven)]
    near = (phase % 1.0) - 0.5
    return strength * np.exp(-(near / sharp) ** 2)


def thump(hertz, sharp: float, uneven=(1.0, 0.93, 1.04, 0.96), beats: int = BEATS) -> np.ndarray:
    """The pressure of a blade going by: pushed up, then sucked down, with no ringing after it."""
    push = np.gradient(beat(sharp, uneven, beats))
    return level(filtered(push - np.mean(push), lambda f: 1 / (1 + (hertz[0] / np.maximum(f, 1)) ** 2) / (1 + (f / hertz[1]) ** 4)))


def hum(turns: float, notes) -> np.ndarray:
    return level(sum(loud * np.sin(2 * np.pi * round(turns * k) * T + k) for k, loud in notes))


def finish(name: str, wave: np.ndarray, drive: float) -> None:
    wave = np.tanh(level(wave - np.mean(wave)) * drive)
    save(name, wave / np.max(np.abs(wave)) * 0.9)


def tandem() -> None:
    """
    Two rotors of three blades that pass through each other, 3.7 turns a second. The front one's blades cut the wash of the
    one behind and slap harder, so every second beat is the strong one: the "wokka wokka" that it is known for.
    """
    rng = np.random.default_rng(47)
    beats, slap = 66, (1.0, 0.52, 0.95, 0.56, 1.03, 0.50)
    swish = beat(0.26, slap, beats)
    low = shaped(rng.standard_normal(N), 45, 220) * (0.30 + swish)
    air = shaped(rng.standard_normal(N), 260, 1200) * (0.20 + swish)
    high = shaped(rng.standard_normal(N), 1200, 3600) * (0.3 + 0.7 * swish)
    gears = hum(N / RATE, ((620, 0.6), (1240, 0.3), (935, 0.35)))
    finish("tandem_rotor_blades", thump((14, 150), 0.15, slap, beats) * 1.35 + level(low) * 0.75 + level(air) * 0.40 + level(high) * 0.08 + gears * 0.10, 0.85)
    finish("tandem_rotor_far", thump((12, 85), 0.19, slap, beats) * 1.35 + level(shaped(rng.standard_normal(N), 35, 130) * (0.25 + swish)) * 0.5, 0.8)


def main() -> None:
    tandem()
    rng = np.random.default_rng(64)
    swish = beat(0.24, (1.0, 0.9, 1.06, 0.95))
    low = shaped(rng.standard_normal(N), 60, 260) * (0.35 + swish)
    air = shaped(rng.standard_normal(N), 300, 1500) * (0.22 + swish)
    high = shaped(rng.standard_normal(N), 1500, 4200) * (0.3 + 0.7 * swish)
    # The tail rotor turns five times as fast, and its buzz lies over the beat
    tail = hum(BEATS / 4 * 5, ((4, 1.0), (8, 0.55), (12, 0.25), (16, 0.12)))
    finish("rotor_blades", thump((18, 170), 0.13) * 1.15 + level(low) * 0.65 + level(air) * 0.42 + level(high) * 0.10 + tail * 0.22, 0.75)
    finish("rotor_far", thump((16, 95), 0.17) * 1.2 + level(shaped(rng.standard_normal(N), 40, 150) * (0.3 + swish)) * 0.5, 0.7)
    seconds = N / RATE
    whine = hum(seconds, ((1180, 0.5), (2360, 0.22), (3010, 0.35), (5480, 0.16)))
    second = hum(seconds, ((1194, 0.5), (2391, 0.2), (3032, 0.3)))
    roar = shaped(rng.standard_normal(N), 180, 900)
    hiss = shaped(rng.standard_normal(N), 1800, 7000)
    finish("rotor_turbine", roar * 0.7 + hiss * 0.5 + whine * 0.30 + second * 0.22, 0.6)


if __name__ == "__main__":
    main()
