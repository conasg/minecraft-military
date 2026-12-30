"""
Synthesises a helicopter at full speed as three loops: the blades close by, their beat from far away, and the engines.
RotorSound mixes them and slows them down with the rotor.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_rotor_sounds.py

Add ``-- tandem`` for the Chinook's alone.
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402

from build_truck_sounds import N, RATE, filtered, level, save, shaped  # noqa: E402

# Four blades, 4.7 turns a second. A whole number of turns fits the loop, so it has no seam.
BEATS = 56
T = np.arange(N) / N


def beat(sharp: float, uneven, beats: int = BEATS) -> np.ndarray:
    """A smooth swell each time a blade comes round, never a tap: a tap repeated like this sounds like a motor boat."""
    phase = T * beats
    strength = np.array(uneven)[np.floor(phase).astype(int) % len(uneven)]
    near = (phase % 1.0) - 0.5
    return strength * np.exp(-(near / sharp) ** 2)


def thump(hertz, sharp: float, uneven=(1.0, 0.93, 1.04, 0.96), beats: int = BEATS) -> np.ndarray:
    """The pressure of a blade going by: pushed up, then sucked down, with no ringing after it."""
    push = np.gradient(beat(sharp, uneven, beats))
    return level(filtered(push - np.mean(push), lambda f: 1 / (1 + (hertz[0] / np.maximum(f, 1)) ** 2) / (1 + (f / hertz[1]) ** 4)))


def hum(turns: float, notes) -> np.ndarray:
    return level(sum(loud * np.sin(2 * np.pi * round(turns * k) * T + k) for k, loud in notes))


def finish(name: str, wave: np.ndarray, drive: float) -> None:
    wave = np.tanh(level(wave - np.mean(wave)) * drive)
    save(name, wave / np.max(np.abs(wave)) * 0.9)


# The Chinook's loops are four times as long, or the ear would soon know every slap
LONG = 4 * N
SLAPS = 132
SLOT = LONG / SLAPS


def wander(rng, slow: float) -> np.ndarray:
    """Noise that drifts, changing about every so many seconds, and joins up at the ends of the loop."""
    return level(filtered(rng.standard_normal(LONG), lambda f: (f > 0) * np.exp(-(f * slow) ** 2)))


def crack(hertz: float) -> np.ndarray:
    """One jump of pressure: sucked down, thrown up, sucked down. Most of its sound is at so many hertz."""
    t = np.arange(-int(RATE * 1.4 / hertz), int(RATE * 1.4 / hertz)) / RATE * np.pi * hertz
    return (1 - 2 * t ** 2) * np.exp(-t ** 2)


def put(wave: np.ndarray, at: float, piece: np.ndarray) -> None:
    np.add.at(wave, (int(at) + np.arange(len(piece)) - len(piece) // 2) % len(wave), piece)


def slaps(rng, cracks: int, hertz, spread: float, second: float) -> np.ndarray:
    """
    The blades of one rotor hit the whirls that the other left behind. Each time that is a handful of sharp jumps within
    a fiftieth of a second, never twice alike, and from one half second to the next it grows and fades. The other rotor's
    blades come half way between, and weaker.
    """
    wave = np.zeros(LONG)
    swell = 10 ** (np.clip(wander(rng, 0.45), -1.6, 1.6) * 3.2 / 20)
    for i in range(SLAPS * 2):
        middle = (i / 2 + 0.25) * SLOT + rng.normal(0, 0.0012) * RATE
        loud = swell[int(middle) % LONG] * (1 if i % 2 == 0 else second) * rng.uniform(0.82, 1.12)
        for k in range(cracks):
            late = (k - 1.2) / cracks * spread + rng.normal(0, 0.0011)
            strength = np.exp(-((k - 1.2) / 1.7) ** 2) * rng.uniform(0.55, 1.1) * (1 if k % 2 == 0 else -0.8)
            piece = crack(rng.uniform(*hertz)) * strength * loud
            put(wave, middle + late * RATE, piece)
            put(wave, middle + (late + 0.0085) * RATE, piece * -0.32)  # off the ground
    return level(wave)


def echoing(rng, wave: np.ndarray, much: float) -> np.ndarray:
    """The ground and the long hull throw it back from many places. Without this each slap ends in silence, like a tap."""
    t = np.arange(int(RATE * 0.12)) / RATE
    tail = np.zeros(LONG)
    tail[:len(t)] = rng.standard_normal(len(t)) * np.exp(-t / 0.026) * np.clip(t / 0.004, 0, 1)
    thrown = np.fft.irfft(np.fft.rfft(wave) * np.fft.rfft(tail), LONG)
    return wave + level(filtered(thrown, lambda f: 1 / (1 + (f / 900) ** 2))) * much


def passing(sharp: float, second: float) -> np.ndarray:
    """How near a blade is, from 0 to 1, in time with the slaps."""
    phase = (np.arange(LONG) / SLOT * 2 - 0.5) % 2
    away = np.minimum(np.abs(phase), np.abs(phase - 2))
    return np.exp(-(away / sharp) ** 2) + second * np.exp(-((phase - 1) / sharp) ** 2)


def loud(name: str, wave: np.ndarray, drive: float) -> None:
    """Pressed against the ceiling as a microphone would, so that it is loud without losing its edge."""
    wave = wave - np.mean(wave)
    wave = np.tanh(wave / np.quantile(np.abs(wave), 0.999) * drive)
    save(name, wave / np.max(np.abs(wave)) * 0.95)


def tandem() -> None:
    """
    The Chinook: two rotors of three blades that pass through each other, 3.7 turns a second. Its numbers follow
    measurements of real ones: 11 slaps a second, loudest from 150 to 400 Hz, with the sound 12 to 15 dB lower in between.
    """
    rng = np.random.default_rng(47)
    noise = lambda lo, hi: shaped(rng.standard_normal(LONG), lo, hi)  # noqa: E731
    sharp = slaps(rng, 5, (190, 380), 0.020, 0.42)
    body = slaps(rng, 2, (62, 95), 0.012, 0.5)
    edge = noise(500, 2600) * passing(0.16, 0.35) ** 1.5
    loud("tandem_rotor_slap", echoing(rng, sharp + body * 0.48, 0.5) + level(edge) * 0.20, 2.3)

    # The air that the blades cut: it swells up to each one and is torn off behind it. No slaps here or in the next: the
    # game may start these loops a few thousandths of a second apart, and then each slap would be heard twice
    near = passing(0.42, 0.62)
    torn = passing(0.24, 0.5)
    air = level(noise(170, 620) * (0.16 + near)) * 0.8 + level(noise(600, 2200) * (0.12 + torn)) * 0.55 \
        + level(noise(2200, 6500) * (0.16 + torn)) * 0.24
    loud("tandem_rotor_blades", air + level(noise(55, 150) * (0.1 + near)) * 0.85, 1.9)

    # Far off the high notes are gone and only the beat carries
    loud("tandem_rotor_far", level(noise(48, 170) * (0.06 + near ** 1.5)) + level(noise(170, 420) * (0.08 + near)) * 0.35, 1.9)

    # Two engines a little out of tune, and the gears between them
    turns = np.arange(LONG) / LONG
    seconds = LONG / RATE

    def note(hertz: float, much: float) -> np.ndarray:
        shake = np.cumsum(wander(rng, 0.25)) / RATE * hertz * 0.0012
        shake -= turns * shake[-1]
        return much * np.sin(2 * np.pi * (round(hertz * seconds) * turns + shake))

    whine = sum(note(base * k, much * k0) for base, k0 in ((1808, 0.9), (1956, 1.0))
                for k, much in ((1, 1.0), (2, 0.62), (3, 0.42), (4, 0.15)))
    gears = note(660, 0.5) + note(1320, 0.45) + note(1334, 0.35)
    roar = noise(90, 420) * 0.55 + noise(400, 2400) * 0.42 + noise(2500, 9000) * 0.34
    loud("tandem_turbine", roar + level(whine) * 0.62 + level(gears) * 0.24, 1.3)


def main() -> None:
    tandem()
    if "tandem" in sys.argv:
        return
    rng = np.random.default_rng(64)
    swish = beat(0.24, (1.0, 0.9, 1.06, 0.95))
    low = shaped(rng.standard_normal(N), 60, 260) * (0.35 + swish)
    air = shaped(rng.standard_normal(N), 300, 1500) * (0.22 + swish)
    high = shaped(rng.standard_normal(N), 1500, 4200) * (0.3 + 0.7 * swish)
    # The tail rotor turns five times as fast, and its buzz lies over the beat
    tail = hum(BEATS / 4 * 5, ((4, 1.0), (8, 0.55), (12, 0.25), (16, 0.12)))
    finish("rotor_blades", thump((18, 170), 0.13) * 1.15 + level(low) * 0.65 + level(air) * 0.42 + level(high) * 0.10 + tail * 0.22, 0.75)
    finish("rotor_far", thump((16, 95), 0.17) * 1.2 + level(shaped(rng.standard_normal(N), 40, 150) * (0.3 + swish)) * 0.5, 0.7)
    seconds = N / RATE
    whine = hum(seconds, ((1180, 0.5), (2360, 0.22), (3010, 0.35), (5480, 0.16)))
    second = hum(seconds, ((1194, 0.5), (2391, 0.2), (3032, 0.3)))
    roar = shaped(rng.standard_normal(N), 180, 900)
    hiss = shaped(rng.standard_normal(N), 1800, 7000)
    finish("rotor_turbine", roar * 0.7 + hiss * 0.5 + whine * 0.30 + second * 0.22, 0.6)


if __name__ == "__main__":
    main()
