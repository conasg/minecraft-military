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
# How the exhaust pipe and the engine block colour a bang: (hertz, width in hertz, loudness). They are wide on purpose.
# A narrow one rings on as a clear note that dies away, and a row of those sounds like bubbles, not like an engine.
EXHAUST = ((62, 60, 1.0), (125, 110, 1.0), (240, 200, 0.75), (430, 360, 0.5))
BLOCK = ((780, 500, 0.8), (1350, 800, 1.0), (2300, 1300, 0.75), (3700, 2200, 0.35))


def shaped(rng, n: int, lo: float, hi: float) -> np.ndarray:
    freqs = np.fft.rfftfreq(n, 1 / RATE)
    gain = 1 / (1 + (lo / np.maximum(freqs, 1)) ** 4) / (1 + (freqs / hi) ** 4)
    out = np.fft.irfft(np.fft.rfft(rng.standard_normal(n)) * gain, n)
    return out / np.std(out)


def around(signal: np.ndarray, response: np.ndarray) -> np.ndarray:
    """Convolution that wraps round, so that the loop has no seam."""
    return np.fft.irfft(np.fft.rfft(signal) * np.fft.rfft(response, len(signal)), len(signal))


def level(signal: np.ndarray) -> np.ndarray:
    return signal / np.std(signal)


def coloured(signal: np.ndarray, bands) -> np.ndarray:
    freqs = np.fft.rfftfreq(len(signal), 1 / RATE)
    gain = sum(loud / (1 + ((freqs - hz) / (width / 2)) ** 2) for hz, width, loud in bands)
    return np.fft.irfft(np.fft.rfft(signal) * gain, len(signal))


def save(name: str, wave: np.ndarray) -> None:
    n = len(wave)
    wave = np.tanh(wave / np.std(wave) * 0.55)
    wave = (wave / np.max(np.abs(wave)) * 0.85).astype(np.float32).reshape(-1, 1)
    path = ASSETS / "sounds" / f"{name}.ogg"
    aud.Sound.buffer(wave, RATE).write(str(path), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG,
                                       aud.CODEC_VORBIS, 128000)
    print(path.name, round(n / RATE, 2), "s")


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

    t = np.arange(int(RATE * 0.12)) / RATE
    # The exhaust valve opens: a steep front, then the pressure drops away unevenly
    push = around(beats, np.exp(-t / 0.0045) * (1 - np.exp(-t / 0.0004)))
    push -= np.mean(push)
    rough = push * (1 + 0.55 * shaped(rng, n, 40, 900))
    exhaust = level(coloured(rough, EXHAUST))

    # The fuel lights: a crack in the block, never twice the same, a little before the exhaust
    crack = around(np.roll(beats, -int(RATE * 0.004)), np.exp(-t / 0.0016))
    knock = level(coloured(crack * shaped(rng, n, 500, 6000), BLOCK))
    # Valves and injectors tick between the bangs
    ticks = np.zeros(n)
    at = (np.arange(bangs * 2) * 0.5 + 0.27 + rng.normal(0, 0.03, bangs * 2)) * n / bangs
    np.add.at(ticks, np.round(at).astype(int) % n, rng.uniform(0.4, 1, bangs * 2))
    tick = level(around(ticks, np.exp(-t / 0.0009)) * shaped(rng, n, 1800, 7000))
    # Air through the filter, the fan and the turbocharger, louder the faster it turns
    load = (firing - 28) / 60
    air = shaped(rng, n, 250, 3200) * (1 + 0.25 * level(push))
    turbo = shaped(rng, n, 2600 + 1800 * load, 3000 + 2000 * load)

    wave = (exhaust + knock * (0.62 - 0.18 * load) + tick * (0.16 - 0.06 * load)
            + air * (0.10 + 0.20 * load) + turbo * 0.05 * load)
    save(name, wave)


def motor() -> None:
    """An electric pump and the oil it drives, for turning and lifting a launcher."""
    rng = np.random.default_rng(12)
    n = int(RATE * 2.0)
    t = np.arange(n) / RATE
    # Whole numbers of turns, so the loop has no seam
    wobble = 0.012 * np.sin(2 * np.pi * 3 * t) + 0.006 * np.sin(2 * np.pi * 7.5 * t)
    whine = sum(loud * np.sin(2 * np.pi * hz * t + hz * wobble * 0.4)
                for hz, loud in ((196, 1.0), (392, 0.8), (588, 0.45), (784, 0.35), (1372, 0.22), (1960, 0.10)))
    gears = shaped(rng, n, 400, 2600) * (1 + 0.5 * np.sin(2 * np.pi * 49 * t))
    save("launcher_motor", level(whine) * 0.8 + gears * 0.55 + shaped(rng, n, 60, 180) * 0.5)


for loop, speed in LOOPS.items():
    engine(loop, speed)
motor()
