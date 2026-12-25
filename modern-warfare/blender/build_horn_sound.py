"""
Synthesises a lorry's horn: two steel diaphragms, a third apart, struck by their own buzzers. Needs only what Blender has:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_horn_sound.py
"""

from pathlib import Path

import aud
import numpy as np

RATE = 44100
HELD, SECONDS = 0.55, 1.1
OUT = Path(__file__).resolve().parents[1] / "fabric/src/main/resources/assets/modern_warfare/sounds/truck_horn.ogg"

n = int(RATE * SECONDS)
t = np.arange(n) / RATE
rng = np.random.default_rng(998)


def lowpass(wave: np.ndarray, hz: float, order: int) -> np.ndarray:
    freqs = np.fft.rfftfreq(n, 1 / RATE)
    return np.fft.irfft(np.fft.rfft(wave) / np.sqrt(1 + (freqs / hz) ** (2 * order)), n)


def diaphragm(hz: float) -> np.ndarray:
    # It comes up to pitch as the current builds, and its bell favours the notes round 2 kHz
    phase = np.cumsum(hz * (1 - 0.05 * np.exp(-t / 0.018))) / RATE
    out = np.zeros(n)
    for k in range(1, 22):
        bell = 0.35 + np.exp(-((k * hz - 2000) / 1100) ** 2)
        out += np.sin(2 * np.pi * k * phase + 0.7 * k * k) * bell / k ** 0.75
    return out / np.std(out)


held = np.clip(t / 0.012, 0, 1) * np.where(t < HELD, 1.0, np.exp(-(t - HELD) / 0.022))
dry = (diaphragm(335) + 0.85 * diaphragm(420)) * held
tail = rng.standard_normal(n) * np.exp(-t / 0.13) * (t > 0.012)
wet = np.fft.irfft(np.fft.rfft(dry, 2 * n) * np.fft.rfft(tail, 2 * n), 2 * n)[:n]
wave = lowpass(dry / np.std(dry) + 0.16 * wet / np.std(wet), 5200, 2) * np.clip((SECONDS - t) / 0.1, 0, 1)
wave = (np.tanh(wave / np.max(np.abs(wave)) * 1.6) * 0.85).astype(np.float32).reshape(-1, 1)
aud.Sound.buffer(wave, RATE).write(str(OUT), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG,
                                   aud.CODEC_VORBIS, 112000)
print(OUT.name)
