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


# --- A fighter's headphones -----------------------------------------------------------------------------------------------

def beeps(hz: float, on: float, off: float, seconds: float) -> list:
    return [tone(hz, on, 0), gap(off)] * round(seconds / (on + off))


def loop(name: str, base: int, rough: int, overtones: int, peak: float) -> None:
    """One second that repeats without a seam, as everything in it fits a whole number of times."""
    t = np.arange(RATE) / RATE
    wave = sum(np.sin(2 * np.pi * base * k * t + k * k) / k for k in range(1, overtones + 1))
    wave *= 0.6 + 0.4 * np.sin(2 * np.pi * rough * t) + 0.12 * np.sin(2 * np.pi * 7 * t)
    wave = (wave / np.max(np.abs(wave)) * peak).astype(np.float32).reshape(-1, 1)
    aud.Sound.buffer(wave, RATE).write(str(OUT / f"{name}.ogg"), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32,
                                       aud.CONTAINER_OGG, aud.CODEC_VORBIS, 128000)
    print(name, "1.0 s, repeats")


# A radar heard for the first time: a fast chirp said twice, high for one in the air and low for one on the ground
chirp = beeps(3000, 0.025, 0.025, 0.4)
save("jet_new_air", chirp + [gap(0.4)] + chirp, 0.32)
chirp = beeps(500, 0.025, 0.025, 0.4)
save("jet_new_ground", chirp + [gap(0.4)] + chirp, 0.5)
# The plane's own radar has found something: one soft, round note
save("jet_contact", [tone(1250, 0.13, 22)], 0.35)
# Somebody aims a missile at it
save("jet_aimed_at", beeps(1500, 0.025, 0.025, 0.2), 0.5)
# A missile has been fired: two seconds of beeps, then single lower ones that hurry
save("jet_launch", beeps(1000, 0.1, 0.1, 2.0), 0.7)
save("jet_missile", [tone(515, 0.1, 0)], 0.7)
# Too slow
save("jet_slow", [tone(250, 0.2, 0)], 0.6)
# A heat-seeking missile's own ear: a growl while it searches, a clear high buzz once it has something
loop("seeker_search", 90, 23, 9, 0.5)
loop("seeker_locked", 820, 46, 3, 0.4)


# --- The voice ------------------------------------------------------------------------------------------------------------

# One clip for each word, by the name of its Alarms.Sound. They keep their own tone and are only cut to length and made
# equally loud
CLIPS = Path(__file__).resolve().parent / "voices"
LOUDNESS = 0.2


def clip(path: Path) -> np.ndarray:
    wave = aud.Sound(str(path)).rechannel(1).resample(RATE, 3).data()[:, 0].astype(float)
    loud = np.convolve(np.abs(wave), np.ones(441) / 441, "same")
    heard = np.flatnonzero(loud > 0.03 * loud.max())
    wave = wave[max(0, heard[0] - 220):heard[-1] + 880]
    t = np.arange(len(wave)) / RATE
    wave *= np.clip(np.minimum(t, t[-1] - t) / 0.004, 0, 1)
    return wave * LOUDNESS / np.sqrt(np.mean(wave ** 2))


for path in sorted(CLIPS.iterdir()):
    word = clip(path)
    save(f"voice_{path.stem}", [word], min(0.95, np.max(np.abs(word))))
