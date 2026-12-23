"""
Builds the vehicle bay controller: a steel cabinet with a sloped desk, a blueprint on its screen, and a beacon.
Run from the repository root:

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_vehicle_bay.py [-- preview]

The front faces -Z, which the block states turn towards the player.
"""

import sys
from math import atan2, degrees, radians
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix  # noqa: E402

from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

FRONT, BACK = -0.42, 0.42
LOW, HIGH = 0.66, 0.92  # the desk top, front and back


def paint() -> Sheet:
    s = Sheet(5207)
    olive, dark = "566043", "3c4431"
    side = s.region("side", 0, 0, 40, 40, olive).panel(5, 12, 30, 22, 0.96, 0.7).louvres(11, 17, 18, 10, "262b20", "616c4c")
    side.dots([(7, 14), (32, 14), (7, 31), (32, 31)], 0.5).rows((0,), 1.15)
    door = s.region("door", 40, 0, 40, 32, olive).panel(3, 3, 34, 26, 0.97, 0.66).rect(31, 13, 3, 7, "232622")
    door.rect(8, 7, 12, 6, "d8b02c").rect(9, 8, 10, 4, "22231f").rect(13, 9, 2, 2, "d8b02c")
    stripes = s.region("stripes", 0, 40, 64, 6, "d8a51e", 0.02)
    for y in range(6):
        for x in range(64):
            if (x + y) % 12 < 6:
                stripes.rect(x, y, 1, 1, "20211e")
    s.region("steel", 64, 40, 32, 8, "4a4f50").rows((0,), 1.3)
    s.region("desk", 80, 0, 40, 24, dark).rows((0, 23), 0.75)
    # The screen: a truck seen from the side, on a grid
    line, screen = "6fe3ef", s.region("screen", 0, 48, 44, 28, "0d2430", 0.02)
    screen.rows(range(3, 28, 5), 1.35).cols(range(3, 44, 5), 1.35)
    for x, y, w, h in ((6, 13, 1, 7), (6, 12, 8, 1), (14, 8, 1, 5), (14, 7, 9, 1), (23, 8, 1, 5), (23, 12, 13, 1), (36, 13, 1, 7),
                       (6, 19, 5, 1), (17, 19, 11, 1), (33, 19, 4, 1), (14, 12, 9, 1), (19, 8, 1, 4)):
        screen.rect(x, y, w, h, line)
    for cx in (13, 30):
        for x, y in ((-2, 0), (-2, 1), (2, 0), (2, 1), (-1, -1), (0, -1), (1, -1), (-1, 2), (0, 2), (1, 2)):
            screen.rect(cx + x, 19 + y, 1, 1, line)
    screen.rect(5, 24, 34, 2, "1c4450").rect(5, 24, 21, 2, "ffb428").rect(28, 4, 12, 1, "ffb428").rect(28, 6, 8, 1, line)
    keys = s.region("keys", 44, 48, 40, 12, "2b2f2b", 0.03)
    for i in range(6):
        keys.rect(3 + i * 4, 3, 3, 3, ("c9ccc4", "c9ccc4", "c9ccc4", "c9ccc4", "5fd070", "ffb428")[i]).rect(3 + i * 4, 7, 3, 3, "8d918a")
    s.region("stop", 88, 48, 12, 12, "c22a1e").radial([(1.0, "d8a51e"), (0.75, "8d1a12"), (0.62, "d8382a")])
    s.region("beacon", 88, 60, 24, 10, "ffae2a", 0.05).cols(range(0, 24, 3), 0.8).rows((9,), 0.6)
    return s


def build(sheet: Sheet) -> Part:
    m = Part("vehicle_bay", sheet)
    m.box((-0.44, 0.0, FRONT - 0.02), (0.44, 0.06, BACK + 0.02), "steel")
    m.box((-0.42, 0.06, FRONT), (0.42, 0.14, BACK), "stripes", "steel")
    # Cabinet under the slope
    at = Matrix.Identity(4)
    m.face([(0.42, 0.14, FRONT), (-0.42, 0.14, FRONT), (-0.42, LOW, FRONT), (0.42, LOW, FRONT)],
           [(0, 1), (1, 1), (1, 0), (0, 0)], "door", at)
    m.face([(-0.42, 0.14, BACK), (0.42, 0.14, BACK), (0.42, HIGH, BACK), (-0.42, HIGH, BACK)],
           [(0, 1), (1, 1), (1, 0), (0, 0)], "side", at)
    drop = (HIGH - LOW) / (HIGH - 0.14)
    for x, flip in ((0.42, 1), (-0.42, -1)):
        corners = [(x, 0.14, BACK), (x, 0.14, FRONT), (x, LOW, FRONT), (x, HIGH, BACK)][::flip]
        m.face(corners, [(0, 1), (1, 1), (1, drop), (0, 0)][::flip], "side", at)
    # Desk top, overhanging a little, in its own sloped frame: +Y out of the slope, +Z down towards the user
    slope = atan2(HIGH - LOW, BACK - FRONT)
    desk = Matrix.Translation((0, (LOW + HIGH) / 2, 0)) @ Matrix.Rotation(-slope, 4, "X") @ Matrix.Rotation(radians(180), 4, "Y")
    m.box((-0.45, -0.02, -0.46), (0.45, 0.04, 0.46), "steel", "desk", at=desk)

    def plate(region, x0, x1, z0, z1, y):
        m.face([(x0, y, z1), (x1, y, z1), (x1, y, z0), (x0, y, z0)], [(0, 1), (1, 1), (1, 0), (0, 0)], region, desk)

    # Screen in a raised frame with a hood over it, keys and the stop button below
    for x0, x1, z0, z1 in ((-0.38, 0.38, -0.42, -0.38), (-0.38, 0.38, 0.10, 0.14), (-0.38, -0.34, -0.38, 0.10),
                           (0.34, 0.38, -0.38, 0.10)):
        m.box((x0, 0.04, z0), (x1, 0.075, z1), "steel", at=desk)
    plate("screen", -0.34, 0.34, -0.38, 0.10, 0.05)
    m.box((-0.36, 0.04, 0.20), (0.16, 0.055, 0.38), "steel", at=desk)
    plate("keys", -0.36, 0.16, 0.20, 0.38, 0.056)
    m.lathe([("steel", [(0.075, 0.04), (0.075, 0.06)]), ("stop", [(0.05, 0.06), (0.05, 0.10)])],
            desk @ frame((0.28, 0, 0.29)), 10)
    m.disc("stop", 0.055, 0.10, desk @ frame((0.28, 0, 0.29)), 10, bulge=0.012)
    m.disc("steel", 0.075, 0.06, desk @ frame((0.28, 0, 0.29)), 10)
    # Beacon on the back corner
    m.lathe([("steel", [(0.05, HIGH - 0.06), (0.05, HIGH + 0.05)])], frame((-0.34, 0, 0.36)), 8)
    m.lathe([("beacon", [(0.045, HIGH + 0.05), (0.045, HIGH + 0.12), (0.03, HIGH + 0.145), (0.0, HIGH + 0.15)])],
            frame((-0.34, 0, 0.36)), 10)
    print("slope", round(degrees(slope), 1))
    return m


def main() -> None:
    new_scene()
    sheet = paint()
    image = material(sheet.save(ASSETS / "textures" / "block" / "vehicle_bay.png"))
    part = build(sheet)
    part.export(ASSETS / "models" / "block" / "vehicle_bay.obj", offset=(0.5, 0.0, 0.5))
    place(part, image)
    if "preview" in sys.argv:
        render("vehicle_bay", [((1.1, 1.7, -2.0), (0, 0.5, 0), 50), ((-1.7, 1.2, 1.7), (0, 0.5, 0), 50)])


main()
