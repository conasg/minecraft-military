"""
Procedural Blender 5.2+ builder & Minecraft exporter for the Modern Warfare
Storm Shadow / SCALP-EG Stealth Cruise Missile (`modern_warfare:cruise_missile`).

Run headlessly from the repository root:
    /Applications/Blender.app/Contents/MacOS/blender --background --factory-startup \
        --python modern-warfare/blender/build_cruise_missile.py

Design Goals
------------
- Scale: 80% of real-world Storm Shadow / SCALP-EG (5.10m x 3.00m -> 4.08 x 2.40 x ~0.68 blocks),
  matching the 80% Shahed-136 attack drone in true proportion. Controlled by `SCALE = 0.80`.
- Style: Midpoint between Minecraft and realistic — crisp flat-shaded faceted stealth geometry
  (chined trapezoidal stealth fuselage, chisel IR-seeker nosecone, high-mounted swept wings,
  flush ventral S-duct turbojet intake, 4 swept cruciform stealth tail fins, recessed dark
  exhaust nozzle) paired with a crisp 128x128 nearest-neighbor pixel-art RAF/French matte
  tactical gray stealth skin (no yellow/black munitions bands).
- Exports:
    1. Editable Blender source:
         modern-warfare/blender/storm_shadow.blend
    2. Crisp 128x128 pixel-art entity texture:
         modern-warfare/fabric/src/main/resources/assets/modern_warfare/textures/entity/storm_shadow.png
    3. Exported OBJ mesh centered cleanly on the airframe centerline:
         modern-warfare/fabric/src/main/resources/assets/modern_warfare/models/entity/storm_shadow.obj
    4. Backface-culled studio preview renders (hero, rear nozzle, underside intake, & scale vs Steve):
         modern-warfare/blender/renders_storm_shadow/*.png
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
RENDERS_DIR = BLENDER_DIR / "renders_storm_shadow"

BLEND_OUT = BLENDER_DIR / "storm_shadow.blend"
TEX_OUT = TEXTURES_ENTITY_DIR / "storm_shadow.png"

# 80% of real-world Storm Shadow / SCALP-EG (5.10m long x 3.00m wingspan -> 4.08 x 2.40 blocks)
SCALE = 0.80

# ---------------------------------------------------------------------------
# Coordinate Mapping (author in 1:1 meters in MC entity space: -Z nose, +Z tail, +Y up, +X right)
# Right-handed mapping (det = +1): preserves outward CCW winding!
# ---------------------------------------------------------------------------
def mc_to_bl(x: float, y: float, z: float) -> Vector:
    return Vector((x * SCALE, -z * SCALE, y * SCALE))


def bl_to_mc(v: Vector) -> tuple[float, float, float]:
    return (v.x, v.z, -v.y)


def bl_norm_to_mc(n: Vector) -> tuple[float, float, float]:
    return (n.x, n.z, -n.y)


# ---------------------------------------------------------------------------
# 1. Crisp 128x128 Pixel-Art Tactical Stealth Gray Texture (RAF / French Storm Shadow)
#    No yellow/black munitions bands — clean matte tactical low-vis gray + charcoal RAM edges.
# ---------------------------------------------------------------------------
PAD = 2.0 / 128.0
UV_REGIONS = {
    "hull":       ( 0.0 / 128 + PAD,  64.0 / 128 - PAD,  64.0 / 128 + PAD, 128.0 / 128 - PAD),  # Top-Left: stealth fuselage panels
    "wing":       (64.0 / 128 + PAD, 128.0 / 128 - PAD,  64.0 / 128 + PAD, 128.0 / 128 - PAD),  # Top-Right: swept wing & tail fins
    "ram_dark":   ( 0.0 / 128 + PAD,  32.0 / 128 - PAD,   0.0 / 128 + PAD,  64.0 / 128 - PAD),  # Bot-Left: dark charcoal RAM nose & LE
    "seeker":     (32.0 / 128 + PAD,  64.0 / 128 - PAD,   0.0 / 128 + PAD,  64.0 / 128 - PAD),  # Bot-Mid-L: dark IR imaging seeker lens
    "intake":     (64.0 / 128 + PAD,  96.0 / 128 - PAD,   0.0 / 128 + PAD,  64.0 / 128 - PAD),  # Bot-Mid-R: recessed intake & exhaust shroud
    "nozzle_core":(96.0 / 128 + PAD, 128.0 / 128 - PAD,   0.0 / 128 + PAD,  64.0 / 128 - PAD),  # Bot-Right: recessed turbine exhaust glow
}


def generate_storm_shadow_texture(out_path: Path) -> bpy.types.Image:
    size = 128
    rng = np.random.default_rng(510300)
    img = np.zeros((size, size, 4), dtype=np.float32)
    img[:, :, 3] = 1.0

    def c(r: int, g: int, b: int) -> np.ndarray:
        return np.array([r / 255.0, g / 255.0, b / 255.0], dtype=np.float32)

    # Classic RAF / French SCALP matte tactical low-vis air-superiority gray palette
    GRAY_BASE   = c(132, 140, 147)
    GRAY_LIGHT  = c(146, 154, 161)
    GRAY_DARK   = c(117, 125, 132)
    SEAM        = c(86,  93,  100)
    STENCIL     = c(68,  74,  80)
    RAM_BASE    = c(58,  63,  69)
    RAM_LIGHT   = c(72,  78,  85)
    RAM_DARK    = c(43,  47,  52)
    SEEKER_BG   = c(28,  34,  42)
    SEEKER_GLNT = c(74,  98,  114)
    SEEKER_RIM  = c(52,  58,  65)
    INTAKE_DEEP = c(24,  27,  31)
    NOZZLE_OUT  = c(52,  46,  44)
    NOZZLE_MID  = c(186, 84,  34)
    NOZZLE_HOT  = c(238, 166, 58)

    def fill_dithered(x0: int, y0: int, w: int, h: int, base: np.ndarray, lo: np.ndarray, hi: np.ndarray, step: int = 2) -> None:
        gw, gh = max(1, w // step), max(1, h // step)
        choice = rng.integers(0, 10, size=(gh, gw))
        block = np.broadcast_to(base, (gh, gw, 3)).copy()
        block[choice <= 1] = lo
        block[choice == 9] = hi
        up = np.repeat(np.repeat(block, step, axis=0), step, axis=1)[:h, :w]
        img[y0 : y0 + h, x0 : x0 + w, :3] = up

    # 1. Stealth fuselage panels (`hull`: x=0..63, y=64..127)
    fill_dithered(0, 64, 64, 64, GRAY_BASE, GRAY_DARK, GRAY_LIGHT, step=2)
    # Clean stealth sawtooth-inspired panel seams & inspection hatches (NO yellow bands!)
    for sy in (76, 94, 112):
        img[sy, 0:64, :3] = SEAM
    for sx in (16, 32, 48):
        img[64:128, sx, :3] = SEAM
    # Flush avionics / lifting-lug access hatches
    img[80:90, 20:42, :3] = GRAY_DARK
    img[80, 20:42, :3] = SEAM
    img[89, 20:42, :3] = SEAM
    img[80:90, 20, :3] = SEAM
    img[80:90, 41, :3] = SEAM
    # Subtle low-vis tactical stencil ticks (dark gray, no bright colors)
    for sx in (23, 27, 31, 35):
        img[84:86, sx : sx + 2, :3] = STENCIL
    for rx in (14, 18, 30, 34, 46, 50):
        for ry in (70, 82, 100, 118):
            img[ry, rx, :3] = SEAM

    # 2. Swept wing & tail fins (`wing`: x=64..127, y=64..127)
    fill_dithered(64, 64, 64, 64, GRAY_BASE, GRAY_DARK, GRAY_LIGHT, step=2)
    for sx in (80, 96, 112):
        img[64:128, sx, :3] = SEAM
    for sy in (80, 96, 112):
        img[sy, 64:128, :3] = SEAM
    # Subtle low-vis dark-gray wing inspection panel & stencil
    img[86:94, 84:106, :3] = GRAY_DARK
    img[86, 84:106, :3] = SEAM
    img[93, 84:106, :3] = SEAM
    img[86:94, 84, :3] = SEAM
    img[86:94, 105, :3] = SEAM
    img[102:104, 86:98, :3] = STENCIL

    # 3. Dark charcoal RAM nose / leading edges (`ram_dark`: x=0..31, y=0..63)
    fill_dithered(0, 0, 32, 64, RAM_BASE, RAM_DARK, RAM_LIGHT, step=2)
    for sy in (16, 32, 48):
        img[sy, 0:32, :3] = RAM_DARK

    # 4. IR imaging seeker window (`seeker`: x=32..63, y=0..63)
    fill_dithered(32, 0, 32, 64, RAM_BASE, RAM_DARK, RAM_LIGHT, step=2)
    # Recessed dark optical glass panel with subtle diagonal reflection glint
    img[14:50, 38:58, :3] = SEEKER_BG
    img[14, 38:58, :3] = SEEKER_RIM
    img[49, 38:58, :3] = SEEKER_RIM
    img[14:50, 38, :3] = SEEKER_RIM
    img[14:50, 57, :3] = SEEKER_RIM
    for k in range(10):
        img[36 + k : 38 + k, 41 + k : 44 + k, :3] = SEEKER_GLNT

    # 5. Deep recessed intake & exhaust interior (`intake`: x=64..95, y=0..63)
    fill_dithered(64, 0, 32, 64, INTAKE_DEEP, c(16, 18, 22), RAM_DARK, step=2)

    # 6. Recessed turbojet turbine exhaust core (`nozzle_core`: x=96..127, y=0..63)
    yy, xx = np.mgrid[0:64, 0:32]
    du = (xx - 16.0) / 14.0
    dv = (yy - 32.0) / 28.0
    r = np.sqrt(du * du + dv * dv)
    tile = np.broadcast_to(NOZZLE_OUT, (64, 32, 3)).copy()
    tile[r < 0.72] = NOZZLE_MID
    tile[r < 0.38] = NOZZLE_HOT
    # Quantize on 2x2 pixel grid for crisp Minecraft feel
    tile_q = np.repeat(np.repeat(tile[::2, ::2], 2, axis=0), 2, axis=1)
    img[0:64, 96:128, :3] = tile_q

    out_path.parent.mkdir(parents=True, exist_ok=True)
    bl_img = bpy.data.images.new(name="storm_shadow", width=size, height=size, alpha=True)
    bl_img.colorspace_settings.name = "sRGB"
    bl_img.pixels.foreach_set(img.ravel())
    bl_img.filepath_raw = str(out_path)
    bl_img.file_format = "PNG"
    bl_img.save()
    bl_img.pack()
    return bl_img


def create_missile_material(bl_img: bpy.types.Image) -> bpy.types.Material:
    mat = bpy.data.materials.new(name="storm_shadow_mat")
    mat.use_backface_culling = True  # Matches Minecraft backface culling 1:1
    nt = mat.node_tree
    bsdf = nt.nodes.get("Principled BSDF")
    bsdf.inputs["Metallic"].default_value = 0.14
    bsdf.inputs["Roughness"].default_value = 0.62  # Matte RAM stealth coating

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
    stations: Sequence[tuple[float, Sequence[tuple[float, float]], str | Sequence[str]]],
    uv_layer,
    cap_front: bool = True,
    cap_back: bool = True,
    cap_front_region: str = "ram_dark",
    cap_back_region: str = "nozzle_core",
) -> None:
    """
    Lofts a closed faceted stealth hull along Z (-Z front -> +Z back).
    `segment_region` can be either a single region name or a per-edge list of length N.
    """
    n_ring = len(stations[0][1])

    for k in range(len(stations) - 1):
        z0, r0, reg_spec = stations[k]
        z1, r1, _ = stations[k + 1]
        cx0 = sum(p[0] for p in r0) / n_ring
        cy0 = sum(p[1] for p in r0) / n_ring
        cx1 = sum(p[0] for p in r1) / n_ring
        cy1 = sum(p[1] for p in r1) / n_ring
        v0 = k / max(1, len(stations) - 1)
        v1 = (k + 1) / max(1, len(stations) - 1)

        for i in range(n_ring):
            j = (i + 1) % n_ring
            reg = reg_spec[i] if isinstance(reg_spec, (list, tuple)) else reg_spec
            p00 = (r0[i][0], r0[i][1], z0)
            p10 = (r0[j][0], r0[j][1], z0)
            p11 = (r1[j][0], r1[j][1], z1)
            p01 = (r1[i][0], r1[i][1], z1)

            mx = 0.25 * (p00[0] + p10[0] + p11[0] + p01[0]) - 0.5 * (cx0 + cx1)
            my = 0.25 * (p00[1] + p10[1] + p11[1] + p01[1]) - 0.5 * (cy0 + cy1)
            rad0 = math.hypot(0.5 * (r0[i][0] + r0[j][0]) - cx0, 0.5 * (r0[i][1] + r0[j][1]) - cy0)
            rad1 = math.hypot(0.5 * (r1[i][0] + r1[j][0]) - cx1, 0.5 * (r1[i][1] + r1[j][1]) - cy1)
            dz = z1 - z0
            dr = rad1 - rad0
            rad_len = math.hypot(mx, my)
            mz = -(dr / max(abs(dz), 1e-5)) * rad_len if rad_len > 1e-6 else (-1.0 if dz > 0 else 1.0)

            u0 = i / n_ring
            u1 = (i + 1) / n_ring
            add_quad_mc(bm, [p00, p10, p11, p01], reg, uv_layer, (mx, my, mz),
                        [(u0, v0), (u1, v0), (u1, v1), (u0, v1)])

    if cap_front:
        z0, r0, _ = stations[0]
        cx = sum(p[0] for p in r0) / n_ring
        cy = sum(p[1] for p in r0) / n_ring
        for i in range(n_ring):
            j = (i + 1) % n_ring
            add_quad_mc(
                bm,
                [(cx, cy, z0), (r0[j][0], r0[j][1], z0), (r0[i][0], r0[i][1], z0)],
                cap_front_region, uv_layer, (0.0, 0.0, -1.0),
                [(0.5, 0.5), (0.8, 0.2), (0.2, 0.2)],
            )
    if cap_back:
        z1, r1, _ = stations[-1]
        cx = sum(p[0] for p in r1) / n_ring
        cy = sum(p[1] for p in r1) / n_ring
        for i in range(n_ring):
            j = (i + 1) % n_ring
            # Map radial nozzle coordinates cleanly into [0,1]x[0,1] of `nozzle_core`
            rx_max = max(0.01, max(abs(p[0] - cx) for p in r1))
            ry_max = max(0.01, max(abs(p[1] - cy) for p in r1))
            uv_i = (0.5 + 0.45 * (r1[i][0] - cx) / rx_max, 0.5 + 0.45 * (r1[i][1] - cy) / ry_max)
            uv_j = (0.5 + 0.45 * (r1[j][0] - cx) / rx_max, 0.5 + 0.45 * (r1[j][1] - cy) / ry_max)
            add_quad_mc(
                bm,
                [(cx, cy, z1), (r1[i][0], r1[i][1], z1), (r1[j][0], r1[j][1], z1)],
                cap_back_region, uv_layer, (0.0, 0.0, 1.0),
                [(0.5, 0.5), uv_i, uv_j],
            )


def chined_stealth_ring(
    w_chine: float,
    w_top: float,
    w_bot: float,
    y_top: float,
    y_chine: float,
    y_bot: float,
    y_shoulder: float | None = None,
) -> list[tuple[float, float]]:
    """
    Signature Storm Shadow / SCALP-EG 8-vertex chined trapezoidal stealth cross-section:
      - Flat stealth belly (`w_bot` at `y_bot`)
      - Outward-canted lower stealth cheeks rising to a crisp horizontal chine (`w_chine` at `y_chine`)
      - Inward-canted upper stealth shoulders (`w_shoulder` at `y_shoulder`)
      - Narrow flat stealth dorsal deck (`w_top` at `y_top`)
    Ordered strictly CCW in (X, Y):
      0: bot-right, 1: chine-right, 2: shoulder-right, 3: top-right,
      4: top-left,  5: shoulder-left, 6: chine-left,   7: bot-left
    Edges:
      0->1 lower-right cheek, 1->2 upper-right cheek, 2->3 dorsal-right bevel,
      3->4 dorsal deck, 4->5 dorsal-left bevel, 5->6 upper-left cheek,
      6->7 lower-left cheek, 7->0 flat belly
    """
    ys = y_shoulder if y_shoulder is not None else (y_chine + 0.65 * (y_top - y_chine))
    w_sh = 0.5 * (w_chine + w_top) + 0.08 * (w_chine - w_top)
    return [
        ( w_bot,   y_bot),    # 0
        ( w_chine, y_chine),  # 1
        ( w_sh,    ys),       # 2
        ( w_top,   y_top),    # 3
        (-w_top,   y_top),    # 4
        (-w_sh,    ys),       # 5
        (-w_chine, y_chine),  # 6
        (-w_bot,   y_bot),    # 7
    ]


def add_swept_airfoil_fin(
    bm: bmesh.types.BMesh,
    root_le: tuple[float, float, float],
    root_te: tuple[float, float, float],
    tip_le: tuple[float, float, float],
    tip_te: tuple[float, float, float],
    normal_axis: tuple[float, float, float],
    root_thick: float,
    tip_thick: float,
    uv_layer,
    surface_region: str = "wing",
    le_region: str = "ram_dark",
) -> None:
    """
    Builds a crisp 6-point faceted stealth airfoil wing or tail fin spanning from
    (root_le -> root_te) to (tip_le -> tip_te), with thickness along `normal_axis` (unit vector).
    Guarantees 100% outward CCW winding on every facet & tip cap.
    """
    n_ax = Vector(normal_axis).normalized()
    r_le, r_te = Vector(root_le), Vector(root_te)
    t_le, t_te = Vector(tip_le), Vector(tip_te)

    def make_ring(p_le: Vector, p_te: Vector, th: float) -> list[tuple[float, float, float]]:
        ch = p_te - p_le
        p_le_b = p_le + ch * 0.14
        p_crest = p_le + ch * 0.36
        ht = th * 0.5
        lt = th * 0.18
        tt = th * 0.16
        pts = [
            p_le   + n_ax * lt,        # 0: LE upper
            p_le_b + n_ax * (ht * 0.72),# 1: LE strip back-upper
            p_crest + n_ax * ht,       # 2: upper crest
            p_te   + n_ax * tt,        # 3: TE upper
            p_te   - n_ax * tt,        # 4: TE lower
            p_crest - n_ax * ht,       # 5: lower crest
            p_le_b - n_ax * (ht * 0.72),# 6: LE strip back-lower
            p_le   - n_ax * lt,        # 7: LE lower
        ]
        return [(p.x, p.y, p.z) for p in pts]

    r0 = make_ring(r_le, r_te, root_thick)
    r1 = make_ring(t_le, t_te, tip_thick)
    c0 = sum((Vector(p) for p in r0), Vector((0, 0, 0))) / len(r0)
    c1 = sum((Vector(p) for p in r1), Vector((0, 0, 0))) / len(r1)
    regs = [le_region, surface_region, surface_region, le_region, surface_region, surface_region, le_region, le_region]

    n_p = len(r0)
    for i in range(n_p):
        j = (i + 1) % n_p
        p00, p10, p11, p01 = r0[i], r0[j], r1[j], r1[i]
        mid = (Vector(p00) + Vector(p10) + Vector(p11) + Vector(p01)) * 0.25
        c_mid = (c0 + c1) * 0.5
        out = mid - c_mid
        v0, v1 = i / n_p, (i + 1) / n_p
        add_quad_mc(bm, [p00, p10, p11, p01], regs[i], uv_layer, (out.x, out.y, out.z),
                    [(0.0, v0), (0.0, v1), (1.0, v1), (1.0, v0)])

    # Cap wingtip cleanly (fan from centroid)
    span_dir = (c1 - c0).normalized()
    c_tip = (c1.x, c1.y, c1.z)
    for i in range(n_p):
        j = (i + 1) % n_p
        add_quad_mc(bm, [c_tip, r1[i], r1[j]], le_region, uv_layer, (span_dir.x, span_dir.y, span_dir.z),
                    [(0.5, 0.5), (0.8, 0.2), (0.2, 0.2)])


# ---------------------------------------------------------------------------
# 3. Storm Shadow / SCALP-EG Full Airframe Builder (1:1 meters before SCALE=0.80)
# ---------------------------------------------------------------------------
def build_storm_shadow_bm() -> bmesh.types.BMesh:
    bm = bmesh.new()
    uv_layer = ensure_uv_layer(bm)

    # 1. Signature Chined Trapezoidal Stealth Fuselage (5.10m total: z = -2.55 .. +2.55)
    #    Cross-section at mid-body: 0.63m wide (chine ±0.315), 0.48m tall (y = -0.22 .. +0.26)
    #    Forward nose segment uses `seeker` texture on upper dorsal bevel (edge 3->4) for the dark IR window!
    seeker_edges = ["ram_dark", "ram_dark", "ram_dark", "seeker", "ram_dark", "ram_dark", "ram_dark", "ram_dark"]
    hull_stations = [
        # Sharp faceted chisel nose tip
        (-2.55, chined_stealth_ring(0.035, 0.018, 0.020,  0.030,  0.005, -0.015), "ram_dark"),
        (-2.36, chined_stealth_ring(0.145, 0.080, 0.095,  0.105,  0.010, -0.075), seeker_edges),
        (-2.06, chined_stealth_ring(0.240, 0.145, 0.170,  0.185,  0.000, -0.145), "ram_dark"),
        # Transition to matte tactical gray stealth body
        (-1.72, chined_stealth_ring(0.305, 0.185, 0.235,  0.245, -0.015, -0.205), "hull"),
        (-1.15, chined_stealth_ring(0.315, 0.195, 0.245,  0.260, -0.020, -0.220), "hull"),
        ( 0.55, chined_stealth_ring(0.315, 0.195, 0.245,  0.260, -0.020, -0.220), "hull"),
        ( 1.48, chined_stealth_ring(0.295, 0.180, 0.225,  0.245, -0.015, -0.205), "hull"),
        # Stealth aft tail taper toward turbojet exhaust
        ( 2.15, chined_stealth_ring(0.215, 0.130, 0.160,  0.185,  0.000, -0.145), "hull"),
        ( 2.46, chined_stealth_ring(0.160, 0.095, 0.115,  0.140,  0.005, -0.115), "ram_dark"),
        ( 2.55, chined_stealth_ring(0.142, 0.085, 0.100,  0.125,  0.005, -0.100), "ram_dark"),
    ]
    add_lofted_tube_z(
        bm, hull_stations, uv_layer,
        cap_front=True, cap_back=True,
        cap_front_region="ram_dark", cap_back_region="nozzle_core",
    )

    # Recessed dark stealth exhaust nozzle lip collar around the glowing turbine core
    nozzle_inner = [
        (2.50, chined_stealth_ring(0.118, 0.068, 0.082, 0.102, 0.005, -0.082), "intake"),
        (2.555, chined_stealth_ring(0.112, 0.065, 0.078, 0.098, 0.005, -0.078), "intake"),
    ]
    add_lofted_tube_z(
        bm, nozzle_inner, uv_layer,
        cap_front=False, cap_back=True,
        cap_back_region="nozzle_core",
    )

    # Subtle dorsal wing-pivot fairing blister along the top deck where the folding wings stow
    pivot_stations = [
        (-0.82, chined_stealth_ring(0.120, 0.070, 0.150, 0.265, 0.250, 0.235), "hull"),
        (-0.55, chined_stealth_ring(0.175, 0.125, 0.190, 0.305, 0.275, 0.245), "hull"),
        ( 0.25, chined_stealth_ring(0.175, 0.125, 0.190, 0.305, 0.275, 0.245), "hull"),
        ( 0.58, chined_stealth_ring(0.110, 0.065, 0.140, 0.265, 0.250, 0.235), "hull"),
    ]
    add_lofted_tube_z(bm, pivot_stations, uv_layer, cap_front=True, cap_back=True,
                      cap_front_region="hull", cap_back_region="hull")

    # 3. Flush Ventral S-Duct Turbojet Air Intake Scoop (iconic Storm Shadow underside feature!)
    #    Scoop mouth opens forward at z = -0.36 with a dark recessed aperture, fairing smoothly aft into belly
    intake_stations = [
        (-0.36, [
            ( 0.125, -0.355), ( 0.155, -0.285), ( 0.165, -0.210), ( 0.080, -0.205),
            (-0.080, -0.205), (-0.165, -0.210), (-0.155, -0.285), (-0.125, -0.355),
        ], "ram_dark"),
        (-0.22, [
            ( 0.135, -0.365), ( 0.168, -0.290), ( 0.180, -0.210), ( 0.090, -0.205),
            (-0.090, -0.205), (-0.180, -0.210), (-0.168, -0.290), (-0.135, -0.365),
        ], "hull"),
        ( 0.42, [
            ( 0.130, -0.345), ( 0.162, -0.280), ( 0.175, -0.210), ( 0.090, -0.205),
            (-0.090, -0.205), (-0.175, -0.210), (-0.162, -0.280), (-0.130, -0.345),
        ], "hull"),
        ( 1.08, [
            ( 0.080, -0.260), ( 0.110, -0.230), ( 0.130, -0.200), ( 0.060, -0.195),
            (-0.060, -0.195), (-0.130, -0.200), (-0.110, -0.230), (-0.080, -0.260),
        ], "hull"),
        ( 1.38, [
            ( 0.035, -0.215), ( 0.055, -0.205), ( 0.075, -0.195), ( 0.030, -0.190),
            (-0.030, -0.190), (-0.075, -0.195), (-0.055, -0.205), (-0.035, -0.215),
        ], "hull"),
    ]
    add_lofted_tube_z(
        bm, intake_stations, uv_layer,
        cap_front=True, cap_back=True,
        cap_front_region="intake", cap_back_region="hull",
    )

    return bm


# The wings and tail are separate meshes because they open in flight: see CruiseMissileRenderer.
WING_HINGE = (0.12, 0.165, -0.24)


def build_wing_bm(side: float) -> bmesh.types.BMesh:
    """One pop-out wing, modelled about its hinge. 3.00m total span -> 2.40 blocks at 80%, swept, slight anhedral."""
    bm = bmesh.new()
    hx, hy, hz = WING_HINGE

    def at(x: float, y: float, z: float) -> tuple[float, float, float]:
        return side * (x - hx), y - hy, z - hz

    add_swept_airfoil_fin(
        bm, at(0.12, 0.165, -0.58), at(0.12, 0.165, 0.10), at(1.50, 0.120, 0.16), at(1.50, 0.120, 0.50),
        normal_axis=(0.0, 1.0, 0.0), root_thick=0.078, tip_thick=0.036,
        uv_layer=ensure_uv_layer(bm), surface_region="wing", le_region="ram_dark",
    )
    return bm


def build_tail_bm() -> bmesh.types.BMesh:
    bm = bmesh.new()
    uv_layer = ensure_uv_layer(bm)
    # Iconic Storm Shadow 4-Fin Swept Rear Tail Empennage (z = +1.70 .. +2.44)
    #    - Left & right horizontal swept stabilizers (slightly downward-canted stealth dihedral)
    for side in (-1.0, 1.0):
        add_swept_airfoil_fin(
            bm,
            root_le=(side * 0.16, -0.015, 1.66),
            root_te=(side * 0.12, -0.015, 2.34),
            tip_le= (side * 0.72, -0.065, 2.08),
            tip_te= (side * 0.72, -0.065, 2.42),
            normal_axis=(0.0, 1.0, 0.0),
            root_thick=0.048,
            tip_thick=0.024,
            uv_layer=uv_layer,
            surface_region="wing",
            le_region="ram_dark",
        )
    #    - Tall dorsal swept stealth vertical tail fin (y up to +0.52m)
    add_swept_airfoil_fin(
        bm,
        root_le=(0.0, 0.15, 1.64),
        root_te=(0.0, 0.12, 2.36),
        tip_le= (0.0, 0.52, 2.12),
        tip_te= (0.0, 0.52, 2.44),
        normal_axis=(1.0, 0.0, 0.0),
        root_thick=0.048,
        tip_thick=0.024,
        uv_layer=uv_layer,
        surface_region="wing",
        le_region="ram_dark",
    )
    #    - Compact ventral swept stabilizer fin (y down to -0.34m -> keeps total height sleek ~0.69 blocks at 80%!)
    add_swept_airfoil_fin(
        bm,
        root_le=(0.0, -0.14, 1.72),
        root_te=(0.0, -0.11, 2.34),
        tip_le= (0.0, -0.34, 2.10),
        tip_te= (0.0, -0.34, 2.40),
        normal_axis=(1.0, 0.0, 0.0),
        root_thick=0.042,
        tip_thick=0.022,
        uv_layer=uv_layer,
        surface_region="wing",
        le_region="ram_dark",
    )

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
        fp.write(f"# Generated by build_cruise_missile.py ({obj.name}, scale={SCALE})\n")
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


def setup_studio_and_render(parts: Sequence[bpy.types.Object]) -> None:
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
    preview_col = bpy.data.collections.new("Preview")
    steve_col = bpy.data.collections.new("ScaleRef_Steve")
    scene.collection.children.link(studio_col)
    scene.collection.children.link(preview_col)
    scene.collection.children.link(steve_col)

    for part in parts:
        inst = bpy.data.objects.new(f"Preview_{part.name}", part.data)
        inst.location = Vector((0.0, 0.0, 0.90)) + part.location
        preview_col.objects.link(inst)

    # Studio floor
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

    # 1.8m Steve silhouette standing beside the missile for scale verification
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

    sx, sy = -1.85, 0.50
    add_ref_box("Steve_Legs",  (sx, sy, 0.375), (0.50, 0.25, 0.75))
    add_ref_box("Steve_Torso", (sx, sy, 1.050), (0.50, 0.25, 0.60))
    add_ref_box("Steve_Arms",  (sx, sy, 1.050), (0.90, 0.24, 0.58))
    add_ref_box("Steve_Head",  (sx, sy, 1.575), (0.45, 0.45, 0.45))

    def add_light(name: str, loc: tuple[float, float, float], tgt: tuple[float, float, float], energy: float, size: float, col: tuple[float, float, float]):
        ld = bpy.data.lights.new(name, type="AREA")
        ld.energy = energy
        ld.size = size
        ld.color = col
        lo = bpy.data.objects.new(name, ld)
        lo.location = Vector(loc)
        lo.rotation_euler = (Vector(tgt) - Vector(loc)).to_track_quat("-Z", "Y").to_euler()
        studio_col.objects.link(lo)

    add_light("KeySun",  ( 4.5,  4.5, 6.0), (0.0, 0.0, 0.90), 950.0, 4.0, (1.00, 0.97, 0.92))
    add_light("FillSky", (-5.0,  2.5, 3.2), (0.0, 0.0, 0.90), 380.0, 5.0, (0.78, 0.88, 1.00))
    add_light("RimBack", (-1.8, -5.5, 3.8), (0.0, 0.0, 0.90), 500.0, 4.0, (0.92, 0.96, 1.00))
    add_light("Bounce",  ( 0.0,  0.5, 0.12),(0.0, 0.0, 0.90), 170.0, 4.5, (0.85, 0.90, 0.95))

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

    for c in list(parts[0].users_collection):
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

    # Save editable .blend
    steve_col.hide_render = False
    steve_col.hide_viewport = False
    cam_obj.location = Vector((3.8, 3.6, 2.4))
    tgt_empty.location = Vector((-0.3, 0.0, 0.90))
    cam_obj.data.lens = 45.0
    bpy.ops.wm.save_as_mainfile(filepath=str(BLEND_OUT))
    print(f"Saved editable Blender file: {BLEND_OUT}")

    snap((3.40, 3.50, 2.35), (0.0, 0.0, 0.90), 46.0, "01_storm_shadow_hero.png", show_steve=False)
    snap((2.20, -3.75, 1.65), (0.0, -0.75, 0.90), 48.0, "02_storm_shadow_rear.png", show_steve=False)
    snap((-2.50, 2.40, 0.16), (0.0, 0.0, 0.92), 45.0, "03_storm_shadow_underside.png", show_steve=False)
    snap((2.85, 4.50, 2.00), (-0.50, 0.10, 0.92), 40.0, "04_storm_shadow_vs_steve.png", show_steve=True)


def main() -> None:
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene

    bl_img = generate_storm_shadow_texture(TEX_OUT)
    mat = create_missile_material(bl_img)

    export_col = bpy.data.collections.new("ExportMeshes")
    scene.collection.children.link(export_col)

    parts = [bmesh_to_object(build_storm_shadow_bm(), "storm_shadow", mat, export_col),
             bmesh_to_object(build_wing_bm(-1.0), "storm_shadow_wing_left", mat, export_col),
             bmesh_to_object(build_wing_bm(1.0), "storm_shadow_wing_right", mat, export_col),
             bmesh_to_object(build_tail_bm(), "storm_shadow_tail", mat, export_col)]
    for part in parts:
        verts, faces = export_entity_obj(part, MODELS_ENTITY_DIR / f"{part.name}.obj")
        print(f"Exported {part.name}.obj: {verts} verts, {faces} faces")
    for side, wing in ((-1.0, parts[1]), (1.0, parts[2])):
        wing.location = mc_to_bl(side * WING_HINGE[0], WING_HINGE[1], WING_HINGE[2])

    setup_studio_and_render(parts)
    print("All Storm Shadow previews rendered successfully.")


if __name__ == "__main__":
    main()
