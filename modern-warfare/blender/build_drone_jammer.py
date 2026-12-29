"""
Builds the drone jammer, a radio transmitter in the shape of a rifle with a wide flat aerial instead of a barrel: its model, its
battery, the lamps that shine while it is on, and the pictures of it and its battery in the inventory.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \\
        --python modern-warfare/blender/build_drone_jammer.py [-- preview]

As in build_rifle.py, whose shapes and paint it borrows, the front points along -Z, +Y is up and the origin is where the grip
meets the housing. The sight is the rifle's, in the same place, so it needs no numbers of its own in GunView.
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

import build_rifle  # noqa: E402
from build_rifle import along, dimmed, picture, red_dot, slab  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

GREY, PALE, DARK = "4b5055", "62686c", "24272a"
HEAD_BACK, HEAD_FRONT = -0.335, -0.600
#: Half as wide as the aerial, and its lower and upper edge. The line of sight passes above it.
WIDE, LOW, HIGH = 0.098, -0.020, 0.094


def paint() -> Sheet:
    s = build_rifle.paint(256)  # the aerial needs room of its own
    for name in ("upper", "guard", "slots", "polymer", "stock", "magazine"):  # these get a coat of their own
        del s.regions[name]
    body = s.region("upper", 0, 0, 64, 20, GREY, 0.035)
    body.rows((0,), 1.25).rows((19,), 0.65).panel(4, 3, 24, 13).panel(34, 3, 26, 13).rect(38, 6, 18, 1, DARK).rect(38, 9, 18, 1, DARK).rect(38, 12, 18, 1, DARK)
    s.region("guard", 64, 0, 32, 64, GREY, 0.035).rows(range(2, 64, 4), 0.62).rows(range(3, 64, 4), 1.18)
    s.region("slots", 96, 0, 16, 64, DARK, 0.03).rows(range(4, 60, 6), 0.55)
    s.region("polymer", 0, 44, 32, 32, "3a3e42", 0.045).rows((0,), 1.25)
    s.region("stock", 24, 76, 40, 24, GREY, 0.04).rows((0,), 1.25).rows((23,), 0.65).rect(8, 7, 24, 10, DARK)
    battery = s.region("magazine", 64, 64, 32, 48, "2f3336", 0.04)
    battery.panel(3, 4, 26, 28).rect(6, 36, 20, 7, "c7a43a").rect(8, 38, 7, 3, DARK).rect(17, 38, 7, 3, DARK).rows((0, 47), 0.6)
    # The aerial: a smooth cover over the front, ribs along its sides and rivets round the edge of the back
    cover = s.region("cover", 128, 0, 48, 32, PALE, 0.025)
    cover.panel(2, 2, 44, 28).cols((16, 31), 0.75).dots(((4, 4), (43, 4), (4, 27), (43, 27)), 0.5)
    s.region("ribs", 176, 0, 64, 32, GREY, 0.03).rows((0,), 1.3).rows((31,), 0.6).rows((7, 15, 23), 0.62).rows((8, 16, 24), 1.18)
    s.region("top", 128, 32, 48, 64, GREY, 0.03).cols((0, 47), 1.2).panel(6, 6, 36, 52).cols((15, 16, 31, 32), 0.7)
    s.region("back", 176, 32, 48, 32, "3a3e42", 0.035).panel(2, 2, 44, 28).dots(((4, 4), (43, 4), (4, 27), (43, 27)), 1.8)
    s.region("glass", 176, 64, 16, 8, "3a1f12", 0.02).rows((0, 7), 0.6)
    s.region("lit", 192, 64, 16, 8, "ff9a2e", 0.0).rect(0, 2, 16, 4, "ffd08a")
    s.region("switch", 208, 64, 16, 16, "8f2f26", 0.04).radial([(1.0, "1b1d1f"), (0.75, "a63a2e"), (0.3, "c2544a")])
    return s


LAMPS = ((-0.0730, 0.0560, -0.0290, 0.0720), (0.0290, 0.0560, 0.0730, 0.0720))  # on the back of the aerial, either side of the hand


def lamps(p: Part, region: str, out: float) -> None:
    """Its owner sees them past the sight, and everybody else on both sides of it."""
    for x0, y0, x1, y1 in LAMPS:
        p.box((x0, y0, HEAD_BACK - 0.002), (x1, y1, HEAD_BACK + 0.004 + out), region)
    for side in (-1, 1):
        x = side * (WIDE + 0.002 + out)
        p.box((min(x, x - side * 0.006), 0.026, -0.560), (max(x, x - side * 0.006), 0.044, -0.390), region)


def jammer(s: Sheet) -> Part:
    p = Part("drone_jammer", s)
    # The housing with the transmitter in it
    slab(p, [(0.078, 0.026), (0.078, 0.064), (0.066, 0.0745), (-0.165, 0.0745), (-0.165, 0.004), (-0.050, -0.006), (0.050, -0.004), (0.070, 0.012)], 0.0255, "upper", "upper")
    along(p, -0.0310, 0.012, 0.0310, 0.060, -0.030, -0.158, "guard", "polymer", chamfer=0.006)  # cooling fins
    slab(p, [(-0.052, -0.004), (-0.166, -0.004), (-0.166, -0.022), (-0.066, -0.022)], 0.0300, "polymer")  # where the battery goes in
    # Trigger and its guard
    slab(p, [(-0.066, -0.022), (-0.062, -0.035), (0.004, -0.035), (0.004, -0.030), (-0.058, -0.030), (-0.060, -0.022)], 0.0065, "steel")
    slab(p, [(-0.022, -0.003), (-0.016, -0.003), (-0.020, -0.022), (-0.026, -0.024)], 0.0035, "steel")
    slab(p, [(0.002, -0.003), (0.046, -0.003), (0.078, -0.098), (0.040, -0.108), (0.022, -0.060)], 0.0155, "grip")
    # The switch that the thumb presses once a new battery is in. GunMotion knows where it is
    knob = Matrix.Translation((-0.0300, 0.006, -0.036)) @ frame(axis="-x")
    p.lathe([("switch", [(0.0095, -0.006), (0.0095, 0.004)])], knob, 10)
    p.disc("switch", 0.0095, 0.004, knob, 10)
    # Handguard, and the cable to the aerial under it
    along(p, -0.0240, 0.0170, 0.0240, 0.0690, -0.160, HEAD_BACK, "slots", chamfer=0.010)
    along(p, -0.0180, 0.0125, 0.0180, 0.0175, -0.168, HEAD_BACK, "guard")
    along(p, -0.0105, 0.0735, 0.0105, 0.0805, 0.060, -0.165, "guard")
    # The aerial, wide and flat, its corners cut off
    c = 0.020
    outline = [(-WIDE + c, LOW), (WIDE - c, LOW), (WIDE, LOW + c), (WIDE, HIGH - c), (WIDE - c, HIGH), (-WIDE + c, HIGH), (-WIDE, HIGH - c), (-WIDE, LOW + c)]
    lay = Matrix(((1, 0, 0, 0), (0, 0, 1, 0), (0, -1, 0, 0), (0, 0, 0, 1)))
    p.prism(outline, -HEAD_BACK, -HEAD_FRONT, "ribs", "back", lay)
    face = [(x * 0.90, (y - 0.037) * 0.90 + 0.037) for x, y in outline]
    p.prism(face, -HEAD_FRONT, -HEAD_FRONT + 0.014, "top", "cover", lay)
    for x in (-0.052, 0.0, 0.052):  # three aerials side by side under the cover, one for each band
        along(p, x - 0.016, HIGH, x + 0.016, HIGH + 0.0045, HEAD_BACK - 0.030, HEAD_FRONT + 0.030, "top", "polymer")
    lamps(p, "glass", 0.0)
    # Stock: two struts to a plate
    along(p, -0.0085, 0.044, 0.0085, 0.062, 0.290, 0.074, "stock", chamfer=0.003)
    slab(p, [(0.066, 0.014), (0.076, 0.030), (0.290, -0.030), (0.290, -0.050), (0.270, -0.050)], 0.0075, "stock")
    slab(p, [(0.282, 0.070), (0.306, 0.066), (0.306, -0.062), (0.282, -0.058)], 0.0190, "polymer")
    slab(p, [(0.306, 0.068), (0.318, 0.064), (0.318, -0.060), (0.306, -0.064)], 0.0205, "butt")
    red_dot(p)
    return p


def battery(s: Sheet) -> Part:
    """A block with contacts on top, which go up into the housing."""
    p = Part("drone_jammer_magazine", s)
    slab(p, [(-0.076, -0.010), (-0.076, -0.112), (-0.156, -0.112), (-0.156, -0.010)], 0.0255, "magazine")
    slab(p, [(-0.073, -0.111), (-0.073, -0.124), (-0.159, -0.124), (-0.159, -0.111)], 0.0280, "polymer")
    slab(p, [(-0.090, 0.004), (-0.090, -0.010), (-0.142, -0.010), (-0.142, 0.004)], 0.0140, "polymer")
    for x in (-0.007, 0.007):
        p.box((x - 0.003, 0.004, -0.134), (x + 0.003, 0.0075, -0.098), "brass")
    return p


def shining(s: Sheet) -> Part:
    p = Part("drone_jammer_lamps", s)
    lamps(p, "lit", 0.0012)
    return p


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "drone_jammer.png"))
    parts = [jammer(s), battery(s), shining(s)]
    for part in parts:
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        place(part, image, Matrix.Translation((0, 0.17, 0)))
        print(part.name, len(part.faces), "faces")
    if "preview" in sys.argv:
        render("drone_jammer", [((-1.05, 0.55, -0.95), (0, 0.17, -0.14), 60), ((1.0, 0.55, 0.85), (0, 0.17, -0.14), 60),
                                ((-1.5, 0.17, -0.14), (0, 0.17, -0.14), 60), ((0, 0.17 + build_rifle.SIGHT, 0.55), (0, 0.17 + build_rifle.SIGHT, -1), 45)])
    picture("drone_jammer", [dimmed(p, 0.8) for p in parts[:2]])
    picture("jammer_battery", [dimmed(battery(s), 0.8)], tilt=0)


if __name__ == "__main__":
    main()
