"""
Synthesises the air-raid siren: one slow rise and fall that loops without a seam. Needs only what Blender ships with:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_siren_sound.py
"""

from pathlib import Path

import aud
import numpy as np

RATE = 44100
SECONDS = 7.0
LOW, HIGH = 290.0, 520.0  # the wail's bottom and top, in Hz
OUT = Path(__file__).resolve().parents[1] / "fabric/src/main/resources/assets/modern_warfare/sounds/siren.ogg"

rng = np.random.default_rng(1940)
n = int(RATE * SECONDS)
t = np.arange(n) / n


def lowpass_loop(wave: np.ndarray, hz: float, order: int) -> np.ndarray:
    freqs = np.fft.rfftfreq(n, 1 / RATE)
    return np.fft.irfft(np.fft.rfft(wave) / np.sqrt(1 + (freqs / hz) ** (2 * order)), n)


def rotor(pitch: np.ndarray) -> np.ndarray:
    """A spinning chopper. Rounded off to a whole number of turns, so the end meets the start."""
    turns = np.cumsum(pitch) / RATE
    phase = turns * round(turns[-1]) / turns[-1]
    # Overtones fade quickly: that is the difference between a horn and a buzzer.
    return sum(np.sin(2 * np.pi * k * phase + k) / k ** 1.75 for k in range(1, 13))


# The motor speeds up quickly at first and then strains; let go, it slows the same way.
rise = 0.46
speed = np.where(t < rise, (1 - np.exp(-3.0 * t / rise)) / (1 - np.exp(-3.0)),
                 (np.exp(-2.2 * (t - rise) / (1 - rise)) - np.exp(-2.2)) / (1 - np.exp(-2.2)))
speed = lowpass_loop(speed, 1.6, 2)
pitch = LOW + (HIGH - LOW) * speed

dry = rotor(pitch) + 0.55 * rotor(pitch * 5 / 6)  # two rows of ports, a minor third apart
air = lowpass_loop(rng.standard_normal(n), 1800, 1)
dry += 0.05 * air / np.std(air)
dry *= 0.62 + 0.38 * speed  # slower is quieter
dry = lowpass_loop(dry, 2600, 1)

# The sound rolling round a town: a long soft echo, wrapped round the loop.
tail = np.zeros(n)
length = int(RATE * 2.4)
tail[:length] = rng.standard_normal(length) * np.exp(-np.arange(length) / RATE * 2.6)
tail[: int(RATE * 0.03)] = 0
wet = np.fft.irfft(np.fft.rfft(dry) * np.fft.rfft(tail), n)
wave = dry / np.std(dry) + 0.38 * lowpass_loop(wet / np.std(wet), 1400, 1)
wave = (wave / np.max(np.abs(wave)) * 0.8).astype(np.float32).reshape(-1, 1)

aud.Sound.buffer(wave, RATE).write(str(OUT), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32,
                                   aud.CONTAINER_OGG, aud.CODEC_VORBIS, 112000)
print(OUT.name, SECONDS, "s, seam", float(abs(wave[0, 0] - wave[-1, 0])))
