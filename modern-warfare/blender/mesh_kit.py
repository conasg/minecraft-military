"""
Shared toolkit for the procedural Blender models: outward-wound primitives, 128x128 pixel-art
texture painting, OBJ export with a winding audit, and studio preview renders.

Coordinates are Minecraft's (+Y up), in blocks. Missiles point along -Z. Turrets face +Z.
Every primitive knows which way is out, so normals are never guessed or recalculated.
"""

from __future__ import annotations

import math
from pathlib import Path

import bpy
import numpy as np
from mathutils import Matrix, Vector

BLENDER_DIR = Path(__file__).resolve().parent
ASSETS = BLENDER_DIR.parent / "fabric" / "src" / "main" / "resources" / "assets" / "modern_warfare"
SIZE = 128


# --- Texture -------------------------------------------------------------------------------

class Sheet:
    """A pixel-art texture. Regions are (x, y, w, h) measured from the top-left corner."""

    def __init__(self, seed: int, size: int = SIZE):
        self.rng = np.random.default_rng(seed)
        self.size = size
        self.px = np.zeros((size, size, 3), dtype=np.float32)
        self.regions: dict[str, tuple[int, int, int, int]] = {}

    def region(self, name: str, x: int, y: int, w: int, h: int, colour, spread: float = 0.035,
               grain: int = 2) -> "Patch":
        """Reserves a region and fills it with lightly mottled paint."""
        for other, (ox, oy, ow, oh) in self.regions.items():
            assert x >= ox + ow or ox >= x + w or y >= oy + oh or oy >= y + h, f"{name} overlaps {other}"
        assert x + w <= self.size and y + h <= self.size, name
        self.regions[name] = (x, y, w, h)
        noise = self.rng.choice([-1.0, 0.0, 0.0, 0.0, 0.0, 1.0], size=(h // grain + 1, w // grain + 1))
        noise = np.repeat(np.repeat(noise, grain, 0), grain, 1)[:h, :w, None] * spread
        self.px[y:y + h, x:x + w] = np.clip(rgb(colour) * (1.0 + noise), 0, 1)
        return Patch(self, x, y, w, h)

    def uv(self, name: str, u: float, v: float) -> tuple[float, float]:
        """Maps 0..1 across a region (v downwards) to OBJ coordinates, half a pixel inside its edge."""
        x, y, w, h = self.regions[name]
        px = x + 0.25 + min(max(u, 0.0), 1.0) * (w - 0.5)
        py = y + 0.25 + min(max(v, 0.0), 1.0) * (h - 0.5)
        return px / self.size, 1.0 - py / self.size

    def save(self, path: Path, frames: list[np.ndarray] | None = None) -> bpy.types.Image:
        stack = np.concatenate(frames if frames else [self.px], axis=0)
        h, w, _ = stack.shape
        rgba = np.ones((h, w, 4), dtype=np.float32)
        rgba[..., :3] = stack[::-1]
        path.parent.mkdir(parents=True, exist_ok=True)
        image = bpy.data.images.new(path.stem, width=w, height=h, alpha=True)
        image.colorspace_settings.name = "sRGB"
        image.pixels.foreach_set(rgba.ravel())
        image.filepath_raw = str(path)
        image.file_format = "PNG"
        image.save()
        image.pack()
        return image


class Patch:
    """Painting inside one region, clipped to it."""

    def __init__(self, sheet: Sheet, x: int, y: int, w: int, h: int):
        self.view = sheet.px[y:y + h, x:x + w]
        self.w, self.h = w, h

    def rect(self, x: int, y: int, w: int, h: int, colour) -> "Patch":
        self.view[max(y, 0):max(y + h, 0), max(x, 0):max(x + w, 0)] = rgb(colour)
        return self

    def tint(self, x: int, y: int, w: int, h: int, factor: float) -> "Patch":
        self.view[y:y + h, x:x + w] = np.clip(self.view[y:y + h, x:x + w] * factor, 0, 1)
        return self

    def rows(self, ys, factor: float = 0.7) -> "Patch":
        for y in ys:
            self.tint(0, y, self.w, 1, factor)
        return self

    def cols(self, xs, factor: float = 0.7) -> "Patch":
        for x in xs:
            self.tint(x, 0, 1, self.h, factor)
        return self

    def dots(self, points, factor: float = 0.6) -> "Patch":
        for x, y in points:
            self.tint(x, y, 1, 1, factor)
        return self

    def panel(self, x: int, y: int, w: int, h: int, fill: float = 0.94, line: float = 0.68) -> "Patch":
        """An access hatch: shaded panel, dark seam, lit lower edge."""
        self.tint(x, y, w, h, fill)
        self.tint(x, y, w, 1, line)
        self.tint(x, y + 1, 1, h - 1, line)
        self.tint(x + w - 1, y + 1, 1, h - 1, line)
        self.tint(x + 1, y + h - 1, w - 2, 1, 1.12)
        return self

    def louvres(self, x: int, y: int, w: int, h: int, dark, light) -> "Patch":
        for i in range(h):
            self.rect(x, y + i, w, 1, dark if i % 2 == 0 else light)
        return self

    def radial(self, stops) -> "Patch":
        """Concentric rings, for things looked at end-on: [(radius 0..1, colour), ...] outermost first."""
        yy, xx = np.mgrid[0:self.h, 0:self.w]
        r = np.hypot((xx + 0.5) / self.w * 2 - 1, (yy + 0.5) / self.h * 2 - 1)
        for limit, colour in stops:
            self.view[r <= limit] = rgb(colour)
        return self


#: While a vehicle is painted another colour: what to use instead of its own. See ``finishes`` in vehicle_kit.
SWAP: dict[str, str] = {}


def rgb(colour) -> np.ndarray:
    if isinstance(colour, str):
        colour = SWAP.get(colour, colour)
        colour = [int(colour[i:i + 2], 16) / 255.0 for i in (0, 2, 4)]
    return np.array(colour, dtype=np.float32)


# --- Geometry ------------------------------------------------------------------------------

def frame(origin=(0.0, 0.0, 0.0), axis: str = "y") -> Matrix:
    """A local frame whose +Y runs along a world axis: 'y', '-y', 'x', '-x', 'z' or '-z'."""
    rot = {
        "y": Matrix.Identity(4),
        "-y": Matrix.Rotation(math.pi, 4, "X"),
        "z": Matrix.Rotation(math.pi / 2, 4, "X"),
        "-z": Matrix.Rotation(-math.pi / 2, 4, "X"),
        "x": Matrix.Rotation(-math.pi / 2, 4, "Z"),
        "-x": Matrix.Rotation(math.pi / 2, 4, "Z"),
    }[axis]
    return Matrix.Translation(Vector(origin)) @ rot


class Part:
    """One rigid piece of a model, exported as its own OBJ."""

    def __init__(self, name: str, sheet: Sheet):
        self.name = name
        self.sheet = sheet
        self.faces: list[tuple[list[Vector], list[tuple[float, float]]]] = []

    def face(self, points, uvs, region: str, at: Matrix) -> None:
        pts = [at @ Vector(p) for p in points]
        uvs = [self.sheet.uv(region, *uv) for uv in uvs]
        keep = [i for i in range(len(pts)) if (pts[i] - pts[i - 1]).length > 1e-6]
        if len(keep) < 3:
            return
        self.faces.append(([pts[i] for i in keep], [uvs[i] for i in keep]))

    def lathe(self, sections, at: Matrix | None = None, sides: int = 16, turn: float = 0.5,
              wraps: int = 1) -> None:
        """
        Spins a profile about local +Y. ``sections`` is [(region, [(radius, height), ...]), ...].
        Going up the outside faces out; coming back down the inside faces in, so bells and
        recessed lenses are drawn in one stroke. The region's bottom edge is the first point.
        """
        at = at or Matrix.Identity(4)
        ring = [((i + turn) / sides * math.tau) for i in range(sides + 1)]
        for region, profile in sections:
            lengths = [math.dist(a, b) for a, b in zip(profile, profile[1:])]
            total, run = sum(lengths), 0.0
            for (r0, y0), (r1, y1), length in zip(profile, profile[1:], lengths):
                v0, v1 = 1 - run / total, 1 - (run + length) / total
                run += length
                for i in range(sides):
                    a, b = ring[i], ring[i + 1]
                    u0, u1 = (i * wraps / sides) % 1.0, (i * wraps / sides) % 1.0 + wraps / sides
                    self.face([(r0 * math.sin(a), y0, r0 * math.cos(a)), (r0 * math.sin(b), y0, r0 * math.cos(b)),
                               (r1 * math.sin(b), y1, r1 * math.cos(b)), (r1 * math.sin(a), y1, r1 * math.cos(a))],
                              [(u0, v0), (u1, v0), (u1, v1), (u0, v1)], region, at)

    def disc(self, region: str, radius: float, height: float, at: Matrix | None = None, sides: int = 16,
             turn: float = 0.5, bulge: float = 0.0) -> None:
        """A flat (or slightly domed) disc facing local +Y, with the region seen face-on."""
        at = at or Matrix.Identity(4)
        rings = [(1.0, 0.0), (0.55, bulge * 0.7), (0.0, bulge)] if bulge else [(1.0, 0.0), (0.0, 0.0)]
        for (s0, b0), (s1, b1) in zip(rings, rings[1:]):
            for i in range(sides):
                a, b = ((i + turn) / sides * math.tau, (i + 1 + turn) / sides * math.tau)
                pts, uvs = [], []
                for ang, s, lift in ((a, s0, b0), (b, s0, b0), (b, s1, b1), (a, s1, b1)):
                    x, z = math.sin(ang) * s, math.cos(ang) * s
                    pts.append((x * radius, height + lift, z * radius))
                    uvs.append((0.5 + x / 2, 0.5 + z / 2))
                self.face(pts, uvs, region, at)

    def prism(self, outline, y0: float, y1: float, side: str, cap: str | None = None,
              at: Matrix | None = None, shrink: float = 1.0) -> None:
        """
        Extrudes a convex outline [(x, z), ...] along local Y; ``shrink`` scales the top, for chamfers.
        """
        at = at or Matrix.Identity(4)
        area = sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(outline, outline[1:] + outline[:1]))
        pts = list(outline) if area < 0 else list(reversed(outline))
        n = len(pts)
        cx, cz = sum(p[0] for p in pts) / n, sum(p[1] for p in pts) / n
        top = [(cx + (x - cx) * shrink, cz + (z - cz) * shrink) for x, z in pts]
        spans = [math.dist(pts[i], pts[(i + 1) % n]) for i in range(n)]
        widest = max(spans)
        for i in range(n):
            a, b, ta, tb = pts[i], pts[(i + 1) % n], top[i], top[(i + 1) % n]
            half = spans[i] / widest / 2
            self.face([(a[0], y0, a[1]), (b[0], y0, b[1]), (tb[0], y1, tb[1]), (ta[0], y1, ta[1])],
                      [(0.5 - half, 1), (0.5 + half, 1), (0.5 + half, 0), (0.5 - half, 0)], side, at)
        xs, zs = [p[0] for p in pts], [p[1] for p in pts]
        w, d = max(xs) - min(xs), max(zs) - min(zs)

        def cap_uv(p):
            return (p[0] - min(xs)) / w, (p[1] - min(zs)) / d

        for ring, y, order in ((top, y1, 1), (pts, y0, -1)):
            for i in range(1, n - 1, 2):
                corners = [ring[0], ring[i], ring[i + 1]] + ([ring[i + 2]] if i + 2 < n else [])
                corners = corners[::order]
                self.face([(x, y, z) for x, z in corners], [cap_uv(p) for p in corners], cap or side, at)

    def box(self, lo, hi, side: str, cap: str | None = None, chamfer: float = 0.0,
            at: Matrix | None = None) -> None:
        """A box, with its four upright edges cut off by ``chamfer``."""
        (x0, y0, z0), (x1, y1, z1), c = lo, hi, chamfer
        outline = ([(x0 + c, z0), (x1 - c, z0), (x1, z0 + c), (x1, z1 - c),
                    (x1 - c, z1), (x0 + c, z1), (x0, z1 - c), (x0, z0 + c)] if c
                   else [(x0, z0), (x1, z0), (x1, z1), (x0, z1)])
        self.prism(outline, y0, y1, side, cap, at)

    def fin(self, root, tip, height0: float, height1: float, thick0: float, thick1: float, region: str,
            angles, at: Matrix | None = None) -> None:
        """
        Swept fins around a missile body. ``root`` and ``tip`` are (front z, back z), ``height`` the
        distance from the axis. Leading and trailing edges come to a sharp line.
        """
        at = at or Matrix.Identity(4)
        for angle in angles:
            m = at @ Matrix.Rotation(math.radians(angle), 4, "Z")

            def ring(zs, y, t):
                front, back = zs
                a, b = front + (back - front) * 0.3, front + (back - front) * 0.75
                return [(0, y, front), (t, y, a), (t, y, b), (0, y, back), (-t, y, b), (-t, y, a)]

            lo, hi = ring(root, height0, thick0), ring(tip, height1, thick1)
            chord = [0.0, 0.3, 0.75, 1.0, 0.75, 0.3]
            for i in range(6):
                j = (i + 1) % 6
                self.face([lo[i], hi[i], hi[j], lo[j]],
                          [(chord[i], 1), (chord[i], 0), (chord[j], 0), (chord[j], 1)], region, m)
            self.face([hi[0], hi[5], hi[4], hi[1]], [(0, 0), (.3, 0), (.3, .05), (0, .05)], region, m)
            self.face([hi[1], hi[4], hi[3], hi[2]], [(.3, 0), (.75, 0), (1, .05), (.75, .05)], region, m)

    def bounds(self):
        pts = [p for f, _ in self.faces for p in f]
        return ([round(min(p[i] for p in pts), 3) for i in range(3)],
                [round(max(p[i] for p in pts), 3) for i in range(3)])

    def export(self, path: Path, offset=(0.0, 0.0, 0.0)) -> None:
        tables: list[dict] = [{}, {}, {}]

        def index(table: dict, key) -> int:
            return table.setdefault(key, len(table) + 1)

        lines, off = [], Vector(offset)
        for pts, uvs in self.faces:
            normal = face_normal(pts)
            assert normal.length > 0.5, f"{self.name}: degenerate face"
            n = index(tables[2], tuple(round(c, 4) + 0.0 for c in normal))
            lines.append("f " + " ".join(
                f"{index(tables[0], tuple(round(c, 5) + 0.0 for c in p + off))}/"
                f"{index(tables[1], tuple(round(c, 5) for c in uv))}/{n}" for p, uv in zip(pts, uvs)))
        path.parent.mkdir(parents=True, exist_ok=True)
        with path.open("w", encoding="utf-8") as fp:
            fp.write(f"# Generated by modern-warfare/blender ({self.name})\no {self.name}\n")
            for tag, table in zip(("v", "vt", "vn"), tables):
                for key in table:
                    fp.write(tag + " " + " ".join(f"{c:g}" for c in key) + "\n")
            fp.write("\n".join(lines) + "\n")
        print(f"{path.name}: {len(self.faces)} faces, bounds {self.bounds()}")


def face_normal(pts) -> Vector:
    n = Vector((0.0, 0.0, 0.0))
    for a, b in zip(pts, pts[1:] + pts[:1]):
        n += a.cross(b)
    return n.normalized()


# --- Preview -------------------------------------------------------------------------------

def to_blender(p) -> Vector:
    return Vector((p[0], -p[2], p[1]))


def material(image: bpy.types.Image) -> bpy.types.Material:
    mat = bpy.data.materials.new(image.name)
    mat.use_backface_culling = True  # same as in game, so a face wound the wrong way shows as a hole
    nodes, links = mat.node_tree.nodes, mat.node_tree.links
    bsdf = nodes.get("Principled BSDF")
    bsdf.inputs["Roughness"].default_value = 0.65
    tex = nodes.new("ShaderNodeTexImage")
    tex.image = image
    tex.interpolation = "Closest"
    links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    return mat


def place(part: Part, mat: bpy.types.Material, transform: Matrix | None = None) -> None:
    """Adds a part to the preview scene, posed by ``transform`` (Minecraft coordinates)."""
    transform = transform or Matrix.Identity(4)
    verts, faces, uvs = [], [], []
    for pts, face_uvs in part.faces:
        faces.append(range(len(verts), len(verts) + len(pts)))
        verts += [to_blender(transform @ p) for p in pts]
        uvs += face_uvs
    mesh = bpy.data.meshes.new(part.name)
    mesh.from_pydata(verts, [], [list(f) for f in faces])
    layer = mesh.uv_layers.new(name="UVMap")
    for loop, uv in zip(layer.data, uvs):
        loop.uv = uv
    mesh.materials.append(mat)
    bpy.context.scene.collection.objects.link(bpy.data.objects.new(part.name, mesh))


def new_scene() -> None:
    bpy.ops.wm.read_factory_settings(use_empty=True)


def render(name: str, shots, floor: float | None = 0.0) -> None:
    """Saves ``name``.blend and renders [(camera, target, lens), ...] to renders_<name>/."""
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_EEVEE"
    scene.render.resolution_x, scene.render.resolution_y = 900, 700
    scene.view_settings.view_transform = "Standard"
    scene.world = bpy.data.worlds.new("Sky")
    background = scene.world.node_tree.nodes.get("Background")
    background.inputs["Color"].default_value = (0.42, 0.52, 0.66, 1.0)
    background.inputs["Strength"].default_value = 0.75
    if floor is not None:
        bpy.ops.mesh.primitive_plane_add(size=60, location=(0, 0, floor))
        ground = bpy.data.materials.new("Ground")
        ground.node_tree.nodes.get("Principled BSDF").inputs["Base Color"].default_value = (0.17, 0.20, 0.14, 1)
        bpy.context.active_object.data.materials.append(ground)
    sun = bpy.data.objects.new("Sun", bpy.data.lights.new("Sun", type="SUN"))
    sun.data.energy = 2.6
    sun.rotation_euler = (math.radians(48), math.radians(12), math.radians(38))
    scene.collection.objects.link(sun)
    camera = bpy.data.objects.new("Camera", bpy.data.cameras.new("Camera"))
    camera.data.clip_start = 0.01
    scene.collection.objects.link(camera)
    scene.camera = camera
    bpy.ops.wm.save_as_mainfile(filepath=str(BLENDER_DIR / f"{name}.blend"))
    for i, (eye, target, lens) in enumerate(shots, 1):
        camera.location = to_blender(eye)
        camera.rotation_euler = (to_blender(target) - to_blender(eye)).to_track_quat("-Z", "Y").to_euler()
        camera.data.lens = lens
        scene.render.filepath = str(BLENDER_DIR / f"renders_{name}" / f"{i:02d}.png")
        bpy.ops.render.render(write_still=True)
