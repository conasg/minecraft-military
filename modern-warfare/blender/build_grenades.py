"""
Builds the hand grenades: their models, the pictures of them in the inventory, and their sounds.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_grenades.py [-- preview]

+Y is the top, with the fuse; the origin is the middle. They are larger than real ones, or they could not be seen in grass.
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
from mathutils import Matrix  # noqa: E402

from build_launch_sounds import RATE, band, crackle, envelope, save, sweep  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402
from vehicle_kit import icon  # noqa: E402

# name: body, band
CANS = {"smoke_grenade": ("66724f", "dfe2dc"), "incendiary_grenade": ("8d8f90", "8a3a9c"), "tear_gas_grenade": ("8f9599", "b8322a")}


def paint() -> Sheet:
    s = Sheet(5150, 128)
    s.region("frag", 0, 0, 64, 32, "4e5a36", 0.05).rows((15, 16), 0.72).cols((0, 16, 32, 48), 0.85)
    s.region("yellow", 64, 0, 32, 8, "d8b13a", 0.03)
    s.region("metal", 64, 8, 32, 16, "8c9397", 0.04).rows((7,), 1.18)
    s.region("dark", 96, 0, 32, 16, "24282a", 0.05)
    for i, (name, (body, stripe)) in enumerate(CANS.items()):
        y = 32 + i * 24
        can = s.region(name, 0, y, 64, 24, body, 0.035)
        can.rows((0, 23), 0.62).rows((1,), 1.15).rect(0, 6, 64, 4, stripe)
        for x in range(4, 60, 5):
            can.rect(x, 14, 3, 1, "2c312c")
        s.region(name + "_end", 64, y, 24, 24, body, 0.04).radial([(1.0, body), (0.82, "4a4f4c"), (0.74, body), (0.3, "3a3e3c")])
    s.region("bang", 0, 104, 64, 24, "2e3335", 0.05).rows((0, 23), 1.5).rect(0, 10, 64, 3, "5d8fc4")
    s.region("hole", 64, 104, 16, 16, "0c0d0e", 0.02).radial([(1.0, "3a4043"), (0.75, "0a0b0c")])
    s.region("shell", 96, 16, 32, 16, "59643f", 0.04).rows((0, 15), 0.75).rect(0, 7, 32, 2, "c9b03a")
    s.region("copper", 80, 104, 16, 16, "a8693f", 0.04)
    return s


def fuse(p: Part, y: float) -> None:
    """Only the head: the pin stays with whoever threw it, and the lever flies off."""
    p.lathe([("metal", [(0.034, y), (0.034, y + 0.030), (0.026, y + 0.045)])], sides=8)
    p.disc("metal", 0.026, y + 0.045, sides=8)
    p.box((-0.012, y + 0.045, -0.018), (0.012, y + 0.053, 0.018), "dark")


def frag(s: Sheet) -> Part:
    p = Part("frag_grenade", s)
    r, y = 0.090, -0.020
    ball = [(r * math.cos(a), y + r * math.sin(a)) for a in (math.radians(d) for d in range(-90, 76, 15))]
    p.lathe([("frag", ball)], sides=14)
    p.lathe([("yellow", [(r * math.cos(math.radians(38)) + 0.002, y + r * math.sin(math.radians(38))),
                         (r * math.cos(math.radians(50)) + 0.002, y + r * math.sin(math.radians(50)))])], sides=14)
    fuse(p, 0.062)
    return p


def can(s: Sheet, name: str) -> Part:
    p = Part(name, s)
    p.lathe([(name, [(0.062, -0.125), (0.066, -0.118), (0.066, 0.082), (0.062, 0.089)])], sides=14)
    p.disc(name + "_end", 0.062, 0.089, sides=14)
    p.disc(name + "_end", 0.062, 0.125, frame(axis="-y"), sides=14)
    fuse(p, 0.089)
    return p


def flashbang(s: Sheet) -> Part:
    p = Part("flashbang", s)
    for lo, hi in ((-0.125, -0.103), (0.062, 0.084)):  # six-sided ends keep it from rolling away
        p.lathe([("metal", [(0.066, lo), (0.066, hi)])], sides=6)
        p.disc("metal", 0.066, hi, sides=6)
        p.disc("metal", 0.066, -lo, frame(axis="-y"), sides=6)
    p.lathe([("bang", [(0.050, -0.103), (0.050, 0.062)])], sides=12)
    for row, y in enumerate((-0.066, 0.026)):
        for i in range(6):
            a = math.radians(60 * i + 30 * row)
            p.disc("hole", 0.015, 0.0505, Matrix.Translation((0, y, 0)) @ Matrix.Rotation(a, 4, "Y") @ frame(axis="z"), sides=8)
    fuse(p, 0.084)
    return p


def warhead(s: Sheet) -> Part:
    """For a bomber drone: the front of an anti-tank rocket, its nose toward +Z, with printed fins at the back."""
    p = Part("anti_tank_warhead", s)
    line = frame(axis="z")
    p.lathe([("shell", [(0.040, -0.085), (0.066, -0.040), (0.066, 0.075)]), ("copper", [(0.066, 0.075), (0.030, 0.150), (0.014, 0.165), (0.014, 0.200)])], line, sides=12)
    p.disc("metal", 0.014, 0.200, line, sides=12)
    p.lathe([("dark", [(0.018, -0.200), (0.018, -0.085)])], line, sides=8)
    p.disc("dark", 0.040, 0.085, frame(axis="-z"), sides=12)
    p.disc("dark", 0.018, 0.200, frame(axis="-z"), sides=8)
    for i in range(4):
        p.box((-0.004, 0.015, -0.200), (0.004, 0.066, -0.125), "yellow", at=Matrix.Rotation(math.radians(45 + 90 * i), 4, "Z"))
    return p


def pictures() -> None:
    icon("anti_tank_warhead", ["................", "............mm..", "...........cmm..", ".........cccc...", "........cccck...", ".......acccck...", "......abbcck....",
                               ".....abbbaak....", ".....ybbaad.....", "....ayybad......", "....aaaydd......", "...kdaad........", ".fkk.dd.........", "..fk............",
                               "...ff...........", "................"],
         {"m": "aab1b4", "c": "b57547", "k": "7c4a2b", "a": "59643f", "b": "76835a", "d": "3d452b", "y": "c9b03a", "f": "d8b13a"})
    icon("frag_grenade", ["................", "......lll.......", ".....lmmll......", "...r.lmm.ll.....", "..r.rmmm..l.....", "...r.mm...l.....",
                          "....yyyyy.l.....", "...aabbbaal.....", "..aabbccbaal....", "..abbccbbaad....", "..abbbbbbaad....", "..aabbbbaaad....",
                          "..daabbaaadd....", "...daaaaadd.....", "....ddddd.......", "................"],
         {"l": "6a746c", "m": "9aa1a4", "r": "c3c8ca", "y": "d8b13a", "a": "4e5a36", "b": "5f6c43", "c": "7c8a5c", "d": "343c25"})
    shape = ["................", "......lll.......", ".....lmmll......", "...r.lmm.ll.....", "..r.rmmm..l.....", "...raaaaa.l.....", "...abbbbaal.....",
             "...sttsssul.....", "...sttsssul.....", "...abbaaadl.....", "...abbaaad......", "...abxaxad......", "...abbaaad......", "...abbaaad......",
             "...dddddd.......", "................"]
    for name, (a, b, d, s, t, u) in {"incendiary_grenade": ("8d8f90", "aeb1b2", "5a5d5e", "8a3a9c", "ab5cbd", "5f266d"),
                                     "tear_gas_grenade": ("8f9599", "b0b6b9", "5b6063", "b8322a", "d6584f", "7f201a")}.items():
        icon(name, shape, {"l": "6a746c", "m": "9aa1a4", "r": "c3c8ca", "x": "2c312c", "a": a, "b": b, "d": d, "s": s, "t": t, "u": u})
    icon("flashbang", ["................", "......lll.......", ".....lmmll......", "...r.lmm.ll.....", "..r.rmmm..l.....", "..mmmmmmmml.....", "..nnnnnnnnl.....",
                       "...abaxaad......", "...abaaaad......", "...sttsssu......", "...abaaaad......", "...axaaxad......", "...abaaaad......", "..mmmmmmmm......",
                       "..nnnnnnnn......", "................"],
         {"l": "6a746c", "m": "9aa1a4", "n": "6b7175", "r": "c3c8ca", "x": "0c0d0e", "a": "33393b", "b": "4d5558", "d": "202425", "s": "5d8fc4", "t": "86b2df",
          "u": "3c6490"})


def sounds() -> None:
    s = 0.32  # the pin slides out and the lever is held down
    slide = band(s, 1800, 5200, -3) * envelope(s, [(0, 0), (.02, .5), (.07, .3), (.09, 0), (s, 0)])
    click = band(s, 900, 3600, -5) * envelope(s, [(0, 0), (.10, 0), (.102, 1), (.125, .15), (.16, 0), (s, 0)])
    save("grenade_pin", slide * .5 + click, 0.5)

    s = 2.4  # a very sharp crack with little body, and its echo
    crack = band(s, 500, 12000, -2) * envelope(s, [(0, 0), (.0006, 1), (.012, .5), (.05, .10), (.16, .02), (.3, 0), (s, 0)])
    body = sweep(s, 260, 62, 34) * envelope(s, [(0, 0), (.0015, 1), (.05, .6), (.18, 0), (s, 0)])
    echo = band(s, 110, 1900, -5) * envelope(s, [(0, 0), (.02, .5), (.2, .22), (.8, .06), (2.0, 0), (s, 0)])
    save("flashbang", crack * 1.7 + body * 1.5 + echo * .6, 0.98)

    s = 3.0
    t = np.arange(int(RATE * s)) / RATE
    waver = 1 + .09 * np.sin(2 * np.pi * t * 4 / s) + .06 * np.sin(2 * np.pi * t * 9 / s + 1)
    save("grenade_hiss", (band(s, 1400, 7000, -4) + band(s, 250, 1200, -4) * .35) * waver, 0.5)
    save("incendiary_burn", (band(s, 160, 1500, -4) * .8 + band(s, 1800, 7000, -4) * .55 + crackle(s, 260, 700, 4200) * .35) * waver, 0.62)

    # Whole turns in the loop, so that it has no seam. The beat between close notes makes it swim
    ring = sum(a * np.sin(2 * np.pi * np.round(f * s) / s * t + k) for k, (f, a) in enumerate(((5210, 1), (5213, .8), (6840, .35), (3930, .18))))
    save("ears_ringing", ring, 0.55)


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "grenades.png"))
    for i, part in enumerate([frag(s), *(can(s, name) for name in CANS), flashbang(s), warhead(s)]):
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        place(part, image, Matrix.Translation((i * 0.26 - 0.52, 0.125, 0)) @ Matrix.Rotation(0.6, 4, "Y"))
    pictures()
    sounds()
    if "preview" in sys.argv:
        render("grenades", [((0.1, 0.55, 1.5), (0, 0.10, 0), 45), ((0.6, 0.25, -1.2), (0, 0.10, 0), 45)])


main()
