"""
Makes the sounds of the rifle that people carry, of the light machine gun, and of the machine gun beside a vehicle's cannon, out of the recordings in ``samples/guns`` (free to use, see SOURCE.md
there). Needs only what Blender ships with:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_gun_sounds.py
"""

from pathlib import Path

import aud
import numpy as np

RATE = 44100
HERE = Path(__file__).resolve().parent
SAMPLES = HERE / "samples/guns"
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

# The machine gun: 750 a minute, so ten shots fill 0.8 seconds, and what still rings at the end runs on into the start
SHOTS, EVERY = 10, 0.08
rng = np.random.default_rng(750)
gun = trim(load("machine_gun"))


def burst(shot: np.ndarray, shots: int = SHOTS, every: float = EVERY) -> np.ndarray:
    n = int(RATE * every)
    out = np.zeros(shots * n)
    shot = shot * np.clip(np.arange(len(shot)) / RATE / 0.0015, 0, 1)  # no click where it is laid in
    for k in range(shots):
        one = pitched(shot, rng.uniform(0.982, 1.018)) * rng.uniform(0.9, 1.0)
        np.add.at(out, (k * n + int(rng.uniform(0, 0.0015) * RATE) + np.arange(len(one))) % len(out), one)
    return out


def loop(name: str, wave: np.ndarray, drive: float, level: float) -> None:
    wave = np.tanh(wave / np.max(np.abs(wave)) * drive)  # the same all the way round, so that there is no seam
    wave = (wave / np.max(np.abs(wave)) * level).astype(np.float32).reshape(-1, 1)
    aud.Sound.buffer(wave, RATE).write(str(OUT / f"{name}.ogg"), RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32,
                                       aud.CONTAINER_OGG, aud.CODEC_VORBIS, 128000)
    print(f"{name}: {len(wave) / RATE:.3f} s, going round")


def crisp(wave: np.ndarray, fade: float, rest: float) -> np.ndarray:
    """Lets the land's answer die away sooner. At its full length one shot would drown the next."""
    since = np.maximum(np.arange(len(wave)) / RATE - 0.006, 0)
    return wave * (rest + (1 - rest) * np.exp(-since / fade))


# The boom may ring on into the next shot, but not the hiss: bursts of that alone sound like tearing cloth
# It must be fading by the middle, or the gun seems to fire twice as fast
near = gun * (1 - 0.55 * np.exp(-((np.arange(len(gun)) / RATE - 0.046) / 0.008) ** 2))  # an echo comes just there
boom = crisp(band(near, 35, 420, 2), 0.017, 0.04)
crack = crisp(band(near, 420, 5200), 0.020, 0.05)
loop("machine_gun", burst(2.3 * boom + 0.75 * crack), 2.3, 0.85)

# Inside, the hull keeps out the crack and answers at once
hull = 1.9 * boom + 0.8 * band(crack, 40, 2000)
for late, strength in ((0.006, 0.5), (0.013, 0.35)):
    k = int(late * RATE)
    hull[k:] += strength * band(hull, 40, 1300)[:-k].copy()
loop("machine_gun_inside", burst(hull), 2.2, 0.7)

# After the last shot only the answer of the land is left, and that swells before it dies
echo = band(gun[int(0.05 * RATE):], 60, 5000)
echo *= 1 - np.exp(-np.arange(len(echo)) / RATE / 0.010)
save("machine_gun_end", echo, 0.55, 1.3, 0.7)

# The light machine gun that people carry: the same rounds as the rifle, 800 a minute, so twelve shots fill 0.9 seconds. A
# single shot has its own sound, as a loop can not be cut off fast enough for one
for i, pitch in enumerate((1.07, 1.045), 1):
    save(f"light_machine_gun_fire{i}", 1.5 * pitched(crisp(band(near, 35, 420, 2), 0.05, 0.25), pitch) + 0.8 * pitched(crisp(band(near, 420, 7000), 0.03, 0.16), pitch),
         0.95, 0.9, 0.5)
loop("light_machine_gun", burst(2.1 * pitched(boom, 1.07) + 0.85 * pitched(crisp(band(near, 420, 4600), 0.018, 0.05), 1.07), 12, 0.075), 2.2, 0.85)
save("light_machine_gun_end", pitched(echo, 1.07), 0.55, 1.2, 0.7)
save("light_machine_gun_open", pitched(trim(load("cover_open")), 0.92), 0.55, 0.45, 0.12)
save("light_machine_gun_close", pitched(trim(load("cover_close")), 0.88), 0.75, 0.55, 0.2)
save("light_machine_gun_box_out", pitched(trim(load("box_out")), 0.85), 0.55, 0.55, 0.12)
save("light_machine_gun_box_in", pitched(trim(load("box_in")), 0.82), 0.65, 0.38, 0.1)
pull, release = trim(load("handle_pull")), trim(load("handle_release"))
both = np.zeros(int(0.75 * RATE))
both[:min(len(pull), int(0.30 * RATE))] = 0.8 * pull[:int(0.30 * RATE)]
start = int(0.22 * RATE)
both[start:start + len(release)] += release[:len(both) - start]
save("light_machine_gun_bolt", pitched(both, 0.92), 0.65, 0.75, 0.2)

# The marksman's rifle: a bigger charge behind each shot, and nothing that follows soon after, so it may ring out over the land
long_shot = trim(load("marksman_fire"))
deep = pitched(boom, 0.86)
for i, pitch in enumerate((0.95, 0.93), 1):
    one = pitched(band(long_shot, 40, 9000), pitch)
    n = min(len(one), len(deep))
    one = one / np.max(np.abs(one))
    one[:n] += 1.1 * deep[:n] / np.max(np.abs(deep))
    save(f"marksman_rifle_fire{i}", np.tanh(one / np.max(np.abs(one)) * 1.8), 0.97, 1.5, 0.8)
far = pitched(band(band(long_shot, 45, 900), 40, 1500), 0.85)
save("marksman_rifle_far", np.tanh(far / np.max(np.abs(far)) * 2.4), 0.92, 1.7, 0.9)

# With a suppressor: the gas comes out slowly, so there is no boom and no hard front. What is left is a short dull push and the
# hiss of the gas. A click of the bolt after it would sound like a second shot
def suppressed(shot: np.ndarray, low: float, ring: float) -> np.ndarray:
    t = np.arange(len(shot)) / RATE
    push = band(shot, low, 620, 2) * np.exp(-t / 0.030)
    hiss = band(shot, 900, 5200) * np.exp(-t / 0.016) * np.minimum(1, t / 0.0012)
    land = band(shot, 120, 1400) * np.minimum(1, t / 0.05) * np.exp(-t / 0.16)
    return sum(part / np.max(np.abs(part)) * k for part, k in ((push, 1.0), (hiss, 0.42), (land, ring)))


for i, pitch in enumerate((1.0, 0.98, 1.015), 1):
    save(f"rifle_suppressed{i}", suppressed(pitched(fire, pitch), 90, 0.10), 0.62, 0.45, 0.25)
for i, pitch in enumerate((0.80, 0.78), 1):  # the recording of its own shot swells twice, which is heard once the boom is gone
    save(f"marksman_rifle_suppressed{i}", suppressed(pitched(fire, pitch), 60, 0.16), 0.72, 0.6, 0.35)
muffled = suppressed(pitched(near, 1.07), 80, 0.08)
for i, pitch in enumerate((1.0, 0.98), 1):
    save(f"light_machine_gun_suppressed_fire{i}", pitched(muffled, pitch), 0.66, 0.45, 0.25)
loop("light_machine_gun_suppressed", burst(crisp(muffled, 0.03, 0.05), 12, 0.075), 1.3, 0.62)
save("light_machine_gun_suppressed_end", pitched(echo, 1.07), 0.14, 0.7, 0.5)

# The launcher: everything in the tube burns at once, so it is one hard bang and not the whoosh of a rocket. The recordings follow
# each other without a gap, or it would seem to fire twice
def laid(*parts) -> np.ndarray:
    out = np.zeros(max(len(w) for w, _ in parts))
    for wave, strength in parts:
        out[:len(wave)] += strength * wave / np.max(np.abs(wave))
    return out


thump, rumble = trim(load("launcher_thump")), trim(load("launcher_boom"))
rumble = band(rumble, 35, 900) * np.minimum(1, np.arange(len(rumble)) / RATE / 0.05)
bang = laid((pitched(band(long_shot, 60, 7000), 0.72), 1.0), (pitched(band(thump, 30, 3000), 0.85), 0.9), (rumble, 0.45))
bang = np.tanh(bang / np.max(np.abs(bang)) * 2.4)
bang *= 0.28 + 0.72 * np.exp(-np.maximum(np.arange(len(bang)) / RATE - 0.03, 0) / 0.09)  # hard and short, then only the land
save("anti_tank_launcher_fire", bang, 0.98, 2.4, 1.3)
away = laid((pitched(band(long_shot, 45, 700), 0.65), 1.0), (pitched(band(thump, 35, 500), 0.8), 0.8), (band(rumble, 40, 400), 0.6))
save("anti_tank_launcher_far", np.tanh(away / np.max(np.abs(away)) * 2.2), 0.92, 2.6, 1.4)

# The Javelin: a tube clicks onto the sight, and the shot is only a dull push, as the motor lights later
save("javelin_tube_in", laid((pitched(trim(load("box_in")), 0.68), 1.0), (pitched(trim(load("cover_close")), 0.75), 0.5)), 0.65, 0.5, 0.15)
push = laid((pitched(band(thump, 40, 1500), 1.05), 1.0), (band(rumble, 60, 1200), 0.35))
push *= 0.18 + 0.82 * np.exp(-np.maximum(np.arange(len(push)) / RATE - 0.05, 0) / 0.12)
save("javelin_fire", np.tanh(push / np.max(np.abs(push)) * 1.6), 0.85, 1.6, 0.9)
save("javelin_far", band(push, 40, 420), 0.7, 1.7, 0.9)

# The mortar: a round slides down the tube, and the shot is short and hollow, as only the open end of a pipe lets it out
slide = band(np.concatenate([trim(load("rustle5"), 0.01), np.zeros(RATE)]), 500, 3600)[:int(0.42 * RATE)]
slide *= np.linspace(0.35, 1.0, len(slide))
save("mortar_drop", slide, 0.42, 0.40, 0.08)
t = np.arange(int(1.4 * RATE)) / RATE
pipe = sum(a * np.sin(np.pi * 2 * f * t * (1 - 0.05 * np.minimum(t, 0.3))) * np.exp(-t / d) for f, a, d in ((88, 1.0, 0.085), (176, 0.55, 0.060), (268, 0.30, 0.045), (355, 0.16, 0.035)))
cough = band(thump, 45, 2600)
cough = cough * (0.10 + 0.90 * np.exp(-np.arange(len(cough)) / RATE / 0.07))
for i, pitch in enumerate((1.0, 0.97), 1):
    shot = laid((pitched(pipe, pitch), 0.75), (pitched(cough, 1.12 * pitch), 1.0), (pitched(band(long_shot, 120, 3500), 0.8 * pitch)[:int(0.12 * RATE)] * np.linspace(1, 0, int(0.12 * RATE)) ** 2, 0.45),
                (band(rumble, 40, 600), 0.16))
    save(f"mortar_fire{i}", np.tanh(shot / np.max(np.abs(shot)) * 2.0), 0.95, 1.5, 0.9)
far = laid((band(pipe, 40, 300), 1.0), (pitched(band(thump, 35, 420), 0.95), 0.8), (band(rumble, 40, 350), 0.30))
save("mortar_far", np.tanh(far / np.max(np.abs(far)) * 1.8), 0.82, 1.8, 1.0)
