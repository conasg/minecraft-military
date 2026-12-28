"""
Makes the sounds of the rifle that people carry out of the recordings in ``samples/rifle`` (free to use, see SOURCE.md
there). Needs only what Blender ships with:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_rifle_sounds.py
"""

from pathlib import Path

import aud
import numpy as np

RATE = 44100
HERE = Path(__file__).resolve().parent
SAMPLES = HERE / "samples/rifle"
OUT = HERE.parent / "fabric/src/main/resources/assets/modern_warfare/sounds"


def load(name: str) -> np.ndarray:
    sound = aud.Sound.file(str(SAMPLES / f"{name}.ogg"))
    wave = np.asarray(sound.data(), dtype=np.float64).mean(axis=1)
    rate = sound.specs[0]
    return wave if rate == RATE else np.interp(np.arange(0, len(wave), rate / RATE), np.arange(len(wave)), wave)


def trim(wave: np.ndarray, before: float = 0.002) -> np.ndarray:
    """Starts right at the first thing to be heard, or a shot would lag behind the finger."""
    first = int(np.argmax(np.abs(wave) > 0.06 * np.max(np.abs(wave))))
    return wave[max(0, first - int(before * RATE)):]


def pitched(wave: np.ndarray, by: float) -> np.ndarray:
    return np.interp(np.arange(0, len(wave) - 1, by), np.arange(len(wave)), wave)


def band(wave: np.ndarray, low: float, high: float, order: int = 1) -> np.ndarray:
    freqs = np.maximum(np.fft.rfftfreq(2 * len(wave), 1 / RATE), 1e-3)
    keep = 1 / np.sqrt(1 + (freqs / high) ** (2 * order)) / np.sqrt(1 + (low / freqs) ** (2 * order))
    return np.fft.irfft(np.fft.rfft(wave, 2 * len(wave)) * keep)[:len(wave)]


def save(name: str, wave: np.ndarray, level: float, length: float, fade: float) -> None:
    wave = wave[:int(length * RATE)].copy()
    end = min(len(wave), int(fade * RATE))
    wave[-end:] *= np.cos(np.linspace(0, np.pi / 2, end)) ** 2
    start = int(0.0008 * RATE)
    wave[:start] *= np.linspace(0, 1, start)
    wave = (wave / np.max(np.abs(wave)) * level).astype(np.float32).reshape(-1, 1)
    aud.Sound.buffer(wave, RATE).write(str(OUT / f"{name}.ogg"), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32,
                                       aud.CONTAINER_OGG, aud.CODEC_VORBIS, 128000)
    print(f"{name}: {len(wave) / RATE:.2f} s, loudest at {np.argmax(np.abs(wave)) / RATE * 1000:.0f} ms")


# No two shots alike, or a burst sounds like a machine that stamps them out
fire = trim(load("fire"))
for i, (pitch, dull) in enumerate(((1.0, 19000), (0.982, 13000), (1.014, 16000), (0.970, 15000)), 1):
    save(f"rifle_fire{i}", band(pitched(fire, pitch), 25, dull), 0.95, 0.85, 0.45)

# From far off only the low part arrives, and the land answers for longer
far = band(band(pitched(trim(load("fire_long")), 0.92), 50, 1100), 40, 1800)
save("rifle_far", np.tanh(far / np.max(np.abs(far)) * 2.2), 0.9, 1.9, 0.9)

save("rifle_magazine_out", trim(load("reload_magazine_out")), 0.60, 0.31, 0.06)
save("rifle_magazine_in", trim(load("reload_magazine_in")), 0.70, 0.215, 0.05)
save("rifle_bolt", trim(load("ejector_release")), 0.70, 0.45, 0.12)
save("rifle_empty", trim(load("ejector_pull")), 0.40, 0.10, 0.04)
for i, name in enumerate(("rustle1", "rustle5", "rustle6", "rustle8"), 1):
    save(f"rifle_rustle{i}", trim(load(name), 0.01), 0.45, 0.75, 0.25)
