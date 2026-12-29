"""
Synthesises what is heard of a drone jammer: the hum of its fans and transformers while it is on, which loops without a seam, and
the two soft notes it gives when it is ready. The radio itself makes no sound. Needs only what Blender ships with:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_jammer_sounds.py
"""

from pathlib import Path

import aud
import numpy as np

RATE = 44100
OUT = Path(__file__).resolve().parents[1] / "fabric/src/main/resources/assets/modern_warfare/sounds"

rng = np.random.default_rng(433)


def save(name: str, wave: np.ndarray, level: float) -> None:
    wave = (wave / np.max(np.abs(wave)) * level).astype(np.float32).reshape(-1, 1)
    aud.Sound.buffer(wave, RATE).write(str(OUT / f"{name}.ogg"), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG, aud.CODEC_VORBIS, 112000)
    print(f"{name}: {len(wave) / RATE:.2f} s")


def hum(seconds: float = 4.0) -> np.ndarray:
    """All notes fit into it a whole number of times. Pairs that lie close together make it breathe slowly."""
    n = int(RATE * seconds)
    t = np.arange(n) / RATE
    notes = ((100, 1.0), (100.5, 0.55), (200, 0.45), (200.75, 0.30), (300, 0.12), (620, 0.10), (621, 0.08), (1240, 0.025))
    tone = sum(a * np.sin(2 * np.pi * f * t + i) for i, (f, a) in enumerate(notes))
    freqs = np.fft.rfftfreq(n, 1 / RATE)
    air = np.fft.rfft(rng.standard_normal(n)) / np.sqrt(1 + (freqs / 900) ** 2) * (freqs / 250) / np.sqrt(1 + (freqs / 250) ** 2)
    air = np.fft.irfft(air, n)
    return tone / np.std(tone) + 0.28 * air / np.std(air)


def start() -> np.ndarray:
    t = np.arange(int(RATE * 0.42)) / RATE
    wave = np.zeros_like(t)
    for at, f in ((0.0, 660), (0.13, 990)):
        on = np.clip(t - at, 0, None)
        swell = np.clip(on / 0.012, 0, 1) * np.exp(-on / 0.075)
        wave += swell * (np.sin(2 * np.pi * f * on) + 0.18 * np.sin(4 * np.pi * f * on))
    return wave * np.cos(np.linspace(0, np.pi / 2, len(t))) ** 0.5


save("jammer_hum", hum(), 0.6)
save("jammer_start", start(), 0.5)
