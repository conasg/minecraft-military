"""
Synthesises breath in a respirator: air drawn through the filter, and let out past the rubber flap of the valve. Needs only
what Blender has:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_mask_sounds.py
"""

from pathlib import Path

import aud
import numpy as np

RATE = 44100
OUT = Path(__file__).resolve().parents[1] / "fabric/src/main/resources/assets/modern_warfare/sounds"


def air(rng, n: int, bands) -> np.ndarray:
    """Hiss that the hollows of mask and filter favour at some pitches: (hertz, how wide, how loud)."""
    freqs = np.fft.rfftfreq(n, 1 / RATE)
    shape = sum(loud * np.exp(-((freqs - hz) / wide) ** 2) for hz, wide, loud in bands)
    wave = np.fft.irfft(np.fft.rfft(rng.standard_normal(n)) * shape, n)
    return wave / np.std(wave)


def swell(t: np.ndarray, seconds: float, rise: float, fall: float) -> np.ndarray:
    return np.clip(t / rise, 0, 1) ** 1.5 * np.clip((seconds - t) / fall, 0, 1) ** 1.6


def save(name: str, wave: np.ndarray) -> None:
    wave = (wave / np.max(np.abs(wave)) * 0.8).astype(np.float32).reshape(-1, 1)
    aud.Sound.buffer(wave, RATE).write(str(OUT / f"{name}.ogg"), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG, aud.CODEC_VORBIS, 96000)


for i in (1, 2, 3):
    rng = np.random.default_rng(500 + i)
    seconds = 1.25 + 0.08 * i
    t = np.arange(int(RATE * seconds)) / RATE
    save(f"mask_in_{i}", air(rng, len(t), [(620, 260, 1.0), (1500, 520, 0.55), (3600, 1300, 0.16)]) * swell(t, seconds, 0.45, 0.55))
    seconds = 1.35 + 0.08 * i
    t = np.arange(int(RATE * seconds)) / RATE
    # The flap trembles most as the air starts to push past it
    beat = np.cumsum(31 + 5 * np.sin(2 * np.pi * 1.7 * t + i)) / RATE
    flap = 1 + 0.45 * np.exp(-t / 0.22) * np.sin(2 * np.pi * beat)
    save(f"mask_out_{i}", air(rng, len(t), [(300, 150, 1.0), (820, 300, 0.6), (2100, 700, 0.12)]) * swell(t, seconds, 0.10, 0.95) * flap)
