"""
Synthesises the truck's engine, a big six-cylinder diesel, as three loops: idling, pulling, and flat out. The game
fades between them (VehicleSound), so none is ever sped up far. Speeding one loop up would raise the exhaust's own
deep notes with it, and a truck would turn into a strimmer.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_truck_sounds.py
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import aud  # noqa: E402
import numpy as np  # noqa: E402

from mesh_kit import ASSETS  # noqa: E402

RATE = 44100
CYLINDERS = 6
# Bangs per second in each loop. Must match VehicleSound.
LOOPS = {"truck_engine_idle": 28.0, "truck_engine_mid": 50.0, "truck_engine_high": 88.0}
# The exhaust, block and cab ring at these notes whatever the engine speed: (hertz, seconds, loudness)
BODY = ((46, 0.060, 0.8), (78, 0.050, 0.9), (118, 0.036, 1.0), (176, 0.026, 0.9), (265, 0.018, 0.65), (410, 0.010, 0.3))


def shaped(rng, n: int, lo: float, hi: float) -> np.ndarray:
    freqs = np.fft.rfftfreq(n, 1 / RATE)
    gain = 1 / (1 + (lo / np.maximum(freqs, 1)) ** 4) / (1 + (freqs / hi) ** 4)
    out = np.fft.irfft(np.fft.rfft(rng.standard_normal(n)) * gain, n)
    return out / np.std(out)


def around(signal: np.ndarray, response: np.ndarray) -> np.ndarray:
    """Convolution that wraps round, so that the loop has no seam."""
    return np.fft.irfft(np.fft.rfft(signal) * np.fft.rfft(response, len(signal)), len(signal))


def engine(name: str, firing: float) -> None:
    rng = np.random.default_rng(int(firing))
    turns = round(3.2 * firing / CYLINDERS)
    bangs = turns * CYLINDERS
    n = int(RATE * bangs / firing)
    # Each cylinder has its own strength, which gives the slow lope under the beat; no two bangs are quite alike.
    strength = np.tile(1 + np.array([0.22, -0.12, 0.05, -0.20, 0.13, -0.08]), turns) * rng.normal(1, 0.07, bangs)
    when = (np.arange(bangs) + rng.normal(0, 0.018, bangs)) * n / bangs
    beats = np.zeros(n)
    np.add.at(beats, np.round(when).astype(int) % n, strength)

    t = np.arange(int(RATE * 0.4)) / RATE
    body = sum(loud * np.sin(2 * np.pi * hz * t) * np.exp(-t / ring) for hz, ring, loud in BODY)
    body *= 1 - np.exp(-t / 0.0015)
    exhaust = around(beats, body)
    exhaust /= np.std(exhaust)

    puff = around(beats, np.exp(-t / 0.012) * (1 - np.exp(-t / 0.002)))
    puff /= np.max(puff)
    knock = around(beats, np.exp(-t / 0.0035))
    knock /= np.max(knock)
    rush = shaped(rng, n, 90, 420) * puff
    clatter = shaped(rng, n, 700, 1900) * knock
    wave = exhaust + rush * 0.45 + clatter * (0.20 if firing < 40 else 0.13) + shaped(rng, n, 60, 260) * 0.10

    wave = np.tanh(wave / np.std(wave) * 0.55)
    wave = (wave / np.max(np.abs(wave)) * 0.85).astype(np.float32).reshape(-1, 1)
    path = ASSETS / "sounds" / f"{name}.ogg"
    aud.Sound.buffer(wave, RATE).write(str(path), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG,
                                       aud.CODEC_VORBIS, 128000)
    print(path.name, round(n / RATE, 2), "s")


for loop, speed in LOOPS.items():
    engine(loop, speed)
