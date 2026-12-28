"""
Synthesises the launch sounds. Needs only what Blender ships with (numpy and an Ogg encoder):

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_launch_sounds.py
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import aud  # noqa: E402
import numpy as np  # noqa: E402

from mesh_kit import ASSETS  # noqa: E402

RATE = 44100
rng = np.random.default_rng(8080)


def band(seconds: float, lo: float, hi: float, tilt: float = 0.0) -> np.ndarray:
    """Noise between two frequencies, ``tilt`` dB per octave. Wraps round, so it loops cleanly."""
    n = int(RATE * seconds)
    freqs = np.fft.rfftfreq(n, 1 / RATE)
    gain = 1 / (1 + (lo / np.maximum(freqs, 1)) ** 6) / (1 + (freqs / hi) ** 6)
    gain *= np.maximum(freqs, 20) ** (tilt / 6.02) / 1000 ** (tilt / 6.02)
    out = np.fft.irfft(np.fft.rfft(rng.standard_normal(n)) * gain, n)
    return out / np.std(out)


def envelope(seconds: float, points) -> np.ndarray:
    t = np.arange(int(RATE * seconds)) / RATE
    return np.interp(t, [p[0] for p in points], [p[1] for p in points])


def sweep(seconds: float, start: float, end: float, rate: float) -> np.ndarray:
    t = np.arange(int(RATE * seconds)) / RATE
    return np.sin(2 * np.pi * np.cumsum(end + (start - end) * np.exp(-t * rate)) / RATE)


def crackle(seconds: float, density: float, lo: float, hi: float) -> np.ndarray:
    """The tearing, popping edge of a rocket motor."""
    n = int(RATE * seconds)
    hits = (rng.random(n) < density / RATE) * rng.exponential(1.0, n) * rng.choice([-1, 1], n)
    freqs = np.fft.rfftfreq(n, 1 / RATE)
    gain = 1 / (1 + (lo / np.maximum(freqs, 1)) ** 4) / (1 + (freqs / hi) ** 4)
    out = np.fft.irfft(np.fft.rfft(hits) * gain, n)
    return out / np.std(out)


def save(name: str, wave: np.ndarray, peak: float) -> None:
    wave = np.tanh(wave / np.max(np.abs(wave)) * 1.8)
    wave = (wave / np.max(np.abs(wave)) * peak).astype(np.float32).reshape(-1, 1)
    path = ASSETS / "sounds" / f"{name}.ogg"
    aud.Sound.buffer(wave, RATE).write(str(path), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32,
                                       aud.CONTAINER_OGG, aud.CODEC_VORBIS, 128000)
    print(path.name, round(len(wave) / RATE, 2), "s")


def cold_launch() -> None:
    s = 1.9
    thump = sweep(s, 120, 38, 16) * envelope(s, [(0, 0), (.004, 1), (.09, .75), (.38, 0), (s, 0)])
    knock = band(s, 180, 1400) * envelope(s, [(0, 0), (.002, 1), (.03, .3), (.10, 0), (s, 0)])
    rush = band(s, 350, 5200, -4) * envelope(s, [(0, 0), (.02, 1), (.18, .8), (.55, .3), (1.2, .06), (s, 0)])
    hiss = band(s, 3000, 11000) * envelope(s, [(0, 0), (.05, .5), (.3, .45), (1.0, .14), (s, 0)])
    save("cold_launch", thump * 2.2 + knock * .55 + rush * .50 + hiss * .13, 0.92)


def rocket_ignition() -> None:
    s = 4.2
    swell = envelope(s, [(0, 0), (.006, 1), (.05, .72), (.35, 1), (1.1, .7), (2.4, .28), (s, 0)])
    crack = band(s, 500, 7000) * envelope(s, [(0, 0), (.001, 1), (.02, .35), (.07, 0), (s, 0)])
    low = band(s, 35, 190, -2) * swell
    body = band(s, 150, 2200, -4) * swell
    tear = crackle(s, 900, 500, 5200) * swell * envelope(s, [(0, 1), (1.0, .8), (3.0, .2), (s, 0)])
    save("rocket_ignition", crack * 1.1 + low * 1.0 + body * .75 + tear * .5, 0.95)


def rocket_flight() -> None:
    s = 3.0
    t = np.arange(int(RATE * s)) / RATE
    wobble = 1 + .10 * np.sin(2 * np.pi * t * 5 / s) + .07 * np.sin(2 * np.pi * t * 11 / s + 1)
    save("rocket_flight", (band(s, 45, 220, -2) * .8 + band(s, 200, 2600, -4) + crackle(s, 1100, 600, 5000) * .45
                           + band(s, 2500, 8000, -3) * .16) * wobble, 0.72)


def tow_launch() -> None:
    """The bang of the charge that throws it out, then the motor lighting a moment later and rushing away."""
    s = 2.6
    bang = sweep(s, 190, 44, 26) * envelope(s, [(0, 0), (.002, 1), (.05, .8), (.24, 0), (s, 0)])
    crack = band(s, 400, 9000, -2) * envelope(s, [(0, 0), (.0008, 1), (.018, .45), (.09, .08), (.25, 0), (s, 0)])
    gas = band(s, 220, 4200, -4) * envelope(s, [(0, 0), (.004, 1), (.12, .45), (.4, .12), (.9, 0), (s, 0)])
    motor = envelope(s, [(0, 0), (.15, 0), (.24, 1), (.6, .62), (1.3, .26), (2.2, .05), (s, 0)])
    rush = band(s, 120, 2400, -4) * motor + crackle(s, 1100, 600, 5200) * motor * .45
    save("tow_launch", bang * 2.0 + crack * 1.3 + gas * .8 + rush * .55, 0.97)
    hull = bang * 2.4 + band(s, 60, 900, -3) * envelope(s, [(0, 0), (.003, 1), (.07, .5), (.3, .1), (.6, 0), (s, 0)])
    save("tow_launch_inside", hull + band(s, 90, 700, -4) * motor * .30, 0.95)


if __name__ == "__main__":
    cold_launch()
    rocket_ignition()
    rocket_flight()
    tow_launch()
