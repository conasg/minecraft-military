"""
Builds the poles of the flags and banners, with their pictures in the inventory. The cloth is drawn by FlagRenderer, whose
sizes must match the poles here. Run from the repository root:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_flags.py [-- preview]
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, material, new_scene, place, render  # noqa: E402
from vehicle_kit import icon  # noqa: E402

PX = 1 / 16
# Half as thick as the poles are, and the same as what one can touch (FlagPoleBlock)
SMALL, LARGE = PX, 2 * PX


def sheet() -> Sheet:
    s = Sheet(6410, 64)
    s.region("pole", 0, 0, 16, 32, "c9ccca", 0.03).cols((0, 15), 0.85)
    s.region("band", 16, 0, 16, 8, "8b9092", 0.04)
    s.region("plate", 16, 8, 16, 16, "6d7275", 0.05).dots([(2, 2), (13, 2), (2, 13), (13, 13)], 0.5)
    s.region("ball", 32, 0, 16, 16, "d2a53c", 0.05)
    s.region("wood", 0, 32, 16, 32, "7a5c3a", 0.07)
    return s


def post(p: Part, half: float, y0: float, y1: float, side: str, cap: str | None = None) -> None:
    p.box((-half, y0, -half), (half, y1, half), side, cap)


def small(s: Sheet) -> list[Part]:
    foot, pole, top = Part("small_flag_foot", s), Part("small_flag_pole", s), Part("small_flag_top", s)
    post(foot, 3 * PX, 0, PX, "band", "plate")
    post(foot, 2 * PX, PX, 3 * PX, "band", "band")
    post(foot, SMALL, 3 * PX, 1, "pole")
    post(pole, SMALL, 0, 1, "pole")
    post(top, SMALL, 0, 14 * PX, "pole", "band")
    post(top, 1.5 * PX, 13 * PX, 16 * PX, "ball", "ball")
    return [foot, pole, top]


def large(s: Sheet) -> list[Part]:
    foot, pole, top = Part("large_flag_foot", s), Part("large_flag_pole", s), Part("large_flag_top", s)
    post(foot, 7 * PX, 0, 2 * PX, "band", "plate")
    post(foot, 4 * PX, 2 * PX, 6 * PX, "band", "band")
    post(foot, LARGE, 6 * PX, 1, "pole")
    post(pole, LARGE, 0, 1, "pole")
    post(top, LARGE, 0, 12 * PX, "pole", "band")
    post(top, 3 * PX, 11 * PX, 16 * PX, "ball", "ball")
    return [foot, pole, top]


def banners(s: Sheet) -> list[Part]:
    """With the sizes of Minecraft's: 42 by 20 dots of the model, each two thirds of a dot of a block."""
    stand, bar = Part("team_banner_stand", s), Part("team_banner_bar", s)
    d = 2 / 3 / 16
    stand.box((-d, 0, -d), (d, 42 * d, d), "wood", "wood")
    for part in (stand, bar):
        part.box((-10 * d, 42 * d, -d), (10 * d, 44 * d, d), "wood", "wood")
    return [stand, bar]


def main() -> None:
    new_scene()
    s = sheet()
    image = material(s.save(ASSETS / "textures" / "block" / "flag_pole.png"))
    x = -2.0
    for parts in (small(s), large(s)):
        for i, part in enumerate(parts):
            part.export(ASSETS / "models" / "block" / f"{part.name}.obj", offset=(0.5, 0.0, 0.5))
            place(part, image, Matrix.Translation((x, i, 0)))
        x += 1.6
    for part in banners(s):
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        place(part, image, Matrix.Translation((x, 0, 0)))
        x += 1.3
    small_rows = ["..g.............", "..paaaaaaa......", "..paaaaaaaaa....", "..pwaaaaaaaaa...", "..pwwaaaaaaaa...", "..pbwwaaaaaa....",
                  "..pbbwwaaaaaa...", "..pbwwaaaaaaaa..", "..pwwaaaaaaaaa..", "..pwaa....aaa...", "..pa............", "..p.............",
                  "..p.............", "..p.............", "..p.............", ".kkk............"]
    large_rows = [".gg.............", ".gg.............", ".ppaaaaaaaaaa...", ".ppwaaaaaaaaaaa.", ".ppwwaaaaaaaaaa.", ".ppbwwaaaaaaaaa.",
                  ".ppbbwwaaaaaaa..", ".ppbbwwaaaaaaaa.", ".ppbwwaaaaaaaaa.", ".ppwwaaaaaaaaaa.", ".ppwaa....aaaaa.", ".pp.............",
                  ".pp.............", ".pp.............", "kkkk............", "kkkk............"]
    banner_rows = ["................", "...tttttttttt...", "...aaaaaaaaaa...", "...aaaaaaaaaa...", "...waaaaaaaaa...", "...wwaaaaaaaa...",
                   "...bwwaaaaaaa...", "...bbwwaaaaaa...", "...bbwwaaaaaa...", "...bwwaaaaaaa...", "...wwaaaaaaaa...", "...waaaaaaaaa...",
                   "...aaaaaaaaaa...", "...aaaaaaaaaa...", "...aaaaaaaaaa...", "................"]
    colours = {"g": "d2a53c", "p": "c9ccca", "k": "6d7275", "a": "55613a", "b": "c8ad7f", "w": "f2f2ea", "t": "7a5c3a"}
    for name, rows in (("small_flag", small_rows), ("large_flag", large_rows), ("team_banner", banner_rows)):
        icon(name, rows, colours)
    if "preview" in sys.argv:
        render("flags", [((0.4, 1.4, 5.5), (0.2, 1.4, 0), 40), ((-0.1, 0.8, 1.6), (-0.4, 0.3, 0), 40)])


main()
