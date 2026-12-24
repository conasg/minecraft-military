"""
Synthesises the engine of each vehicle as three loops: idling, pulling, and flat out. The game fades between them
(VehicleSound), so none is ever sped up far. Speeding one loop up would raise the exhaust's own deep notes with it,
and a truck would turn into a strimmer. A second set, ending in _off, is for when the driver's foot is off the pedal.

The settings are in engines/<vehicle>.json. To change them, open engine_tuner.html in a browser, tune by ear, and
copy the result into that file, then into EngineVoice, which holds the ones about driving. The page holds this same recipe in JavaScript, and the two must give the same wave.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_truck_sounds.py
"""

import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import aud  # noqa: E402
import numpy as np  # noqa: E402

from mesh_kit import ASSETS  # noqa: E402

RATE = 44100
N = 131072
LOOPS = ("idle", "mid", "high")
UNEVEN = {4: (0.2, -0.15, 0.08, -0.13), 6: (0.22, -0.12, 0.05, -0.20, 0.13, -0.08),
          8: (0.20, -0.14, 0.09, -0.21, 0.16, -0.10, 0.06, -0.06)}
# How the exhaust pipe colours a bang: (hertz, width in hertz, loudness). They are wide on purpose.
# A narrow one rings on as a clear note that dies away, and a row of those sounds like bubbles, not like an engine.
EXHAUST = ((62, 60, 1.0), (125, 110, 1.0), (240, 200, 0.75), (430, 360, 0.5))
# The steady hum: (times the bangs, loudness)
DRONE = ((0.5, 0.25), (1, 1), (1.5, 0.2), (2, 0.6), (3, 0.35), (4, 0.22), (6, 0.1))


def random(seed: int, count: int) -> np.ndarray:
    """The same numbers from 0 to 1 as the tuner page makes, so not numpy's own."""
    a = (seed + np.arange(1, count + 1, dtype=np.uint64) * 0x6D2B79F5).astype(np.uint32)
    t = (a ^ (a >> 15)) * (a | 1)
    t = (t + (t ^ (t >> 7)) * (t | 61)) ^ t
    return (t ^ (t >> 14)) / 4294967296


def normal(seed: int, count: int) -> np.ndarray:
    u = random(seed, count * 2)
    return np.sqrt(-2 * np.log(1 - u[::2])) * np.cos(2 * np.pi * u[1::2])


def level(signal: np.ndarray) -> np.ndarray:
    return signal / (np.std(signal) or 1)


def filtered(signal: np.ndarray, gain) -> np.ndarray:
    return np.fft.irfft(np.fft.rfft(signal) * gain(np.fft.rfftfreq(len(signal), 1 / RATE)), len(signal))


def shaped(noise: np.ndarray, lo: float, hi: float) -> np.ndarray:
    return level(filtered(noise, lambda f: 1 / (1 + (lo / np.maximum(f, 1)) ** 4) / (1 + (f / hi) ** 4)))


def around(signal: np.ndarray, response) -> np.ndarray:
    """Convolution that wraps round, so that the loop has no seam."""
    return np.fft.irfft(np.fft.rfft(signal) * np.fft.rfft(response(np.arange(5292) / RATE), len(signal)), len(signal))


def bands(which, move: float, width: float):
    return lambda f: sum(loud / (1 + ((f - hz * move) / (w * move * width / 2)) ** 2) for hz, w, loud in which)


def beaten(at: np.ndarray, strength: np.ndarray) -> np.ndarray:
    out = np.zeros(N)
    np.add.at(out, np.floor(at + 0.5).astype(int) % N, strength)
    return out


def clang(seed: int, notes: int, lo: float, hi: float, ring: float, soft: float) -> np.ndarray:
    """The sound of one piece of metal being struck: many notes at once, each dying away. The high ones die first."""
    u, t = random(seed, notes * 2), np.arange(5292) / RATE
    out = np.zeros(len(t))
    for k in range(notes):
        hz = lo * (hi / lo) ** ((k + u[2 * k]) / notes)
        dies = ring / 1000 * (1000 / hz) ** 0.5
        out += (1000 / hz) ** 0.7 * np.sin(2 * np.pi * (hz * t + u[2 * k + 1])) * np.exp(-t / dies)
    return level(out * (1 - np.exp(-t * 1000 / soft)))


def struck(metals: list[np.ndarray], at: np.ndarray, strength: np.ndarray) -> np.ndarray:
    """Strikes the metals in turn, over and over."""
    out = np.zeros(N)
    for i, start in enumerate(np.floor(at + 0.5).astype(int)):
        metal = metals[i % len(metals)]
        out[(start + np.arange(len(metal))) % N] += metal * strength[i]
    return level(out)


def speeds(p: dict) -> list[float]:
    """Bangs per second in each loop, nudged so that a whole number of turns fits. Must match EngineVoice."""
    top = p["topSpeed"] * 0.978
    cyl = p["cylinders"]
    return [max(1, int(N * f / RATE / cyl + 0.5)) * cyl * RATE / N
            for f in (p["idleSpeed"], (p["idleSpeed"] * top) ** 0.5, top)]


def engine(p: dict, index: int, off: float = 0) -> np.ndarray:
    """One loop. off is 1 with the driver's foot off the pedal."""
    firing = speeds(p)[index]
    cyl, seed, ease = p["cylinders"], 1000 * (index + 1), off * p["coast"]
    bangs = round(N * firing / RATE)
    load = min(1.2, max(0, (firing - 28) / 60))

    def noise(k: int, lo: float, hi: float) -> np.ndarray:
        return shaped(normal(seed + k, N), lo, hi)

    strength = (1 + np.tile(UNEVEN[cyl], bangs // cyl) * p["uneven"]) * (1 + normal(seed + 1, bangs) * p["flutter"])
    beats = beaten((np.arange(bangs) + normal(seed + 2, bangs) * p["jitter"]) * N / bangs, strength)

    # The exhaust valve opens: a steep front, then the pressure drops away
    push = around(beats, lambda t: np.exp(-t * 1000 / p["pulse"]) * (1 - np.exp(-t * 1000 / p["attack"])))
    push -= np.mean(push)
    rough = push * (1 + p["grit"] * (1 - 0.5 * ease) * noise(3, 40, p["gritTone"]))
    tone = bands(EXHAUST, p["exhaustPitch"], p["exhaustWidth"])
    trip = 2 * p["pipeLength"] / 500
    # The far end of the pipe sends each bang back upside down, which gives a steady note of its own
    exhaust = level(filtered(rough, lambda f: tone(f) / (1 + (f / p["muffler"]) ** 4)
                             / (1 + p["pipe"] / (1 + (f / 800) ** 2) * np.exp(-2j * np.pi * f * trip))))
    turn = 2 * np.pi * bangs * np.arange(N) / N
    drone = level(sum(loud * np.sin(times * turn + times) for times, loud in DRONE))

    # The fuel lights and the block rings. Each cylinder has its own clang, and it is the same one every turn. (A burst
    # of hiss at each bang, however short, turns into one long raspberry.)
    def block(which: int) -> np.ndarray:
        return clang(which, 26, 450 * p["clatterPitch"], 4200 * p["clatterPitch"], p["clatterRing"], p["clatterSoft"])

    lope = np.array(UNEVEN[cyl])
    clatter = struck([block(710 + c) * p["clatterVary"] + block(700) * (1 - p["clatterVary"]) for c in range(cyl)],
                     (np.arange(bangs) + normal(seed + 2, bangs) * p["jitter"]) * N / bangs - 176,
                     (1 + lope[(np.arange(bangs) + 2) % cyl] * p["uneven"]) * (1 + normal(seed + 1, bangs) * 0.1))
    # The body is the middle of the sound, shaped by measuring a real diesel V8. Every note of the turning engine is
    # there, not only the ones in step with the bangs. Low notes repeat from turn to turn, and high ones are never the
    # same twice.
    sway, turns = noise(11, 2, 14), bangs // cyl

    def repeating(m: np.ndarray, loud: np.ndarray, phase: np.ndarray) -> np.ndarray:
        notes = np.zeros(N, complex)
        notes[m * turns] = loud * np.exp(2j * np.pi * phase)
        return np.fft.fft(notes).real

    m = np.arange(1, 41)
    pattern = level(repeating(m, 1 / (1 + (m / 15) ** 2), random(760, 82)[2 * m]))

    def throb(depth: float) -> np.ndarray:
        return np.maximum(0.1, 1 + depth * pattern)

    def shape(f: np.ndarray) -> np.ndarray:
        f = np.maximum(f, 1)
        return np.sqrt(100 / f) / (1 + (140 / f) ** 4) / (1 + (f / p["bodyPitch"]) ** 2)

    def same(f: np.ndarray) -> np.ndarray:
        return 0.8 / (1 + (f * p["bodyLoose"] / 1400) ** 2.5)

    m = np.arange(1, 4096)
    m = m[m * turns * RATE / N < 12000]
    f, u = m * turns * RATE / N, random(750, 8192)
    steady = repeating(m, np.where(m % cyl == 0, 1, p["bodyUneven"]) * (0.4 + 1.2 * u[2 * m]) * shape(f)
                       * np.sqrt(same(f)), u[2 * m + 1])
    # The part that changes gets its right share, whatever the number of notes in the part that repeats
    loose = filtered(normal(seed + 12, N), lambda f: shape(f) * np.sqrt(1 - same(f))) / np.sqrt(4 / N * turns)
    body = level(steady + loose * throb(p["bodyThrob"]))
    # Belts, injectors and valve gear: too many small sounds to tell apart, so a soft rustle and not taps
    rustle = level(noise(7, 1800 * p["rustlePitch"], 5000 * p["rustlePitch"]) * throb(p["rustleThrob"]))
    # Air is drawn in gulps, one for each bang, and has little hiss
    air = level(filtered(normal(seed + 8, N), lambda f: 1 / (1 + (120 / np.maximum(f, 1)) ** 4)
                         / (1 + (f / p["airPitch"]) ** 2))) * (1 + p["airPulse"] * np.sin(turn))
    # Gears whine in tune with the revs
    cycles = int(5.2 * p["whinePitch"] * bangs + 0.5)
    whine = level(sum(loud * np.sin(2 * np.pi * cycles * times * np.arange(N) / N + 0.35 * times * sway)
                      for times, loud in ((1, 1), (2, 0.4), (3, 0.2))))
    turbo = noise(10, (2600 + 1800 * load) * p["turboPitch"], (3000 + 2000 * load) * p["turboPitch"])

    wave = (exhaust * p["exhaust"] * (1 - 0.6 * ease) + drone * p["drone"] * (1 - 0.3 * ease)
            + noise(9, 30, 140) * p["rumble"] + body * p["body"] * (1 - 0.35 * ease)
            + clatter * p["clatter"] * (1 - 0.25 * load) * (1 - 0.7 * ease) + rustle * p["rustle"] * (1 - 0.2 * ease)
            + whine * p["whine"] * (0.3 + 0.7 * load) + air * p["air"] * (0.10 + 0.20 * load) * (1 + 0.3 * ease)
            + turbo * p["turbo"] * load * (1 - 0.9 * ease))
    low, high = 10 ** (p["bass"] / 20) - 1, 10 ** (p["treble"] / 20) - 1
    wave = filtered(wave, lambda f: (1 + low / (1 + (f / 150) ** 2)) * (1 + high * f * f / (f * f + 6250000)))
    wave = np.tanh(level(wave - np.mean(wave)) * p["drive"])
    return wave * min(0.40 / np.std(wave), 0.95 / np.max(np.abs(wave)))


def save(name: str, wave: np.ndarray) -> None:
    path = ASSETS / "sounds" / f"{name}.ogg"
    aud.Sound.buffer(wave.astype(np.float32).reshape(-1, 1), RATE).write(
        str(path), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32, aud.CONTAINER_OGG, aud.CODEC_VORBIS, 128000)
    print(path.name, round(len(wave) / RATE, 2), "s")


def motor() -> None:
    """An electric pump and the oil it drives, for turning and lifting a launcher."""
    rng = np.random.default_rng(12)
    n = int(RATE * 2.0)
    t = np.arange(n) / RATE
    # Whole numbers of turns, so the loop has no seam
    wobble = 0.012 * np.sin(2 * np.pi * 3 * t) + 0.006 * np.sin(2 * np.pi * 7.5 * t)
    whine = sum(loud * np.sin(2 * np.pi * hz * t + hz * wobble * 0.4)
                for hz, loud in ((196, 1.0), (392, 0.8), (588, 0.45), (784, 0.35), (1372, 0.22), (1960, 0.10)))
    gears = shaped(rng.standard_normal(n), 400, 2600) * (1 + 0.5 * np.sin(2 * np.pi * 49 * t))
    wave = level(whine) * 0.8 + gears * 0.55 + shaped(rng.standard_normal(n), 60, 180) * 0.5
    wave = np.tanh(level(wave) * 0.55)
    save("launcher_motor", wave / np.max(np.abs(wave)) * 0.85)


if __name__ == "__main__":
    for file in sorted((HERE / "engines").glob("*.json")):
        settings = json.loads(file.read_text())
        print(file.stem, "bangs per second", [round(speed, 2) for speed in speeds(settings)])
        for number, loop in enumerate(LOOPS):
            save(f"{file.stem}_engine_{loop}", engine(settings, number))
            save(f"{file.stem}_engine_{loop}_off", engine(settings, number, 1))
    motor()
