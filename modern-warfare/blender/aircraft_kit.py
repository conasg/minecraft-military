"""What the models of aircraft share: round hulls made of flat panels, canopies, wheels and seats. See build_apache.py."""

import math

from mathutils import Matrix, Vector

from mesh_kit import Part, Sheet, frame
from vehicle_kit import Hide


def ring(half: float, low: float, high: float):
    """Half a turn's worth of corners of the hull at one place, from the bottom to the top on the left."""
    tall = high - low
    return [(half * 0.62, low), (half, low + tall * 0.24), (half, high - tall * 0.16), (half * 0.80, high)]


def skin(hide: Hide, sections, bare=lambda z0, z1: False) -> None:
    """A tube of flat panels through sections of (z, half width, bottom, top). ``bare`` leaves the top open."""
    for (z0, *a), (z1, *b) in zip(sections, sections[1:]):
        ra, rb = ring(*a), ring(*b)
        la, lb = ra + [(-x, y) for x, y in reversed(ra)], rb + [(-x, y) for x, y in reversed(rb)]
        cy = (a[1] + a[2]) / 2
        for i in range(8):
            j = (i + 1) % 8
            if i == 3 and bare(z0, z1):
                continue
            mx, my = (la[i][0] + la[j][0]) / 2, (la[i][1] + la[j][1]) / 2
            hide.quad([(*la[i], z0), (*la[j], z0), (*lb[j], z1), (*lb[i], z1)], (mx, (my - cy) * 1.2, 0))
    for (z, *a), way in ((sections[0], 1), (sections[-1], -1)):
        pts = ring(*a)
        for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
            hide.quad([(x0, y0, z), (-x0, y0, z), (-x1, y1, z), (x1, y1, z)], (0, 0, way))


def tube(hide: Hide, x: float, y: float, sections, sides: int = 10) -> None:
    """A round body along z, painted like the rest. Sections are (z, half width, half height)."""
    def corners(z, w, h):
        return [(x + math.cos(i / sides * math.tau) * w, y + math.sin(i / sides * math.tau) * h, z) for i in range(sides)]
    for a, b in zip(sections, sections[1:]):
        ra, rb = corners(*a), corners(*b)
        for i in range(sides):
            j = (i + 1) % sides
            hide.quad([ra[i], ra[j], rb[j], rb[i]], ((ra[i][0] + ra[j][0]) / 2 - x, (ra[i][1] + ra[j][1]) / 2 - y, 0))


def beam(p: Part, a, b, thick: float = 0.022, region: str = "dark_drab") -> None:
    """A square bar from a to b."""
    a, b = Vector(a), Vector(b)
    turn = (b - a).to_track_quat("Y", "Z").to_matrix().to_4x4()
    p.box((-thick, 0, -thick), (thick, (b - a).length, thick), region, region, at=Matrix.Translation(a) @ turn)


def bars(p: Part, panes: dict, thick: float = 0.022) -> None:
    """The bars between the panes of a canopy."""
    done = set()
    for pane in panes.values():
        for a, b in zip(pane, pane[1:] + pane[:1]):
            key = frozenset(tuple(round(c, 2) for c in q) for q in (a, b))
            if key not in done:
                done.add(key)
                beam(p, a, b, thick)


def smooth_wheel(s: Sheet, name: str, radius: float, half: float) -> Part:
    """An aircraft's wheel has grooves, not blocks of tread. Turns about X with its best side along +X."""
    p = Part(name, s)
    at = frame((0, 0, 0), "x")
    p.lathe([("tread", [(radius - 0.07, -half), (radius - 0.015, -half * 0.7), (radius, -half * 0.3), (radius, half * 0.3),
                        (radius - 0.015, half * 0.7), (radius - 0.07, half)])], at, 20)
    p.disc("tyre", radius - 0.07, half, at, 20, bulge=-0.03)
    p.disc("tyre", radius - 0.07, half, frame((0, 0, 0), "-x"), 20)
    p.lathe([("chassis", [(0.05, half - 0.05), (0.05, half + 0.02), (0.0, half + 0.03)])], at, 8)
    return p


def armchair(p: Part, x: float, y: float, z: float) -> None:
    """An armoured seat: a bucket with high sides, cushions and a harness. The hips rest at (x, y, z)."""
    p.box((x - 0.25, y - 0.14, z - 0.26), (x + 0.25, y - 0.08, z + 0.24), "edge", "edge", 0.03)
    p.box((x - 0.20, y - 0.08, z - 0.22), (x + 0.20, y, z + 0.22), "seat", "seat", 0.03)
    back = Matrix.Translation((x, y - 0.05, z - 0.24)) @ Matrix.Rotation(math.radians(-7), 4, "X")
    p.box((-0.24, 0.0, -0.09), (0.24, 0.84, -0.03), "edge", "edge", 0.03, at=back)
    for a, b in ((0.04, 0.34), (0.36, 0.66)):
        p.box((-0.19, a, -0.03), (0.19, b, 0.03), "seat", "seat", 0.02, at=back)
    p.box((-0.12, 0.69, -0.03), (0.12, 0.83, 0.03), "cushion", "cushion", 0.02, at=back)
    for side in (1, -1):
        a, b = sorted((side * 0.235, side * 0.265))
        p.box((a, 0.10, -0.05), (b, 0.62, 0.16), "edge", "edge", at=back)
        a, b = sorted((side * 0.06, side * 0.11))
        p.box((a, 0.06, 0.03), (b, 0.68, 0.036), "cable", "cable", at=back)
    p.box((-0.035, 0.05, 0.03), (0.035, 0.12, 0.05), "bright", "bright", at=back)
    p.box((x - 0.10, max(y - 0.34, 0.97), z - 0.12), (x + 0.10, y - 0.14, z + 0.10), "chassis", "chassis")
