"""
Builds the mines, the Claymore and the C4 that somebody on foot lays, and their pictures and the detonator's in the inventory.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_charges.py [-- preview]

+Y points away from what they lie on or stick to, +Z ahead. Their sizes must match ChargeKind (:core).
"""

import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, material, new_scene, place, render  # noqa: E402
from vehicle_kit import icon  # noqa: E402


def paint() -> Sheet:
    s = Sheet(6620, 128)
    s.region("tank_side", 0, 0, 64, 12, "5a6141", 0.04).rows((0, 11), 0.7).cols(range(3, 64, 8), 0.86)
    top = s.region("tank_top", 0, 16, 48, 48, "626a47", 0.035)
    top.radial([(1.0, "545b3c"), (0.93, "626a47"), (0.60, "4c5336"), (0.56, "6b734e"), (0.16, "3d432c")])
    top.rect(33, 21, 10, 5, "c9b03a").rect(35, 22, 6, 1, "4b4420")
    s.region("foot_side", 64, 0, 48, 12, "6d6b4c", 0.04).rows((0, 11), 0.7).cols(range(0, 48, 6), 0.75)
    foot = s.region("foot_top", 48, 16, 32, 32, "6d6b4c", 0.035)
    foot.radial([(1.0, "5f5d41"), (0.9, "747252"), (0.52, "22251f"), (0.46, "33372e"), (0.12, "8c9397")])
    front = s.region("clay_front", 0, 64, 64, 32, "5b6644", 0.035)
    front.rect(0, 0, 64, 2, "49523a").rect(0, 30, 64, 2, "49523a")
    # Raised letters are too small to read at this size, so only bars of them
    for y, spans in ((8, ((10, 11), (24, 9), (36, 6), (45, 9))), (18, ((16, 7), (26, 14), (43, 5)))):
        for x, w in spans:
            front.rect(x, y, w, 5, "75815c").rect(x, y + 5, w, 1, "424a33")
    s.region("clay_back", 64, 64, 64, 32, "525c3e", 0.035).rect(6, 12, 52, 9, "465033").rows((0, 31), 0.75)
    s.region("steel", 80, 16, 24, 16, "7f8689", 0.04).rows((0,), 1.2)
    s.region("dark", 104, 16, 24, 16, "26292a", 0.05)
    block = s.region("c4", 0, 96, 48, 24, "c9c3a8", 0.02)
    block.rect(0, 3, 48, 2, "a9a38a").rect(0, 19, 48, 2, "a9a38a").rect(16, 9, 18, 2, "6b6857").rect(19, 13, 12, 1, "6b6857")
    s.region("c4_side", 48, 96, 32, 12, "b8b297", 0.03)
    s.region("tape", 80, 96, 16, 12, "32382c", 0.05)
    s.region("board", 96, 96, 24, 16, "2d3a33", 0.03).rect(3, 3, 8, 5, "14201a").rect(14, 4, 3, 3, "c0392b").rect(3, 11, 16, 1, "7d8a80")
    s.region("red", 80, 112, 8, 8, "b5352b", 0.03)
    s.region("blue", 88, 112, 8, 8, "35589c", 0.03)
    s.region("warns", 96, 112, 24, 8, "c9b03a", 0.03).cols(range(0, 24, 4), 0.35)
    return s


def tank_mine(s: Sheet) -> Part:
    p = Part("anti_tank_mine", s)
    p.lathe([("tank_side", [(0.300, 0.0), (0.320, 0.012), (0.320, 0.072), (0.295, 0.092)])], sides=20)
    p.disc("tank_top", 0.295, 0.092, sides=20)
    p.lathe([("tank_side", [(0.165, 0.092), (0.158, 0.114)])], sides=16)
    p.disc("tank_top", 0.158, 0.114, sides=16)
    p.lathe([("dark", [(0.030, 0.114), (0.026, 0.120)])], sides=8)
    p.disc("steel", 0.026, 0.120, sides=8)
    p.box((-0.345, 0.045, -0.055), (-0.318, 0.060, 0.055), "steel")
    return p


def scattered_mine(s: Sheet) -> Part:
    """Out of a howitzer shell: a squat drum, with a bright band so that a careful driver sees it."""
    p = Part("scattered_mine", s)
    p.lathe([("foot_side", [(0.165, 0.0), (0.180, 0.014), (0.180, 0.100), (0.165, 0.114)])], sides=12)
    p.lathe([("warns", [(0.182, 0.045), (0.182, 0.070)])], sides=12)
    p.disc("foot_top", 0.165, 0.114, sides=12)
    p.lathe([("dark", [(0.040, 0.114), (0.034, 0.130)])], sides=8)
    p.disc("steel", 0.034, 0.130, sides=8)
    return p


def foot_mine(s: Sheet) -> Part:
    p = Part("anti_personnel_mine", s)
    p.lathe([("foot_side", [(0.150, 0.0), (0.170, 0.010), (0.170, 0.066), (0.150, 0.078)])], sides=14)
    p.disc("foot_top", 0.150, 0.078, sides=14)
    p.lathe([("dark", [(0.080, 0.078), (0.072, 0.106)])], sides=12)
    p.disc("foot_top", 0.072, 0.106, sides=12)
    return p


def claymore(s: Sheet) -> Part:
    """Curved, so that the balls spread. It stands on two pairs of legs like scissors."""
    p = Part("claymore", s)
    count, half, radius, thick = 6, math.radians(32), 0.42, 0.055
    lo, hi = 0.11, 0.29
    for i in range(count):
        a, b = -half + 2 * half * i / count, -half + 2 * half * (i + 1) / count

        def at(angle, r, y):
            return radius * 0.98 * math.sin(angle) * r / radius, y, r * math.cos(angle) - radius + 0.02

        u, v = i / count, (i + 1) / count
        outer, inner = radius, radius - thick
        # +X is its left, so from the front it is on the right hand side: u runs the other way
        p.face([at(a, outer, lo), at(b, outer, lo), at(b, outer, hi), at(a, outer, hi)], [(u, 1), (v, 1), (v, 0), (u, 0)], "clay_front", Matrix.Identity(4))
        p.face([at(b, inner, lo), at(a, inner, lo), at(a, inner, hi), at(b, inner, hi)], [(1 - v, 1), (1 - u, 1), (1 - u, 0), (1 - v, 0)], "clay_back", Matrix.Identity(4))
        p.face([at(a, outer, hi), at(b, outer, hi), at(b, inner, hi), at(a, inner, hi)], [(u, 0.06), (v, 0.06), (v, 0), (u, 0)], "clay_back", Matrix.Identity(4))
        p.face([at(b, outer, lo), at(a, outer, lo), at(a, inner, lo), at(b, inner, lo)], [(u, 0.06), (v, 0.06), (v, 0), (u, 0)], "clay_back", Matrix.Identity(4))
        if i in (0, count - 1):
            e = a if i == 0 else b
            pts = [at(e, inner, lo), at(e, outer, lo), at(e, outer, hi), at(e, inner, hi)]
            p.face(pts if i else pts[::-1], [(0, 1), (0.08, 1), (0.08, 0), (0, 0)] if i else [(0, 0), (0.08, 0), (0.08, 1), (0, 1)], "clay_back", Matrix.Identity(4))
    for x in (-0.13, 0.13):
        for lean in (0.42, -0.42):
            p.box((-0.006, -0.135, -0.005), (0.006, 0.0, 0.005), "steel", at=Matrix.Translation((x, 0.122, -0.05)) @ Matrix.Rotation(lean, 4, "X"))
    p.box((-0.012, 0.29, -0.045), (0.012, 0.302, 0.0), "dark")
    for x in (-0.10, 0.10):
        p.lathe([("steel", [(0.010, 0.285), (0.010, 0.315)])], Matrix.Translation((x, 0, -0.025)), 6)
        p.disc("dark", 0.010, 0.315, Matrix.Translation((x, 0, -0.025)), 6)
    return p


def c4(s: Sheet) -> Part:
    p = Part("c4", s)
    for x in (-0.115, 0.005):
        p.box((x, 0.0, -0.17), (x + 0.110, 0.075, 0.17), "c4_side", "c4")
    for z in (-0.10, 0.085):
        p.box((-0.120, 0.0, z), (0.120, 0.079, z + 0.030), "tape")
    p.box((-0.055, 0.075, -0.060), (0.055, 0.098, 0.075), "dark", "board")
    p.lathe([("steel", [(0.006, 0.098), (0.004, 0.155)])], Matrix.Translation((0.042, 0, -0.045)), 5)
    p.disc("dark", 0.004, 0.155, Matrix.Translation((0.042, 0, -0.045)), 5)
    for region, x in (("red", -0.032), ("blue", -0.018)):
        p.box((x, 0.082, 0.070), (x + 0.008, 0.090, 0.150), region)
        p.box((x, 0.070, 0.142), (x + 0.008, 0.090, 0.150), region)
    return p


def pictures() -> None:
    icon("anti_tank_mine", ["................", "................", ".....aaaaaa.....", "...aabbbbbbaa...", "..abbbccccbbba..", ".abbbcddddcbbba.",
                             ".abbcddeeddcbba.", ".abbcddeeddcyya.", ".abbbcddddcbbba.", ".sabbbccccbbbas.", ".ssaabbbbbbaass.", ".tsssaaaaaassst.",
                             "..ttssssssstt...", "....tttttttt....", "................", "................"],
         {"a": "6f7852", "b": "626a47", "c": "7d8660", "d": "4c5336", "e": "2c3022", "s": "525939", "t": "3b4129", "y": "c9b03a"})
    icon("anti_personnel_mine", ["................", "................", "................", "................", ".....kkkkkk.....", "....kllllllk....",
                                  "...akllmmllka...", "..aabkkkkkkbaa..", "..abbbbbbbbbba..", "..sabbbbbbbbas..", "..ssaaaaaaaass..", "..tststststst...",
                                  "...tttttttttt...", "................", "................", "................"],
         {"k": "22251f", "l": "33372e", "m": "8c9397", "a": "7f7d5b", "b": "6d6b4c", "s": "5f5d41", "t": "45442f"})
    icon("claymore", ["................", "................", "....m......m....", "...aaaaaaaaaa...", ".aabbbbbbbbbbaa.", ".abbbbbbbbbbbba.", ".abhhhbhhbhhhba.",
                      ".abbbbbbbbbbbba.", ".abbhhbhhhhbbba.", ".abbbbbbbbbbbba.", ".ssssssssssssss.", "....m......m....", "...m.m....m.m...",
                      "..m...m..m...m..", "................", "................"],
         {"a": "6c7852", "b": "5b6644", "h": "8a966e", "s": "3f4830", "m": "8b9296"})
    icon("c4", ["................", "................", "...........m....", "...........m....", "..cccctccccmccc.", "..cddctkkkkkddc.", "..cccctkgrkkccc.",
                "..cddctkkkkkddc.", "..cccctttttcccc.", "..cddcrcbccdddc.", "..ccccrcbctcccc.", "..sssssssststss.", "..eeeeeeeeeeeee.", "................",
                "................", "................"],
         {"c": "d3cdb3", "d": "b9b399", "t": "32382c", "k": "26292a", "g": "4f8a5d", "r": "b5352b", "b": "35589c", "s": "a39d84", "e": "847f69", "m": "8b9296"})
    icon("detonator", ["................", ".........m......", ".........m......", "....llllll......", "...lhhhhhhl.....", "...ghgggggd.....", "...ghgrrggd.....",
                       "...ghgrrggdll...", "...ghgggggd.l...", "...ghkkkkgd.l...", "...ghkkkkgdll...", "...ghgggggd.....", "...gggggggd.....", "....dddddd......",
                       "................", "................"],
         {"m": "8b9296", "l": "7b8764", "h": "6b7655", "g": "57614a", "d": "363d2c", "r": "c0392b", "k": "22251f"})


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "charges.png"))
    for i, part in enumerate((tank_mine(s), foot_mine(s), claymore(s), c4(s), scattered_mine(s))):
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        place(part, image, Matrix.Translation((i * 0.62 - 0.93, 0, 0)))
        place(part, image, Matrix.Translation((i * 0.62 - 0.93, 0, -0.9)) @ Matrix.Rotation(math.pi, 4, "Y"))
    pictures()
    if "preview" in sys.argv:
        render("charges", [((0.2, 1.0, 2.0), (0, 0.05, 0), 40), ((-0.9, 0.5, 1.1), (-0.3, 0.1, -0.2), 45)])


main()
