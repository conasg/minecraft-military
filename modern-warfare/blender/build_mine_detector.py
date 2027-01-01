"""
Builds the mine detector, its texture, its picture in the inventory and its two sounds.

    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \\
        --python modern-warfare/blender/build_mine_detector.py [-- preview]

The hand is at the origin, and the pole leads down along -Z, away from the arm. For its owner the game draws handle, pole, disc and
lamps one by one, so that the disc stays on the ground; everybody else sees them put together.
"""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import numpy as np  # noqa: E402
from mathutils import Matrix  # noqa: E402

from build_launch_sounds import RATE, save  # noqa: E402
from build_rifle import dimmed, picture  # noqa: E402
from mesh_kit import ASSETS, Part, Sheet, frame, material, new_scene, place, render  # noqa: E402

LENGTH = 1.30  # of the pole as others see it
TILT = 0.69  # how far the disc is bent up from the pole, so that it lies level there
LAMPS, LAMP_Z, LAMP_GAP, LAMP_Y = 5, -0.155, 0.021, 0.0435  # the same in MineSweeping
NOTE = 1240


def paint() -> Sheet:
    s = Sheet(11, 64)
    s.region("case", 0, 0, 28, 24, "59634a", 0.04).panel(2, 2, 24, 20)
    s.region("dark", 28, 0, 20, 24, "25282a", 0.05).rows(range(2, 24, 4), 0.7)
    s.region("pole", 48, 0, 8, 32, "8b9194", 0.03).rows((7, 8, 23, 24), 0.6).cols((0, 7), 0.8)
    disc = s.region("disc", 0, 24, 28, 28, "33383a", 0.04)
    disc.radial(((1.0, "4c553f"), (0.84, "59634a"), (0.76, "2d3234"), (0.38, "24282a"), (0.30, "4a5153")))
    s.region("rim", 28, 24, 20, 8, "4c553f", 0.04).rows((0,), 1.3).rows((7,), 0.6)
    s.region("off", 28, 32, 4, 4, "3c1512", 0.02)
    s.region("on", 32, 32, 4, 4, "ff5a2a", 0.02)
    return s


def grip(s: Sheet, name: str = "mine_detector_grip") -> Part:
    p = Part(name, s)
    p.box((-0.013, -0.013, -0.30), (0.013, 0.013, 0.04), "pole", "pole", chamfer=0.004)
    p.box((-0.017, -0.055, -0.020), (0.017, 0.020, 0.020), "dark", "dark", chamfer=0.005)  # in the hand
    p.box((-0.060, -0.020, -0.235), (0.060, 0.040, -0.085), "case", "case", chamfer=0.010)
    p.box((-0.054, 0.0395, LAMP_Z - 0.014), (0.054, 0.0420, LAMP_Z + 0.014), "dark")
    return p


def pole(s: Sheet) -> Part:
    """One block long. The game stretches it as far as the disc."""
    p = Part("mine_detector_pole", s)
    p.box((-0.011, -0.011, -1.0), (0.011, 0.011, 0.0), "pole")
    return p


def disc(s: Sheet, at: Matrix | None = None, name: str = "mine_detector_disc") -> Part:
    """Level, with the end of the pole at the origin."""
    p = Part(name, s)
    at = at or Matrix.Identity(4)
    down = at @ Matrix.Translation((0, -0.045, 0))
    p.lathe([("rim", ((0.135, -0.014), (0.135, 0.010)))], at=down, sides=16)
    p.disc("disc", 0.135, 0.010, at=down, sides=16)
    p.disc("disc", 0.135, 0.014, at=down @ frame(axis="-y"), sides=16)
    for x in (-0.022, 0.022):  # what the pole turns in
        p.box((x - 0.005, -0.036, -0.020), (x + 0.005, 0.016, 0.020), "dark", at=at)
    return p


def lamp(s: Sheet, on: bool) -> Part:
    p = Part(f"mine_detector_lamp_{'on' if on else 'off'}", s)
    p.box((-0.0075, 0, -0.0075), (0.0075, 0.006, 0.0075), "on" if on else "off")
    return p


def whole(s: Sheet) -> Part:
    p = grip(s, "mine_detector")
    p.box((-0.013, -0.013, 0.04), (0.013, 0.013, 0.27), "pole")
    for x in (-0.045, 0.045):  # the cuff round the forearm. Right before its owner's eyes it would only be in the way
        p.box((x - 0.006, 0.0, 0.17), (x + 0.006, 0.075, 0.26), "dark", "dark", chamfer=0.003)
    p.box((-0.051, -0.006, 0.17), (0.051, 0.006, 0.26), "dark")
    p.box((-0.011, -0.011, -LENGTH), (0.011, 0.011, -0.30), "pole")
    p.faces += disc(s, Matrix.Translation((0, 0, -LENGTH)) @ Matrix.Rotation(TILT, 4, "X")).faces
    for i in range(LAMPS):
        at = Matrix.Translation(((i - (LAMPS - 1) / 2) * LAMP_GAP, LAMP_Y - 0.002, LAMP_Z))
        p.faces += [([at @ v for v in face], uv) for face, uv in lamp(s, False).faces]
    return p


def sounds() -> None:
    t = np.arange(int(RATE * 0.11)) / RATE
    swell = np.clip(t / 0.006, 0, 1) * np.clip((0.085 - t) / 0.030, 0, 1)
    save("mine_detector_beep", (np.sin(2 * np.pi * NOTE * t) + 0.16 * np.sin(4 * np.pi * NOTE * t)) * swell, 0.5)
    t = np.arange(RATE) / RATE  # whole turns, so that the loop has no seam
    save("mine_detector_tone", np.sin(2 * np.pi * NOTE * t) + 0.16 * np.sin(4 * np.pi * NOTE * t), 0.4)


def main() -> None:
    new_scene()
    s = paint()
    image = material(s.save(ASSETS / "textures" / "entity" / "mine_detector.png"))
    together = whole(s)
    for part in (together, grip(s), pole(s), disc(s), lamp(s, True), lamp(s, False)):
        part.export(ASSETS / "models" / "entity" / f"{part.name}.obj")
        print(part.name, len(part.faces), "faces")
    place(together, image, Matrix.Translation((0, 0.95, 0.6)) @ Matrix.Rotation(-TILT, 4, "X"))
    sounds()
    if "preview" in sys.argv:
        render("mine_detector", [((-1.3, 1.1, 0.9), (0, 0.5, 0.1), 45), ((0.35, 1.45, 1.15), (0, 0.85, 0.45), 50)])
    small = whole(s)
    small.faces = [([type(v)((v.x * 1.5, v.y * 1.5, v.z * 0.62)) for v in face], uv) for face, uv in small.faces]  # or the pole would be thinner than a dot
    picture("mine_detector", [dimmed(small, 0.9)], turn=Matrix.Rotation(-0.75, 4, "Z") @ Matrix.Rotation(1.25, 4, "Y") @ Matrix.Rotation(0.5, 4, "X"))


if __name__ == "__main__":
    main()
