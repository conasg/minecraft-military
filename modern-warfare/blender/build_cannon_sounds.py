"""
Synthesises the Bradley's 25 mm cannon and the Leopard's 120 mm gun and the Panzerhaubitze's 155 mm howitzer, heard close by, from far off and from inside, and its shells
landing. Needs only what Blender ships with:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_cannon_sounds.py

A shot follows measured ones (R. C. Maher, "Summary of Gun Shot Acoustics", 2006): the pressure jumps up at once, falls
through nothing into a longer, shallower suck, and comes again off the ground a few thousandths of a second later. The
whole blast of a rifle is over in 3 to 5 ms, and a bigger charge makes it longer by the cube root of its weight, so about
three times longer here. Everything after that is the country round about answering.
"""

from pathlib import Path

import aud
import numpy as np

RATE = 44100
OUT = Path(__file__).resolve().parents[1] / "fabric/src/main/resources/assets/modern_warfare/sounds"
rng = np.random.default_rng(242)


def seconds(length: float) -> np.ndarray:
    return np.arange(int(RATE * length)) / RATE


def band(wave: np.ndarray, low: float, high: float, order: int = 2) -> np.ndarray:
    """Keeps what lies between two pitches, with soft shoulders."""
    freqs = np.maximum(np.fft.rfftfreq(2 * len(wave), 1 / RATE), 1e-3)
    keep = 1 / np.sqrt(1 + (freqs / high) ** (2 * order)) / np.sqrt(1 + (low / freqs) ** (2 * order))
    return np.fft.irfft(np.fft.rfft(wave, 2 * len(wave)) * keep)[:len(wave)]


def hiss(t: np.ndarray, low: float, high: float, fade: float, start: float = 0.0, attack: float = 0.0004) -> np.ndarray:
    """A burst of noise that dies away. ``fade`` is how long it takes to fall to a third."""
    noise = band(rng.standard_normal(len(t)), low, high)
    noise /= np.std(noise)
    since = t - start
    return np.where(since > 0, noise * (1 - np.exp(-np.maximum(since, 0) / attack)) * np.exp(-np.maximum(since, 0) / fade), 0)


def thump(t: np.ndarray, top: float, bottom: float, fall: float, fade: float) -> np.ndarray:
    """A drum note that drops in pitch, as the air rushes back."""
    pitch = bottom + (top - bottom) * np.exp(-t / fall)
    return np.sin(2 * np.pi * np.cumsum(pitch) / RATE) * np.exp(-t / fade) * (1 - np.exp(-t / 0.0008))


def clink(t: np.ndarray, start: float, notes, fade: float) -> np.ndarray:
    """A piece of steel knocked against another."""
    since = np.maximum(t - start, 0)
    ring = sum(np.sin(2 * np.pi * f * since + i) * np.exp(-since * (1 + i * 0.6) / fade) for i, f in enumerate(notes))
    return np.where(t >= start, ring * (1 - np.exp(-since / 0.0003)), 0)


def save(name: str, wave: np.ndarray, level: float = 0.9, drive: float = 1.0) -> None:
    wave = np.tanh(wave / np.max(np.abs(wave)) * drive) / np.tanh(drive)
    end = int(RATE * 0.03)
    wave[-end:] *= np.linspace(1, 0, end)
    wave = (wave / np.max(np.abs(wave)) * level).astype(np.float32).reshape(-1, 1)
    aud.Sound.buffer(wave, RATE).write(str(OUT / f"{name}.ogg"), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32,
                                       aud.CONTAINER_OGG, aud.CODEC_VORBIS, 128000)
    print(name, round(len(wave) / RATE, 2), "s")


def blast(t: np.ndarray, start: float, push: float) -> np.ndarray:
    """The pressure of an explosion passing by. ``push`` is how long it pushes before it starts to suck."""
    since = np.maximum(t - start, 0) / push
    return np.where(t >= start, (1 - since) * np.exp(-0.9 * since), 0)


def shot(t: np.ndarray, push: float, bounce: float, harsh: float, vary: float = 0.0) -> np.ndarray:
    """One shot in the open: the blast, its bounce off the ground and off the hull, and the gas tearing out behind it."""
    push *= 1 + vary * rng.uniform(-1, 1)
    bounce *= 1 + vary * rng.uniform(-1, 1)
    hit = blast(t, 0, push) + 0.7 * band(blast(t, bounce, push * 1.15), 20, 5000, 1) + 0.35 * band(blast(t, bounce * 2.7, push * 1.4), 20, 2200, 1)
    # The front is torn, not smooth: that is what makes it crack
    torn = hiss(t, 1500, 15000, push * 0.55, attack=0.00005) + 0.55 * hiss(t, 500, 6000, push * 2.6, attack=0.0002)
    return hit + harsh * torn + 0.22 * hiss(t, 120, 1800, push * 9, push, push)


def country(wave: np.ndarray, length: float, slaps, level: float, dull: float = 900) -> np.ndarray:
    """What comes back from the land around: a few separate slaps, then a roll that gets duller as it dies."""
    n = int(RATE * length)
    t = np.arange(n) / RATE
    roll = np.zeros(n)
    for low, high, fade in ((60, 260, 0.42), (200, dull, 0.27), (700, 3200, 0.10)):
        part = band(rng.standard_normal(n), low, high)
        roll += part / np.std(part) * np.exp(-t / fade * 1.2)
    roll *= (1 - np.exp(-t / 0.012)) * level / np.sqrt(RATE * 0.02)
    for at, strength in slaps:
        k = int(at * rng.uniform(0.93, 1.07) * RATE)
        # A hillside is not a wall: its answer swells and fades, and the further it came the softer it is
        spread = int((0.035 + 0.45 * at) * RATE)
        burst = band(rng.standard_normal(spread), 60, dull * 0.8) * np.hanning(spread)
        end = min(n, k + spread)
        roll[k:end] += (burst * 0.45 * strength / np.sqrt(np.sum(burst ** 2)))[:end - k]
    size = len(wave) + n
    back = np.fft.irfft(np.fft.rfft(wave, size) * np.fft.rfft(roll, size))[:len(wave)]
    return wave + back


def loud(wave: np.ndarray, drive: float, rest: float = 0.12) -> np.ndarray:
    """Ears and microphones both give way under a gun: the peak is squashed and what follows seems louder."""
    wave = wave / np.max(np.abs(wave))
    window = int(rest * RATE)
    level = np.sqrt(np.convolve(wave ** 2, np.exp(-np.arange(window) / window * 5), "full")[:len(wave)] / (window / 5))
    wave = wave / (0.10 + level) ** 0.32
    return np.tanh(wave / np.max(np.abs(wave)) * drive)


def bright(wave: np.ndarray, amount: float) -> np.ndarray:
    return wave + amount * band(wave, 1800, 9000, 1)


PUSH = 0.0030
t = seconds(1.25)
for i in range(1, 4):
    near = country(shot(t, PUSH, 0.0052, 1.3, 0.10), 1.1, ((0.031, 0.5), (0.068, 0.4), (0.115, 0.28), (0.19, 0.2)), 0.13)
    near += 0.40 * np.max(np.abs(near)) * thump(t, 135, 62, 0.03, 0.065)
    save(f"cannon_fire{i}", loud(band(bright(near, 1.6), 48, 20000), 5.0), 0.98)

t = seconds(1.7)
far = country(band(shot(t, PUSH * 1.9, 0.009, 0.35), 25, 1100, 1), 1.6, ((0.05, 0.5), (0.13, 0.45), (0.24, 0.35), (0.41, 0.22)), 0.14, 600)
save("cannon_far", loud(band(far, 28, 1000, 1), 2.8), 0.95)

# Inside, the hull booms round the blast. No clinks from the breech: separate taps sound like dropped sticks
t = seconds(0.75)
for i in range(1, 4):
    hull = band(shot(t, PUSH * 1.3, 0.0045, 0.9, 0.10), 25, 4200, 1)
    hull = country(hull, 0.5, ((0.007, 0.8), (0.012, 0.7), (0.019, 0.55), (0.028, 0.4)), 0.09, 1800)
    hull += np.max(np.abs(hull)) * (0.42 * thump(t, 120, 64, 0.03, 0.08) + 0.16 * thump(t, 171, 168, 0.1, 0.07))
    save(f"cannon_inside{i}", loud(band(bright(hull, 0.8), 45, 20000), 4.5), 0.98)

# The Leopard's 120 mm gun. It burns eighty times as much powder as the 25 mm, so the blast lasts over four times longer.
# It has numbers of its own, so that the sounds above and below come out as they were
others, rng = rng, np.random.default_rng(120)
BIG = PUSH * 4.2
t = seconds(3.0)
for i in range(1, 3):
    near = country(shot(t, BIG, 0.011, 1.0, 0.08), 2.8, ((0.045, 0.5), (0.12, 0.45), (0.23, 0.38), (0.42, 0.28), (0.70, 0.18)), 0.16, 700)
    near += 0.75 * np.max(np.abs(near)) * thump(t, 88, 31, 0.05, 0.20)
    save(f"tank_gun_fire{i}", loud(band(bright(near, 1.1), 24, 18000), 5.5, 0.22), 0.98)

t = seconds(4.0)
far = country(band(shot(t, BIG * 1.7, 0.02, 0.25), 18, 700, 1), 3.8, ((0.09, 0.5), (0.24, 0.48), (0.46, 0.40), (0.80, 0.28), (1.3, 0.16)), 0.16, 420)
save("tank_gun_far", loud(band(far, 20, 650, 1), 3.2, 0.25), 0.95)

t = seconds(1.6)
for i in range(1, 3):
    hull = band(shot(t, BIG * 1.2, 0.009, 0.6, 0.08), 18, 2600, 1)
    hull = country(hull, 1.2, ((0.008, 0.8), (0.015, 0.7), (0.024, 0.6), (0.038, 0.45)), 0.10, 1200)
    hull += np.max(np.abs(hull)) * (0.70 * thump(t, 80, 36, 0.05, 0.20) + 0.14 * thump(t, 118, 114, 0.1, 0.12))
    save(f"tank_gun_inside{i}", loud(band(bright(hull, 0.6), 26, 18000), 5.0, 0.2), 0.98)

# The howitzer: 155 mm, and longer still. The charge is bigger and its brake throws the blast back past whoever stands
# beside it, so it is deeper and rolls on for longer than the tank's gun
rng = np.random.default_rng(155)
HUGE = PUSH * 5.6
t = seconds(3.8)
for i in range(1, 3):
    near = country(shot(t, HUGE, 0.016, 0.85, 0.08), 3.6, ((0.06, 0.5), (0.16, 0.48), (0.32, 0.42), (0.58, 0.32), (0.95, 0.22), (1.4, 0.12)), 0.18, 560)
    near += 0.95 * np.max(np.abs(near)) * thump(t, 70, 25, 0.06, 0.30)
    save(f"howitzer_fire{i}", loud(band(bright(near, 0.9), 20, 16000), 5.8, 0.26), 0.98)

t = seconds(5.0)
far = country(band(shot(t, HUGE * 1.7, 0.028, 0.2), 15, 520, 1), 4.8, ((0.12, 0.5), (0.32, 0.5), (0.62, 0.42), (1.05, 0.32), (1.7, 0.2)), 0.18, 340)
save("howitzer_far", loud(band(far, 17, 500, 1), 3.4, 0.3), 0.95)

t = seconds(2.0)
for i in range(1, 3):
    hull = band(shot(t, HUGE * 1.2, 0.012, 0.5, 0.08), 16, 2000, 1)
    hull = country(hull, 1.5, ((0.010, 0.8), (0.019, 0.7), (0.031, 0.6), (0.048, 0.45)), 0.11, 950)
    hull += np.max(np.abs(hull)) * (0.85 * thump(t, 66, 29, 0.06, 0.28) + 0.14 * thump(t, 98, 94, 0.1, 0.14))
    save(f"howitzer_inside{i}", loud(band(bright(hull, 0.5), 22, 16000), 5.0, 0.24), 0.98)
rng = others

# The machine gun beside the cannon is made from a recording now (build_gun_sounds.py). What it used to draw by chance is
# still drawn here, so that the sounds below come out as they were
SHOTS, EVERY = 10, 0.08
RIFLE = 0.0010


def burst(make) -> np.ndarray:
    n = int(RATE * EVERY)
    out = np.zeros(SHOTS * n)
    for k in range(SHOTS):
        one = make()
        np.add.at(out, (k * n + int(rng.uniform(0, 0.0015) * RATE) + np.arange(len(one))) % len(out), one * rng.uniform(0.9, 1.0))
    return out


def ring(wave: np.ndarray, drive: float) -> np.ndarray:
    """Squashed the same all the way round, so that the loop has no seam."""
    return np.tanh(wave / np.max(np.abs(wave)) * drive)


def loop(name: str, wave: np.ndarray, level: float) -> None:
    wave = (wave / np.max(np.abs(wave)) * level).astype(np.float32).reshape(-1, 1)
    aud.Sound.buffer(wave, RATE).write(str(OUT / f"{name}.ogg"), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32,
                                       aud.CONTAINER_OGG, aud.CODEC_VORBIS, 128000)
    print(name, round(len(wave) / RATE, 3), "s, going round")


t = seconds(0.6)


def rifle() -> np.ndarray:
    one = country(shot(t, RIFLE, 0.0045, 0.7, 0.12), 0.5, ((0.027, 0.35), (0.061, 0.22)), 0.12)
    return one / np.max(np.abs(one)) + 0.25 * thump(t, 170, 85, 0.012, 0.022)


def rifle_inside() -> np.ndarray:
    one = band(country(shot(t, RIFLE * 1.4, 0.004, 0.5, 0.12), 0.2, ((0.006, 0.6), (0.013, 0.5)), 0.12, 1400), 40, 2600, 1)
    return one / np.max(np.abs(one)) + 0.35 * thump(t, 150, 90, 0.012, 0.025)


burst(rifle)
burst(rifle_inside)
t = seconds(0.9)
country(shot(t, RIFLE, 0.0045, 0.6), 0.85, ((0.04, 0.5), (0.09, 0.4), (0.16, 0.3)), 0.35)

t = seconds(0.8)
save("shell_burst", 1.0 * hiss(t, 900, 10000, 0.010) + 0.8 * hiss(t, 200, 2600, 0.040) + 1.5 * thump(t, 260, 85, 0.014, 0.055)
     + 0.12 * hiss(t, 150, 1400, 0.20, 0.03, 0.03) + 0.05 * hiss(t, 2500, 9000, 0.12, 0.05, 0.02), drive=2.0)

t = seconds(0.7)
save("shell_clang", 0.8 * hiss(t, 1200, 11000, 0.007) + 0.9 * clink(t, 0, (410, 930, 1610, 2480, 3790), 0.12)
     + 0.7 * thump(t, 240, 110, 0.01, 0.04), drive=1.5)

t = seconds(0.45)
save("shell_thud", 0.7 * hiss(t, 500, 6000, 0.008) + 1.4 * thump(t, 220, 80, 0.012, 0.045) + 0.18 * hiss(t, 900, 5000, 0.07, 0.02, 0.01),
     drive=1.5)

# A fighter's gun: 1200 a minute, which the ear hears as one ripping note more than as shots. Eighteen fill 0.9 seconds
SHOTS, EVERY = 18, 0.05
BIG = 0.0024
t = seconds(0.8)


def revolver() -> np.ndarray:
    one = country(shot(t, BIG, 0.005, 1.0, 0.10), 0.7, ((0.031, 0.35), (0.072, 0.25)), 0.10)
    return one / np.max(np.abs(one)) + 0.35 * thump(t, 150, 70, 0.018, 0.035)


def revolver_inside() -> np.ndarray:
    one = band(shot(t, BIG * 1.4, 0.004, 0.5, 0.10), 30, 1500, 1)
    return one / np.max(np.abs(one)) + 0.55 * thump(t, 120, 64, 0.02, 0.04)


loop("fighter_gun", ring(burst(revolver), 3.2), 0.92)
loop("fighter_gun_inside", ring(burst(revolver_inside), 2.2), 0.75)
t = seconds(1.8)
save("fighter_gun_end", band(country(shot(t, BIG * 1.3, 0.006, 0.5), 1.7, ((0.05, 0.5), (0.13, 0.45), (0.25, 0.35), (0.42, 0.2)), 0.30, 700)
                             * np.where(t < 0.012, t / 0.012 * 0.3, 1), 40, 3500, 1), 0.7, 2.0)

# The Gepard's pair of 35 mm guns, which take turns: as many shots as the fighter's gun, but each is bigger and rounder.
# They have their own chance, so that nothing above changes
rng = np.random.default_rng(35)
PAIR = 0.0031
t = seconds(0.8)


def pair() -> np.ndarray:
    one = country(shot(t, PAIR, 0.0058, 0.9, 0.08), 0.75, ((0.038, 0.35), (0.088, 0.28)), 0.12)
    return one / np.max(np.abs(one)) + 0.50 * thump(t, 130, 58, 0.022, 0.042)


def pair_inside() -> np.ndarray:
    one = band(shot(t, PAIR * 1.4, 0.005, 0.45, 0.08), 28, 1200, 1)
    return one / np.max(np.abs(one)) + 0.65 * thump(t, 105, 52, 0.024, 0.045)


loop("flak_guns", ring(burst(pair), 3.0), 0.95)
loop("flak_guns_inside", ring(burst(pair_inside), 2.0), 0.72)
t = seconds(2.2)
save("flak_guns_end", band(country(shot(t, PAIR * 1.3, 0.007, 0.5), 2.0, ((0.06, 0.5), (0.15, 0.45), (0.30, 0.38), (0.52, 0.24)), 0.34, 600)
                           * np.where(t < 0.012, t / 0.012 * 0.3, 1), 32, 3000, 1), 0.75, 2.0)
