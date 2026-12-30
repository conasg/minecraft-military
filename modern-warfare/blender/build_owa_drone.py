"""
Procedural Blender 5.2+ builder & Minecraft exporter for the Modern Warfare
One-Way Attack Drone, with a delta wing and a pusher propeller (`modern_warfare:owa_drone`).

Run headlessly from the repository root:
    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_owa_drone.py

Design Goals
------------
- Scale: 80% of real-world attack drone (3.50m x 2.50m x 0.65m * 0.80 -> 2.80 x 2.00 x 0.54 blocks),
  controlled by a single top-level `SCALE` constant.
- Style: Midpoint between Minecraft and realistic — crisp low-poly flat-shaded facets
  (8-sided fuselage, clean faceted airfoil delta wing, swept wingtip endplates, exposed
  4-cylinder boxer pusher engine) paired with a crisp 128x128 nearest-neighbor pixel-art
  classic matte light-gray drone composite texture.
- Exports:
    1. Editable Blender source:
         modern-warfare/blender/owa_drone.blend
    2. Crisp 128x128 pixel-art entity texture:
         modern-warfare/fabric/src/main/resources/assets/modern_warfare/textures/entity/owa_drone.png
    3. Separate airframe & spinning pusher-propeller OBJ meshes (centered for OwaDroneRenderer):
         modern-warfare/fabric/src/main/resources/assets/modern_warfare/models/entity/owa_drone_body.obj
         modern-warfare/fabric/src/main/resources/assets/modern_warfare/models/entity/owa_drone_prop.obj
    4. Backface-culled studio preview renders (including a 1.8m Steve scale comparison):
         modern-warfare/blender/renders/*.png
"""

from __future__ import annotations

import math
from pathlib import Path
from typing import Sequence

import bmesh
import bpy
import numpy as np
from mathutils import Vector

# ---------------------------------------------------------------------------
# Paths & Scale
# ---------------------------------------------------------------------------
SCRIPT_PATH = Path(__file__).resolve()
BLENDER_DIR = SCRIPT_PATH.parent
REPO_ROOT = BLENDER_DIR.parent.parent
RES_ROOT = (
    REPO_ROOT
    / "modern-warfare"
    / "fabric"
    / "src"
    / "main"
    / "resources"
    / "assets"
    / "modern_warfare"
)
MODELS_ENTITY_DIR = RES_ROOT / "models" / "entity"
TEXTURES_ENTITY_DIR = RES_ROOT / "textures" / "entity"
RENDERS_DIR = BLENDER_DIR / "renders"

BLEND_OUT = BLENDER_DIR / "owa_drone.blend"
TEX_OUT = TEXTURES_ENTITY_DIR / "owa_drone.png"
BODY_OBJ_OUT = MODELS_ENTITY_DIR / "owa_drone_body.obj"
PROP_OBJ_OUT = MODELS_ENTITY_DIR / "owa_drone_prop.obj"

# 80% of real-world attack drone (3.50m long x 2.50m span -> 2.80 x 2.00 blocks)
SCALE = 0.80

# Exact propeller spinner hub Z coordinate in Minecraft entity space (+Z = aft).
# Keep synchronized with OwaDroneRenderer.PROP_HUB_Z!
PROP_HUB_Z_1TO1 = 1.56
PROP_HUB_Z = PROP_HUB_Z_1TO1 * SCALE  # 1.248 blocks

# ---------------------------------------------------------------------------
# Coordinate Mapping:
#   We author directly in 1:1 real-world meters in Minecraft entity orientation:
#     X: +X right (starboard), -X left (port)
#     Y: +Y up (dorsal),       -Y down (ventral)
#     Z: -Z forward (nose),    +Z aft (tail / propeller)
#   Then scale by SCALE and map into Blender Z-up space (det = +1, preserves CCW):
#     bl = (x * SCALE, -z * SCALE, y * SCALE)
#   And export back to Minecraft entity space:
#     mc = (bl.x, bl.z, -bl.y)
# ---------------------------------------------------------------------------
def mc_to_bl(x: float, y: float, z: float) -> Vector:
    return Vector((x * SCALE, -z * SCALE, y * SCALE))


def bl_to_mc(v: Vector) -> tuple[float, float, float]:
    return (v.x, v.z, -v.y)


def bl_norm_to_mc(n: Vector) -> tuple[float, float, float]:
    return (n.x, n.z, -n.y)


# ---------------------------------------------------------------------------
# 1. Crisp 128x128 Pixel-Art attack drone Classic Composite Texture Atlas
#    Layout (8 clean 32x64 / 32x32 regions on a 128x128 pixel grid):
#      Top half    (y = 64..127 in Blender bottom-up image coords):
#        x=  0..63,  y=64..127: `wing_top`   — matte light-gray composite panels, seams, rivets, dark stencil
#        x= 64..127, y=64..127: `fuselage`   — light-gray spine panels, subtle inspection hatches & rivets
#      Bottom half (y = 0..63):
#        x=  0..31,  y= 0..63:  `nose_dark`  — matte charcoal nosecone / leading-edge anti-abrasion strip
#        x= 32..63,  y= 0..63:  `collar_red` — light-gray fuselage collar with crisp red/black warhead stripe
#        x= 64..95,  y= 0..63:  `engine`     — dark gunmetal crankcase + horizontal aluminum cooling fins
#        x= 96..127, y=32..63:  `fin`        — wingtip stabilizer composite with crisp stencil stripe
#        x= 96..127, y= 0..31:  `prop`       — dark composite/wood prop blade with bright yellow safety tip
# ---------------------------------------------------------------------------
PAD = 2.0 / 128.0
UV_REGIONS = {
    "wing":       ( 0.0 / 128 + PAD,  64.0 / 128 - PAD,  64.0 / 128 + PAD, 128.0 / 128 - PAD),
    "fuselage":   (64.0 / 128 + PAD, 128.0 / 128 - PAD,  64.0 / 128 + PAD, 128.0 / 128 - PAD),
    "nose_dark":  ( 0.0 / 128 + PAD,  32.0 / 128 - PAD,   0.0 / 128 + PAD,  64.0 / 128 - PAD),
    "collar_red": (32.0 / 128 + PAD,  64.0 / 128 - PAD,   0.0 / 128 + PAD,  64.0 / 128 - PAD),
    "engine":     (64.0 / 128 + PAD,  96.0 / 128 - PAD,   0.0 / 128 + PAD,  64.0 / 128 - PAD),
    "fin":        (96.0 / 128 + PAD, 128.0 / 128 - PAD,  32.0 / 128 + PAD,  64.0 / 128 - PAD),
    "prop":       (96.0 / 128 + PAD, 128.0 / 128 - PAD,   0.0 / 128 + PAD,  32.0 / 128 - PAD),
}


def generate_drone_pixel_texture(out_path: Path) -> bpy.types.Image:
    """
    Generates a crisp 128x128 Minecraft-style pixel-art composite texture in classic
    attack drone matte light-gray / off-white livery with dark leading-edge trim, red
    warhead stencil band, finned aluminum/gunmetal engine, and yellow-tipped prop.
    """
    size = 128
    rng = np.random.default_rng(136080)
    img = np.zeros((size, size, 4), dtype=np.float32)
    img[:, :, 3] = 1.0

    def c(r: int, g: int, b: int) -> np.ndarray:
        return np.array([r / 255.0, g / 255.0, b / 255.0], dtype=np.float32)

    # Classic attack drone palette (harmonized with Minecraft daylight lighting)
    GRAY_BASE  = c(194, 198, 194)  # Matte off-white / light composite gray
    GRAY_LIGHT = c(208, 211, 207)
    GRAY_MID   = c(178, 183, 180)
    GRAY_SEAM  = c(126, 132, 130)  # Panel seam line
    GRAY_RIVET = c(106, 112, 112)
    CHARCOAL   = c(58,  62,  66)   # Nosecone & leading-edge strip
    CHAR_HI    = c(76,  81,  86)
    CHAR_DARK  = c(42,  45,  49)
    RED_BAND   = c(178, 52,  44)   # Subtle warhead warning stripe
    RED_DARK   = c(142, 38,  32)
    ENG_DARK   = c(48,  52,  58)
    ENG_FIN    = c(114, 120, 126)
    ENG_SHADOW = c(32,  35,  40)
    PROP_BODY  = c(44,  46,  48)
    PROP_GRAIN = c(62,  56,  50)   # Subtle laminated wood/composite grain
    PROP_TIP   = c(226, 186, 42)   # High-vis yellow prop tip

    def fill_dithered(x0: int, y0: int, w: int, h: int, base: np.ndarray, lo: np.ndarray, hi: np.ndarray, step: int = 2) -> None:
        # Quantized 2x2 pixel-art grain so it reads cleanly like Minecraft pixel density
        gw, gh = max(1, w // step), max(1, h // step)
        choice = rng.integers(0, 10, size=(gh, gw))
        block = np.broadcast_to(base, (gh, gw, 3)).copy()
        block[choice == 0] = lo
        block[choice == 1] = lo
        block[choice == 9] = hi
        up = np.repeat(np.repeat(block, step, axis=0), step, axis=1)[:h, :w]
        img[y0 : y0 + h, x0 : x0 + w, :3] = up

    # 1. Wing composite (`wing`: x=0..63, y=64..127) — crisp panel lines, inspection hatch, elevon seam
    fill_dithered(0, 64, 64, 64, GRAY_BASE, GRAY_MID, GRAY_LIGHT, step=2)
    # Chordwise & spanwise panel seams (1px wide)
    for sx in (16, 32, 48):
        img[64:128, sx, :3] = GRAY_SEAM
    for sy in (80, 98, 114):
        img[sy, 0:64, :3] = GRAY_SEAM
    # Small darker inspection access hatch + 4 corner rivets
    img[84:94, 20:30, :3] = GRAY_MID
    img[84, 20:30, :3] = GRAY_SEAM
    img[93, 20:30, :3] = GRAY_SEAM
    img[84:94, 20, :3] = GRAY_SEAM
    img[84:94, 29, :3] = GRAY_SEAM
    for rx in (21, 28):
        for ry in (85, 92):
            img[ry, rx, :3] = GRAY_RIVET
    # Subtle dark stencil bars ("NO STEP" style Minecraft pixel marks)
    img[104:106, 36:44, :3] = CHARCOAL
    img[108:110, 38:42, :3] = RED_BAND
    # Scattered subtle panel rivets along seams
    for sx in (14, 18, 30, 34, 46, 50):
        for sy in (70, 76, 86, 92, 104, 110, 120):
            img[sy, sx, :3] = GRAY_RIVET

    # 2. Fuselage composite (`fuselage`: x=64..127, y=64..127)
    fill_dithered(64, 64, 64, 64, GRAY_BASE, GRAY_MID, GRAY_LIGHT, step=2)
    for sy in (78, 96, 112):
        img[sy, 64:128, :3] = GRAY_SEAM
    for sx in (80, 96, 112):
        img[64:128, sx, :3] = GRAY_SEAM
    # Dorsal avionics hatch & dark stencil serial mark
    img[82:92, 84:108, :3] = GRAY_MID
    img[82, 84:108, :3] = GRAY_SEAM
    img[91, 84:108, :3] = GRAY_SEAM
    img[82:92, 84, :3] = GRAY_SEAM
    img[82:92, 107, :3] = GRAY_SEAM
    for sx in (86, 92, 98, 104):
        img[86:88, sx : sx + 2, :3] = CHARCOAL
    for rx in (72, 88, 104, 120):
        for ry in (72, 102, 118):
            img[ry, rx, :3] = GRAY_RIVET

    # 3. Matte charcoal nosecone & leading-edge abrasion strip (`nose_dark`: x=0..31, y=0..63)
    fill_dithered(0, 0, 32, 64, CHARCOAL, CHAR_DARK, CHAR_HI, step=2)
    for sy in (16, 32, 48):
        img[sy, 0:32, :3] = CHAR_DARK

    # 4. Warhead collar band (`collar_red`: x=32..63, y=0..63) — matte gray with a crisp thin military warning band
    fill_dithered(32, 0, 32, 64, GRAY_BASE, GRAY_MID, GRAY_LIGHT, step=2)
    img[26:29, 32:64, :3] = RED_BAND
    img[24:26, 32:64, :3] = CHARCOAL
    img[30,    32:64, :3] = GRAY_SEAM

    # 5. Exposed rear boxer engine (`engine`: x=64..95, y=0..63) — gunmetal crankcase + bright cooling fin ribs
    fill_dithered(64, 0, 32, 64, ENG_DARK, ENG_SHADOW, CHAR_HI, step=2)
    for sy in range(4, 60, 4):
        img[sy : sy + 2, 64:96, :3] = ENG_FIN
        img[sy + 2, 64:96, :3] = ENG_SHADOW

    # 6. Wingtip vertical endplates (`fin`: x=96..127, y=32..63) — composite gray + dark top trim & crisp tactical accent
    fill_dithered(96, 32, 32, 32, GRAY_BASE, GRAY_MID, GRAY_LIGHT, step=2)
    img[58:64, 96:128, :3] = CHARCOAL
    img[55:57, 96:128, :3] = RED_BAND
    img[45, 96:128, :3] = GRAY_SEAM

    # 7. Pusher propeller (`prop`: x=96..127, y=0..31) — dark wood/composite inner -> bright yellow tip (along V!)
    fill_dithered(96, 0, 32, 32, PROP_BODY, CHAR_DARK, PROP_GRAIN, step=2)
    # Outer blade tip band (high V = near y=24..31 -> yellow safety tip!)
    img[23:32, 96:128, :3] = PROP_TIP
    img[22, 96:128, :3] = RED_BAND

    out_path.parent.mkdir(parents=True, exist_ok=True)
    bl_img = bpy.data.images.new(name="owa_drone", width=size, height=size, alpha=True)
    bl_img.colorspace_settings.name = "sRGB"
    bl_img.pixels.foreach_set(img.ravel())
    bl_img.filepath_raw = str(out_path)
    bl_img.file_format = "PNG"
    bl_img.save()
    bl_img.pack()
    return bl_img


def create_drone_material(bl_img: bpy.types.Image) -> bpy.types.Material:
    mat = bpy.data.materials.new(name="owa_drone_mat")
    mat.use_backface_culling = True  # Match Minecraft's strict backface culling!
    nt = mat.node_tree
    bsdf = nt.nodes.get("Principled BSDF")
    bsdf.inputs["Metallic"].default_value = 0.08
    bsdf.inputs["Roughness"].default_value = 0.68  # Matte composite airframe

    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = bl_img
    tex.interpolation = "Closest"  # Crisp Minecraft pixel art!
    tex.location = (-400, 200)
    nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    return mat


# ---------------------------------------------------------------------------
# 2. Explicit Outward-Wound BMesh Primitives (ZERO recalc_face_normals!)
# ---------------------------------------------------------------------------
def ensure_uv_layer(bm: bmesh.types.BMesh):
    uv = bm.loops.layers.uv.active
    return uv if uv is not None else bm.loops.layers.uv.new("UVMap")


def set_face_uv(face: bmesh.types.BMFace, uv_layer, region: str, uvs_local: Sequence[tuple[float, float]]) -> None:
    u0, u1, v0, v1 = UV_REGIONS[region]
    du, dv = u1 - u0, v1 - v0
    for loop, (lu, lv) in zip(face.loops, uvs_local):
        lu = max(0.0, min(1.0, lu))
        lv = max(0.0, min(1.0, lv))
        loop[uv_layer].uv = (u0 + lu * du, v0 + lv * dv)


def add_quad_mc(
    bm: bmesh.types.BMesh,
    pts_mc: Sequence[tuple[float, float, float]],
    region: str,
    uv_layer,
    expected_outward_mc: tuple[float, float, float],
    uvs_local: Sequence[tuple[float, float]] | None = None,
) -> bmesh.types.BMFace:
    """Adds a quad or triangle in 1:1 MC coordinates, enforcing exact outward CCW winding."""
    bl_pts = [mc_to_bl(*p) for p in pts_mc]
    uvs = list(uvs_local) if uvs_local is not None else (
        [(0.0, 0.0), (1.0, 0.0), (1.0, 1.0), (0.0, 1.0)] if len(pts_mc) == 4
        else [(0.0, 0.0), (1.0, 0.0), (0.5, 1.0)]
    )
    e1 = bl_pts[1] - bl_pts[0]
    e2 = bl_pts[2] - bl_pts[0]
    norm = e1.cross(e2)
    exp_bl = Vector((expected_outward_mc[0], -expected_outward_mc[2], expected_outward_mc[1]))
    if norm.dot(exp_bl) < 0:
        bl_pts.reverse()
        uvs.reverse()
    face = bm.faces.new([bm.verts.new(p) for p in bl_pts])
    face.normal_update()
    set_face_uv(face, uv_layer, region, uvs)
    return face


def add_lofted_tube_z(
    bm: bmesh.types.BMesh,
    stations: Sequence[tuple[float, Sequence[tuple[float, float]], str]],
    uv_layer,
    cap_front: bool = True,
    cap_back: bool = True,
    cap_front_region: str | None = None,
    cap_back_region: str | None = None,
) -> None:
    """
    Lofts a closed faceted fuselage/nacelle along Z (`-Z` front to `+Z` back).
    Each station is `(z_pos, ring_xy, segment_region)` where `ring_xy` is a list of
    N `(x, y)` points ordered CCW around the Z axis (same N at every station).
    `segment_region` applies to the span between station `k` and station `k+1`.
    """
    n_ring = len(stations[0][1])

    for k in range(len(stations) - 1):
        z0, r0, reg = stations[k]
        z1, r1, _ = stations[k + 1]
        # Centroids for robust outward normal check
        cx0 = sum(p[0] for p in r0) / n_ring
        cy0 = sum(p[1] for p in r0) / n_ring
        cx1 = sum(p[0] for p in r1) / n_ring
        cy1 = sum(p[1] for p in r1) / n_ring
        v0 = k / max(1, len(stations) - 1)
        v1 = (k + 1) / max(1, len(stations) - 1)

        for i in range(n_ring):
            j = (i + 1) % n_ring
            p00 = (r0[i][0], r0[i][1], z0)
            p10 = (r0[j][0], r0[j][1], z0)
            p11 = (r1[j][0], r1[j][1], z1)
            p01 = (r1[i][0], r1[i][1], z1)

            # Outward hint = midpoint relative to loft centerline
            mx = 0.25 * (p00[0] + p10[0] + p11[0] + p01[0]) - 0.5 * (cx0 + cx1)
            my = 0.25 * (p00[1] + p10[1] + p11[1] + p01[1]) - 0.5 * (cy0 + cy1)
            # Include slight axial taper normal component so sharp cones orient properly
            rad0 = math.hypot(0.5 * (r0[i][0] + r0[j][0]) - cx0, 0.5 * (r0[i][1] + r0[j][1]) - cy0)
            rad1 = math.hypot(0.5 * (r1[i][0] + r1[j][0]) - cx1, 0.5 * (r1[i][1] + r1[j][1]) - cy1)
            dz = z1 - z0
            dr = rad1 - rad0
            # If radius grows with +Z, outward normal tilts slightly toward -Z
            rad_len = math.hypot(mx, my)
            if rad_len > 1e-6:
                mz = -(dr / max(abs(dz), 1e-5)) * rad_len
            else:
                mz = -1.0 if dz > 0 else 1.0

            u0 = i / n_ring
            u1 = (i + 1) / n_ring
            add_quad_mc(bm, [p00, p10, p11, p01], reg, uv_layer, (mx, my, mz),
                        [(u0, v0), (u1, v0), (u1, v1), (u0, v1)])

    # End caps (fan from ring centroid -> strictly convex, 100% outward)
    if cap_front:
        z0, r0, reg0 = stations[0]
        reg = cap_front_region or reg0
        cx = sum(p[0] for p in r0) / n_ring
        cy = sum(p[1] for p in r0) / n_ring
        for i in range(n_ring):
            j = (i + 1) % n_ring
            add_quad_mc(
                bm,
                [(cx, cy, z0), (r0[j][0], r0[j][1], z0), (r0[i][0], r0[i][1], z0)],
                reg, uv_layer, (0.0, 0.0, -1.0),
                [(0.5, 0.5), (0.8, 0.2), (0.2, 0.2)],
            )
    if cap_back:
        z1, r1, reg1 = stations[-1]
        reg = cap_back_region or reg1
        cx = sum(p[0] for p in r1) / n_ring
        cy = sum(p[1] for p in r1) / n_ring
        for i in range(n_ring):
            j = (i + 1) % n_ring
            add_quad_mc(
                bm,
                [(cx, cy, z1), (r1[i][0], r1[i][1], z1), (r1[j][0], r1[j][1], z1)],
                reg, uv_layer, (0.0, 0.0, 1.0),
                [(0.5, 0.5), (0.8, 0.8), (0.2, 0.8)],
            )


def octagon_ring(rx: float, ry_top: float, ry_bot: float, cx: float = 0.0, cy: float = 0.0) -> list[tuple[float, float]]:
    """
    8-sided faceted fuselage ring (octagonal with flat top, bottom, and sides — super crisp
    Minecraft-military look!). Ordered CCW in (X, Y).
    """
    c = 0.44  # Flat face half-width ratio (0.414 = regular octagon)
    return [
        (cx + rx * c,  cy - ry_bot),
        (cx + rx,      cy - ry_bot * c),
        (cx + rx,      cy + ry_top * c),
        (cx + rx * c,  cy + ry_top),
        (cx - rx * c,  cy + ry_top),
        (cx - rx,      cy + ry_top * c),
        (cx - rx,      cy - ry_bot * c),
        (cx - rx * c,  cy - ry_bot),
    ]


def add_box_mc(
    bm: bmesh.types.BMesh,
    x0: float, y0: float, z0: float,
    x1: float, y1: float, z1: float,
    region: str,
    uv_layer,
    skip: set[str] | None = None,
) -> None:
    s = skip or set()
    if "front" not in s:
        add_quad_mc(bm, [(x1, y0, z0), (x0, y0, z0), (x0, y1, z0), (x1, y1, z0)], region, uv_layer, (0, 0, -1))
    if "back" not in s:
        add_quad_mc(bm, [(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)], region, uv_layer, (0, 0, 1))
    if "left" not in s:
        add_quad_mc(bm, [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)], region, uv_layer, (-1, 0, 0))
    if "right" not in s:
        add_quad_mc(bm, [(x1, y0, z1), (x1, y0, z0), (x1, y1, z0), (x1, y1, z1)], region, uv_layer, (1, 0, 0))
    if "top" not in s:
        add_quad_mc(bm, [(x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0)], region, uv_layer, (0, 1, 0))
    if "bottom" not in s:
        add_quad_mc(bm, [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)], region, uv_layer, (0, -1, 0))


# ---------------------------------------------------------------------------
# 3. attack drone Airframe Builder (1:1 meters before SCALE=0.80)
# ---------------------------------------------------------------------------
def build_wing_side(bm: bmesh.types.BMesh, sign: float, uv_layer) -> None:
    """
    Builds one swept cropped delta wing (`sign = +1` starboard, `-1` port) with:
      - Clean 6-point faceted cambered airfoil cross-section
      - Distinct dark charcoal anti-abrasion leading-edge strip
      - Slightly recessed trailing-edge elevon panel detail
      - Iconic attack drone wingtip vertical stabilizer endplate (above AND below wingtip!)
    """
    # Spanwise stations from fuselage root (x=0.14) to cropped wingtip (x=1.22)
    # Real attack drone: 2.50m total span -> wingtips at x = ±1.22m, endplate outer face at ±1.25m
    # (x_abs, z_le, z_te, y_top_peak, y_bot_peak, le_thick, te_thick)
    wing_stations = [
        (0.06, -1.04, 1.18, 0.115, -0.068, 0.022, 0.016),  # Wing root tucked cleanly inside fuselage
        (0.42, -0.58, 1.16, 0.088, -0.052, 0.018, 0.015),  # Mid-inboard
        (0.86,  0.10, 1.14, 0.060, -0.036, 0.015, 0.014),  # Mid-outboard
        (1.22,  0.60, 1.12, 0.042, -0.026, 0.013, 0.013),  # Cropped wingtip meeting endplate
    ]

    def airfoil_ring(st) -> list[tuple[float, float, float]]:
        xa, z_le, z_te, yt, yb, lt, tt = st
        x = sign * xa
        chord = z_te - z_le
        # 6-point faceted cambered delta airfoil:
        # 0: LE top, 1: upper crest (30% chord), 2: TE top, 3: TE bot, 4: lower crest (30% chord), 5: LE bot
        z_crest = z_le + chord * 0.30
        z_le_back = z_le + min(0.11, chord * 0.13)
        return [
            (x,  lt * 0.5, z_le),       # 0: LE front-top
            (x,  yt * 0.68, z_le_back), # 1: LE strip aft-top
            (x,  yt,        z_crest),   # 2: upper airfoil crest
            (x,  tt * 0.5,  z_te),      # 3: TE top
            (x, -tt * 0.5,  z_te),      # 4: TE bot
            (x,  yb,        z_crest),   # 5: lower airfoil crest
            (x,  yb * 0.68, z_le_back), # 6: LE strip aft-bot
            (x, -lt * 0.5,  z_le),      # 7: LE front-bot
        ]

    # Segment regions around the 8 airfoil edges:
    # 0->1: LE top bevel (dark charcoal!), 1->2 & 2->3: upper wing composite,
    # 3->4: trailing edge, 4->5 & 5->6: lower wing composite, 6->7: LE bot bevel (dark), 7->0: LE nose (dark)
    edge_regions = [
        "nose_dark",  # 0->1 LE top strip
        "wing",       # 1->2 upper forward
        "wing",       # 2->3 upper aft
        "nose_dark",  # 3->4 crisp trailing edge
        "wing",       # 4->5 lower aft
        "wing",       # 5->6 lower forward
        "nose_dark",  # 6->7 LE bottom strip
        "nose_dark",  # 7->0 LE nose lip
    ]

    rings = [airfoil_ring(st) for st in wing_stations]
    n_p = len(rings[0])

    for k in range(len(rings) - 1):
        r0 = rings[k]
        r1 = rings[k + 1]
        u0 = k / (len(rings) - 1)
        u1 = (k + 1) / (len(rings) - 1)
        # Spanwise centerlines for robust outward normals
        c0_y = sum(p[1] for p in r0) / n_p
        c0_z = sum(p[2] for p in r0) / n_p
        c1_y = sum(p[1] for p in r1) / n_p
        c1_z = sum(p[2] for p in r1) / n_p

        for i in range(n_p):
            j = (i + 1) % n_p
            p00, p10 = r0[i], r0[j]
            p11, p01 = r1[j], r1[i]

            # Outward normal in (Y, Z) from cross-section edge
            dy = 0.5 * ((p10[1] - p00[1]) + (p11[1] - p01[1]))
            dz = 0.5 * ((p10[2] - p00[2]) + (p11[2] - p01[2]))
            # For ring walking LE->top->TE->bot->LE:
            # Top edges have dz > 0 -> outward normal +Y -> (ny, nz) = (+dz, -dy)
            ny, nz = dz, -dy
            # Slight X tilt from sweep on leading edge (edges 7->0, 0->1, 6->7)
            nx = 0.0
            if i in (0, 6, 7):
                nx = sign * 0.35 * abs(ny + nz + 0.2)

            v0 = i / n_p
            v1 = (i + 1) / n_p
            add_quad_mc(bm, [p00, p10, p11, p01], edge_regions[i], uv_layer, (nx, ny, nz),
                        [(u0, v0), (u0, v1), (u1, v1), (u1, v0)])

    # Wingtip bullet fairing right along the wing-to-endplate seam (iconic drone detail!)
    x_tip = sign * 1.22
    tip_stations = [
        (0.54, octagon_ring(0.022, 0.022, 0.022, cx=x_tip, cy=0.008), "nose_dark"),
        (0.64, octagon_ring(0.036, 0.036, 0.036, cx=x_tip, cy=0.008), "fuselage"),
        (1.10, octagon_ring(0.036, 0.036, 0.036, cx=x_tip, cy=0.008), "fuselage"),
        (1.18, octagon_ring(0.020, 0.020, 0.020, cx=x_tip, cy=0.008), "nose_dark"),
    ]
    add_lofted_tube_z(bm, tip_stations, uv_layer, cap_front=True, cap_back=True)

    # Iconic attack drone Wingtip Vertical Stabilizer Endplate (extends BOTH above AND below wingtip!)
    # Swept trapezoidal silhouette: top rises to +0.40m, ventral fin drops to -0.26m (total 0.66m * 0.8 = 0.53 blocks!)
    x_in = sign * 1.215
    x_out = sign * 1.255
    x_lo, x_hi = min(x_in, x_out), max(x_in, x_out)

    # 6-point swept vertical stabilizer silhouette in (z, y)
    # Ordered CCW in (z, y): front-mid -> top-front -> top-rear -> bot-rear -> bot-front -> front-bot
    fin_poly = [
        (0.56,  0.04),   # 0: front leading root (upper)
        (0.82,  0.40),   # 1: swept top leading corner
        (1.16,  0.40),   # 2: top trailing corner
        (1.19, -0.25),   # 3: ventral trailing corner
        (0.92, -0.25),   # 4: ventral leading corner
        (0.56, -0.03),   # 5: front leading root (lower)
    ]
    fin_edge_regs = ["nose_dark", "fin", "nose_dark", "fin", "nose_dark", "nose_dark"]
    n_f = len(fin_poly)

    # Left & right flat endplate faces (triangulate cleanly from centroid -> strictly convex polygon!)
    fz_c = sum(p[0] for p in fin_poly) / n_f
    fy_c = sum(p[1] for p in fin_poly) / n_f
    z_min_f = min(p[0] for p in fin_poly)
    z_max_f = max(p[0] for p in fin_poly)
    y_min_f = min(p[1] for p in fin_poly)
    y_max_f = max(p[1] for p in fin_poly)

    def fin_uv(z_val: float, y_val: float) -> tuple[float, float]:
        return ((z_val - z_min_f) / (z_max_f - z_min_f), (y_val - y_min_f) / (y_max_f - y_min_f))

    for x_face, nx_out in ((x_lo, -1.0), (x_hi, 1.0)):
        for i in range(n_f):
            j = (i + 1) % n_f
            p_c = (x_face, fy_c, fz_c)
            p_i = (x_face, fin_poly[i][1], fin_poly[i][0])
            p_j = (x_face, fin_poly[j][1], fin_poly[j][0])
            add_quad_mc(
                bm, [p_c, p_i, p_j], "fin", uv_layer, (nx_out, 0.0, 0.0),
                [fin_uv(fz_c, fy_c), fin_uv(fin_poly[i][0], fin_poly[i][1]), fin_uv(fin_poly[j][0], fin_poly[j][1])],
            )

    # Perimeter thickness edge quads around the vertical endplate
    for i in range(n_f):
        j = (i + 1) % n_f
        z0, y0 = fin_poly[i]
        z1, y1 = fin_poly[j]
        # Outward normal in (z, y) pointing away from centroid (fz_c, fy_c)
        mz = 0.5 * (z0 + z1) - fz_c
        my = 0.5 * (y0 + y1) - fy_c
        add_quad_mc(
            bm,
            [(x_lo, y0, z0), (x_hi, y0, z0), (x_hi, y1, z1), (x_lo, y1, z1)],
            fin_edge_regs[i], uv_layer, (0.0, my, mz),
        )

    # Subtle dorsal & ventral elevon actuator fairing blisters near trailing edge (x = ±0.58)
    x_act = sign * 0.58
    add_box_mc(bm, x_act - 0.022, 0.030, 0.78, x_act + 0.022, 0.068, 1.08, "fuselage", uv_layer)


def build_drone_body_bm() -> bmesh.types.BMesh:
    """
    Builds the complete attack drone airframe (fuselage, ogive warhead nosecone, pitot probe,
    dorsal CRPA antenna puck, swept delta wings, wingtip endplates, and exposed rear 4-cylinder
    MD-550 boxer engine + twin exhaust stubs).
    """
    bm = bmesh.new()
    uv_layer = ensure_uv_layer(bm)

    # 1. Blended Octagonal Fuselage + Faceted Ogive Warhead Nosecone + Tapered Engine Cowling
    #    Total fuselage z: -1.70m (nose tip) to +1.40m (aft engine firewall)
    fuselage_stations = [
        # Nose pitot / sensor tip -> dark charcoal ogive nosecone
        (-1.72, octagon_ring(0.026, 0.026, 0.026), "nose_dark"),
        (-1.58, octagon_ring(0.088, 0.086, 0.080), "nose_dark"),
        (-1.36, octagon_ring(0.145, 0.142, 0.125), "nose_dark"),
        # Warhead collar with classic red/black warning stripe
        (-1.24, octagon_ring(0.172, 0.168, 0.140), "collar_red"),
        (-1.04, octagon_ring(0.195, 0.188, 0.150), "fuselage"),
        # Main blended fuselage spine (flat-ish belly, proud dorsal ridge)
        (-0.50, octagon_ring(0.210, 0.198, 0.155), "fuselage"),
        ( 0.45, octagon_ring(0.210, 0.196, 0.155), "fuselage"),
        ( 1.06, octagon_ring(0.195, 0.178, 0.148), "fuselage"),
        # Aft engine cowling taper
        ( 1.32, octagon_ring(0.145, 0.135, 0.130), "nose_dark"),
        ( 1.40, octagon_ring(0.128, 0.122, 0.118), "engine"),
    ]
    add_lofted_tube_z(
        bm, fuselage_stations, uv_layer,
        cap_front=True, cap_back=True,
        cap_front_region="nose_dark", cap_back_region="engine",
    )

    # Small metallic nose pitot / airspeed probe protruding slightly from nosecone tip
    pitot_stations = [
        (-1.80, octagon_ring(0.011, 0.011, 0.011), "engine"),
        (-1.71, octagon_ring(0.016, 0.016, 0.016), "engine"),
    ]
    add_lofted_tube_z(bm, pitot_stations, uv_layer, cap_front=True, cap_back=False)

    # Low-profile dorsal CRPA / GPS anti-jam antenna puck on top spine
    add_box_mc(bm, -0.075, 0.192, -0.42, 0.075, 0.228, -0.14, "fuselage", uv_layer, skip={"bottom"})
    # Small dorsal telemetry blade antenna aft of center
    add_box_mc(bm, -0.010, 0.188, 0.56, 0.010, 0.285, 0.68, "nose_dark", uv_layer, skip={"bottom"})

    # Ventral underbelly launch rail / skid shoe (iconic drone catapult rail lug)
    add_box_mc(bm, -0.045, -0.185, -0.58, 0.045, -0.150, 0.58, "nose_dark", uv_layer, skip={"top"})

    # 2. Port (-1) & Starboard (+1) Swept Cropped Delta Wings + Wingtip Vertical Stabilizers
    build_wing_side(bm, +1.0, uv_layer)
    build_wing_side(bm, -1.0, uv_layer)

    # 3. Exposed Rear MD-550 4-Cylinder Boxer Pusher Engine (z = +1.36 .. +1.55)
    # Central gunmetal crankcase block
    add_box_mc(bm, -0.105, -0.098, 1.36, 0.105, 0.098, 1.54, "engine", uv_layer)
    # Short prop-shaft drive collar leading directly into the spinning propeller hub (PROP_HUB_Z = 1.56 * SCALE)
    hub_collar = [
        (1.52, octagon_ring(0.052, 0.052, 0.052), "engine"),
        (1.57, octagon_ring(0.044, 0.044, 0.044), "engine"),
    ]
    add_lofted_tube_z(bm, hub_collar, uv_layer, cap_front=False, cap_back=True)

    # Opposing horizontal boxer cylinder banks (2 cylinders per side with finned aluminum heads!)
    for side in (-1.0, 1.0):
        x_root = side * 0.10
        x_tip = side * 0.255
        x0, x1 = min(x_root, x_tip), max(x_root, x_tip)
        # Forward & aft cylinder barrels on each side
        for z_cyl in (1.40, 1.485):
            add_box_mc(bm, x0, -0.058, z_cyl - 0.036, x1, 0.058, z_cyl + 0.036, "engine", uv_layer)
        # Valve cover end-cap
        x_cap0 = min(side * 0.255, side * 0.280)
        x_cap1 = max(side * 0.255, side * 0.280)
        add_box_mc(bm, x_cap0, -0.048, 1.368, x_cap1, 0.048, 1.518, "nose_dark", uv_layer)

        # Twin angled dark exhaust stubs exiting beneath each cylinder bank
        ex_x = side * 0.11
        add_box_mc(bm, ex_x - 0.022, -0.165, 1.41, ex_x + 0.022, -0.085, 1.47, "nose_dark", uv_layer)
        add_box_mc(bm, ex_x - 0.022, -0.175, 1.45, ex_x + 0.022, -0.130, 1.59, "nose_dark", uv_layer)

    return bm


def build_drone_prop_bm() -> bmesh.types.BMesh:
    """
    Builds the separate 2-blade pusher propeller pivoted around `(0, 0, 0)` (spin axis = Z)
    so `OwaDroneRenderer` translates to `(0, 0, PROP_HUB_Z)` and rotates cleanly around Z.
    """
    bm = bmesh.new()
    uv_layer = ensure_uv_layer(bm)

    # Faceted octagonal spinner hub cone pointing aft (+Z)
    spinner_stations = [
        (-0.025, octagon_ring(0.068, 0.068, 0.068), "nose_dark"),
        ( 0.045, octagon_ring(0.062, 0.062, 0.062), "nose_dark"),
        ( 0.115, octagon_ring(0.034, 0.034, 0.034), "nose_dark"),
        ( 0.145, octagon_ring(0.012, 0.012, 0.012), "nose_dark"),
    ]
    add_lofted_tube_z(bm, spinner_stations, uv_layer, cap_front=True, cap_back=True)

    # Twin aerodynamic twisted pusher blades (radius = 0.42m at 1:1 -> 0.67 blocks diameter at 80%!)
    # Oriented symmetrically along +X and -X with authentic aerodynamic pitch twist!
    # (r_pos, chord_half, thick_half, pitch_deg)
    blade_stations = [
        (0.055, 0.028, 0.018, 28.0),
        (0.150, 0.054, 0.016, 22.0),
        (0.285, 0.058, 0.012, 16.0),
        (0.395, 0.042, 0.008, 12.0),
        (0.425, 0.024, 0.006, 10.0),
    ]

    for side in (1.0, -1.0):
        rings = []
        for r_pos, ch, th, pitch_deg in blade_stations:
            ang = math.radians(pitch_deg) * side
            ca, sa = math.cos(ang), math.sin(ang)
            # 4-point diamond blade cross-section in local (y_chord, z_thick)
            local_sec = [
                ( 0.0,  th),   # aft face ridge
                ( ch,   0.0),  # leading edge
                ( 0.0, -th),   # forward face ridge
                (-ch,   0.0),  # trailing edge
            ]
            ring = []
            for ly, lz in local_sec:
                ry = ly * ca - lz * sa
                rz = ly * sa + lz * ca
                ring.append((side * r_pos, ry, rz + 0.015))
            rings.append(ring)

        for k in range(len(rings) - 1):
            r0, r1 = rings[k], rings[k + 1]
            # Map radial progress onto V in `prop` region so outer 25% hits the bright yellow safety tip!
            v0 = k / (len(rings) - 1)
            v1 = (k + 1) / (len(rings) - 1)
            cy0 = sum(p[1] for p in r0) / 4.0
            cz0 = sum(p[2] for p in r0) / 4.0
            cy1 = sum(p[1] for p in r1) / 4.0
            cz1 = sum(p[2] for p in r1) / 4.0
            for i in range(4):
                j = (i + 1) % 4
                p00, p10 = r0[i], r0[j]
                p11, p01 = r1[j], r1[i]
                my = 0.25 * (p00[1] + p10[1] + p11[1] + p01[1]) - 0.5 * (cy0 + cy1)
                mz = 0.25 * (p00[2] + p10[2] + p11[2] + p01[2]) - 0.5 * (cz0 + cz1)
                u0 = i / 4.0
                u1 = (i + 1) / 4.0
                add_quad_mc(bm, [p00, p10, p11, p01], "prop", uv_layer, (0.0, my, mz),
                            [(u0, v0), (u1, v0), (u1, v1), (u0, v1)])

        # Cap blade tip cleanly
        rt = rings[-1]
        add_quad_mc(bm, [rt[0], rt[1], rt[2], rt[3]], "prop", uv_layer, (side, 0.0, 0.0),
                    [(0.2, 0.9), (0.8, 0.9), (0.8, 0.98), (0.2, 0.98)])

    return bm


# ---------------------------------------------------------------------------
# 4. Object Conversion, OBJ Export & Studio Renders
# ---------------------------------------------------------------------------
def bmesh_to_object(
    bm: bmesh.types.BMesh,
    name: str,
    mat: bpy.types.Material,
    collection: bpy.types.Collection,
) -> bpy.types.Object:
    # NEVER call bmesh.ops.recalc_face_normals — preserve explicit outward CCW winding!
    bm.normal_update()
    mesh = bpy.data.meshes.new(name)
    bm.to_mesh(mesh)
    bm.free()
    for poly in mesh.polygons:
        poly.use_smooth = False
    mesh.materials.append(mat)
    mesh.update()
    obj = bpy.data.objects.new(name, mesh)
    collection.objects.link(obj)
    return obj


def export_entity_obj(obj: bpy.types.Object, out_path: Path) -> tuple[int, int]:
    mesh = obj.data
    uv_layer = mesh.uv_layers.active
    assert uv_layer is not None

    verts_mc: list[tuple[float, float, float]] = []
    uvs: list[tuple[float, float]] = []
    norms_mc: list[tuple[float, float, float]] = []
    faces: list[list[tuple[int, int, int]]] = []

    v_map: dict[tuple[float, float, float], int] = {}
    uv_map: dict[tuple[float, float], int] = {}
    n_map: dict[tuple[float, float, float], int] = {}

    def get_v(co: Vector) -> int:
        p = bl_to_mc(co)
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
        refs = []
        for loop_idx in poly.loop_indices:
            loop = mesh.loops[loop_idx]
            refs.append((
                get_v(mesh.vertices[loop.vertex_index].co),
                get_uv(uv_layer.data[loop_idx].uv),
                ni,
            ))
        faces.append(refs)

    out_path.parent.mkdir(parents=True, exist_ok=True)
    with out_path.open("w", encoding="utf-8") as fp:
        fp.write(f"# Generated by build_owa_drone.py ({obj.name}, scale={SCALE})\n")
        fp.write(f"o {obj.name}\n")
        for x, y, z in verts_mc:
            fp.write(f"v {x:.6f} {y:.6f} {z:.6f}\n")
        for u, v in uvs:
            fp.write(f"vt {u:.6f} {v:.6f}\n")
        for nx, ny, nz in norms_mc:
            fp.write(f"vn {nx:.6f} {ny:.6f} {nz:.6f}\n")
        for f in faces:
            fp.write("f " + " ".join(f"{vi}/{ti}/{ni}" for (vi, ti, ni) in f) + "\n")

    return len(verts_mc), len(faces)


def setup_studio_and_render(body_obj: bpy.types.Object, prop_obj: bpy.types.Object) -> None:
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_EEVEE"
    scene.render.resolution_x = 1200
    scene.render.resolution_y = 850
    scene.render.image_settings.file_format = "PNG"
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Medium High Contrast"

    world = bpy.data.worlds.new("SkyWorld")
    scene.world = world
    bg = world.node_tree.nodes.get("Background")
    bg.inputs["Color"].default_value = (0.36, 0.44, 0.54, 1.0)
    bg.inputs["Strength"].default_value = 1.15

    studio_col = bpy.data.collections.new("Studio")
    scene.collection.children.link(studio_col)

    # Create a clean preview instance elevated above ground + a 1.8m Steve-sized scale reference
    preview_col = bpy.data.collections.new("Preview")
    scene.collection.children.link(preview_col)

    # Position the drone at flight hover height z = 0.85m for studio hero shots
    drone_root = bpy.data.objects.new("DronePreviewRoot", None)
    drone_root.location = Vector((0.0, 0.0, 0.85))
    preview_col.objects.link(drone_root)

    body_inst = bpy.data.objects.new("Preview_Body", body_obj.data)
    body_inst.parent = drone_root
    preview_col.objects.link(body_inst)

    prop_inst = bpy.data.objects.new("Preview_Prop", prop_obj.data)
    prop_inst.parent = drone_root
    # In Blender space: +Z_mc aft == -Y_bl!
    prop_inst.location = Vector((0.0, -PROP_HUB_Z, 0.0))
    prop_inst.rotation_euler = (0.0, math.radians(28.0), 0.0)
    preview_col.objects.link(prop_inst)

    # Ground plane
    bpy.ops.mesh.primitive_plane_add(size=40.0, location=(0.0, 0.0, 0.0))
    floor = bpy.context.active_object
    floor.name = "StudioFloor"
    for c in list(floor.users_collection):
        c.objects.unlink(floor)
    studio_col.objects.link(floor)
    fmat = bpy.data.materials.new("FloorMat")
    fbsdf = fmat.node_tree.nodes.get("Principled BSDF")
    fbsdf.inputs["Base Color"].default_value = (0.20, 0.23, 0.26, 1.0)
    fbsdf.inputs["Roughness"].default_value = 0.85
    floor.data.materials.append(fmat)

    # Steve 1.8m scale reference figure (0.6m x 0.3m x 1.8m block silhouette) standing off to the side
    steve_col = bpy.data.collections.new("ScaleRef_Steve")
    scene.collection.children.link(steve_col)
    smat = bpy.data.materials.new("SteveRefMat")
    sbsdf = smat.node_tree.nodes.get("Principled BSDF")
    sbsdf.inputs["Base Color"].default_value = (0.24, 0.56, 0.68, 1.0)
    sbsdf.inputs["Roughness"].default_value = 0.75

    def add_ref_box(name: str, loc: tuple[float, float, float], scale: tuple[float, float, float]):
        bpy.ops.mesh.primitive_cube_add(size=1.0, location=loc)
        o = bpy.context.active_object
        o.name = name
        o.scale = scale
        for c in list(o.users_collection):
            c.objects.unlink(o)
        steve_col.objects.link(o)
        o.data.materials.append(smat)

    sx, sy = -1.75, 0.0
    add_ref_box("Steve_Legs",  (sx, sy, 0.375), (0.50, 0.25, 0.75))
    add_ref_box("Steve_Torso", (sx, sy, 1.050), (0.50, 0.25, 0.60))
    add_ref_box("Steve_Arms",  (sx, sy, 1.050), (0.90, 0.24, 0.58))
    add_ref_box("Steve_Head",  (sx, sy, 1.575), (0.45, 0.45, 0.45))

    # 3-point daylight studio lighting
    def add_light(name: str, loc: tuple[float, float, float], tgt: tuple[float, float, float], energy: float, size: float, col: tuple[float, float, float]):
        ld = bpy.data.lights.new(name, type="AREA")
        ld.energy = energy
        ld.size = size
        ld.color = col
        lo = bpy.data.objects.new(name, ld)
        lo.location = Vector(loc)
        lo.rotation_euler = (Vector(tgt) - Vector(loc)).to_track_quat("-Z", "Y").to_euler()
        studio_col.objects.link(lo)

    add_light("KeySun",  ( 4.0,  4.0, 5.5), (0.0, 0.0, 0.85), 900.0, 3.5, (1.00, 0.97, 0.92))
    add_light("FillSky", (-4.5,  2.0, 3.0), (0.0, 0.0, 0.85), 360.0, 5.0, (0.78, 0.88, 1.00))
    add_light("RimBack", (-1.5, -5.0, 3.5), (0.0, 0.0, 0.85), 450.0, 3.5, (0.92, 0.96, 1.00))
    add_light("Bounce",  ( 0.0,  0.5, 0.12),(0.0, 0.0, 0.85), 140.0, 4.0, (0.85, 0.90, 0.95))

    tgt_empty = bpy.data.objects.new("CamTarget", None)
    studio_col.objects.link(tgt_empty)
    cam_data = bpy.data.cameras.new("PreviewCam")
    cam_obj = bpy.data.objects.new("PreviewCam", cam_data)
    studio_col.objects.link(cam_obj)
    tr = cam_obj.constraints.new(type="TRACK_TO")
    tr.target = tgt_empty
    tr.track_axis = "TRACK_NEGATIVE_Z"
    tr.up_axis = "UP_Y"
    scene.camera = cam_obj

    # Hide raw origin-centered export meshes from preview render
    for c in list(body_obj.users_collection):
        c.hide_render = True
        c.hide_viewport = True

    def snap(loc: tuple[float, float, float], tgt: tuple[float, float, float], lens: float, name: str, show_steve: bool = False):
        steve_col.hide_render = not show_steve
        steve_col.hide_viewport = not show_steve
        cam_obj.location = Vector(loc)
        tgt_empty.location = Vector(tgt)
        cam_obj.data.lens = lens
        RENDERS_DIR.mkdir(parents=True, exist_ok=True)
        scene.render.filepath = str(RENDERS_DIR / name)
        bpy.ops.render.render(write_still=True)

    # Save editable .blend (with Steve scale reference visible)
    steve_col.hide_render = False
    steve_col.hide_viewport = False
    cam_obj.location = Vector((3.2, 3.1, 2.2))
    tgt_empty.location = Vector((-0.3, 0.0, 0.85))
    cam_obj.data.lens = 45.0
    bpy.ops.wm.save_as_mainfile(filepath=str(BLEND_OUT))
    print(f"Saved editable Blender file: {BLEND_OUT}")

    # Render 1: Hero 3/4 top-front (classic drone silhouette)
    snap((2.45, 2.65, 2.05), (0.0, 0.0, 0.85), 50.0, "01_drone_hero.png", show_steve=False)
    # Render 2: Rear 3/4 close-up (exposed boxer engine, exhausts, spinning prop & wingtip endplates)
    snap((1.95, -2.55, 1.55), (0.0, -0.55, 0.85), 55.0, "02_drone_rear_engine.png", show_steve=False)
    # Render 3: Underside belly shot (verifies 100% solid backface-culled underside + launch rail + ventral fins!)
    snap((-2.10, 1.95, 0.18), (0.0, -0.05, 0.88), 48.0, "03_drone_underside.png", show_steve=False)
    # Render 4: 80% Scale comparison next to 1.8m Steve silhouette
    snap((2.20, 3.80, 1.85), (-0.55, 0.0, 0.90), 42.0, "04_drone_scale_vs_steve.png", show_steve=True)


def main() -> None:
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene

    bl_img = generate_drone_pixel_texture(TEX_OUT)
    mat = create_drone_material(bl_img)

    export_col = bpy.data.collections.new("ExportMeshes")
    scene.collection.children.link(export_col)

    body_obj = bmesh_to_object(build_drone_body_bm(), "owa_drone_body", mat, export_col)
    prop_obj = bmesh_to_object(build_drone_prop_bm(), "owa_drone_prop", mat, export_col)

    bv, bf = export_entity_obj(body_obj, BODY_OBJ_OUT)
    pv, pf = export_entity_obj(prop_obj, PROP_OBJ_OUT)

    # Print exact exported dimensions in Minecraft blocks
    xs = [bl_to_mc(v.co)[0] for v in body_obj.data.vertices]
    ys = [bl_to_mc(v.co)[1] for v in body_obj.data.vertices]
    zs = [bl_to_mc(v.co)[2] for v in body_obj.data.vertices]
    print(f"Exported owa_drone_body.obj: {bv} verts, {bf} faces | "
          f"span={max(xs)-min(xs):.3f} x height={max(ys)-min(ys):.3f} x length={max(zs)-min(zs):.3f} blocks")
    print(f"Exported owa_drone_prop.obj: {pv} verts, {pf} faces | hub_z={PROP_HUB_Z:.4f}")

    setup_studio_and_render(body_obj, prop_obj)
    print("All attack drone previews rendered successfully.")


if __name__ == "__main__":
    main()
