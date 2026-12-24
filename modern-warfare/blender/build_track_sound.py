"""
Synthesises the clatter of a tracked vehicle, at the speed TrackSound.RECORDED. The game speeds it up and slows it down.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_track_sound.py
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402

from build_truck_sounds import N, RATE, around, beaten, level, save, shaped  # noqa: E402

SPEED = 6.0  # blocks per second
LINK = 0.147


def ringing(notes):
    """Steel struck: a few notes that die away at once."""
    return lambda t: sum(loud * np.sin(2 * np.pi * hz * t) * np.exp(-t / fades) for hz, loud, fades in notes)


def tracks() -> None:
    rng = np.random.default_rng(41)
    count = round(N / RATE * SPEED / LINK)
    each = N / count
    # Links land one after another, never quite evenly, on both sides of the vehicle
    out = np.zeros(N)
    for side in range(2):
        at = (np.arange(count) + 0.5 * side + rng.normal(0, 0.13, count)) * each
        strike = beaten(at, rng.uniform(0.35, 1.0, count))
        out += around(strike, ringing(((210, 1.0, 0.012), (470, 0.7, 0.010), (890, 0.35, 0.007), (1630, 0.14, 0.004))))
    clatter = level(out)
    # Now and then one knocks on the hull or a wheel
    knocks = beaten(rng.uniform(0, N, 13), rng.uniform(0.4, 1.0, 13))
    clank = level(around(knocks, ringing(((330, 1.0, 0.05), (742, 0.6, 0.04), (1180, 0.35, 0.03)))))
    rumble = shaped(rng.standard_normal(N), 35, 150)
    grit = shaped(rng.standard_normal(N), 250, 1100)
    wave = np.tanh((rumble * 0.75 + clatter * 0.55 + grit * 0.22 + clank * 0.16) * 0.5)
    save("track_clatter", wave / np.max(np.abs(wave)) * 0.85)


tracks()
