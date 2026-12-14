"""
Procedural Blender 5.2+ builder & Minecraft exporter for the Modern Engineering
6-way connected Steel Truss block (`modern_engineering:steel_truss`).

Run headlessly from the repository root:
    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-engineering/blender/build_steel_truss.py

Outputs:
  1. Editable Blender source file:
       modern-engineering/blender/steel_truss.blend
  2. Baked 128x128 industrial steel trim-sheet texture:
       modern-engineering/fabric/src/main/resources/assets/modern_engineering/textures/block/steel_truss_blender.png
  3. Modular Wavefront .obj meshes + thin companion .json models + blockstate:
       modern-engineering/fabric/src/main/resources/assets/modern_engineering/models/block/steel_truss*.obj
       modern-engineering/fabric/src/main/resources/assets/modern_engineering/models/block/steel_truss*.json
       modern-engineering/fabric/src/main/resources/assets/modern_engineering/blockstates/steel_truss.json
  4. Preview renders (standalone hero + joined multi-block gantry + close-up seam):
       modern-engineering/blender/renders/*.png

Seamless 6-way Joining Guarantee
--------------------------------
All perimeter posts and horizontal chords share a symmetric 2px x 2px flanged
I-beam / H-column cross-section (1px = 1/16m = 0.0625m). Whenever two truss
blocks share a face along X, Y, or Z, each block contributes an exact 1px
geometric half-slice of the 2px profile (and 2 of the 4 bolts on each corner
splice plate), so adjoining blocks merge with:
  - Identical 2px beam thickness on exterior AND interior seams (zero doubled borders)
  - Continuous recessed I-beam / H-column flange grooves across every seam
  - Aligned 4-bolt corner splice plates on every joint
  - Zero overlapping geometry, zero z-fighting, zero gaps across all 64 states
"""

from __future__ import annotations

import json
import math
import os
from pathlib import Path
from typing import Iterable, Sequence

import bmesh
import bpy
import numpy as np
from mathutils import Matrix, Vector

# ---------------------------------------------------------------------------
# Paths
# ---------------------------------------------------------------------------
SCRIPT_PATH = Path(__file__).resolve()
BLENDER_DIR = SCRIPT_PATH.parent
REPO_ROOT = BLENDER_DIR.parent.parent
RES_ROOT = (
    REPO_ROOT
    / "modern-engineering"
    / "fabric"
    / "src"
    / "main"
    / "resources"
    / "assets"
    / "modern_engineering"
)
MODELS_BLOCK_DIR = RES_ROOT / "models" / "block"
BLOCKSTATES_DIR = RES_ROOT / "blockstates"
TEXTURES_BLOCK_DIR = RES_ROOT / "textures" / "block"
RENDERS_DIR = BLENDER_DIR / "renders"

BLEND_OUT = BLENDER_DIR / "steel_truss.blend"
TEX_OUT = TEXTURES_BLOCK_DIR / "steel_truss_blender.png"
TEX_REF = "modern_engineering:block/steel_truss_blender"
MODEL_PREFIX = "modern_engineering:block/"

# ---------------------------------------------------------------------------
# Structural Dimensions (in Minecraft pixel units, 16px = 1.0m)
# ---------------------------------------------------------------------------
PX = 1.0 / 16.0  # 0.0625m

W_FULL = 2.0      # Full beam / corner node thickness (px)
W_HALF = 1.0      # Seam half-thickness (px): 1px + 1px = 2px
FLANGE = 0.44     # Raised flange lip width on each outer edge of a 2px beam (px)
FILLET = 0.12     # 45-degree chamfer width stepping down from flange to web (px)
RECESS = 0.24     # Web recess depth from outer surface (px)

# Trim-sheet UV regions on our 128x128 2x2 atlas (with 4px mipmap bleed margin)
# In Blender UV space: U in [0, 1] left->right, V in [0, 1] bottom->top.
# Note: OBJ exporter keeps Blender UVs; Java ObjUnbakedGeometry applies BAKE_FLIP_V.
TILE_PAD = 5.0 / 128.0
UV_TILES = {
    "flange": (0.0 + TILE_PAD, 0.5 - TILE_PAD, 0.5 + TILE_PAD, 1.0 - TILE_PAD),  # Top-Left
    "web":    (0.5 + TILE_PAD, 1.0 - TILE_PAD, 0.5 + TILE_PAD, 1.0 - TILE_PAD),  # Top-Right
    "brace":  (0.0 + TILE_PAD, 0.5 - TILE_PAD, 0.0 + TILE_PAD, 0.5 - TILE_PAD),  # Bottom-Left
    "bolt":   (0.5 + TILE_PAD, 1.0 - TILE_PAD, 0.0 + TILE_PAD, 0.5 - TILE_PAD),  # Bottom-Right
}

# ---------------------------------------------------------------------------
# Coordinate Helpers: Minecraft [0..16]^3 <-> Blender [-0.5..0.5, -0.5..0.5, 0..1]
#   x_bl = x_mc / 16 - 0.5
#   y_bl = 0.5 - z_mc / 16
#   z_bl = y_mc / 16
# Right-handed mapping (det = +1): preserves outward CCW winding!
# ---------------------------------------------------------------------------
def mc_to_bl(x_px: float, y_px: float, z_px: float) -> Vector:
    return Vector((x_px * PX - 0.5, 0.5 - z_px * PX, y_px * PX))


def bl_to_mc_unit(v: Vector) -> tuple[float, float, float]:
    return (v.x + 0.5, v.z, 0.5 - v.y)


def bl_norm_to_mc(n: Vector) -> tuple[float, float, float]:
    return (n.x, n.z, -n.y)


# ---------------------------------------------------------------------------
# 1. Generate Crisp 128x128 Industrial Steel Trim-Sheet Texture (Harmonized
#    with existing steel_truss.png slate-blue gunmetal palette)
# ---------------------------------------------------------------------------
def generate_steel_trim_texture(out_path: Path) -> bpy.types.Image:
    size = 128
    half = size // 2
    rng = np.random.default_rng(20260417)

    # Pixel grid in image space (y=0 bottom, y=size-1 top -> matches Blender image pixels)
    img = np.zeros((size, size, 4), dtype=np.float32)
    img[:, :, 3] = 1.0

    # Helper to fill a 64x64 tile with deterministic weathered brushed steel
    def make_noise(h: int, w: int, scale_x: float, scale_y: float) -> np.ndarray:
        # Multi-octave smooth value noise via separable cosine interpolation
        out = np.zeros((h, w), dtype=np.float32)
        for oct_idx, (fx, fy, amp) in enumerate([
            (scale_x, scale_y, 0.55),
            (scale_x * 2.0, scale_y * 2.0, 0.28),
            (scale_x * 4.0, scale_y * 4.0, 0.17),
        ]):
            gx = max(2, int(round(w / fx)))
            gy = max(2, int(round(h / fy)))
            grid = rng.uniform(-1.0, 1.0, size=(gy, gx)).astype(np.float32)
            ys = np.linspace(0, gy - 1e-4, h, endpoint=False)
            xs = np.linspace(0, gx - 1e-4, w, endpoint=False)
            y0 = np.floor(ys).astype(int)
            x0 = np.floor(xs).astype(int)
            y1 = (y0 + 1) % gy
            x1 = (x0 + 1) % gx
            ty = ys - y0
            tx = xs - x0
            ty = ty * ty * (3.0 - 2.0 * ty)
            tx = tx * tx * (3.0 - 2.0 * tx)
            n00 = grid[y0[:, None], x0[None, :]]
            n10 = grid[y0[:, None], x1[None, :]]
            n01 = grid[y1[:, None], x0[None, :]]
            n11 = grid[y1[:, None], x1[None, :]]
            nx0 = n00 * (1.0 - tx[None, :]) + n10 * tx[None, :]
            nx1 = n01 * (1.0 - tx[None, :]) + n11 * tx[None, :]
            out += amp * (nx0 * (1.0 - ty[:, None]) + nx1 * ty[:, None])
        return out

    # Author directly in sRGB [0..1] (Blender Image.pixels writes directly to PNG channels
    # when colorspace is sRGB; applying sRGB->linear would double-darken the saved PNG).
    def paint_tile(
        tile_x: int,
        tile_y: int,
        base_rgb: tuple[float, float, float],
        grain_x: float,
        grain_y: float,
        grain_strength: float,
        edge_bevel: float = 0.0,
        crevice_edge: float = 0.0,
        bolt_mode: bool = False,
    ) -> None:
        # Paint inner 56x56 active area, then clamp-pad 4px border on all sides for mipmap safety
        pad = 4
        inner = half - 2 * pad
        yy, xx = np.mgrid[0:inner, 0:inner]
        u = (xx + 0.5) / inner
        v = (yy + 0.5) / inner

        n_brush = make_noise(inner, inner, grain_x, grain_y)
        n_speck = make_noise(inner, inner, 2.0, 2.0)
        n_patch = make_noise(inner, inner, 14.0, 14.0)

        tile = np.zeros((inner, inner, 3), dtype=np.float32)
        for ch in range(3):
            tile[:, :, ch] = base_rgb[ch]

        # Rolled steel micro-grain + subtle oil/weathering variation
        delta = grain_strength * (0.65 * n_brush + 0.25 * n_speck + 0.35 * n_patch)
        tile += delta[:, :, None]

        # Subtle cool/warm steel oxidation shift
        tile[:, :, 0] += 0.012 * n_patch
        tile[:, :, 2] += 0.016 * (-n_patch)

        if edge_bevel != 0.0:
            # Bright worn metallic edge highlight along perimeter
            dist_edge = np.minimum(np.minimum(u, 1.0 - u), np.minimum(v, 1.0 - v))
            rim = np.clip(1.0 - dist_edge / 0.14, 0.0, 1.0) ** 1.5
            tile += edge_bevel * rim[:, :, None]

        if crevice_edge != 0.0:
            # Soft ambient-occlusion shadow near flange walls (u near 0 or 1)
            dist_u = np.minimum(u, 1.0 - u)
            ao = np.clip(1.0 - dist_u / 0.30, 0.0, 1.0) ** 1.3
            tile *= (1.0 - crevice_edge * ao)[:, :, None]

        if bolt_mode:
            # Radial galvanized bolt cap + dark washer crevice ring around rim
            r = np.sqrt((u - 0.5) ** 2 + (v - 0.5) ** 2) * 2.0
            cap_hi = np.clip(1.0 - r / 0.76, 0.0, 1.0) ** 0.65
            washer_dark = np.clip((r - 0.76) / 0.24, 0.0, 1.0)
            spec = np.clip(0.5 - (u - 0.38) * 0.8 + (v - 0.62) * 0.8, 0.0, 1.0) * 0.12
            tile = tile * (0.86 + 0.20 * cap_hi[:, :, None]) + spec[:, :, None]
            tile *= (1.0 - 0.42 * washer_dark[:, :, None])

        tile = np.clip(tile, 0.08, 0.96)

        # Seamless wrap padding for tileable metal surfaces; edge-clamp for bolts
        pad_mode = "edge" if bolt_mode else "wrap"
        padded = np.pad(tile, ((pad, pad), (pad, pad), (0, 0)), mode=pad_mode)
        x0 = tile_x * half
        y0 = tile_y * half
        img[y0 : y0 + half, x0 : x0 + half, :3] = padded

    # Top-Left (tile_x=0, tile_y=1): Rolled Structural Steel Flanges & Corner Nodes (100% seamless tileable)
    paint_tile(
        0, 1,
        base_rgb=(0.375, 0.415, 0.440),
        grain_x=10.0, grain_y=3.5,
        grain_strength=0.042,
        edge_bevel=0.0,
    )
    # Top-Right (tile_x=1, tile_y=1): Recessed I-Beam / H-Column Web (darker, 100% seamless tileable)
    paint_tile(
        1, 1,
        base_rgb=(0.215, 0.245, 0.268),
        grain_x=10.0, grain_y=3.5,
        grain_strength=0.036,
        crevice_edge=0.0,
    )
    # Bottom-Left (tile_x=0, tile_y=0): Diagonal Lattice Struts & Gusset Plates (100% seamless tileable)
    paint_tile(
        0, 0,
        base_rgb=(0.405, 0.448, 0.475),
        grain_x=8.0, grain_y=3.5,
        grain_strength=0.042,
        edge_bevel=0.0,
    )
    # Bottom-Right (tile_x=1, tile_y=0): Bright Galvanized Hex Bolts & Rivets
    paint_tile(
        1, 0,
        base_rgb=(0.640, 0.688, 0.720),
        grain_x=4.0, grain_y=4.0,
        grain_strength=0.035,
        bolt_mode=True,
    )

    out_path.parent.mkdir(parents=True, exist_ok=True)
    bl_img = bpy.data.images.new(name="steel_truss_blender", width=size, height=size, alpha=True)
    bl_img.colorspace_settings.name = "sRGB"
    bl_img.pixels.foreach_set(img.ravel())
    bl_img.filepath_raw = str(out_path)
    bl_img.file_format = "PNG"
    bl_img.save()
    bl_img.pack()
    return bl_img


def create_steel_material(bl_img: bpy.types.Image) -> bpy.types.Material:
    mat = bpy.data.materials.new(name="steel")
    # Match Minecraft's strict backface culling so any inverted face shows up immediately in Blender renders
    mat.use_backface_culling = True
    nt = mat.node_tree
    nodes = nt.nodes
    links = nt.links

    bsdf = nodes.get("Principled BSDF")
    bsdf.inputs["Metallic"].default_value = 0.62
    bsdf.inputs["Roughness"].default_value = 0.42

    tex_node = nodes.new("ShaderNodeTexImage")
    tex_node.image = bl_img
    tex_node.interpolation = "Closest"  # Crisp industrial pixel feel
    tex_node.location = (-500, 200)

    bump = nodes.new("ShaderNodeBump")
    bump.inputs["Strength"].default_value = 0.14
    bump.inputs["Distance"].default_value = 0.005
    bump.location = (-200, -100)

    links.new(tex_node.outputs["Color"], bsdf.inputs["Base Color"])
    links.new(tex_node.outputs["Color"], bump.inputs["Height"])
    links.new(bump.outputs["Normal"], bsdf.inputs["Normal"])
    return mat


# ---------------------------------------------------------------------------
# 2. BMesh Geometry Builders (in Minecraft Pixel Space -> Converted to Blender)
# ---------------------------------------------------------------------------
def ensure_uv_layer(bm: bmesh.types.BMesh):
    uv_layer = bm.loops.layers.uv.active
    if uv_layer is None:
        uv_layer = bm.loops.layers.uv.new("UVMap")
    return uv_layer


def assign_face_box_uv(face: bmesh.types.BMFace, uv_layer, tile_name: str, scale: float = 1.0) -> None:
    """
    Projects a face into its designated trim-sheet tile.
    - For `bolt`: fits the bolt cap/side locally to [0, 1] so the radial cap + washer halo centers cleanly.
    - For `flange`, `web`, `brace`: uses continuous block-space [0, 1] coordinates (1 block = 1 periodic tile)
      so adjacent coplanar faces across sub-parts AND across adjacent blocks align with zero texture seam!
    """
    u0, u1, v0, v1 = UV_TILES[tile_name]
    du = u1 - u0
    dv = v1 - v0

    n = face.normal
    if n.length < 1e-6:
        for loop in face.loops:
            loop[uv_layer].uv = (u0 + 0.5 * du, v0 + 0.5 * dv)
        return

    ax, ay, az = abs(n.x), abs(n.y), abs(n.z)
    if tile_name == "bolt":
        if az >= ax and az >= ay:
            t1, t2 = Vector((1.0, 0.0, 0.0)), Vector((0.0, 1.0, 0.0))
        elif ay >= ax and ay >= az:
            t1, t2 = Vector((1.0, 0.0, 0.0)), Vector((0.0, 0.0, 1.0))
        else:
            t1, t2 = Vector((0.0, 1.0, 0.0)), Vector((0.0, 0.0, 1.0))
        coords = [(loop.vert.co.dot(t1), loop.vert.co.dot(t2)) for loop in face.loops]
        xs = [c[0] for c in coords]
        ys = [c[1] for c in coords]
        min_x, max_x = min(xs), max(xs)
        min_y, max_y = min(ys), max(ys)
        span_x = max(max_x - min_x, 1e-4)
        span_y = max(max_y - min_y, 1e-4)
        for loop, (cx, cy) in zip(face.loops, coords):
            lu = max(0.0, min(1.0, ((cx - min_x) / span_x) * scale))
            lv = max(0.0, min(1.0, ((cy - min_y) / span_y) * scale))
            loop[uv_layer].uv = (u0 + lu * du, v0 + lv * dv)
        return

    # Continuous world/block-space UV projection in Minecraft [0, 1]^3:
    # Periodic tiles wrap cleanly from 1.0 -> 0.0 at every block boundary!
    for loop in face.loops:
        mx, my, mz = bl_to_mc_unit(loop.vert.co)
        if az >= ax and az >= ay:
            # Top/bottom faces (MC Y-normal) -> project (X, Z)
            lu, lv = mx, mz
        elif ay >= ax and ay >= az:
            # North/south faces (MC Z-normal) -> project (X, Y)
            lu, lv = mx, my
        else:
            # East/west faces (MC X-normal) -> project (Z, Y)
            lu, lv = mz, my
        lu = max(0.0, min(1.0, lu))
        lv = max(0.0, min(1.0, lv))
        loop[uv_layer].uv = (u0 + lu * du, v0 + lv * dv)


def add_quad_mc(
    bm: bmesh.types.BMesh,
    pts_mc: Sequence[tuple[float, float, float]],
    tile_name: str,
    uv_layer,
    expected_outward_mc: tuple[float, float, float] | None = None,
) -> bmesh.types.BMFace:
    """Adds a quad/ngon given Minecraft pixel coordinates, auto-checking outward winding."""
    bl_pts = [mc_to_bl(*p) for p in pts_mc]
    if expected_outward_mc is not None:
        e1 = bl_pts[1] - bl_pts[0]
        e2 = bl_pts[2] - bl_pts[0]
        norm = e1.cross(e2)
        exp_bl = Vector((expected_outward_mc[0], -expected_outward_mc[2], expected_outward_mc[1]))
        if norm.dot(exp_bl) < 0:
            bl_pts = list(reversed(bl_pts))
    verts = [bm.verts.new(p) for p in bl_pts]
    face = bm.faces.new(verts)
    face.normal_update()
    assign_face_box_uv(face, uv_layer, tile_name)
    return face


def add_prism_from_2d_profile(
    bm: bmesh.types.BMesh,
    profile_uv: Sequence[tuple[float, float]],
    edge_tiles: Sequence[str],
    axis: str,
    t_lo: float,
    t_hi: float,
    uv_layer,
    cap_lo: bool = True,
    cap_hi: bool = True,
    cap_tile: str = "flange",
) -> None:
    """
    Extrudes a closed 2D CCW polygon `profile_uv` along `axis` ('x', 'y', or 'z' in Minecraft
    pixel space) from `t_lo` to `t_hi`.

    2D coordinates (u, v) map onto the two non-extrusion MC axes:
      axis == 'y' (vertical post):   (u, v) = (x, z), extrusion along y
      axis == 'x' (north/south beam): (u, v) = (z, y), extrusion along x
      axis == 'z' (east/west beam):  (u, v) = (x, y), extrusion along z
    """
    # Ensure profile is strictly CCW in (u, v) using signed area
    n = len(profile_uv)
    area2 = 0.0
    for i in range(n):
        x0, y0 = profile_uv[i]
        x1, y1 = profile_uv[(i + 1) % n]
        area2 += x0 * y1 - x1 * y0
    pts = list(profile_uv)
    tiles = list(edge_tiles)
    if area2 < 0:
        pts.reverse()
        tiles = list(reversed(tiles))
        # Rotate tiles by 1 since reversing edges shifts edge index i -> (n-2-i)
        tiles = tiles[1:] + tiles[:1]

    def to_mc(u: float, v: float, t: float) -> tuple[float, float, float]:
        if axis == "y":
            return (u, t, v)
        elif axis == "x":
            return (t, v, u)
        else:
            return (u, v, t)

    # Compute centroid in 2D for outward normal hint on each side quad
    for i in range(n):
        if tiles[i] == "__SKIP__":
            continue
        u0, v0 = pts[i]
        u1, v1 = pts[(i + 1) % n]
        du, dv = u1 - u0, v1 - v0
        if abs(du) < 1e-6 and abs(dv) < 1e-6:
            continue
        # Outward normal in CCW 2D polygon is (dv, -du)
        out_u, out_v = dv, -du
        if axis == "y":
            exp_n = (out_u, 0.0, out_v)
        elif axis == "x":
            exp_n = (0.0, out_v, out_u)
        else:
            exp_n = (out_u, out_v, 0.0)

        p00 = to_mc(u0, v0, t_lo)
        p10 = to_mc(u1, v1, t_lo)
        p11 = to_mc(u1, v1, t_hi)
        p01 = to_mc(u0, v0, t_hi)
        add_quad_mc(bm, [p00, p10, p11, p01], tiles[i], uv_layer, exp_n)

    # End caps (fan/polygon if convex, or bmesh triangulate for concave flanged profile)
    for is_hi, do_cap, t_val in [(False, cap_lo, t_lo), (True, cap_hi, t_hi)]:
        if not do_cap:
            continue
        cap_mc = [to_mc(u, v, t_val) for (u, v) in pts]
        bl_pts = [mc_to_bl(*p) for p in cap_mc]
        sign = 1.0 if is_hi else -1.0
        exp_mc = (sign, 0.0, 0.0) if axis == "x" else ((0.0, sign, 0.0) if axis == "y" else (0.0, 0.0, sign))
        exp_bl = Vector((exp_mc[0], -exp_mc[2], exp_mc[1]))

        # Check polygon normal via Newell's method
        newell = Vector((0.0, 0.0, 0.0))
        for i in range(len(bl_pts)):
            a = bl_pts[i]
            b = bl_pts[(i + 1) % len(bl_pts)]
            newell.x += (a.y - b.y) * (a.z + b.z)
            newell.y += (a.z - b.z) * (a.x + b.x)
            newell.z += (a.x - b.x) * (a.y + b.y)
        if newell.dot(exp_bl) < 0:
            bl_pts.reverse()

        verts = [bm.verts.new(p) for p in bl_pts]
        face = bm.faces.new(verts)
        face.normal_update()
        # Triangulate concave flanged end-cap cleanly so Minecraft quad emission never self-intersects
        res = bmesh.ops.triangulate(bm, faces=[face], quad_method="BEAUTY", ngon_method="EAR_CLIP")
        for f in res["faces"]:
            f.normal_update()
            if f.normal.dot(exp_bl) < 0:
                f.normal_flip()
            assign_face_box_uv(f, uv_layer, cap_tile)


def flanged_profile_2d(
    u_lo: float,
    u_hi: float,
    v_lo: float,
    v_hi: float,
    seam_u_lo: bool,
    seam_u_hi: bool,
    seam_v_lo: bool,
    seam_v_hi: bool,
) -> tuple[list[tuple[float, float]], list[str]]:
    """
    Returns an exact CCW 2D polygon and per-edge tile labels for a 2x2 flanged
    steel H-column / I-beam cross-section — OR any exact 1x2, 2x1, or 1x1 seam slice!

    Any side marked `seam_*=True` stays completely flat and flush on the block
    boundary so the neighboring block's mirror slice merges into an identical
    symmetric 2x2 flanged beam with zero step, gap, or overlap.
    """
    pts: list[tuple[float, float]] = []
    tiles: list[str] = []

    def push(pt: tuple[float, float], edge_tile: str) -> None:
        if pts and abs(pts[-1][0] - pt[0]) < 1e-6 and abs(pts[-1][1] - pt[1]) < 1e-6:
            return
        pts.append(pt)
        tiles.append(edge_tile)

    f = FLANGE
    fl = FILLET
    r = RECESS

    # Walk perimeter CCW:
    # 1. Bottom edge: v = v_lo, u goes u_lo -> u_hi (outward normal -v)
    if seam_v_lo:
        push((u_lo, v_lo), "__SKIP__")
    else:
        # Left flange corner -> step into web -> right flange corner
        u_a = u_lo if seam_u_lo else u_lo + f
        u_b = u_lo if seam_u_lo else u_lo + f + fl
        u_c = u_hi if seam_u_hi else u_hi - f - fl
        u_d = u_hi if seam_u_hi else u_hi - f
        if not seam_u_lo:
            push((u_lo, v_lo), "flange")
            push((u_a, v_lo), "flange")
            push((u_b, v_lo + r), "web")
        else:
            push((u_lo, v_lo + r), "web")
        if not seam_u_hi:
            push((u_c, v_lo + r), "flange")
            push((u_d, v_lo), "flange")
        else:
            # Ends at (u_hi, v_lo + r) on next edge start
            pass

    # 2. Right edge: u = u_hi, v goes v_lo -> v_hi (outward normal +u)
    if seam_u_hi:
        v_start = v_lo if seam_v_lo else v_lo + r
        push((u_hi, v_start), "__SKIP__")
    else:
        v_a = v_lo if seam_v_lo else v_lo + f
        v_b = v_lo if seam_v_lo else v_lo + f + fl
        v_c = v_hi if seam_v_hi else v_hi - f - fl
        v_d = v_hi if seam_v_hi else v_hi - f
        if not seam_v_lo:
            push((u_hi, v_lo), "flange")
            push((u_hi, v_a), "flange")
            push((u_hi - r, v_b), "web")
        else:
            push((u_hi - r, v_lo), "web")
        if not seam_v_hi:
            push((u_hi - r, v_c), "flange")
            push((u_hi, v_d), "flange")

    # 3. Top edge: v = v_hi, u goes u_hi -> u_lo (outward normal +v)
    if seam_v_hi:
        u_start = u_hi if seam_u_hi else u_hi - r
        push((u_start, v_hi), "__SKIP__")
    else:
        u_d = u_hi if seam_u_hi else u_hi - f
        u_c = u_hi if seam_u_hi else u_hi - f - fl
        u_b = u_lo if seam_u_lo else u_lo + f + fl
        u_a = u_lo if seam_u_lo else u_lo + f
        if not seam_u_hi:
            push((u_hi, v_hi), "flange")
            push((u_d, v_hi), "flange")
            push((u_c, v_hi - r), "web")
        else:
            push((u_hi, v_hi - r), "web")
        if not seam_u_lo:
            push((u_b, v_hi - r), "flange")
            push((u_a, v_hi), "flange")

    # 4. Left edge: u = u_lo, v goes v_hi -> v_lo (outward normal -u)
    if seam_u_lo:
        v_start = v_hi if seam_v_hi else v_hi - r
        push((u_lo, v_start), "__SKIP__")
    else:
        v_d = v_hi if seam_v_hi else v_hi - f
        v_c = v_hi if seam_v_hi else v_hi - f - fl
        v_b = v_lo if seam_v_lo else v_lo + f + fl
        v_a = v_lo if seam_v_lo else v_lo + f
        if not seam_v_hi:
            push((u_lo, v_hi), "flange")
            push((u_lo, v_d), "flange")
            push((u_lo + r, v_c), "web")
        else:
            push((u_lo + r, v_hi), "web")
        if not seam_v_lo:
            push((u_lo + r, v_b), "flange")
            push((u_lo, v_a), "flange")

    return pts, tiles


def add_box_mc(
    bm: bmesh.types.BMesh,
    x0: float, y0: float, z0: float,
    x1: float, y1: float, z1: float,
    tile: str,
    uv_layer,
    skip_faces: set[str] | None = None,
) -> None:
    skip = skip_faces or set()
    if "north" not in skip:
        add_quad_mc(bm, [(x1, y0, z0), (x0, y0, z0), (x0, y1, z0), (x1, y1, z0)], tile, uv_layer, (0, 0, -1))
    if "south" not in skip:
        add_quad_mc(bm, [(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)], tile, uv_layer, (0, 0, 1))
    if "west" not in skip:
        add_quad_mc(bm, [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)], tile, uv_layer, (-1, 0, 0))
    if "east" not in skip:
        add_quad_mc(bm, [(x1, y0, z1), (x1, y0, z0), (x1, y1, z0), (x1, y1, z1)], tile, uv_layer, (1, 0, 0))
    if "up" not in skip:
        add_quad_mc(bm, [(x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0)], tile, uv_layer, (0, 1, 0))
    if "down" not in skip:
        add_quad_mc(bm, [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)], tile, uv_layer, (0, -1, 0))


def add_hex_bolt_mc(
    bm: bmesh.types.BMesh,
    center_mc: tuple[float, float, float],
    normal_mc: tuple[float, float, float],
    radius_px: float,
    height_px: float,
    uv_layer,
    sides: int = 6,
) -> None:
    """
    Adds a crisp low-poly beveled hexagonal bolt head sitting flush on a steel plate,
    pointing along `normal_mc` (unit vector in MC space). Never protrudes outside block bounds
    when placed on recessed plates or slightly inset corner pads.
    """
    n_mc = Vector(normal_mc).normalized()
    ref = Vector((0.0, 1.0, 0.0)) if abs(n_mc.y) < 0.9 else Vector((1.0, 0.0, 0.0))
    t1 = n_mc.cross(ref).normalized()
    t2 = n_mc.cross(t1).normalized()
    c = Vector(center_mc)

    r_top = radius_px * 0.84
    base_ring = []
    top_ring = []
    for i in range(sides):
        ang = (2.0 * math.pi * i) / sides + (math.pi / sides)
        dx = math.cos(ang)
        dy = math.sin(ang)
        p_base = c + (t1 * dx + t2 * dy) * radius_px
        p_top = c + n_mc * height_px + (t1 * dx + t2 * dy) * r_top
        base_ring.append((p_base.x, p_base.y, p_base.z))
        top_ring.append((p_top.x, p_top.y, p_top.z))

    # Side bevel faces (6 quads)
    for i in range(sides):
        j = (i + 1) % sides
        mid_dir = (Vector(base_ring[i]) + Vector(base_ring[j])) * 0.5 - c
        add_quad_mc(
            bm,
            [base_ring[i], base_ring[j], top_ring[j], top_ring[i]],
            "bolt",
            uv_layer,
            (mid_dir.x, mid_dir.y, mid_dir.z),
        )

    # Top hex cap (2 clean quads sharing center diagonal -> zero n-gon triangulation surprises)
    # Vertex order 0,1,2,3 and 0,3,4,5 for sides==6
    if sides == 6:
        add_quad_mc(bm, [top_ring[0], top_ring[1], top_ring[2], top_ring[3]], "bolt", uv_layer, normal_mc)
        add_quad_mc(bm, [top_ring[0], top_ring[3], top_ring[4], top_ring[5]], "bolt", uv_layer, normal_mc)


# ---------------------------------------------------------------------------
# 3. Modular Steel Truss Component Builders
# ---------------------------------------------------------------------------
def build_post_shaft_bm(north_conn: bool, west_conn: bool) -> bmesh.types.BMesh:
    """NW vertical flanged H-column shaft spanning y in [2, 14]."""
    bm = bmesh.new()
    uv_layer = ensure_uv_layer(bm)
    x1 = W_HALF if west_conn else W_FULL
    z1 = W_HALF if north_conn else W_FULL
    prof, tiles = flanged_profile_2d(0.0, x1, 0.0, z1, west_conn, False, north_conn, False)
    add_prism_from_2d_profile(
        bm, prof, tiles, axis="y", t_lo=2.0, t_hi=14.0, uv_layer=uv_layer,
        cap_lo=False, cap_hi=False,
    )

    # Inner-shoulder watertight caps at L-corners ONLY on [1..2] (never touching exterior 0 seam!)
    if west_conn and not north_conn:
        add_quad_mc(bm, [(0.0, 2.0, 1.0), (0.0, 2.0, 2.0), (0.0, 14.0, 2.0), (0.0, 14.0, 1.0)], "flange", uv_layer, (-1, 0, 0))
    if north_conn and not west_conn:
        add_quad_mc(bm, [(2.0, 2.0, 0.0), (1.0, 2.0, 0.0), (1.0, 14.0, 0.0), (2.0, 14.0, 0.0)], "flange", uv_layer, (0, 0, -1))

    # Recessed web stiffener plates at y = 5.8..6.2 and y = 9.8..10.2 sitting strictly inside the web
    # recesses (inset slightly inside the flange width so they NEVER z-fight with the outer flanges!)
    s_x0 = 0.0 if west_conn else FLANGE
    s_x1 = x1 - FLANGE
    s_z0 = 0.0 if north_conn else FLANGE
    s_z1 = z1 - FLANGE
    for y_band in (5.8, 9.8):
        if s_x1 > s_x0 + 1e-4:
            # North & South web pockets
            if not north_conn:
                add_box_mc(bm, s_x0, y_band, 0.0, s_x1, y_band + 0.4, RECESS + 0.04, "flange", uv_layer,
                           skip_faces={"south"} | ({"west"} if west_conn else set()))
            add_box_mc(bm, s_x0, y_band, z1 - RECESS - 0.04, s_x1, y_band + 0.4, z1, "flange", uv_layer,
                       skip_faces={"north"} | ({"west"} if west_conn else set()))
        if s_z1 > s_z0 + 1e-4:
            # West & East web pockets
            if not west_conn:
                add_box_mc(bm, 0.0, y_band, s_z0, RECESS + 0.04, y_band + 0.4, s_z1, "flange", uv_layer,
                           skip_faces={"east"} | ({"north"} if north_conn else set()))
            add_box_mc(bm, x1 - RECESS - 0.04, y_band, s_z0, x1, y_band + 0.4, s_z1, "flange", uv_layer,
                       skip_faces={"west"} | ({"north"} if north_conn else set()))

    return bm


def build_corner_node_bm(is_top: bool, north_conn: bool, west_conn: bool, vert_conn: bool) -> bmesh.types.BMesh:
    """
    NW corner splice node spanning y in [14, 16] (top) or y in [0, 2] (bottom).
    Skips all hidden internal mating faces on connected seam planes and internal chord/post joints
    so adjacent blocks merge seamlessly with zero dark cap-edge lines!
    """
    bm = bmesh.new()
    uv_layer = ensure_uv_layer(bm)
    x1 = W_HALF if west_conn else W_FULL
    z1 = W_HALF if north_conn else W_FULL

    if is_top:
        node_y0, node_y1 = (15.0, 16.0) if vert_conn else (14.0, 16.0)
        ext_range = (14.0, 15.0) if vert_conn else None
    else:
        node_y0, node_y1 = (0.0, 1.0) if vert_conn else (0.0, 2.0)
        ext_range = (1.0, 2.0) if vert_conn else None

    # Omit ONLY connected block-boundary seam faces (keep inner faces facing the flanged beam
    # web recesses closed so there is zero gap where the recessed web meets the solid corner node!)
    skip: set[str] = set()
    if north_conn:
        skip.add("north")
    if west_conn:
        skip.add("west")
    if vert_conn:
        skip.add("up" if is_top else "down")

    add_box_mc(bm, 0.0, node_y0, 0.0, x1, node_y1, z1, "flange", uv_layer, skip_faces=skip)

    # Watertight inner-shoulder caps ONLY on [1..2] where an L-corner or 3D step-back exposes it
    if west_conn and not north_conn:
        add_quad_mc(bm, [(0.0, node_y0, 1.0), (0.0, node_y0, 2.0), (0.0, node_y1, 2.0), (0.0, node_y1, 1.0)], "flange", uv_layer, (-1, 0, 0))
    if north_conn and not west_conn:
        add_quad_mc(bm, [(2.0, node_y0, 0.0), (1.0, node_y0, 0.0), (1.0, node_y1, 0.0), (2.0, node_y1, 0.0)], "flange", uv_layer, (0, 0, -1))

    # Raised galvanized hex bolts on exposed exterior faces (1 bolt per 1x1 quadrant -> seamless 4-bolt plates!)
    bolt_r = 0.22
    bolt_h = 0.14
    xs_b = [0.52] if west_conn else [0.52, 1.48]
    zs_b = [0.52] if north_conn else [0.52, 1.48]
    if is_top:
        ys_b = [15.48] if vert_conn else [14.52, 15.48]
    else:
        ys_b = [0.52] if vert_conn else [0.52, 1.48]

    if not north_conn:
        for bx in xs_b:
            for by in ys_b:
                add_hex_bolt_mc(bm, (bx, by, 0.0), (0.0, 0.0, -1.0), bolt_r, bolt_h, uv_layer)
    if not west_conn:
        for bz in zs_b:
            for by in ys_b:
                add_hex_bolt_mc(bm, (0.0, by, bz), (-1.0, 0.0, 0.0), bolt_r, bolt_h, uv_layer)
    if not vert_conn:
        y_cap = 16.0 if is_top else 0.0
        n_cap = (0.0, 1.0, 0.0) if is_top else (0.0, -1.0, 0.0)
        for bx in xs_b:
            for bz in zs_b:
                add_hex_bolt_mc(bm, (bx, y_cap, bz), n_cap, bolt_r, bolt_h, uv_layer)

    # Continue flanged H-column shaft smoothly through the 1px vertical transition zone
    if ext_range is not None:
        prof, tiles = flanged_profile_2d(0.0, x1, 0.0, z1, west_conn, False, north_conn, False)
        add_prism_from_2d_profile(
            bm, prof, tiles, axis="y", t_lo=ext_range[0], t_hi=ext_range[1], uv_layer=uv_layer,
            cap_lo=False, cap_hi=False,
        )
        if west_conn and not north_conn:
            add_quad_mc(bm, [(0.0, ext_range[0], 1.0), (0.0, ext_range[0], 2.0), (0.0, ext_range[1], 2.0), (0.0, ext_range[1], 1.0)], "flange", uv_layer, (-1, 0, 0))
        if north_conn and not west_conn:
            add_quad_mc(bm, [(2.0, ext_range[0], 0.0), (1.0, ext_range[0], 0.0), (1.0, ext_range[1], 0.0), (2.0, ext_range[1], 0.0)], "flange", uv_layer, (0, 0, -1))

    return bm


def build_chord_bm(
    is_top: bool,
    north_conn: bool,
    vert_conn: bool,
    x_lo: float,
    x_hi: float,
    with_stiffeners: bool = True,
) -> bmesh.types.BMesh:
    """
    North horizontal flanged I-beam chord spanning X in [x_lo, x_hi].
    In `axis='x'` prism coordinates: (u, v) = (z, y).
    Skips end-caps and mating seam faces so blocks join seamlessly with zero hairline cracks!
    """
    bm = bmesh.new()
    uv_layer = ensure_uv_layer(bm)
    z0, z1 = 0.0, (W_HALF if north_conn else W_FULL)
    if is_top:
        y0, y1 = (15.0 if vert_conn else 14.0), 16.0
        seam_y_lo, seam_y_hi = False, vert_conn
    else:
        y0, y1 = 0.0, (1.0 if vert_conn else 2.0)
        seam_y_lo, seam_y_hi = vert_conn, False

    prof, tiles = flanged_profile_2d(z0, z1, y0, y1, north_conn, False, seam_y_lo, seam_y_hi)
    add_prism_from_2d_profile(
        bm, prof, tiles, axis="x", t_lo=x_lo, t_hi=x_hi, uv_layer=uv_layer,
        cap_lo=False, cap_hi=False,
    )

    # Watertight inner-shoulder cap on z in [1..2] for vertical 3D step-backs (never touches z=0!)
    if vert_conn and not north_conn:
        if is_top:
            add_quad_mc(bm, [(x_lo, 16.0, 2.0), (x_hi, 16.0, 2.0), (x_hi, 16.0, 1.0), (x_lo, 16.0, 1.0)], "flange", uv_layer, (0, 1, 0))
        else:
            add_quad_mc(bm, [(x_lo, 0.0, 1.0), (x_hi, 0.0, 1.0), (x_hi, 0.0, 2.0), (x_lo, 0.0, 2.0)], "flange", uv_layer, (0, -1, 0))

    # Recessed web stiffener plates at x = 5.8..6.2 and x = 9.8..10.2 strictly inside web channels
    if with_stiffeners:
        s_y0 = y0 if seam_y_lo else y0 + FLANGE
        s_y1 = y1 if seam_y_hi else y1 - FLANGE
        s_z0 = z0 if north_conn else z0 + FLANGE
        s_z1 = z1 - FLANGE
        vert_skip = ({"up"} if seam_y_hi else set()) | ({"down"} if seam_y_lo else set())
        for x_stiff in (5.8, 9.8):
            if s_y1 > s_y0 + 1e-4:
                if not north_conn:
                    add_box_mc(bm, x_stiff, s_y0, 0.0, x_stiff + 0.4, s_y1, RECESS + 0.04, "flange", uv_layer,
                               skip_faces={"south"} | vert_skip)
                add_box_mc(bm, x_stiff, s_y0, z1 - RECESS - 0.04, x_stiff + 0.4, s_y1, z1, "flange", uv_layer,
                           skip_faces={"north"} | vert_skip)
            if s_z1 > s_z0 + 1e-4:
                if not seam_y_hi:
                    add_box_mc(bm, x_stiff, y1 - RECESS - 0.04, s_z0, x_stiff + 0.4, y1, s_z1, "flange", uv_layer,
                               skip_faces={"down"} | ({"north"} if north_conn else set()))
                if not seam_y_lo:
                    add_box_mc(bm, x_stiff, y0, s_z0, x_stiff + 0.4, y0 + RECESS + 0.04, s_z1, "flange", uv_layer,
                               skip_faces={"up"} | ({"north"} if north_conn else set()))

    return bm


def add_beveled_diagonal_strut(
    bm: bmesh.types.BMesh,
    p_start_xy: tuple[float, float],
    p_end_xy: tuple[float, float],
    z_center: float,
    width_px: float,
    depth_px: float,
    chamfer_px: float,
    uv_layer,
    clip_min: float = 1.0,
    clip_max: float = 15.0,
) -> None:
    """
    Builds a crisp beveled octagonal-section diagonal structural steel strut on the North face,
    ray-mitered cleanly against `[clip_min, clip_max]^2` so it preserves its exact full `width_px`
    and meets both 1px seam frames and 2px exterior frames flush with 100% outward CCW normals.
    """
    s = Vector((p_start_xy[0], p_start_xy[1]))
    e = Vector((p_end_xy[0], p_end_xy[1]))
    mid = (s + e) * 0.5
    d = (e - s).normalized()
    perp = Vector((-d.y, d.x))  # Perpendicular in XY plane

    hw = width_px * 0.5
    hd = depth_px * 0.5
    c = chamfer_px

    # 8-point chamfered rectangle cross-section in (perp_offset, z_offset)
    section = [
        (-hw + c, -hd),
        ( hw - c, -hd),
        ( hw,     -hd + c),
        ( hw,      hd - c),
        ( hw - c,  hd),
        (-hw + c,  hd),
        (-hw,      hd - c),
        (-hw,     -hd + c),
    ]
    sec_tiles = ["brace", "flange", "brace", "flange", "brace", "flange", "brace", "flange"]

    def ray_box_endpoints(origin_xy: Vector) -> tuple[tuple[float, float], tuple[float, float]]:
        # Intersect ray P(t) = origin_xy + t * d with [clip_min, clip_max]^2
        t_lo = -1e9
        t_hi = 1e9
        for coord, dir_c in ((origin_xy.x, d.x), (origin_xy.y, d.y)):
            if abs(dir_c) > 1e-8:
                t1 = (clip_min - coord) / dir_c
                t2 = (clip_max - coord) / dir_c
                if t1 > t2:
                    t1, t2 = t2, t1
                t_lo = max(t_lo, t1)
                t_hi = min(t_hi, t2)
        p0 = origin_xy + d * t_lo
        p1 = origin_xy + d * t_hi
        return (p0.x, p0.y), (p1.x, p1.y)

    ring_s = []
    ring_e = []
    for off_w, off_z in section:
        ps, pe = ray_box_endpoints(mid + perp * off_w)
        ring_s.append((ps[0], ps[1], z_center + off_z))
        ring_e.append((pe[0], pe[1], z_center + off_z))

    n = len(section)
    for i in range(n):
        j = (i + 1) % n
        # True outward normal of cross-section edge i->j:
        # In (w, z) space, section walks CCW so outward normal of edge (dw, dz) is (dz, -dw)!
        dw = section[j][0] - section[i][0]
        dz = section[j][1] - section[i][1]
        out_w, out_z = dz, -dw
        out_xy = perp * out_w
        exp_n = (out_xy.x, out_xy.y, out_z)
        add_quad_mc(bm, [ring_s[i], ring_s[j], ring_e[j], ring_e[i]], sec_tiles[i], uv_layer, exp_n)

    # Cap miter ends cleanly
    for ring, sign in [(ring_s, -1.0), (ring_e, 1.0)]:
        bl_pts = [mc_to_bl(*p) for p in ring]
        exp_bl = Vector((d.x * sign, 0.0, d.y * sign))
        newell = Vector((0.0, 0.0, 0.0))
        for i in range(n):
            a = bl_pts[i]
            b = bl_pts[(i + 1) % n]
            newell.x += (a.y - b.y) * (a.z + b.z)
            newell.y += (a.z - b.z) * (a.x + b.x)
            newell.z += (a.x - b.x) * (a.y + b.y)
        if newell.dot(exp_bl) < 0:
            bl_pts.reverse()
        verts = [bm.verts.new(p) for p in bl_pts]
        face = bm.faces.new(verts)
        face.normal_update()
        res = bmesh.ops.triangulate(bm, faces=[face], ngon_method="EAR_CLIP")
        for f in res["faces"]:
            f.normal_update()
            if f.normal.dot(exp_bl) < 0:
                f.normal_flip()
            assign_face_box_uv(f, uv_layer, "brace")


def build_face_open_bm() -> bmesh.types.BMesh:
    """
    Open North face (`north=false`) structural X-bracing assembly:
      - Two beveled steel diagonal struts offset slightly in Z (back-to-back, zero z-fighting!)
      - Sleek chamfered central octagonal bolted tie-plate clamping the X crossing, with 4 hex bolts on BOTH sides
      - Four compact triangular corner gusset plates with visible hex rivets in each corner pocket
    """
    bm = bmesh.new()
    uv_layer = ensure_uv_layer(bm)

    # 1. Back-to-back beveled diagonal struts (spanning [1.0, 15.0] -> flush with 1px seams & tucked into 2px frames)
    add_beveled_diagonal_strut(
        bm, (0.8, 0.8), (15.2, 15.2),
        z_center=0.72, width_px=1.34, depth_px=0.50, chamfer_px=0.14, uv_layer=uv_layer,
    )
    add_beveled_diagonal_strut(
        bm, (0.8, 15.2), (15.2, 0.8),
        z_center=1.28, width_px=1.34, depth_px=0.50, chamfer_px=0.14, uv_layer=uv_layer,
    )

    # 2. Sleek chamfered central octagonal splice gusset plate at (8, 8) clamping both struts together
    cx, cy = 8.0, 8.0
    r_oct = 1.48
    c_oct = 0.56
    r_inner = r_oct - 0.14
    c_inner = c_oct - 0.05

    def make_oct(r: float, c: float) -> list[tuple[float, float]]:
        return [
            (cx - r + c, cy - r),
            (cx + r - c, cy - r),
            (cx + r,     cy - r + c),
            (cx + r,     cy + r - c),
            (cx + r - c, cy + r),
            (cx - r + c, cy + r),
            (cx - r,     cy + r - c),
            (cx - r,     cy - r + c),
        ]

    oct_outer = make_oct(r_oct, c_oct)
    oct_bevel = make_oct(r_inner, c_inner)

    # Main plate body (z in [0.54, 1.46]) + 45-degree beveled front & back face collars ([0.44, 0.54] & [1.46, 1.56])
    add_prism_from_2d_profile(
        bm, oct_outer, ["flange"] * 8,
        axis="z", t_lo=0.54, t_hi=1.46, uv_layer=uv_layer,
        cap_lo=False, cap_hi=False,
    )
    for is_back, z_rim, z_cap, n_z in [(False, 0.54, 0.44, -1.0), (True, 1.46, 1.56, 1.0)]:
        for i in range(8):
            j = (i + 1) % 8
            p0 = (oct_outer[i][0], oct_outer[i][1], z_rim)
            p1 = (oct_outer[j][0], oct_outer[j][1], z_rim)
            p2 = (oct_bevel[j][0], oct_bevel[j][1], z_cap)
            p3 = (oct_bevel[i][0], oct_bevel[i][1], z_cap)
            mid_x = 0.5 * (oct_outer[i][0] + oct_outer[j][0]) - cx
            mid_y = 0.5 * (oct_outer[i][1] + oct_outer[j][1]) - cy
            add_quad_mc(bm, [p0, p1, p2, p3], "flange", uv_layer, (mid_x, mid_y, n_z))
        # Flat octagonal cap face (triangulated cleanly)
        bl_pts = [mc_to_bl(px, py, z_cap) for (px, py) in oct_bevel]
        exp_bl = Vector((0.0, -n_z, 0.0))
        newell = Vector((0.0, 0.0, 0.0))
        for i in range(8):
            a, b = bl_pts[i], bl_pts[(i + 1) % 8]
            newell.x += (a.y - b.y) * (a.z + b.z)
            newell.y += (a.z - b.z) * (a.x + b.x)
            newell.z += (a.x - b.x) * (a.y + b.y)
        if newell.dot(exp_bl) < 0:
            bl_pts.reverse()
        face = bm.faces.new([bm.verts.new(p) for p in bl_pts])
        res = bmesh.ops.triangulate(bm, faces=[face], ngon_method="EAR_CLIP")
        for f in res["faces"]:
            f.normal_update()
            if f.normal.dot(exp_bl) < 0:
                f.normal_flip()
            assign_face_box_uv(f, uv_layer, "brace")

    # 4 raised galvanized hex bolts on BOTH outer (North) and inner (South) faces of center tie-plate
    bolt_off = 0.64
    for dx in (-bolt_off, bolt_off):
        for dy in (-bolt_off, bolt_off):
            add_hex_bolt_mc(bm, (cx + dx, cy + dy, 0.44), (0.0, 0.0, -1.0), 0.22, 0.16, uv_layer)
            add_hex_bolt_mc(bm, (cx + dx, cy + dy, 1.56), (0.0, 0.0,  1.0), 0.22, 0.16, uv_layer)

    # 3. Four compact triangular corner gusset plates with rivets visible inside the [2, 14] frame opening
    gusset_reach = 3.45
    corners = [
        (1.0,  1.0,  1.0,  1.0),
        (15.0, 1.0, -1.0,  1.0),
        (15.0, 15.0, -1.0, -1.0),
        (1.0,  15.0,  1.0, -1.0),
    ]
    for gx, gy, sx, sy in corners:
        tri = [
            (gx, gy),
            (gx + sx * (gusset_reach - 1.0), gy),
            (gx + sx * (gusset_reach - 1.0), gy + sy * 0.40),
            (gx + sx * 0.40, gy + sy * (gusset_reach - 1.0)),
            (gx, gy + sy * (gusset_reach - 1.0)),
        ]
        add_prism_from_2d_profile(
            bm, tri, ["flange"] * len(tri),
            axis="z", t_lo=0.78, t_hi=1.22, uv_layer=uv_layer,
            cap_lo=True, cap_hi=True, cap_tile="web",
        )
        # Seat corner rivet squarely on the gusset plate face, cleanly inside the [2, 14] frame window
        rx = gx + sx * 1.26
        ry = gy + sy * 1.26
        add_hex_bolt_mc(bm, (rx, ry, 0.78), (0.0, 0.0, -1.0), 0.20, 0.20, uv_layer)
        add_hex_bolt_mc(bm, (rx, ry, 1.22), (0.0, 0.0,  1.0), 0.20, 0.20, uv_layer)

    return bm


# ---------------------------------------------------------------------------
# 4. Object Creation, Rotation & OBJ Export
# ---------------------------------------------------------------------------
def bmesh_to_object(
    bm: bmesh.types.BMesh,
    name: str,
    mat: bpy.types.Material,
    collection: bpy.types.Collection,
) -> bpy.types.Object:
    # Do NOT call bmesh.ops.recalc_face_normals here: individual quads and open hex bolts use
    # explicit outward CCW winding enforced by add_quad_mc / add_prism_from_2d_profile.
    bm.normal_update()
    mesh = bpy.data.meshes.new(name)
    bm.to_mesh(mesh)
    bm.free()

    # Keep crisp industrial flat shading per face (bevels provide smooth specular catch!)
    for poly in mesh.polygons:
        poly.use_smooth = False

    mesh.materials.append(mat)
    mesh.update()

    obj = bpy.data.objects.new(name, mesh)
    collection.objects.link(obj)
    return obj


def export_obj_for_minecraft(obj: bpy.types.Object, out_path: Path, material_slot: str = "steel") -> tuple[int, int]:
    """
    Writes a clean Wavefront .obj in Minecraft [0, 1]^3 block space directly from the Blender mesh.
    Returns (num_vertices, num_faces).
    """
    mesh = obj.data
    uv_layer = mesh.uv_layers.active
    assert uv_layer is not None, f"Object {obj.name} has no active UV layer"

    verts_mc: list[tuple[float, float, float]] = []
    uvs: list[tuple[float, float]] = []
    norms_mc: list[tuple[float, float, float]] = []
    faces: list[list[tuple[int, int, int]]] = []

    v_map: dict[tuple[float, float, float], int] = {}
    uv_map: dict[tuple[float, float], int] = {}
    n_map: dict[tuple[float, float, float], int] = {}

    def get_v(co: Vector) -> int:
        p = bl_to_mc_unit(co)
        key = (round(p[0], 6), round(p[1], 6), round(p[2], 6))
        idx = v_map.get(key)
        if idx is None:
            verts_mc.append(key)
            idx = len(verts_mc)
            v_map[key] = idx
        return idx

    def get_uv(uv: Vector) -> int:
        key = (round(float(uv.x), 6), round(float(uv.y), 6))
        idx = uv_map.get(key)
        if idx is None:
            uvs.append(key)
            idx = len(uvs)
            uv_map[key] = idx
        return idx

    def get_n(n: Vector) -> int:
        nm = bl_norm_to_mc(n.normalized() if n.length > 1e-6 else Vector((0, 0, 1)))
        key = (round(nm[0], 6), round(nm[1], 6), round(nm[2], 6))
        idx = n_map.get(key)
        if idx is None:
            norms_mc.append(key)
            idx = len(norms_mc)
            n_map[key] = idx
        return idx

    for poly in mesh.polygons:
        if poly.area < 1e-10:
            continue
        ni = get_n(poly.normal)
        face_refs: list[tuple[int, int, int]] = []
        for loop_idx in poly.loop_indices:
            loop = mesh.loops[loop_idx]
            vi = get_v(mesh.vertices[loop.vertex_index].co)
            ti = get_uv(uv_layer.data[loop_idx].uv)
            face_refs.append((vi, ti, ni))
        faces.append(face_refs)

    out_path.parent.mkdir(parents=True, exist_ok=True)
    with out_path.open("w", encoding="utf-8") as fp:
        fp.write(f"# Generated by build_steel_truss.py ({obj.name})\n")
        fp.write(f"o {obj.name}\n")
        for x, y, z in verts_mc:
            fp.write(f"v {x:.6f} {y:.6f} {z:.6f}\n")
        for u, v in uvs:
            fp.write(f"vt {u:.6f} {v:.6f}\n")
        for nx, ny, nz in norms_mc:
            fp.write(f"vn {nx:.6f} {ny:.6f} {nz:.6f}\n")
        fp.write(f"usemtl {material_slot}\n")
        for f in faces:
            tokens = " ".join(f"{vi}/{ti}/{ni}" for (vi, ti, ni) in f)
            fp.write(f"f {tokens}\n")

    return len(verts_mc), len(faces)


def write_companion_model_json(model_name: str) -> None:
    data = {
        "parent": "minecraft:block/block",
        "textures": {
            "particle": TEX_REF,
            "steel": TEX_REF,
        },
        "elements": [],
    }
    out = MODELS_BLOCK_DIR / f"{model_name}.json"
    out.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


# ---------------------------------------------------------------------------
# 5. Multipart Blockstate Writer & Blender Multi-Block Assembly Builder
# ---------------------------------------------------------------------------
def build_multipart_rules() -> list[dict]:
    """
    Generates the exact 6-way connected multipart rules for `blockstates/steel_truss.json`.
    Y-rotations follow Minecraft convention:
      y=0:   North (-Z), West (-X)
      y=90:  East  (+X), North (-Z)
      y=180: South (+Z), East  (+X)
      y=270: West  (-X), South (+Z)
    """
    # For each Y rotation: (front_dir, left_dir, right_dir)
    # Check rotation around Y by +90 deg clockwise viewed from +Y:
    #   North (-Z) -> East (+X)
    #   West  (-X) -> North (-Z)
    #   East  (+X) -> South (+Z)
    rotations = [
        (0,   "north", "west",  "east"),
        (90,  "east",  "north", "south"),
        (180, "south", "east",  "west"),
        (270, "west",  "south", "north"),
    ]

    def bstr(val: bool) -> str:
        return "true" if val else "false"

    def code(val: bool) -> str:
        return "t" if val else "f"

    def apply_entry(model: str, y_rot: int) -> dict:
        entry = {"model": MODEL_PREFIX + model}
        if y_rot != 0:
            entry["y"] = y_rot
        return entry

    rules: list[dict] = []

    for y_rot, front, left, right in rotations:
        # 1. Open face X-bracing + gussets + bolts
        rules.append({
            "when": {front: "false"},
            "apply": apply_entry("steel_truss_face_open", y_rot),
        })

        # 2. Corner vertical post mid-shaft (front, left)
        for fn in (False, True):
            for ln in (False, True):
                rules.append({
                    "when": {front: bstr(fn), left: bstr(ln)},
                    "apply": apply_entry(f"steel_truss_post_{code(fn)}{code(ln)}", y_rot),
                })

        # 3. Corner splice nodes (top & bottom)
        for fn in (False, True):
            for ln in (False, True):
                for un in (False, True):
                    rules.append({
                        "when": {front: bstr(fn), left: bstr(ln), "up": bstr(un)},
                        "apply": apply_entry(f"steel_truss_node_top_{code(fn)}{code(ln)}{code(un)}", y_rot),
                    })
                for dn in (False, True):
                    rules.append({
                        "when": {front: bstr(fn), left: bstr(ln), "down": bstr(dn)},
                        "apply": apply_entry(f"steel_truss_node_bot_{code(fn)}{code(ln)}{code(dn)}", y_rot),
                    })

        # 4. Horizontal chord mid-spans (top & bottom)
        for fn in (False, True):
            for un in (False, True):
                rules.append({
                    "when": {front: bstr(fn), "up": bstr(un)},
                    "apply": apply_entry(f"steel_truss_chord_top_{code(fn)}{code(un)}", y_rot),
                })
            for dn in (False, True):
                rules.append({
                    "when": {front: bstr(fn), "down": bstr(dn)},
                    "apply": apply_entry(f"steel_truss_chord_bot_{code(fn)}{code(dn)}", y_rot),
                })

        # 5. Horizontal chord 1px seam bridges (left when left=true, right when right=true)
        for fn in (False, True):
            for un in (False, True):
                rules.append({
                    "when": {front: bstr(fn), left: "true", "up": bstr(un)},
                    "apply": apply_entry(f"steel_truss_bridge_l_top_{code(fn)}{code(un)}", y_rot),
                })
                rules.append({
                    "when": {front: bstr(fn), right: "true", "up": bstr(un)},
                    "apply": apply_entry(f"steel_truss_bridge_r_top_{code(fn)}{code(un)}", y_rot),
                })
            for dn in (False, True):
                rules.append({
                    "when": {front: bstr(fn), left: "true", "down": bstr(dn)},
                    "apply": apply_entry(f"steel_truss_bridge_l_bot_{code(fn)}{code(dn)}", y_rot),
                })
                rules.append({
                    "when": {front: bstr(fn), right: "true", "down": bstr(dn)},
                    "apply": apply_entry(f"steel_truss_bridge_r_bot_{code(fn)}{code(dn)}", y_rot),
                })

    return rules


def assemble_truss_blocks_in_blender(
    part_objects: dict[str, bpy.types.Object],
    rules: list[dict],
    block_coords: set[tuple[int, int, int]],
    collection: bpy.types.Collection,
    offset_bl: Vector,
    prefix: str,
) -> list[bpy.types.Object]:
    """
    Instantiates a multi-block truss structure in Blender using the EXACT same
    multipart rules as Minecraft's `blockstates/steel_truss.json`, so what we render
    in Blender is a 1:1 ground-truth verification of how Minecraft will assemble it!
    """
    created: list[bpy.types.Object] = []
    # MC direction offsets (dx, dy, dz) -> Blender offset (dx, -dz, dy)
    mc_dirs = {
        "north": (0, 0, -1),
        "south": (0, 0,  1),
        "east":  (1, 0,  0),
        "west":  (-1, 0, 0),
        "up":    (0, 1,  0),
        "down":  (0, -1, 0),
    }

    for bx, by, bz in sorted(block_coords):
        state = {
            name: ("true" if (bx + dx, by + dy, bz + dz) in block_coords else "false")
            for name, (dx, dy, dz) in mc_dirs.items()
        }
        loc_bl = offset_bl + Vector((float(bx), float(-bz), float(by)))

        for idx, rule in enumerate(rules):
            cond = rule.get("when", {})
            if all(state[k] == v for k, v in cond.items()):
                app = rule["apply"]
                model_name = app["model"].removeprefix(MODEL_PREFIX)
                y_rot = app.get("y", 0)
                src_obj = part_objects[model_name]

                inst = bpy.data.objects.new(f"{prefix}_{bx}_{by}_{bz}_{idx}_{model_name}", src_obj.data)
                inst.location = loc_bl
                # Minecraft clockwise Y-rotation by y_rot deg = Blender Z-rotation by -y_rot deg!
                inst.rotation_euler = (0.0, 0.0, -math.radians(y_rot))
                collection.objects.link(inst)
                created.append(inst)

    return created


def build_standalone_item_object(
    part_objects: dict[str, bpy.types.Object],
    rules: list[dict],
    mat: bpy.types.Material,
    collection: bpy.types.Collection,
) -> bpy.types.Object:
    """Combines all parts of an isolated 1x1x1 truss block into a single mesh for `models/block/steel_truss.obj`."""
    state = {d: "false" for d in ("north", "south", "east", "west", "up", "down")}
    bm = bmesh.new()

    for rule in rules:
        cond = rule.get("when", {})
        if all(state[k] == v for k, v in cond.items()):
            app = rule["apply"]
            model_name = app["model"].removeprefix(MODEL_PREFIX)
            y_rot = app.get("y", 0)
            src_mesh = part_objects[model_name].data

            tmp = bmesh.new()
            tmp.from_mesh(src_mesh)
            if y_rot != 0:
                rot_mat = Matrix.Rotation(-math.radians(y_rot), 4, "Z")
                bmesh.ops.transform(tmp, matrix=rot_mat, verts=tmp.verts)
            # Merge into combined bmesh via temporary mesh
            tmp_mesh = bpy.data.meshes.new("_tmp_merge")
            tmp.to_mesh(tmp_mesh)
            tmp.free()
            bm.from_mesh(tmp_mesh)
            bpy.data.meshes.remove(tmp_mesh)

    obj = bmesh_to_object(bm, "steel_truss", mat, collection)
    return obj


# ---------------------------------------------------------------------------
# 6. Studio Preview Rendering (EEVEE)
# ---------------------------------------------------------------------------
def setup_studio_scene() -> tuple[bpy.types.Object, bpy.types.Object]:
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_EEVEE"
    scene.render.resolution_x = 1200
    scene.render.resolution_y = 900
    scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = "PNG"
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Medium High Contrast"

    # Clean bright-neutral studio sky world so metallic steel bevels read crisply
    world = bpy.data.worlds.new("StudioWorld")
    scene.world = world
    nt = world.node_tree
    bg = nt.nodes.get("Background")
    bg.inputs["Color"].default_value = (0.34, 0.39, 0.44, 1.0)
    bg.inputs["Strength"].default_value = 1.25

    studio_col = bpy.data.collections.new("Studio")
    scene.collection.children.link(studio_col)

    # Subtle industrial matte floor plane
    bpy.ops.mesh.primitive_plane_add(size=40.0, location=(0.0, 0.0, -0.002))
    floor = bpy.context.active_object
    floor.name = "StudioFloor"
    for c in list(floor.users_collection):
        c.objects.unlink(floor)
    studio_col.objects.link(floor)
    fmat = bpy.data.materials.new("StudioFloorMat")
    fbsdf = fmat.node_tree.nodes.get("Principled BSDF")
    fbsdf.inputs["Base Color"].default_value = (0.19, 0.21, 0.24, 1.0)
    fbsdf.inputs["Roughness"].default_value = 0.80
    floor.data.materials.append(fmat)

    # 3-point industrial studio lighting
    def add_area_light(name: str, loc: tuple[float, float, float], target: tuple[float, float, float], energy: float, size: float, color: tuple[float, float, float]):
        ldata = bpy.data.lights.new(name, type="AREA")
        ldata.energy = energy
        ldata.size = size
        ldata.color = color
        lobj = bpy.data.objects.new(name, ldata)
        lobj.location = Vector(loc)
        direction = Vector(target) - Vector(loc)
        lobj.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
        studio_col.objects.link(lobj)

    add_area_light("KeyLight",  ( 4.5, -5.5, 6.0), (0.0, 0.0, 1.0), 750.0, 4.0, (1.00, 0.97, 0.92))
    add_area_light("FillLight", (-5.5, -3.5, 3.5), (0.0, 0.0, 1.0), 340.0, 5.0, (0.80, 0.89, 1.00))
    add_area_light("RimLight",  ( 1.5,  6.5, 4.5), (0.0, 0.0, 1.0), 480.0, 4.0, (0.90, 0.95, 1.00))

    # Camera + Track-To target
    target_empty = bpy.data.objects.new("CamTarget", None)
    studio_col.objects.link(target_empty)

    cam_data = bpy.data.cameras.new("PreviewCamera")
    cam_data.lens = 50.0
    cam_obj = bpy.data.objects.new("PreviewCamera", cam_data)
    studio_col.objects.link(cam_obj)
    track = cam_obj.constraints.new(type="TRACK_TO")
    track.target = target_empty
    track.track_axis = "TRACK_NEGATIVE_Z"
    track.up_axis = "UP_Y"
    scene.camera = cam_obj

    return cam_obj, target_empty


def render_view(cam_obj: bpy.types.Object, target_obj: bpy.types.Object, loc: tuple[float, float, float], tgt: tuple[float, float, float], lens: float, out_path: Path) -> None:
    cam_obj.location = Vector(loc)
    target_obj.location = Vector(tgt)
    cam_obj.data.lens = lens
    out_path.parent.mkdir(parents=True, exist_ok=True)
    bpy.context.scene.render.filepath = str(out_path)
    bpy.ops.render.render(write_still=True)


# ---------------------------------------------------------------------------
# Main Pipeline
# ---------------------------------------------------------------------------
def main() -> None:
    # Start from an empty scene
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene

    # 1. Generate & save baked 128x128 industrial steel trim-sheet texture
    bl_img = generate_steel_trim_texture(TEX_OUT)
    steel_mat = create_steel_material(bl_img)

    # 2. Organize clean collections in .blend
    parts_col = bpy.data.collections.new("ModularParts")
    preview_col = bpy.data.collections.new("Preview_Assemblies")
    scene.collection.children.link(parts_col)
    scene.collection.children.link(preview_col)

    part_objects: dict[str, bpy.types.Object] = {}

    def register_part(name: str, bm: bmesh.types.BMesh) -> bpy.types.Object:
        obj = bmesh_to_object(bm, name, steel_mat, parts_col)
        part_objects[name] = obj
        return obj

    def c(b: bool) -> str:
        return "t" if b else "f"

    # Build all modular parts
    register_part("steel_truss_face_open", build_face_open_bm())

    for fn in (False, True):
        for ln in (False, True):
            register_part(f"steel_truss_post_{c(fn)}{c(ln)}", build_post_shaft_bm(fn, ln))
            for un in (False, True):
                register_part(
                    f"steel_truss_node_top_{c(fn)}{c(ln)}{c(un)}",
                    build_corner_node_bm(True, fn, ln, un),
                )
            for dn in (False, True):
                register_part(
                    f"steel_truss_node_bot_{c(fn)}{c(ln)}{c(dn)}",
                    build_corner_node_bm(False, fn, ln, dn),
                )

    for fn in (False, True):
        for un in (False, True):
            register_part(
                f"steel_truss_chord_top_{c(fn)}{c(un)}",
                build_chord_bm(True, fn, un, 2.0, 14.0, with_stiffeners=True),
            )
            register_part(
                f"steel_truss_bridge_l_top_{c(fn)}{c(un)}",
                build_chord_bm(True, fn, un, 1.0, 2.0, with_stiffeners=False),
            )
            register_part(
                f"steel_truss_bridge_r_top_{c(fn)}{c(un)}",
                build_chord_bm(True, fn, un, 14.0, 15.0, with_stiffeners=False),
            )
        for dn in (False, True):
            register_part(
                f"steel_truss_chord_bot_{c(fn)}{c(dn)}",
                build_chord_bm(False, fn, dn, 2.0, 14.0, with_stiffeners=True),
            )
            register_part(
                f"steel_truss_bridge_l_bot_{c(fn)}{c(dn)}",
                build_chord_bm(False, fn, dn, 1.0, 2.0, with_stiffeners=False),
            )
            register_part(
                f"steel_truss_bridge_r_bot_{c(fn)}{c(dn)}",
                build_chord_bm(False, fn, dn, 14.0, 15.0, with_stiffeners=False),
            )

    # Build multipart blockstate rules + standalone combined item/block model
    rules = build_multipart_rules()
    item_obj = build_standalone_item_object(part_objects, rules, steel_mat, parts_col)
    part_objects["steel_truss"] = item_obj

    # 3. Clean up obsolete old cuboid steel_truss_*.json files (NEVER touch steel_truss_column*!)
    valid_model_names = set(part_objects.keys())
    for existing in MODELS_BLOCK_DIR.glob("steel_truss*.json"):
        stem = existing.stem
        if stem.startswith("steel_truss_column"):
            continue
        if stem not in valid_model_names:
            existing.unlink()
    for existing in MODELS_BLOCK_DIR.glob("steel_truss*.obj"):
        stem = existing.stem
        if stem.startswith("steel_truss_column"):
            continue
        if stem not in valid_model_names:
            existing.unlink()

    # 4. Export all .obj meshes and thin companion .json models
    total_faces = 0
    for name, obj in sorted(part_objects.items()):
        v_cnt, f_cnt = export_obj_for_minecraft(obj, MODELS_BLOCK_DIR / f"{name}.obj", "steel")
        write_companion_model_json(name)
        total_faces += f_cnt

    # 5. Write blockstates/steel_truss.json
    blockstate_path = BLOCKSTATES_DIR / "steel_truss.json"
    blockstate_path.write_text(json.dumps({"multipart": rules}, indent=2) + "\n", encoding="utf-8")

    item_faces = len(item_obj.data.polygons)
    print(f"Exported {len(part_objects)} Blender OBJ models ({total_faces} total polygons across parts; standalone block = {item_faces} polygons).")

    # Hide raw modular parts from render & viewport so Preview_Assemblies is crisp when opening .blend
    parts_col.hide_render = True
    parts_col.hide_viewport = True

    # 6. Build two live multi-block preview assemblies using the EXACT Minecraft blockstate rules:
    #    (A) Standalone 1x1x1 block at (-3.2, 0, 0)
    assemble_truss_blocks_in_blender(
        part_objects, rules, {(0, 0, 0)}, preview_col, Vector((-3.2, 0.0, 0.0)), "Standalone"
    )

    #    (B) Multi-block joined Substation Gantry at (0, 0, 0):
    #        - 2x2x2 structural tower base (tests 4-way interior columns, vertical seams, horizontal seams!)
    #        - 3rd-story 1x1 tower cap on corner
    #        - 3-block horizontal bridge span extending East (+X) at y=1 (tests T-junction + cantilever!)
    #        - 2-block horizontal L-wing extending South (+Z) at y=0 (tests L-corner!)
    gantry_blocks = {
        # 2x2x2 base core
        (0, 0, 0), (1, 0, 0), (0, 0, 1), (1, 0, 1),
        (0, 1, 0), (1, 1, 0), (0, 1, 1), (1, 1, 1),
        # Tall vertical tower extension on NW corner
        (0, 2, 0),
        # Horizontal gantry bridge extending East (+X) from top tier
        (2, 1, 0), (3, 1, 0), (3, 0, 0),
    }
    assemble_truss_blocks_in_blender(
        part_objects, rules, gantry_blocks, preview_col, Vector((0.0, 0.0, 0.0)), "Gantry"
    )

    # 7. Setup studio lighting & camera, save editable .blend, and render preview PNGs
    cam_obj, target_empty = setup_studio_scene()

    # Save .blend BEFORE rendering (pointing at the joined gantry by default)
    cam_obj.location = Vector((5.6, -5.8, 3.8))
    target_empty.location = Vector((1.2, -0.3, 1.0))
    cam_obj.data.lens = 45.0
    bpy.ops.wm.save_as_mainfile(filepath=str(BLEND_OUT))
    print(f"Saved editable Blender file: {BLEND_OUT}")

    # Render 1: Standalone hero close-up
    render_view(
        cam_obj, target_empty,
        loc=(-1.55, -2.05, 1.38),
        tgt=(-3.20, 0.0, 0.50),
        lens=55.0,
        out_path=RENDERS_DIR / "01_standalone_hero.png",
    )

    # Render 2: Multi-block joined gantry overview
    render_view(
        cam_obj, target_empty,
        loc=(5.6, -5.8, 3.8),
        tgt=(1.2, -0.3, 1.0),
        lens=45.0,
        out_path=RENDERS_DIR / "02_joined_gantry.png",
    )

    # Render 3: Tight macro close-up on a multi-way seam (vertical + horizontal + 2x2 junction!)
    render_view(
        cam_obj, target_empty,
        loc=(2.35, -3.10, 1.45),
        tgt=(0.55, -0.50, 1.00),
        lens=72.0,
        out_path=RENDERS_DIR / "03_seam_closeup.png",
    )

    print("All preview renders completed successfully.")


if __name__ == "__main__":
    main()
