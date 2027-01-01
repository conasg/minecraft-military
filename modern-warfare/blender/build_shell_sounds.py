"""
Builds the sounds of smoke, illumination and tungsten shells. Needs only what Blender has:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_shell_sounds.py
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402

from build_launch_sounds import RATE, band, crackle, envelope, save, sweep  # noqa: E402


def pop(s: float) -> np.ndarray:
    """A small charge inside a steel shell, high up: a soft thump with a puff after it and no crack."""
    thump = sweep(s, 210, 58, 26) * envelope(s, [(0, 0), (.004, 1), (.06, .55), (.22, 0), (s, 0)])
    puff = band(s, 140, 1500, -5) * envelope(s, [(0, 0), (.005, .9), (.07, .4), (.35, .08), (min(1.0, s - .1), 0), (s, 0)])
    return thump * 1.1 + puff


def waver(s: float, *parts: tuple) -> np.ndarray:
    """Whole turns in the loop, so that it has no seam."""
    t = np.arange(int(RATE * s)) / RATE
    return 1 + sum(a * np.sin(2 * np.pi * t * k / s + k) for k, a in parts)


def main() -> None:
    s = 1.8  # the canisters tumble out behind the pop
    away = band(s, 90, 700, -5) * envelope(s, [(0, 0), (.05, .3), (.4, .12), (1.5, 0), (s, 0)])
    save("smoke_shell_opens", pop(s) + away, 0.9)

    s = 1.5  # thousands of tungsten balls hit the ground almost at once, those further out a little later
    fall = envelope(s, [(0, 0), (.008, 1), (.05, .8), (.16, .34), (.45, .10), (1.3, 0), (s, 0)])
    save("tungsten_hail", (crackle(s, 2600, 700, 7000) + band(s, 250, 3200, -4) * .8) * fall, 0.9)

    s = 2.6  # the magnesium catches: a rush that swells and settles into the burning
    rush = band(s, 500, 5200, -4) * envelope(s, [(0, 0), (.10, 0), (.32, .75), (.8, .34), (2.3, 0), (s, 0)])
    save("flare_lights", pop(s) + rush * .6, 0.9)

    s = 4.0
    save("flare_burns", (band(s, 1500, 6500, -4) * .7 + band(s, 220, 1100, -4) * .45 + crackle(s, 90, 1500, 6000) * .25)
         * waver(s, (3, .10), (7, .07), (17, .05)), 0.5)
    save("smoke_canister", (band(s, 300, 2400, -4) + band(s, 2400, 7500, -4) * .4) * waver(s, (5, .10), (11, .07), (19, .05)), 0.42)


main()
