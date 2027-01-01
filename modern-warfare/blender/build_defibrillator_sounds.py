"""
Synthesises the two sounds of the defibrillator: the whine of its capacitor as it charges, with two notes when it is ready, and the
shock, a dull thump of the body with a short crack. Needs only what Blender ships with:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \\
        --python modern-warfare/blender/build_defibrillator_sounds.py
"""

from pathlib import Path

import aud
import numpy as np

RATE = 44100
OUT = Path(__file__).resolve().parents[1] / "fabric/src/main/resources/assets/modern_warfare/sounds"

rng = np.random.default_rng(112)


def save(name: str, wave: np.ndarray, level: float) -> None:
    wave = (wave / np.max(np.abs(wave)) * level).astype(np.float32).reshape(-1, 1)
    aud.Sound.buffer(wave, RATE).write(str(OUT / f"{name}.ogg"), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG, aud.CODEC_VORBIS, 112000)
    print(f"{name}: {len(wave) / RATE:.2f} s")


def charge() -> np.ndarray:
    """As long as the charging in the game: 30 ticks."""
    t = np.arange(int(RATE * 1.5)) / RATE
    rise = 1 - np.exp(-t / 0.55)
    phase = 2 * np.pi * np.cumsum(420 + 2100 * rise) / RATE
    whine = (np.sin(phase) + 0.30 * np.sin(2 * phase) + 0.10 * np.sin(3 * phase)) * (1 + 0.10 * np.sin(2 * np.pi * 100 * t))
    whine *= np.clip(t / 0.10, 0, 1) * (0.45 + 0.55 * rise) * np.clip((1.30 - t) / 0.08, 0, 1)
    for at in (1.16, 1.33):
        on = np.clip(t - at, 0, None)
        whine += 0.9 * (t >= at) * np.clip(on / 0.004, 0, 1) * np.exp(-on / 0.05) * np.sin(2 * np.pi * 1760 * on)
    return whine * np.clip((1.5 - t) / 0.02, 0, 1)


def shock() -> np.ndarray:
    t = np.arange(int(RATE * 0.7)) / RATE
    thump = np.sin(2 * np.pi * (62 * t + 1.6 * (1 - np.exp(-t / 0.03)))) * np.exp(-t / 0.10) * np.clip(t / 0.002, 0, 1)
    hiss = np.cumsum(rng.standard_normal(len(t)))
    hiss = hiss - np.convolve(hiss, np.ones(60) / 60, "same")
    crack = hiss / np.std(hiss) * np.exp(-t / 0.018)
    buzz = np.sign(np.sin(2 * np.pi * 100 * t)) * np.exp(-t / 0.05) * 0.25
    cloth = np.convolve(rng.standard_normal(len(t)), np.ones(25) / 25, "same") * np.exp(-((t - 0.16) / 0.07) ** 2) * 1.2
    return (thump + 0.30 * crack + buzz + cloth) * np.clip((0.7 - t) / 0.1, 0, 1)


save("defibrillator_charge", charge(), 0.5)
save("defibrillator_shock", shock(), 0.9)
