"""
Synthesises what an aircraft's crew hear in their headphones when something is after them. Needs only what Blender ships with:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_warning_sounds.py
"""

from pathlib import Path

import aud
import numpy as np

RATE = 44100
OUT = Path(__file__).resolve().parents[1] / "fabric/src/main/resources/assets/modern_warfare/sounds"


def tone(hz: float, seconds: float, edge: float) -> np.ndarray:
    """An electronic note: a few odd overtones, with soft ends so that it does not click."""
    t = np.arange(int(RATE * seconds)) / RATE
    wave = sum(np.sin(2 * np.pi * hz * k * t) / k ** 1.6 for k in (1, 3, 5))
    return wave * np.clip(np.minimum(t, seconds - t) / 0.004, 0, 1) * np.exp(-t * edge)


def gap(seconds: float) -> np.ndarray:
    return np.zeros(int(RATE * seconds))


def save(name: str, parts: list, peak: float) -> None:
    wave = np.concatenate(parts + [gap(0.02)])
    wave = (wave / np.max(np.abs(wave)) * peak).astype(np.float32).reshape(-1, 1)
    aud.Sound.buffer(wave, RATE).write(str(OUT / f"{name}.ogg"), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32,
                                       aud.CONTAINER_OGG, aud.CODEC_VORBIS, 128000)
    print(name, round(len(wave) / RATE, 2), "s")


# A radar has found them: two soft rising notes, once
save("warning_radar", [tone(880, 0.09, 6), gap(0.04), tone(1175, 0.16, 9)], 0.45)
# Somebody aims a missile: a steady low warble, repeated
save("warning_lock", [tone(740, 0.11, 2), tone(620, 0.11, 2)], 0.6)
# A missile is coming: short, high and hard, faster and faster. Never longer than the shortest wait between two
save("warning_missile", [tone(1480, 0.045, 2), tone(1865, 0.05, 2)], 0.8)
