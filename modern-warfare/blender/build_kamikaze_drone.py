"""
Builds the kamikaze drone: a blunt round body whose sides flow out into long tapered wings, a small engine that pushes from
behind, and two booms that carry fins with the tailplane lying across them. Also the cradle it is launched on, with its
booster rocket, which falls away once that is burnt out.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_kamikaze_drone.py [-- preview | -- look]

The nose points along -Z, +Y is up, the origin in the middle of the body. With "look" it only renders pictures, and leaves
the game's own files alone. HUB, RAILS and NOZZLE must match OwaDroneModel, DroneRailBlockEntity and LaunchEffects.
"""

import math
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from mathutils import Matrix, Vector  # noqa: E402

from build_rifle import dimmed, picture as small_picture  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

SPAN = 1.60  # half of it
NOSE, BACK = -1.27, 0.20
WING_Y = -0.045
BOOM, BOOM_R = 0.49, 0.026
TAIL = 1.36  # where booms and fins end
FIN = 0.39
HUB = (0.0, 0.075, 0.275)
PROP_RADIUS = 0.41
RAILS = -0.36  # how far below the drone's middle the rails run: the propeller has to pass over them
NOZZLE = (-0.34, 0.17)  # of the booster: height, and how far back

# x, leading edge, trailing edge, height above and below the middle: far forward along the body, then curving out into the wing
WING = [(0.00, -1.06, 0.20, 0.090, 0.095), (0.13, -1.04, 0.20, 0.088, 0.090), (0.17, -0.90, 0.20, 0.080, 0.080),
        (0.215, -0.76, 0.20, 0.070, 0.066), (0.275, -0.635, 0.20, 0.061, 0.052), (0.355, -0.535, 0.20, 0.054, 0.040),
        (0.46, -0.465, 0.20, 0.049, 0.032), (0.60, -0.420, 0.195, 0.045, 0.026), (1.10, -0.325, 0.150, 0.034, 0.018),
        (SPAN, -0.230, 0.105, 0.022, 0.011)]
# How a wing is curved: how far back, how high, how low
CURVE = [(0.0, 0.0, 0.0), (0.05, 0.50, 0.55), (0.16, 0.86, 0.95), (0.34, 1.0, 1.0), (0.66, 0.66, 0.6), (1.0, 0.05, 0.05)]
TOP = (-1.10, 0.24)  # what the picture of the wing covers, from front to back


def paint() -> Sheet:
    s = Sheet(9142, 256)
    grey, black = "626a70", "23272b"
    for name, x, colour in (("top", 0, grey), ("under", 112, "474d52")):
        wing = s.region(name, x, 0, 104, 88, colour, 0.03, 3)
        def at(z):
            return round((z - TOP[0]) / (TOP[1] - TOP[0]) * 88)
        def out(a):
            return round(a / SPAN * 104)
        if name == "top":
            # Sprayed on by hand, darker towards the front and in patches
            for px in range(104):
                for py in range(88):
                    cloud = math.sin(px * 0.11 + 1.3) * math.sin(py * 0.17 + px * 0.05) + 0.5 * math.sin(px * 0.31 - py * 0.13)
                    wing.tint(px, py, 1, 1, 1.0 + 0.055 * round(cloud * 2) / 2)
            wing.rect(out(0.30), at(-0.20), out(0.17), at(0.02) - at(-0.20), "7f8d98").panel(out(0.30), at(-0.20), out(0.17), at(0.02) - at(-0.20), 1.0, 0.75)
            wing.rect(out(0.66), at(-0.22), out(0.15), at(-0.06) - at(-0.22), "76838d").panel(out(0.66), at(-0.22), out(0.15), at(-0.06) - at(-0.22), 1.0, 0.75)
            wing.rect(out(0.72), at(-0.13), 3, 1, "17191b")
            wing.dots([(out(a), at(z)) for a in (0.29, 0.48) for z in (-0.21, 0.02)], 0.5)
        # The flaps along the back
        wing.tint(out(0.95), at(0.055), out(0.55), 1, 0.6).tint(out(0.95), at(0.055), 1, 6, 0.6).tint(out(1.50), at(0.055), 1, 6, 0.6)
        wing.cols((out(0.60), out(1.15)), 0.86)
    # Round the body: u from its belly up one side, over the top and down the other, v from the nose to the back
    hull = s.region("hull", 0, 90, 64, 80, "555c62", 0.03, 2)
    hull.rows((26, 52), 0.72).rows((27, 53), 1.1)
    hull.rect(14, 49, 36, 3, "b9bd5c").rect(18, 24, 28, 2, "a9ad56")
    hull.panel(25, 30, 14, 16, 0.96, 0.74).dots([(26, 31), (37, 31), (26, 44), (37, 44)], 0.5)
    hull.tint(0, 0, 10, 80, 0.86).tint(54, 0, 10, 80, 0.86)
    s.region("wall", 66, 90, 24, 24, "1b1e20", 0.05, 1).dots([(5, 5), (18, 5), (5, 18), (18, 18)], 2.6)
    tail = s.region("tail", 92, 90, 72, 24, "6a747c", 0.025, 2)
    tail.rows((16,), 0.55).rows((17,), 1.15).cols((35, 36), 0.8).cols((3, 68), 0.75).dots([(18, 15), (54, 15)], 0.4)
    fin = s.region("fin", 92, 116, 40, 40, black, 0.05, 2)
    fin.cols((29,), 0.5).cols((30,), 1.6).rows((1, 38), 1.35)
    fin.rect(24, 24, 8, 2, "8a9196").rect(24, 23, 2, 4, "6d7479")  # the rod that moves the rudder
    s.region("plate", 134, 116, 24, 12, "1c2023", 0.05, 1).rows((0,), 1.8)
    s.region("boom", 134, 130, 48, 12, "343a40", 0.035, 2).cols((10, 38), 0.6).cols((11, 39), 1.4)
    s.region("edge", 134, 144, 24, 8, "15181a", 0.05, 1)
    s.region("metal", 166, 90, 24, 16, "8f9699", 0.05, 1).rows((4, 11), 0.75)
    s.region("ribs", 192, 90, 16, 16, "a3a9ab", 0.04, 1).rows(range(0, 16, 3), 0.42)
    s.region("can", 210, 90, 24, 16, "d9dcda", 0.025, 1).rows((2, 13), 0.7).tint(17, 0, 7, 16, 0.86)
    s.region("dark", 166, 108, 24, 16, "202427", 0.05, 1).rows((3,), 1.4)
    s.region("bolts", 192, 108, 16, 16, "2a2e31", 0.03, 1).radial([(1.0, "2a2e31"), (0.78, "8f9699"), (0.62, "2f3437"), (0.25, "b5babc")]) \
        .rect(7, 2, 2, 2, "d5d9da").rect(7, 12, 2, 2, "d5d9da").rect(2, 7, 2, 2, "d5d9da").rect(12, 7, 2, 2, "d5d9da")
    wood = s.region("wood", 0, 174, 96, 14, "b98046", 0.03, 1)
    wood.rows((3, 8, 11), 0.86).rows((5,), 1.12).rect(0, 0, 6, 14, "9a6533").rect(88, 0, 8, 14, "a56e39").rect(40, 6, 9, 2, "4a2f18")
    s.region("red", 98, 174, 8, 8, "c23a22", 0.03, 1)
    s.region("steel", 110, 174, 32, 14, "6f7579", 0.05, 1).cols((0, 31), 0.7).rows((0,), 1.25)
    s.region("booster", 146, 174, 48, 24, "7b8450", 0.03, 2).rows((3, 20), 0.7).rows((9, 10), 1.5)
    return s


def facet(p: Part, points, uvs, region: str, out) -> None:
    """A flat panel that faces roughly the way ``out`` points, whichever way round its corners are given."""
    pts = [Vector(q) for q in points]
    normal = Vector((0, 0, 0))
    for a, b in zip(pts, pts[1:] + pts[:1]):
        normal += a.cross(b)
    if normal.dot(Vector(out)) < 0:
        pts, uvs = pts[::-1], uvs[::-1]
    p.face(pts, uvs, region, Matrix.Identity(4))


def wing(p: Part, side: int) -> None:
    def corner(station, share, up):
        x, front, back, high, low = station
        far, top, bottom = CURVE[share]
        return side * x, WING_Y + (top * high if up else -bottom * low), front + (back - front) * far

    def picture(point):
        return abs(point[0]) / SPAN, (point[2] - TOP[0]) / (TOP[1] - TOP[0])
    for a, b in zip(WING, WING[1:]):
        for i in range(len(CURVE) - 1):
            for up in (True, False):
                pts = [corner(a, i, up), corner(b, i, up), corner(b, i + 1, up), corner(a, i + 1, up)]
                facet(p, pts, [picture(q) for q in pts], "top" if up else "under", (0, 1 if up else -1, 0))
        end = [corner(a, len(CURVE) - 1, True), corner(b, len(CURVE) - 1, True), corner(b, len(CURVE) - 1, False), corner(a, len(CURVE) - 1, False)]
        facet(p, end, [(0, 0), (1, 0), (1, 1), (0, 1)], "edge", (0, 0, 1))
    # The plate at its end: a little above it, further below, and drawn out to a point behind
    front, back = WING[-1][1], WING[-1][2]
    shape = [(front - 0.02, 0.008), (front + 0.10, 0.045), (back + 0.045, 0.040), (back + 0.065, -0.085), (front + 0.13, -0.075), (front - 0.01, -0.018)]
    slab(p, shape, side * SPAN, 0.007, WING_Y, "plate")


def slab(p: Part, shape, x: float, half: float, y: float, region: str, edge: str = "edge") -> None:
    """An upright plate from its outline as (z, height)."""
    zs, ys = [z for z, _ in shape], [h for _, h in shape]
    for way in (1, -1):
        pts = [(x + way * half, y + h, z) for z, h in shape]
        uvs = [((z - min(zs)) / (max(zs) - min(zs)), (max(ys) - h) / (max(ys) - min(ys))) for z, h in shape]
        for i in range(1, len(pts) - 1):
            facet(p, [pts[0], pts[i], pts[i + 1]], [uvs[0], uvs[i], uvs[i + 1]], region, (way, 0, 0))
    mz, my = sum(zs) / len(zs), sum(ys) / len(ys)
    for (z0, h0), (z1, h1) in zip(shape, shape[1:] + shape[:1]):
        facet(p, [(x - half, y + h0, z0), (x + half, y + h0, z0), (x + half, y + h1, z1), (x - half, y + h1, z1)],
              [(0, 0), (1, 0), (1, 1), (0, 1)], edge, (0, (h0 + h1) / 2 - my, (z0 + z1) / 2 - mz))


def boom_y(z: float) -> float:
    """They sink a little on their way back."""
    return -0.012 - 0.065 * (z + 0.20) / (TAIL + 0.20)


def booms(p: Part) -> None:
    for side in (1, -1):
        a, b = Vector((side * BOOM, boom_y(-0.20), -0.20)), Vector((side * BOOM, boom_y(TAIL), TAIL))
        turn = (b - a).to_track_quat("Y", "X").to_matrix().to_4x4()
        long = (b - a).length
        p.lathe([("boom", [(0.004, -0.07), (BOOM_R * 0.8, -0.03), (BOOM_R, 0.02), (BOOM_R, long - 0.03), (BOOM_R * 0.6, long), (0.0, long)])],
                Matrix.Translation(a) @ turn, 8)
        fin = [(TAIL - 0.50, 0.0), (TAIL - 0.29, FIN), (TAIL - 0.005, FIN), (TAIL - 0.005, -0.012)]
        foot = boom_y(TAIL - 0.25)
        slab(p, fin, side * BOOM, 0.011, foot, "fin")
    # The tailplane, lying on both fins
    y = boom_y(TAIL - 0.25) + FIN
    wide = BOOM + 0.055
    front, back = TAIL - 0.335, TAIL + 0.035
    curve = [(0.0, 0.0), (0.10, 0.017), (0.35, 0.024), (0.70, 0.017), (1.0, 0.003)]
    for (s0, h0), (s1, h1) in zip(curve, curve[1:]):
        z0, z1 = front + (back - front) * s0, front + (back - front) * s1
        facet(p, [(-wide, y + h0, z0), (wide, y + h0, z0), (wide, y + h1, z1), (-wide, y + h1, z1)], [(0, s0), (1, s0), (1, s1), (0, s1)], "tail", (0, 1, 0))
        for side in (1, -1):
            facet(p, [(side * wide, y, z0), (side * wide, y + h0, z0), (side * wide, y + h1, z1), (side * wide, y, z1)],
                  [(0, 1), (0, 0), (1, 0), (1, 1)], "edge", (side, 0, 0))
    facet(p, [(-wide, y, front), (wide, y, front), (wide, y, back), (-wide, y, back)], [(0, 0), (1, 0), (1, 1), (0, 1)], "tail", (0, -1, 0))
    facet(p, [(-wide, y, back), (wide, y, back), (wide, y + 0.003, back), (-wide, y + 0.003, back)], [(0, 0), (1, 0), (1, 1), (0, 1)], "edge", (0, 0, 1))


def body(p: Part) -> None:
    # A round tube with a blunt nose. It ends in front of the engine, which stands in the open
    along = Matrix.Translation((0, 0.012, 0)) @ Matrix.Diagonal((1.0, 0.96, 1.0, 1.0)) @ frame((0, 0, 0), "-z") @ Matrix.Rotation(math.pi, 4, "Y")
    p.lathe([("hull", [(0.112, 0.05), (0.130, 0.16), (0.144, 0.34), (0.152, 0.66), (0.162, 0.80), (0.164, 0.96), (0.158, 1.08), (0.140, 1.170), (0.105, 1.230),
                       (0.058, 1.262), (0.0, 1.27)])], along, 16)
    p.disc("wall", 0.112, -0.05, Matrix.Translation((0, 0.012, 0)) @ Matrix.Diagonal((1.0, 0.96, 1.0, 1.0)) @ frame((0, 0, 0), "z"), 16)
    # A pin that is pulled out before it flies, and the stub of its aerial
    p.lathe([("red", [(0.012, 0.0), (0.012, 0.030), (0.0, 0.034)])], frame((0.050, 0.140, -0.62), "y"), 6)
    p.lathe([("can", [(0.030, 0.0), (0.030, 0.012), (0.0, 0.018)])], frame((0.0, 0.148, -0.40), "y"), 8)


def engine(p: Part) -> None:
    y = HUB[1]
    p.lathe([("metal", [(0.052, 0.0), (0.056, 0.05), (0.048, 0.13), (0.026, 0.155), (0.018, 0.165), (0.018, 0.20)])], frame((0, y, 0.045 - 0.10), "z"), 10)
    p.box((-0.050, WING_Y + 0.02, -0.04), (0.050, y - 0.02, 0.09), "dark", "dark", 0.012)
    for side in (1, -1):
        lying = frame((side * 0.045, y + 0.004, 0.030), "x" if side > 0 else "-x")
        p.lathe([("ribs", [(0.040, 0.0), (0.040, 0.075)]), ("metal", [(0.040, 0.075), (0.030, 0.088), (0.010, 0.090), (0.010, 0.108), (0.0, 0.108)])], lying, 8)
        p.box((min(side * 0.075, side * 0.110), y + 0.035, 0.010), (max(side * 0.075, side * 0.110), y + 0.060, 0.050), "dark", "dark")
    # The silencer, a white can hung on one side, and the ignition on top
    can = Matrix.Translation((-0.105, y + 0.008, 0.075)) @ Matrix.Rotation(math.radians(-24), 4, "Y") @ frame((0, 0, 0), "z")
    p.lathe([("can", [(0.0, 0.0), (0.024, 0.004), (0.033, 0.018), (0.033, 0.105), (0.024, 0.120), (0.009, 0.122), (0.009, 0.145), (0.0, 0.145)])], can, 10)
    p.box((-0.042, y + 0.052, -0.035), (0.042, y + 0.090, 0.045), "dark", "dark", 0.010)


def propeller(s: Sheet) -> Part:
    p = Part("kamikaze_drone_prop", s)
    # Distance from the middle, how far it reaches ahead and behind, how steep, how thick
    blade = [(0.0, 0.032, 0.032, 48, 0.017), (0.06, 0.027, 0.027, 42, 0.014), (0.13, 0.048, 0.040, 32, 0.010), (0.22, 0.050, 0.038, 24, 0.008),
             (0.32, 0.038, 0.030, 18, 0.006), (0.385, 0.022, 0.020, 15, 0.004), (PROP_RADIUS, 0.007, 0.007, 14, 0.003)]
    for way in (0, 1):
        spin = Matrix.Rotation(math.pi * way, 4, "Z")

        def ring(section):
            r, ahead, behind, steep, thick = section
            a = math.radians(steep)
            across, lift = Vector((0, math.cos(a), math.sin(a))), Vector((0, -math.sin(a), math.cos(a)))
            middle = Vector((r, 0, 0))
            return [spin @ q for q in (middle + across * ahead, middle + lift * thick + across * ahead * 0.35, middle - across * behind,
                                       middle - lift * thick * 0.5 + across * ahead * 0.35)], spin.to_3x3() @ lift
        for a, b in zip(blade, blade[1:]):
            (ra, la), (rb, _) = ring(a), ring(b)
            u0, u1 = a[0] / PROP_RADIUS, b[0] / PROP_RADIUS
            for i, (v0, v1, up) in enumerate(((0.0, 0.4, 1), (0.4, 1.0, 1), (1.0, 0.4, -1), (0.4, 0.0, -1))):
                j = (i + 1) % 4
                facet(p, [ra[i], ra[j], rb[j], rb[i]], [(u0, v0), (u0, v1), (u1, v1), (u1, v0)], "wood", la * up)
    p.lathe([("dark", [(0.030, -0.036), (0.034, -0.030), (0.034, 0.034)]), ("bolts", [(0.034, 0.034), (0.032, 0.038)])], frame((0, 0, 0), "z"), 10)
    p.disc("bolts", 0.032, 0.038, frame((0, 0, 0), "z"), 10)
    p.disc("dark", 0.030, 0.036, frame((0, 0, 0), "-z"), 10)
    return p


def cradle(s: Sheet) -> Part:
    p = Part("kamikaze_drone_cradle", s)
    for side in (1, -1):
        a, b = sorted((side * 0.135, side * 0.195))
        p.box((a, RAILS, -0.76), (b, RAILS + 0.035, 0.12), "steel", "steel")
        for z, top in ((-0.66, -0.120), (-0.05, -0.080)):
            p.box((a + 0.015, RAILS + 0.035, z - 0.022), (b - 0.015, top, z + 0.022), "steel", "steel")
            p.box((a - 0.012, top - 0.016, z - 0.05), (b + 0.012, top, z + 0.05), "dark", "dark")
    for z in (-0.66, -0.05):
        p.box((-0.15, -0.285, z - 0.02), (0.15, -0.255, z + 0.02), "steel", "steel")
        p.box((-0.062, NOZZLE[0] - 0.062, z - 0.014), (0.062, -0.285, z + 0.014), "dark", "dark", 0.0)
    long = NOZZLE[1] + 0.62
    p.lathe([("booster", [(0.0, 0.0), (0.030, 0.015), (0.055, 0.06), (0.055, long - 0.09), (0.030, long - 0.06)]),
             ("dark", [(0.030, long - 0.06), (0.050, long), (0.040, long), (0.018, long - 0.05), (0.0, long - 0.05)])],
            frame((0, NOZZLE[0], -0.62), "z"), 10)
    return p


def shifted(p: Part, by: Matrix) -> Part:
    moved = Part(p.name, p.sheet)
    moved.faces = [([by @ q for q in pts], uvs) for pts, uvs in p.faces]
    return moved


def airframe(s: Sheet) -> Part:
    p = Part("kamikaze_drone_body", s)
    body(p)
    for side in (1, -1):
        wing(p, side)
    booms(p)
    engine(p)
    return p


def main() -> None:
    look = "look" in sys.argv
    new_scene()
    s = paint()
    parts = airframe(s), propeller(s), cradle(s)
    print("faces", [len(p.faces) for p in parts], "bounds", parts[0].bounds())
    if look:
        image = s.save(Path(tempfile.mkdtemp()) / "kamikaze_drone.png")
    else:
        image = s.save(ASSETS / "textures/entity/kamikaze_drone.png")
        for p in parts:
            p.export(ASSETS / f"models/entity/{p.name}.obj")
        from_above = Matrix.Rotation(math.radians(-45), 4, "Z") @ Matrix.Rotation(math.radians(68), 4, "X")
        small_picture("owa_drone", [dimmed(q, 0.62) for q in (parts[0], shifted(parts[1], Matrix.Translation(HUB)))], turn=from_above)
    paintwork = material(image)
    if look or "preview" in sys.argv:
        place(parts[0], paintwork)
        place(parts[2], paintwork, Matrix.Translation((2.3, 0.2, 0.2)))
        place(parts[1], paintwork, Matrix.Translation(HUB) @ Matrix.Rotation(math.radians(-12), 4, "Z"))
        render("kamikaze_drone", [
            ((-1.05, 1.55, 3.75), (-0.10, -0.06, 0.18), 41),  # as in the photo, from behind and above
            ((2.2, 1.15, -3.2), (0.10, 0.0, 0.05), 40),
            ((4.6, 0.25, 0.05), (0.0, 0.05, 0.05), 53),
            ((0.001, 5.2, 0.05), (0.0, 0.0, 0.05), 44),
            ((-0.75, 0.62, 0.95), (0.0, 0.05, 0.05), 46),
            ((0.0, 0.10, -4.6), (0.0, 0.03, 0.0), 46),
        ], floor=-0.165)


main()
