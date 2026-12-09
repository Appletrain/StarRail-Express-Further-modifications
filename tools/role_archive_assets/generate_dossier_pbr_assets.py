# -*- coding: utf-8 -*-
"""
V2 Museum-Grade PBR Normal-Mapped & Ray-Lit Texture Suite for HabiTrain Core
'Midnight Sleeper - Conductor Confidential Dossier' (AppleRoleArchiveScreen).

Incorporates all 6 Art-Director visual QA refinements against Reference Image 1:
1. Authentic 3D conical spun-brass overhanging desk lamp + cylindrical neck stem + off-edge lathe base;
2. Fine-grain luxury Morocco calfskin leather (tighter pebble scale, rich deep slate-navy shadow, warm lamp grazing sheen);
3. Separate top-layer 3D cast-brass vertical spine clamp ('brass_spine_clip.png') sitting ON TOP OF the leather strap;
4. Refined serrated die-cut vintage train tickets with corner Art Deco sunburst chevrons & delicate emblem corner-mounts;
5. Dedicated high-DPI brushed-brass plaque buttons ('brass_plate_btn.png', 'brass_square_btn.png') & recessed stitched leather input wells ('leather_inset_well.png');
6. Authentic dry-ink distressed rubber stamp plaques ('rubber_stamp_red.png', 'rubber_stamp_steel.png').
"""

import json
import math
from pathlib import Path
import cv2
import numpy as np
from PIL import Image, ImageDraw

MOD_ROOT = Path(__file__).resolve().parents[2]
OUT_DIR = MOD_ROOT / "src" / "main" / "resources" / "assets" / "habitrain_core" / "textures" / "gui" / "role_archive"
PREVIEW_DIR = MOD_ROOT / "build" / "role_archive_assets_preview"
OUT_DIR.mkdir(parents=True, exist_ok=True)
PREVIEW_DIR.mkdir(parents=True, exist_ok=True)


def save_tex(arr_rgba: np.ndarray, name: str, clamp: bool = True, blur: bool = True):
    arr = np.clip(arr_rgba, 0, 255).astype(np.uint8)
    img = Image.fromarray(arr, "RGBA")
    out_path = OUT_DIR / f"{name}.png"
    img.save(out_path, optimize=True)
    meta = {"texture": {"blur": blur, "clamp": clamp}}
    (OUT_DIR / f"{name}.png.mcmeta").write_text(json.dumps(meta, indent=2) + "\n", encoding="utf-8")
    print(f"[asset] wrote {name}.png ({img.width}x{img.height})")
    return img


def value_noise_2d(h: int, w: int, scale_y: float, scale_x: float, seed: int) -> np.ndarray:
    rng = np.random.default_rng(seed)
    gh = max(2, int(math.ceil(h / max(1.0, scale_y))) + 2)
    gw = max(2, int(math.ceil(w / max(1.0, scale_x))) + 2)
    grid = rng.random((gh, gw), dtype=np.float32)
    up = cv2.resize(grid, (w, h), interpolation=cv2.INTER_CUBIC)
    return np.clip(up, 0.0, 1.0)


def fbm_2d(h: int, w: int, base_sy: float, base_sx: float, octaves: int = 4,
           seed: int = 101, persistence: float = 0.5) -> np.ndarray:
    acc = np.zeros((h, w), dtype=np.float32)
    amp = 1.0
    norm = 0.0
    sy, sx = base_sy, base_sx
    for i in range(octaves):
        acc += amp * value_noise_2d(h, w, sy, sx, seed + i * 97)
        norm += amp
        amp *= persistence
        sy = max(1.0, sy * 0.5)
        sx = max(1.0, sx * 0.5)
    return acc / max(1e-6, norm)


def height_to_normals(height: np.ndarray, strength: float = 2.0) -> np.ndarray:
    gy, gx = np.gradient(height.astype(np.float32))
    nx = -gx * strength
    ny = -gy * strength
    nz = np.ones_like(height, dtype=np.float32)
    inv = 1.0 / np.maximum(1e-6, np.sqrt(nx * nx + ny * ny + nz * nz))
    return np.stack([nx * inv, ny * inv, nz * inv], axis=-1)


def pbr_shade_brass(normals: np.ndarray, mask: np.ndarray,
                    u_coord: np.ndarray, v_coord: np.ndarray,
                    brush_noise: np.ndarray, patina_map: np.ndarray,
                    light_dir=(-0.58, -0.62, 0.53),
                    antique_darkness: float = 0.35) -> np.ndarray:
    lx, ly, lz = light_dir
    llen = math.sqrt(lx * lx + ly * ly + lz * lz)
    L = np.array([lx / llen, ly / llen, lz / llen], dtype=np.float32)
    V = np.array([0.0, 0.0, 1.0], dtype=np.float32)
    H = L + V
    H = H / np.linalg.norm(H)

    ndotl = np.clip(np.sum(normals * L, axis=-1), 0.0, 1.0)
    ndoth = np.clip(np.sum(normals * H, axis=-1), 0.0, 1.0)

    c_deep = np.array([44.0, 29.0, 14.0], dtype=np.float32)
    c_mid = np.array([122.0, 94.0, 50.0], dtype=np.float32)
    c_bright = np.array([206.0, 169.0, 102.0], dtype=np.float32)
    c_spec = np.array([255.0, 236.0, 184.0], dtype=np.float32)

    dir_grad = np.clip(1.0 - (0.55 * u_coord + 0.45 * v_coord), 0.0, 1.0)
    tone = np.clip(0.26 + 0.60 * ndotl + 0.22 * dir_grad + (brush_noise - 0.5) * 0.16
                   - patina_map * antique_darkness, 0.0, 1.0)

    albedo = np.where(
        tone[..., None] < 0.5,
        c_deep + (c_mid - c_deep) * (tone[..., None] * 2.0),
        c_mid + (c_bright - c_mid) * ((tone[..., None] - 0.5) * 2.0)
    )

    spec_broad = (ndoth ** 10.0) * (0.28 + 0.30 * brush_noise) * (1.0 - 0.45 * patina_map)
    spec_sharp = (ndoth ** 44.0) * 0.64 * (1.0 - 0.28 * patina_map)
    rgb = albedo + c_spec * (spec_broad + spec_sharp)[..., None] * 0.66

    out = np.zeros((*mask.shape, 4), dtype=np.float32)
    out[..., :3] = np.clip(rgb, 0.0, 255.0)
    out[..., 3] = np.clip(mask, 0.0, 1.0) * 255.0
    return out


def composite_over(dst: np.ndarray, src: np.ndarray) -> np.ndarray:
    sa = src[..., 3:4] / 255.0
    da = dst[..., 3:4] / 255.0
    out_a = sa + da * (1.0 - sa)
    safe_a = np.maximum(out_a, 1e-6)
    out_rgb = (src[..., :3] * sa + dst[..., :3] * da * (1.0 - sa)) / safe_a
    out = np.zeros_like(dst)
    out[..., :3] = np.where(out_a > 1e-5, out_rgb, 0.0)
    out[..., 3:4] = out_a * 255.0
    return out


def make_soft_shadow(alpha_mask: np.ndarray, offset_x: int, offset_y: int,
                     blur_sigma: float, opacity: float, color=(8, 5, 3)) -> np.ndarray:
    h, w = alpha_mask.shape
    shifted = np.zeros((h, w), dtype=np.float32)
    x0_src = max(0, -offset_x)
    x1_src = min(w, w - offset_x)
    y0_src = max(0, -offset_y)
    y1_src = min(h, h - offset_y)
    if x1_src > x0_src and y1_src > y0_src:
        shifted[y0_src + offset_y:y1_src + offset_y, x0_src + offset_x:x1_src + offset_x] = \
            alpha_mask[y0_src:y1_src, x0_src:x1_src]
    if blur_sigma > 0.2:
        k = int(math.ceil(blur_sigma * 3.0)) * 2 + 1
        shifted = cv2.GaussianBlur(shifted, (k, k), blur_sigma)
    out = np.zeros((h, w, 4), dtype=np.float32)
    out[..., 0] = color[0]
    out[..., 1] = color[1]
    out[..., 2] = color[2]
    out[..., 3] = np.clip(shifted * opacity, 0.0, 1.0) * 255.0
    return out


# ==============================================================================
# 1. Walnut Desk Lit by Top-Left Incandescent Lamp (1024 x 576)
# ==============================================================================

def build_walnut_desk():
    w, h = 1024, 576
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    u = xx / w
    v = yy / h

    warp = fbm_2d(h, w, 85.0, 260.0, octaves=4, seed=11) * 16.0
    ring_coord = yy * 0.26 + warp + np.sin(xx * 0.008) * 6.0
    rings = (0.5 + 0.5 * np.sin(ring_coord)) ** 0.78
    fine_streak = fbm_2d(h, w, 1.8, 70.0, octaves=3, seed=29)
    pores = np.clip((fbm_2d(h, w, 1.3, 24.0, octaves=2, seed=47) - 0.66) * 3.2, 0.0, 1.0)
    grain = np.clip(0.44 * rings + 0.43 * fine_streak - 0.28 * pores, 0.0, 1.0)

    wood_dark = np.array([32.0, 19.0, 12.0], dtype=np.float32)
    wood_mid = np.array([84.0, 53.0, 34.0], dtype=np.float32)
    wood_warm = np.array([154.0, 108.0, 70.0], dtype=np.float32)
    base = wood_dark + (wood_mid - wood_dark) * (grain[..., None] * 0.85 + 0.15)

    dx = (u - 0.05) * 1.32
    dy = (v - 0.07) * 1.0
    dist2 = dx * dx + dy * dy
    lamp_falloff = 1.0 / (1.0 + dist2 * 2.95)
    sheen = np.exp(-dist2 * 10.5) * (0.55 + 0.45 * fine_streak)

    lit = base * (0.40 + 1.08 * lamp_falloff[..., None]) \
        + wood_warm * (0.48 * (lamp_falloff ** 1.35))[..., None] \
        + np.array([246.0, 200.0, 134.0], dtype=np.float32) * (sheen * 0.34)[..., None]

    vig = np.clip(1.0 - 0.40 * ((u * 0.85) ** 2 + (v * 0.95) ** 2), 0.50, 1.0)
    lit *= vig[..., None]

    out = np.zeros((h, w, 4), dtype=np.float32)
    out[..., :3] = np.clip(lit, 0, 255)
    out[..., 3] = 255.0
    return save_tex(out, "walnut_desk_lit")


# ==============================================================================
# 2. Authentic 3D Conical Spun-Brass Antique Desk Lamp (384 x 384)
# ==============================================================================

def build_brass_desk_lamp():
    """Matches Image 1's top-left corner photographically: off-edge stepped base + stem + anisotropic conical shade."""
    S = 384
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    canvas = np.zeros((S, S, 4), dtype=np.float32)

    # --- A) Turned stepped circular brass base anchored near left edge (cx=58, cy=148, R=126) ---
    bcx, bcy, bR = 56.0, 146.0, 124.0
    dx = xx - bcx
    dy = yy - bcy
    r = np.sqrt(dx * dx + dy * dy)
    rn = r / bR
    ang = np.arctan2(dy, dx)
    base_mask = np.clip((bR - r) / 1.8, 0.0, 1.0)

    r_c = np.clip(rn, 0.0, 1.0)
    h_base = np.zeros((S, S), dtype=np.float32)
    in_b = rn <= 1.02
    rim_roll = np.exp(-((r_c - 0.935) / 0.04) ** 2) * 0.48
    step_outer = np.clip((0.96 - r_c) / 0.09, 0.0, 1.0) * 0.55
    groove1 = -np.exp(-((r_c - 0.80) / 0.024) ** 2) * 0.38
    mid_torus = np.sqrt(np.maximum(0.0, 1.0 - ((r_c - 0.59) / 0.22) ** 2)) * 0.68 * ((r_c > 0.37) & (r_c < 0.81))
    groove2 = -np.exp(-((r_c - 0.38) / 0.022) ** 2) * 0.34
    center_dome = np.sqrt(np.maximum(0.0, 1.0 - (r_c / 0.38) ** 2)) * 1.15
    h_base[in_b] = (rim_roll + step_outer + groove1 + mid_torus + groove2 + center_dome)[in_b] * 28.0

    # Domed brass mounting screws on the lower-right flange (Image 1!)
    for sang, sdist in [(0.42, 0.59 * bR), (1.18, 0.59 * bR)]:
        sx = bcx + math.cos(sang) * sdist
        sy = bcy + math.sin(sang) * sdist
        sr = np.sqrt((xx - sx) ** 2 + (yy - sy) ** 2)
        h_base += -np.exp(-((sr - 9.0) / 1.8) ** 2) * 4.5
        h_base += np.sqrt(np.maximum(0.0, 1.0 - np.clip(sr / 8.5, 0.0, 1.0) ** 2)) * 9.0 * (sr < 8.5)

    lathe_brush = 0.5 + 0.5 * np.sin(r * 1.7 + fbm_2d(S, S, 5.0, 5.0, 2, 71) * 2.5)
    # Conical anisotropic metal reflection lobes on the turned base (matching Image 1!)
    aniso_lobe = (0.5 + 0.5 * np.cos((ang - 0.55) * 2.0)) ** 1.6
    patina = fbm_2d(S, S, 22.0, 22.0, 3, 83) * 0.52 + np.exp(-((r_c - 0.80) / 0.03) ** 2) * 0.45

    canvas = composite_over(canvas, make_soft_shadow(base_mask, 14, 18, 16.0, 0.76, (9, 5, 2)))
    canvas = composite_over(canvas, make_soft_shadow(base_mask, 5, 7, 5.0, 0.64, (5, 3, 1)))

    n_base = height_to_normals(h_base, strength=1.6)
    base_rgba = pbr_shade_brass(
        n_base, base_mask,
        np.clip(xx / 240.0, 0, 1), np.clip(yy / 260.0, 0, 1),
        0.45 * lathe_brush + 0.55 * aniso_lobe, patina,
        light_dir=(0.42, -0.35, 0.84), antique_darkness=0.28
    )
    # Warm golden bulb reflection lobe on the lower-right flange of the turned brass base
    bulb_lobe = np.exp(-(((xx - (bcx + 42)) / 52.0) ** 2 + ((yy - (bcy + 10)) / 48.0) ** 2))
    base_rgba[..., :3] = np.clip(
        base_rgba[..., :3] + np.array([255.0, 222.0, 148.0]) * (bulb_lobe * 0.46)[..., None], 0, 255
    )
    canvas = composite_over(canvas, base_rgba)

    # --- B) Turned cylindrical vertical brass stem rising from center collar (bcx, bcy) up to shade ---
    stem_w = 17.0
    in_stem = (np.abs(xx - bcx) <= stem_w) & (yy >= 40.0) & (yy <= bcy + 8.0)
    stem_mask = cv2.GaussianBlur(in_stem.astype(np.float32), (3, 3), 0.6)
    canvas = composite_over(canvas, make_soft_shadow(stem_mask, 10, 8, 6.5, 0.55, (14, 8, 2)))
    stem_u = np.clip((xx - bcx) / stem_w, -1.0, 1.0)
    h_stem = np.sqrt(np.maximum(0.0, 1.0 - stem_u * stem_u)) * 18.0 * in_stem
    n_stem = height_to_normals(h_stem, strength=1.5)
    stem_rgba = pbr_shade_brass(n_stem, stem_mask, np.clip(xx / 180.0, 0, 1), np.clip(yy / 180.0, 0, 1),
                                lathe_brush, patina * 0.7, light_dir=(0.55, -0.25, 0.80), antique_darkness=0.24)
    canvas = composite_over(canvas, stem_rgba)

    # --- C) Overhanging conical spun-brass lampshade at top-left (matching Image 1's dark bronze-gold sheen!) ---
    scx, scy = 88.0, 8.0
    ang_tilt = -0.32
    ca, sa = math.cos(ang_tilt), math.sin(ang_tilt)
    ux = (xx - scx) * ca - (yy - scy) * sa
    uy = (xx - scx) * sa + (yy - scy) * ca
    rx, ry = 138.0, 104.0
    er = np.sqrt((ux / rx) ** 2 + (uy / ry) ** 2)
    shade_mask = np.clip((1.0 - er) * 48.0, 0.0, 1.0)

    # Deep soft shadow cast by the shade across the upper half of the base
    canvas = composite_over(canvas, make_soft_shadow(shade_mask, 8, 24, 15.0, 0.68, (10, 6, 2)))

    # Conical radial anisotropic shading (like real spun antique bronze-brass in Image 1!)
    cone_ang = np.arctan2(uy, ux)
    # Single realistic diagonal anisotropic specular band across the spun cone + dark oxidized edges
    cone_spec = np.exp(-((cone_ang - 0.72) / 0.36) ** 2) * np.clip(1.0 - (er ** 2.8) * 0.55, 0.0, 1.0)
    cone_sec = np.exp(-((cone_ang + 2.15) / 0.55) ** 2) * 0.35
    spun_rings = 0.5 + 0.5 * np.sin(er * 95.0 + fbm_2d(S, S, 4.0, 4.0, 2, 93) * 2.0)

    c_umbra = np.array([34.0, 24.0, 12.0], dtype=np.float32)
    c_bronze = np.array([96.0, 74.0, 39.0], dtype=np.float32)
    c_gold = np.array([218.0, 184.0, 118.0], dtype=np.float32)

    t_cone = np.clip(0.18 + 0.68 * cone_spec + 0.25 * cone_sec + (spun_rings - 0.5) * 0.07
                     - (er ** 2.4) * 0.22, 0.0, 1.0)
    shade_rgb = np.where(
        t_cone[..., None] < 0.45,
        c_umbra + (c_bronze - c_umbra) * (t_cone[..., None] / 0.45),
        c_bronze + (c_gold - c_bronze) * ((t_cone[..., None] - 0.45) / 0.55)
    )
    # Subtle warm rolled brass rim edge (delicate, zero white halo!)
    rim_edge = np.exp(-((er - 0.982) / 0.014) ** 2) * (0.35 + 0.65 * cone_spec)
    shade_rgb += np.array([90.0, 70.0, 38.0]) * rim_edge[..., None]

    shade_rgba = np.zeros((S, S, 4), dtype=np.float32)
    shade_rgba[..., :3] = np.clip(shade_rgb, 0, 255)
    shade_rgba[..., 3] = shade_mask * 255.0
    canvas = composite_over(canvas, shade_rgba)
    return save_tex(canvas, "brass_desk_lamp")


# ==============================================================================
# 3. Fine-Grain Luxury Morocco Calfskin Leather, 3D Spine & 4 Ray-Lit Brass Corners
# ==============================================================================

def generate_pebble_leather_rgb_normals(h: int, w: int, seed: int = 202):
    # Finer, tighter luxury calfskin grain (2.2px micro-pebbles + subtle natural hide variation)
    f1 = fbm_2d(h, w, 2.3, 2.3, octaves=3, seed=seed)
    f2 = fbm_2d(h, w, 1.3, 1.3, octaves=2, seed=seed + 19)
    macro = fbm_2d(h, w, 28.0, 28.0, octaves=2, seed=seed + 41)
    pebble = 1.0 - np.abs(2.0 * f1 - 1.0)
    pebble2 = 1.0 - np.abs(2.0 * f2 - 1.0)
    height = (0.62 * (pebble ** 1.3) + 0.28 * pebble2 + 0.10 * macro) * 1.65
    normals = height_to_normals(height, strength=1.18)
    return height, normals


def build_leather_board():
    w, h = 1024, 640
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    u = xx / w
    v = yy / h

    height, normals = generate_pebble_leather_rgb_normals(h, w, seed=303)

    lx = -0.58 - 0.22 * u
    ly = -0.58 - 0.22 * v
    lz = np.full_like(u, 0.68)
    inv_l = 1.0 / np.sqrt(lx * lx + ly * ly + lz * lz)
    ndotl = np.clip(normals[..., 0] * lx * inv_l + normals[..., 1] * ly * inv_l + normals[..., 2] * lz * inv_l, 0.0, 1.0)

    hx, hy, hz = lx * inv_l, ly * inv_l, lz * inv_l + 1.0
    inv_h = 1.0 / np.sqrt(hx * hx + hy * hy + hz * hz)
    ndoth = np.clip(normals[..., 0] * hx * inv_h + normals[..., 1] * hy * inv_h + normals[..., 2] * hz * inv_h, 0.0, 1.0)

    dist2 = ((u + 0.04) * 1.28) ** 2 + ((v + 0.03) * 1.02) ** 2
    lamp = 1.0 / (1.0 + dist2 * 2.15)

    # Deeper, richer dusty midnight Prussian leather matching Image 1 (#1A2639 shadow -> #2D405D lit)
    leather_base = np.array([19.0, 29.0, 46.0], dtype=np.float32)
    leather_lit = np.array([43.0, 60.0, 88.0], dtype=np.float32)
    warm_sheen = np.array([188.0, 154.0, 106.0], dtype=np.float32)

    pore_ao = 0.78 + 0.22 * np.clip(height / 1.65, 0.0, 1.0)
    rgb = (leather_base + (leather_lit - leather_base) * (ndotl * (0.40 + 0.80 * lamp))[..., None]) * pore_ao[..., None]
    spec = (ndoth ** 18.0) * (lamp ** 1.15) * 0.44
    rgb += warm_sheen * spec[..., None]

    pad = 4.0
    rad = 14.0
    qx = np.maximum(np.abs(xx - w * 0.5) - (w * 0.5 - pad - rad), 0.0)
    qy = np.maximum(np.abs(yy - h * 0.5) - (h * 0.5 - pad - rad), 0.0)
    sdf = np.sqrt(qx * qx + qy * qy) - rad
    mask = np.clip(0.5 - sdf / 1.4, 0.0, 1.0)

    edge_band = np.exp(-((sdf + 2.2) / 2.0) ** 2)
    bevel_dir = np.where((xx - w * 0.5) * 0.4 + (yy - h * 0.5) * 0.6 < 0, 1.0, -0.85)
    rgb += bevel_dir[..., None] * edge_band[..., None] * np.array([38.0, 36.0, 34.0])

    groove_d = (-sdf) - 11.5
    groove = np.exp(-(groove_d / 1.6) ** 2)
    rgb *= (1.0 - 0.55 * groove)[..., None]
    groove_lip = np.exp(-((groove_d - 2.0) / 1.3) ** 2) * (0.30 + 0.55 * lamp)
    rgb += groove_lip[..., None] * np.array([28.0, 36.0, 50.0])

    out = np.zeros((h, w, 4), dtype=np.float32)
    out[..., :3] = np.clip(rgb, 0, 255)
    out[..., 3] = mask * 255.0

    img = Image.fromarray(out.astype(np.uint8), "RGBA")
    dr = ImageDraw.Draw(img, "RGBA")
    st_in = int(pad + 11.5)
    stitch_step = 11
    stitch_len = 6

    def draw_stitch_seg(x0, y0, x1, y1):
        dr.ellipse([x0 - 1, y0 - 1, x0 + 1, y0 + 1], fill=(7, 10, 16, 220))
        dr.ellipse([x1 - 1, y1 - 1, x1 + 1, y1 + 1], fill=(7, 10, 16, 220))
        dr.line([(x0, y0 + 1), (x1, y1 + 1)], fill=(9, 12, 20, 180), width=2)
        lf = 1.0 - 0.36 * ((x0 / w) * 0.5 + (y0 / h) * 0.5)
        dr.line([(x0, y0), (x1, y1)], fill=(int(192 * lf), int(160 * lf), int(102 * lf), 232), width=2)

    for sx in range(st_in + 18, w - st_in - 18, stitch_step):
        draw_stitch_seg(sx, st_in, sx + stitch_len, st_in)
        draw_stitch_seg(sx, h - st_in, sx + stitch_len, h - st_in)
    for sy in range(st_in + 18, h - st_in - 18, stitch_step):
        draw_stitch_seg(st_in, sy, st_in, sy + stitch_len)
        draw_stitch_seg(w - st_in, sy, w - st_in, sy + stitch_len)

    return save_tex(np.array(img, dtype=np.float32), "leather_board")


def build_ledger_spine():
    w, h = 128, 512
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    u = (xx - w * 0.5) / (w * 0.5)
    v = yy / h

    _, pebble_n = generate_pebble_leather_rgb_normals(h, w, seed=355)
    rib_u = u / 0.44
    in_rib = np.abs(rib_u) <= 1.0
    rib_nx = np.where(in_rib, rib_u * 0.78, 0.0)
    fold_l = np.exp(-((u + 0.44) / 0.08) ** 2)
    fold_r = np.exp(-((u - 0.44) / 0.08) ** 2)

    nx = np.clip(pebble_n[..., 0] * 0.38 + rib_nx, -1.0, 1.0)
    ny = pebble_n[..., 1] * 0.38
    nz = np.sqrt(np.maximum(0.05, 1.0 - nx * nx - ny * ny))

    L = np.array([-0.62, -0.35, 0.70], dtype=np.float32)
    L /= np.linalg.norm(L)
    ndotl = np.clip(nx * L[0] + ny * L[1] + nz * L[2], 0.0, 1.0)

    lamp_v = 1.04 - 0.34 * v
    base_col = np.array([18.0, 27.0, 44.0], dtype=np.float32)
    lit_col = np.array([46.0, 64.0, 94.0], dtype=np.float32)
    rib_rgb = (base_col + (lit_col - base_col) * (ndotl * lamp_v)[..., None]) * (1.0 - 0.70 * (fold_l + fold_r))[..., None]

    rib_mask = np.clip((0.50 - np.abs(u)) / 0.06, 0.0, 1.0)
    wing_shadow = np.clip((1.0 - np.abs(u)) / 0.52, 0.0, 1.0) ** 1.6 * 0.70

    out = np.zeros((h, w, 4), dtype=np.float32)
    out[..., :3] = rib_rgb * rib_mask[..., None] + np.array([4.0, 6.0, 12.0]) * (1.0 - rib_mask[..., None])
    out[..., 3] = np.maximum(rib_mask, wing_shadow) * 255.0

    img = Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), "RGBA")
    dr = ImageDraw.Draw(img, "RGBA")
    lx_px = int(w * (0.5 - 0.44 * 0.5 - 0.14))
    rx_px = int(w * (0.5 + 0.44 * 0.5 + 0.14))
    for sy in range(14, h - 14, 11):
        lf = 1.0 - 0.30 * (sy / h)
        col = (int(180 * lf), int(148 * lf), int(94 * lf), 210)
        for sx in (lx_px, rx_px):
            dr.ellipse([sx - 1, sy - 1, sx + 1, sy + 1], fill=(5, 8, 14, 220))
            dr.ellipse([sx - 1, sy + 5, sx + 1, sy + 7], fill=(5, 8, 14, 220))
            dr.line([(sx, sy), (sx, sy + 6)], fill=col, width=2)

    return save_tex(np.array(img, dtype=np.float32), "ledger_spine")


def build_brass_corners():
    S = 128
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    brush = fbm_2d(S, S, 2.2, 24.0, 3, 401)
    patina_base = fbm_2d(S, S, 14.0, 14.0, 3, 419) * 0.55

    corners = [
        ("tl", False, False, 0.16),
        ("tr", True,  False, 0.36),
        ("bl", False, True,  0.34),
        ("br", True,  True,  0.48),
    ]
    imgs = {}
    for suffix, flip_x, flip_y, dark in corners:
        lx_c = (S - 1 - xx) if flip_x else xx
        ly_c = (S - 1 - yy) if flip_y else yy

        margin = 6.0
        arm_len = 104.0
        arm_thick = 25.0
        oc_r = 18.0
        dx_o = np.maximum(0.0, (margin + oc_r) - lx_c)
        dy_o = np.maximum(0.0, (margin + oc_r) - ly_c)
        d_outer_corner = np.sqrt(dx_o * dx_o + dy_o * dy_o) - oc_r

        sdf_box = np.maximum(
            np.maximum(margin - lx_c, lx_c - (margin + arm_len)),
            np.maximum(margin - ly_c, ly_c - (margin + arm_len))
        )
        sdf_outer = np.maximum(sdf_box, d_outer_corner)

        ic_r = 10.0
        ix0 = margin + arm_thick
        iy0 = margin + arm_thick
        cx_h, cy_h, hw_h = ix0 + 100.0, iy0 + 100.0, 100.0
        qxh = np.maximum(np.abs(lx_c - cx_h) - (hw_h - ic_r), 0.0)
        qyh = np.maximum(np.abs(ly_c - cy_h) - (hw_h - ic_r), 0.0)
        sdf_hole = np.sqrt(qxh * qxh + qyh * qyh) + np.minimum(
            np.maximum(np.abs(lx_c - cx_h) - (hw_h - ic_r), np.abs(ly_c - cy_h) - (hw_h - ic_r)), 0.0) - ic_r

        sdf = np.maximum(sdf_outer, -sdf_hole)
        mask = np.clip(0.5 - sdf / 1.3, 0.0, 1.0)

        edge_dist = np.clip(-sdf, 0.0, 14.0)
        h_map = np.clip(edge_dist / 4.2, 0.0, 1.0) ** 0.72 * 10.0
        h_map -= np.exp(-((edge_dist - 6.0) / 1.1) ** 2) * 2.4

        for rx_c, ry_c in [(margin + arm_len - 15.0, margin + arm_thick * 0.5),
                           (margin + arm_thick * 0.5, margin + arm_len - 15.0)]:
            rr = np.sqrt((lx_c - rx_c) ** 2 + (ly_c - ry_c) ** 2)
            h_map -= np.exp(-((rr - 4.8) / 1.1) ** 2) * 2.2
            h_map += np.sqrt(np.maximum(0.0, 1.0 - np.clip(rr / 4.4, 0.0, 1.0) ** 2)) * 5.0 * (rr < 4.4)

        normals = height_to_normals(h_map, strength=1.65)
        u_glob = np.clip(xx / S, 0, 1) * (0.6 if flip_x else 0.2) + (0.4 if flip_x else 0.0)
        v_glob = np.clip(yy / S, 0, 1) * (0.6 if flip_y else 0.2) + (0.4 if flip_y else 0.0)

        canvas = make_soft_shadow(mask, 3, 4, 3.2, 0.58, (3, 5, 11))
        brass = pbr_shade_brass(normals, mask, u_glob, v_glob, brush, patina_base,
                                light_dir=(-0.60, -0.60, 0.53), antique_darkness=dark)
        canvas = composite_over(canvas, brass)
        imgs[suffix] = save_tex(canvas, f"brass_corner_{suffix}")
    return imgs


# ==============================================================================
# 4. Left Spine Leather Strap + 3-Stepped Brass Clasp + Bookmark Tabs + Top-Layer Brass Spine Clip
# ==============================================================================

def draw_greek_key_corner(dr: ImageDraw.ImageDraw, cx: int, cy: int, sx: int, sy: int,
                          size: int, col_hi, col_sh):
    s1 = size
    s2 = int(round(size * 0.66))
    s3 = int(round(size * 0.35))
    segs = [
        ((cx, cy), (cx + sx * s1, cy)),
        ((cx, cy), (cx, cy + sy * s1)),
        ((cx + sx * s1, cy), (cx + sx * s1, cy + sy * s3)),
        ((cx, cy + sy * s1), (cx + sx * s3, cy + sy * s1)),
        ((cx + sx * s2, cy + sy * int(size * 0.14)), (cx + sx * s2, cy + sy * s2)),
        ((cx + sx * int(size * 0.14), cy + sy * s2), (cx + sx * s2, cy + sy * s2)),
        ((cx + sx * s3, cy + sy * s3), (cx + sx * s2, cy + sy * s3)),
        ((cx + sx * s3, cy + sy * s3), (cx + sx * s3, cy + sy * s2)),
    ]
    for (x0, y0), (x1, y1) in segs:
        dr.line([(x0 + 1, y0 + 1), (x1 + 1, y1 + 1)], fill=col_sh, width=2)
    for (x0, y0), (x1, y1) in segs:
        dr.line([(x0, y0), (x1, y1)], fill=col_hi, width=2)


def build_leather_spine_strap():
    w, h = 256, 512
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    u = xx / w
    v = yy / h

    height, _ = generate_pebble_leather_rgb_normals(h, w, seed=509)
    rib_zone = np.clip((0.36 - u) / 0.025, 0.0, 1.0)
    cloth_rib = 0.5 + 0.5 * np.sin(yy * 2.25)
    height = height * (1.0 - 0.78 * rib_zone) + cloth_rib * 1.15 * rib_zone
    body_r = w - 14.0
    height -= np.exp(-((xx - w * 0.36) / 1.8) ** 2) * 2.2
    normals = height_to_normals(height, strength=1.28)

    L = np.array([-0.60, -0.52, 0.61], dtype=np.float32)
    L /= np.linalg.norm(L)
    ndotl = np.clip(np.sum(normals * L, axis=-1), 0.0, 1.0)
    lamp = 1.06 - 0.32 * v - 0.12 * u

    c_base = np.array([19.0, 29.0, 48.0], dtype=np.float32)
    c_cloth = np.array([22.0, 35.0, 58.0], dtype=np.float32)
    c_lit = np.array([48.0, 68.0, 100.0], dtype=np.float32)
    alb = c_base * (1.0 - rib_zone[..., None]) + c_cloth * rib_zone[..., None]
    rgb = alb + (c_lit - alb) * np.clip(ndotl * lamp, 0.0, 1.0)[..., None]

    qx = np.maximum(np.abs(xx - (4.0 + body_r) * 0.5) - ((body_r - 4.0) * 0.5 - 6.0), 0.0)
    qy = np.maximum(np.abs(yy - h * 0.5) - (h * 0.5 - 4.0 - 6.0), 0.0)
    sdf = np.sqrt(qx * qx + qy * qy) - 6.0
    mask = np.clip(0.5 - sdf / 1.3, 0.0, 1.0)

    left_hi = np.exp(-((xx - 6.0) / 2.2) ** 2) * lamp
    right_sh = np.exp(-((xx - (body_r - 2.0)) / 2.5) ** 2)
    rgb += left_hi[..., None] * np.array([34.0, 40.0, 48.0])
    rgb *= (1.0 - 0.45 * right_sh)[..., None]

    strap_layer = np.zeros((h, w, 4), dtype=np.float32)
    strap_layer[..., :3] = np.clip(rgb, 0, 255)
    strap_layer[..., 3] = mask * 255.0

    canvas = make_soft_shadow(mask, 7, 3, 5.5, 0.70, (2, 4, 10))
    canvas = composite_over(canvas, strap_layer)

    img = Image.fromarray(np.clip(canvas, 0, 255).astype(np.uint8), "RGBA")
    dr = ImageDraw.Draw(img, "RGBA")

    gx0 = int(w * 0.36) + 12
    gx1 = int(body_r) - 12
    gy0 = 16
    gy1 = h - 16
    gold_hi = (224, 186, 112, 232)
    gold_mid = (182, 145, 78, 195)
    gold_sh = (9, 13, 24, 200)

    for (x0, y0, x1, y1) in [(gx0, gy0, gx1, gy0), (gx0, gy1, gx1, gy1),
                             (gx0, gy0, gx0, gy1), (gx1, gy0, gx1, gy1)]:
        dr.line([(x0 + 1, y0 + 1), (x1 + 1, y1 + 1)], fill=gold_sh, width=2)
        dr.line([(x0, y0), (x1, y1)], fill=gold_mid, width=1)

    fret_sz = min(34, (gx1 - gx0) // 2 - 4)
    draw_greek_key_corner(dr, gx0, gy0, 1, 1, fret_sz, gold_hi, gold_sh)
    draw_greek_key_corner(dr, gx1, gy0, -1, 1, fret_sz, gold_hi, gold_sh)
    draw_greek_key_corner(dr, gx0, gy1, 1, -1, fret_sz, gold_hi, gold_sh)
    draw_greek_key_corner(dr, gx1, gy1, -1, -1, fret_sz, gold_hi, gold_sh)

    for sy in range(14, h - 14, 11):
        for sx in (11, int(w * 0.36) - 5, int(body_r) - 6):
            dr.line([(sx, sy), (sx, sy + 5)], fill=(176, 146, 92, 200), width=2)

    return save_tex(np.array(img, dtype=np.float32), "leather_spine_strap")


def build_brass_clasp_deco():
    w, h = 128, 192
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    cy = h * 0.5
    px = xx - 12.0
    py = np.abs(yy - cy)
    span = 82.0
    d_tri = (px + py) / span

    outer = (px >= 0.0) & (d_tri <= 1.0)
    band1 = (px >= 0.0) & (d_tri <= 1.0) & (d_tri >= 0.78)
    band2 = (px >= 0.0) & (d_tri <= 0.66) & (d_tri >= 0.46)
    band3 = (px >= 0.0) & (d_tri <= 0.34) & (d_tri >= 0.14)
    bars = ((np.abs(yy - cy - 16.0) < 3.5) & (d_tri <= 0.85)) | ((np.abs(yy - cy + 16.0) < 3.5) & (d_tri <= 0.85))
    spine_bar = (px >= 0.0) & (px <= 8.5) & (d_tri <= 1.0)

    solid = (band1 | band2 | band3 | bars | spine_bar) & outer
    solid_f = cv2.GaussianBlur(solid.astype(np.float32), (3, 3), 0.65)
    mask = np.clip(solid_f * 1.35, 0.0, 1.0) * np.clip((1.02 - d_tri) * 28.0, 0.0, 1.0) * np.clip(px + 1.0, 0.0, 1.0)

    dist = cv2.distanceTransform((mask > 0.35).astype(np.uint8), cv2.DIST_L2, 5)
    h_map = np.clip(dist / 4.5, 0.0, 1.0) ** 0.7 * 8.5
    normals = height_to_normals(h_map, strength=1.7)
    brush = fbm_2d(h, w, 2.0, 22.0, 3, 541)
    patina = fbm_2d(h, w, 12.0, 12.0, 2, 547) * 0.45

    canvas = make_soft_shadow(mask, 5, 5, 4.0, 0.68, (3, 5, 12))
    brass = pbr_shade_brass(normals, mask, xx / w * 0.4 + 0.15, yy / h * 0.4 + 0.3,
                            brush, patina, light_dir=(-0.62, -0.55, 0.56), antique_darkness=0.28)
    canvas = composite_over(canvas, brass)
    return save_tex(canvas, "brass_clasp_deco")


def build_brass_spine_clip():
    """
    96x144 separate top-layer vertical brushed-brass bar clamp that sits ON TOP OF
    the left ribbed edge of leather_spine_strap (exactly like Image 1's vertical brass clip!).
    """
    w, h = 96, 144
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    cx0, cx1, cy0, cy1 = 18.0, 68.0, 10.0, 130.0
    qx = np.maximum(np.abs(xx - (cx0 + cx1) * 0.5) - ((cx1 - cx0) * 0.5 - 5.0), 0.0)
    qy = np.maximum(np.abs(yy - (cy0 + cy1) * 0.5) - ((cy1 - cy0) * 0.5 - 5.0), 0.0)
    sdf = np.sqrt(qx * qx + qy * qy) - 5.0
    mask = np.clip(0.5 - sdf / 1.25, 0.0, 1.0)

    canvas = make_soft_shadow(mask, 6, 7, 5.2, 0.70, (3, 5, 12))
    canvas = composite_over(canvas, make_soft_shadow(mask, 2, 3, 2.0, 0.55, (2, 3, 8)))

    edge = np.clip(-sdf, 0.0, 14.0)
    h_map = np.clip(edge / 4.2, 0.0, 1.0) ** 0.74 * 11.0
    h_map -= np.exp(-((edge - 6.0) / 1.1) ** 2) * 2.2
    ccx = (cx0 + cx1) * 0.5
    for rcy in (cy0 + 18.0, cy1 - 18.0):
        rr = np.sqrt((xx - ccx) ** 2 + (yy - rcy) ** 2)
        h_map -= np.exp(-((rr - 5.2) / 1.1) ** 2) * 2.4
        h_map += np.sqrt(np.maximum(0.0, 1.0 - np.clip(rr / 4.6, 0.0, 1.0) ** 2)) * 5.2 * (rr < 4.6)

    normals = height_to_normals(h_map, strength=1.7)
    brush = fbm_2d(h, w, 2.0, 26.0, 3, 631)
    pat = fbm_2d(h, w, 12.0, 12.0, 2, 641) * 0.34
    brass = pbr_shade_brass(normals, mask, xx / w * 0.35, yy / h * 0.35,
                            brush, pat, light_dir=(-0.58, -0.60, 0.55), antique_darkness=0.18)
    canvas = composite_over(canvas, brass)
    return save_tex(canvas, "brass_spine_clip")


def build_brass_bookmark_tabs():
    w, h = 192, 72
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    brush = fbm_2d(h, w, 1.8, 32.0, 3, 601)
    patina = fbm_2d(h, w, 10.0, 14.0, 3, 613) * 0.52

    for style_idx in range(3):
        x0, x1, y0, y1 = 10.0, 188.0, 9.0, 63.0
        mid_y = (y0 + y1) * 0.5
        half_h = (y1 - y0) * 0.5

        if style_idx == 0:
            notch_x = x0 + 18.0 * (1.0 - np.abs(yy - mid_y) / half_h)
            inside = (xx >= notch_x) & (xx <= x1) & (yy >= y0) & (yy <= y1)
        elif style_idx == 1:
            cham = 7.0
            inside = (xx >= x0 + 4.0) & (xx <= x1) & (yy >= y0) & (yy <= y1) & \
                     ((xx - (x0 + 4.0)) + np.minimum(yy - y0, y1 - yy) >= cham)
        else:
            cham = 14.0
            inside = (xx >= x0 + 2.0) & (xx <= x1) & (yy >= y0) & (yy <= y1) & \
                     ((xx - (x0 + 2.0)) + np.minimum(yy - y0, y1 - yy) >= cham)
            hole = (np.abs(xx - (x0 + 22.0)) * 0.85 + np.abs(yy - mid_y)) < 8.5
            inside = inside & (~hole)

        mask = cv2.GaussianBlur(inside.astype(np.float32), (3, 3), 0.6)
        dist = cv2.distanceTransform(inside.astype(np.uint8), cv2.DIST_L2, 5)
        h_map = np.clip(dist / 4.2, 0.0, 1.0) ** 0.72 * 7.5

        groove_ring = np.exp(-((dist - 6.0) / 1.0) ** 2) + 0.7 * np.exp(-((dist - 10.0) / 0.9) ** 2)
        h_map -= groove_ring * 2.4
        if style_idx == 0:
            chev_d = np.abs((xx - (x0 + 28.0)) - 0.65 * np.abs(yy - mid_y))
            h_map -= np.exp(-(chev_d / 1.1) ** 2) * (dist > 6.0) * 2.2
        elif style_idx == 1:
            fret_zone = (xx > x0 + 14.0) & (xx < x0 + 42.0) & (dist > 6.0)
            fret_pat = (np.sin((xx - x0) * 0.75) > 0.2) ^ (np.sin((yy - y0) * 0.75) > 0.2)
            h_map -= fret_zone * fret_pat * 1.8

        normals = height_to_normals(h_map, strength=1.65)
        canvas = make_soft_shadow(mask, 3, 5, 3.8, 0.60, (6, 4, 2))
        brass = pbr_shade_brass(normals, mask, xx / w * 0.5, yy / h * 0.4,
                                brush, patina + groove_ring * 0.35,
                                light_dir=(-0.55, -0.62, 0.56), antique_darkness=0.22 + 0.05 * style_idx)
        canvas = composite_over(canvas, brass)
        save_tex(canvas, f"brass_tab_{style_idx}")

    # Active Bookmark: Ribbed Navy-Blue Grosgrain Swallowtail Ribbon
    rw, rh = 224, 80
    ryy, rxx = np.mgrid[0:rh, 0:rw].astype(np.float32)
    canvas = np.zeros((rh, rw, 4), dtype=np.float32)

    rx0, rx1, ry0, ry1 = 8.0, 218.0, 14.0, 66.0
    rmid = (ry0 + ry1) * 0.5
    rhalf = (ry1 - ry0) * 0.5
    r_notch = rx0 + 20.0 * (1.0 - np.abs(ryy - rmid) / rhalf)
    r_in = (rxx >= r_notch) & (rxx <= rx1) & (ryy >= ry0) & (ryy <= ry1)
    r_mask = cv2.GaussianBlur(r_in.astype(np.float32), (3, 3), 0.6)

    canvas = composite_over(canvas, make_soft_shadow(r_mask, 3, 6, 4.2, 0.65, (6, 4, 2)))

    rib_wave = 0.5 + 0.5 * np.sin(rxx * 2.35)
    selvedge = (np.abs(ryy - (ry0 + 3.5)) < 1.8) | (np.abs(ryy - (ry1 - 3.5)) < 1.8)
    h_rib = rib_wave * 1.8 + selvedge.astype(np.float32) * 1.4
    n_rib = height_to_normals(h_rib, strength=1.35)
    L = np.array([-0.55, -0.58, 0.60], dtype=np.float32)
    L /= np.linalg.norm(L)
    ndotl = np.clip(np.sum(n_rib * L, axis=-1), 0.0, 1.0)

    c_navy_dark = np.array([20.0, 34.0, 62.0], dtype=np.float32)
    c_navy_lit = np.array([54.0, 82.0, 132.0], dtype=np.float32)
    rib_rgb = c_navy_dark + (c_navy_lit - c_navy_dark) * (0.25 + 0.75 * ndotl)[..., None]
    rib_rgb = np.where(selvedge[..., None], rib_rgb * 0.72 + np.array([154.0, 132.0, 86.0]) * 0.42, rib_rgb)
    rib_layer = np.zeros((rh, rw, 4), dtype=np.float32)
    rib_layer[..., :3] = np.clip(rib_rgb, 0, 255)
    rib_layer[..., 3] = r_mask * 255.0
    canvas = composite_over(canvas, rib_layer)
    return save_tex(canvas, "ribbon_bookmark_active")


# ==============================================================================
# 5. Left Column Vintage Serrated Die-Cut Art Deco Train Tickets (512 x 160)
#    & Bottom Stepped Stitched Morocco Leather Pocket Lip (512 x 160)
# ==============================================================================

def draw_ticket_art_deco_frame(img: Image.Image, x0: int, y0: int, stub_x: int, x1: int, y1: int,
                               line_col, soft_col, punched: bool):
    dr = ImageDraw.Draw(img, "RGBA")
    m = 12
    bx0, by0, bx1, by1 = x0 + m, y0 + m, stub_x - 12, y1 - m

    # Outer & inner double Art Deco geometric frame on main ticket body
    dr.rectangle([bx0, by0, bx1, by1], outline=line_col, width=2)
    dr.rectangle([bx0 + 6, by0 + 6, bx1 - 6, by1 - 6], outline=soft_col, width=2)

    # Stepped Art Deco corner labyrinths + diagonal sunburst fan rays in the 4 corners (matching Image 1!)
    cs = 20
    for cx, cy, sx, sy in [(bx0, by0, 1, 1), (bx1, by0, -1, 1), (bx0, by1, 1, -1), (bx1, by1, -1, -1)]:
        dr.rectangle([min(cx, cx + sx * cs), min(cy, cy + sy * cs),
                      max(cx, cx + sx * cs), max(cy, cy + sy * cs)], outline=line_col, width=2)
        cs2 = 12
        dr.rectangle([min(cx, cx + sx * cs2), min(cy, cy + sy * cs2),
                      max(cx, cx + sx * cs2), max(cy, cy + sy * cs2)], outline=soft_col, width=2)
        # Diagonal sunburst fan ticks inside each corner (Image 1 signature detail!)
        dr.line([(cx + sx * cs, cy + sy * 6), (cx + sx * (cs + 10), cy + sy * 16)], fill=soft_col, width=2)
        dr.line([(cx + sx * 6, cy + sy * cs), (cx + sx * 16, cy + sy * (cs + 10))], fill=soft_col, width=2)

    # Top-center & bottom-center concentric diamond medallion flanked by triple chevrons (<<< ◆ >>>)
    mid_x = (bx0 + bx1) // 2
    for cy_edge in (by0 + 3, by1 - 3):
        for dr_x, dr_y, col in [(14, 9, line_col), (8, 5, soft_col)]:
            pts = [(mid_x, cy_edge - dr_y), (mid_x + dr_x, cy_edge),
                   (mid_x, cy_edge + dr_y), (mid_x - dr_x, cy_edge)]
            dr.polygon(pts, outline=col, width=2)
        for side in (-1, 1):
            for k in range(3):
                cx_ch = mid_x + side * (22 + k * 9)
                pts = [(cx_ch - side * 5, cy_edge - 4),
                       (cx_ch, cy_edge),
                       (cx_ch - side * 5, cy_edge + 4)]
                dr.line(pts, fill=soft_col, width=2)

    # Right stub Art Deco double frame + diagonal corner chevrons
    sx0, sy0, sx1, sy1 = stub_x + 12, y0 + m, x1 - m, y1 - m
    if sx1 - sx0 > 18:
        dr.rectangle([sx0, sy0, sx1, sy1], outline=line_col, width=2)
        dr.rectangle([sx0 + 5, sy0 + 5, sx1 - 5, sy1 - 5], outline=soft_col, width=1)
        for cx, cy, dx, dy in [(sx0, sy0, 1, 1), (sx1, sy0, -1, 1), (sx0, sy1, 1, -1), (sx1, sy1, -1, -1)]:
            dr.line([(cx, cy + dy * 14), (cx + dx * 14, cy)], fill=soft_col, width=2)

    # Vertical perforation dots along stub_x
    for py in range(y0 + 22, y1 - 18, 9):
        dr.ellipse([stub_x - 2, py - 2, stub_x + 2, py + 2], fill=line_col)

    # Clean unboxed aged ticket paper interior (100% faithful to Reference Image 1)


def build_single_ticket(name: str, mode: str, seed: int):
    w, h = 512, 160
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)

    margin_x, margin_y = 10.0, 9.0
    x0, y0, x1, y1 = margin_x, margin_y, w - margin_x - 4.0, h - margin_y - 5.0
    tw, th = x1 - x0, y1 - y0
    stub_x = x0 + tw * 0.79
    mid_y = (y0 + y1) * 0.5

    sdf = np.maximum(np.maximum(x0 - xx, xx - x1), np.maximum(y0 - yy, yy - y1))

    tooth_pitch_top = 13.5
    tooth_pitch_side = 13.0
    jitter_t = (fbm_2d(h, w, 6.0, 6.0, 2, seed + 3) - 0.5) * 1.9

    for ty_edge in (y0, y1):
        nx_idx = np.round((xx - x0) / tooth_pitch_top)
        tcx = x0 + nx_idx * tooth_pitch_top
        valid = (tcx > x0 + 10.0) & (tcx < x1 - 10.0) & (np.abs(tcx - stub_x) > 15.0)
        tr = 3.3 + 0.5 * np.sin(nx_idx * 3.7 + seed)
        d_tooth = tr - np.sqrt((xx - tcx) ** 2 + (yy - ty_edge) ** 2)
        sdf = np.where(valid, np.maximum(sdf, d_tooth), sdf)

    for tx_edge in (x0, x1):
        ny_idx = np.round((yy - y0) / tooth_pitch_side)
        tcy = y0 + ny_idx * tooth_pitch_side
        valid = (tcy > y0 + 10.0) & (tcy < y1 - 10.0) & (np.abs(tcy - mid_y) > 18.0)
        tr = 3.5 + 0.5 * np.cos(ny_idx * 2.9 + seed)
        d_tooth = tr - np.sqrt((xx - tx_edge) ** 2 + (yy - tcy) ** 2)
        sdf = np.where(valid, np.maximum(sdf, d_tooth), sdf)

    sdf += jitter_t * 0.85

    side_notch_r = 11.5
    tear_notch_r = 9.5
    for ncx, ncy, nr in [(x0, mid_y, side_notch_r), (x1, mid_y, side_notch_r),
                         (stub_x, y0, tear_notch_r), (stub_x, y1, tear_notch_r)]:
        sdf = np.maximum(sdf, nr - np.sqrt((xx - ncx) ** 2 + (yy - ncy) ** 2))

    stub_cx = (stub_x + 12.0 + x1 - 10.0) * 0.5
    punch_cy = y0 + th * 0.62
    punch_r = 10.5
    d_punch = np.sqrt((xx - stub_cx) ** 2 + (yy - punch_cy) ** 2) - punch_r
    if mode == "gold":
        sdf = np.maximum(sdf, -d_punch)

    mask = np.clip(0.5 - sdf / 1.15, 0.0, 1.0)

    u_loc = np.clip((xx - x0) / tw, 0.0, 1.0)
    v_loc = np.clip((yy - y0) / th, 0.0, 1.0)
    fibers = fbm_2d(h, w, 1.8, 7.5, octaves=3, seed=seed + 17)
    patchy = fbm_2d(h, w, 28.0, 42.0, octaves=4, seed=seed + 31)
    stain_f = fbm_2d(h, w, 36.0, 52.0, octaves=3, seed=seed + 53)
    stain_ring = np.exp(-((stain_f - 0.68) / 0.024) ** 2) * 0.42 + np.clip((stain_f - 0.68) * 2.2, 0.0, 0.22)

    crease_x = x0 + tw * (0.44 + 0.14 * (seed % 3))
    crease = np.exp(-((np.abs((xx - crease_x) + (yy - mid_y) * 0.16 + (fibers - 0.5) * 2.5)) / 2.2) ** 2)

    if mode == "burgundy":
        c_top = np.array([120.0, 49.0, 54.0], dtype=np.float32)
        c_bot = np.array([80.0, 29.0, 34.0], dtype=np.float32)
        c_edge = np.array([44.0, 13.0, 17.0], dtype=np.float32)
        line_col = (218, 178, 108, 232)
        soft_col = (196, 156, 90, 160)
    elif mode == "gold":
        c_top = np.array([248.0, 236.0, 208.0], dtype=np.float32)
        c_bot = np.array([224.0, 198.0, 146.0], dtype=np.float32)
        c_edge = np.array([160.0, 126.0, 72.0], dtype=np.float32)
        line_col = (132, 92, 32, 242)
        soft_col = (162, 118, 50, 175)
    else:
        c_top = np.array([228.0, 210.0, 178.0], dtype=np.float32)
        c_bot = np.array([198.0, 175.0, 138.0], dtype=np.float32)
        c_edge = np.array([136.0, 108.0, 70.0], dtype=np.float32)
        line_col = (88, 66, 38, 228)
        soft_col = (116, 90, 54, 160)

    grad_t = np.clip(0.35 * u_loc + 0.65 * v_loc + (patchy - 0.5) * 0.26, 0.0, 1.0)
    rgb = c_top + (c_bot - c_top) * grad_t[..., None]

    n_paper = height_to_normals(fibers * 1.35 + crease * 0.85, strength=0.82)
    ndotl = np.clip(n_paper[..., 0] * (-0.6) + n_paper[..., 1] * (-0.6) + n_paper[..., 2] * 0.53, 0.0, 1.0)
    rgb *= (0.91 + 0.16 * ndotl)[..., None]

    if mode != "burgundy":
        rgb = rgb * (1.0 - 0.17 * stain_ring[..., None]) + np.array([132.0, 98.0, 58.0]) * (0.13 * stain_ring[..., None])
        rgb += crease[..., None] * np.array([9.0, 8.0, 6.0])
    else:
        rgb = rgb * (1.0 - 0.15 * stain_ring[..., None])
        rgb += crease[..., None] * np.array([10.0, 6.0, 7.0])

    edge_d = np.clip(-sdf, 0.0, 22.0)
    rim_age = (1.0 - edge_d / 22.0) ** 2.1 * (0.55 + 0.45 * patchy)
    rgb = rgb * (1.0 - 0.52 * rim_age[..., None]) + c_edge * (0.52 * rim_age[..., None])

    edge_lip = np.exp(-((edge_d - 1.2) / 1.1) ** 2)
    is_tl = ((xx - (x0 + x1) * 0.5) * 0.3 + (yy - mid_y) * 0.7) < 0
    rgb += np.where(is_tl, 1.0, -0.7)[..., None] * edge_lip[..., None] * 16.0

    sh_off = 6 if mode == "gold" else 4
    canvas = make_soft_shadow(mask, sh_off, sh_off + 1, 4.5 if mode == "gold" else 3.2,
                              0.68 if mode == "gold" else 0.54, (2, 4, 10))

    paper_layer = np.zeros((h, w, 4), dtype=np.float32)
    paper_layer[..., :3] = np.clip(rgb, 0, 255)
    paper_layer[..., 3] = mask * 255.0

    p_img = Image.fromarray(paper_layer.astype(np.uint8), "RGBA")
    draw_ticket_art_deco_frame(p_img, int(x0), int(y0), int(stub_x), int(x1), int(y1),
                               line_col, soft_col, punched=(mode == "gold"))

    dr = ImageDraw.Draw(p_img, "RGBA")
    scx_i, pcy_i, pr_i = int(round(stub_cx)), int(round(punch_cy)), int(round(punch_r))
    if mode == "gold":
        dr.ellipse([scx_i - pr_i - 1, pcy_i - pr_i - 1, scx_i + pr_i + 1, pcy_i + pr_i + 1],
                   outline=(104, 72, 26, 220), width=2)
    else:
        dr.ellipse([scx_i - 8, pcy_i - 8, scx_i + 8, pcy_i + 8], outline=soft_col, width=1)

    canvas = composite_over(canvas, np.array(p_img, dtype=np.float32))
    return save_tex(canvas, name)


def build_leather_pocket_lip():
    w, h = 512, 160
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    u = xx / w

    t_step = np.clip((u - 0.43) / 0.14, 0.0, 1.0)
    smooth_s = t_step * t_step * (3.0 - 2.0 * t_step)
    top_y = 34.0 + 40.0 * smooth_s

    sdf = top_y - yy
    pocket_mask = np.clip(0.5 - sdf / 1.3, 0.0, 1.0)

    canvas = make_soft_shadow(pocket_mask, 0, -9, 7.5, 0.74, (2, 4, 10))
    canvas = composite_over(canvas, make_soft_shadow(pocket_mask, 0, -3, 2.8, 0.68, (1, 3, 8)))

    height, _ = generate_pebble_leather_rgb_normals(h, w, seed=709)
    lip_d = yy - top_y
    roll = np.exp(-((lip_d - 3.0) / 2.4) ** 2) * 3.2 - np.exp(-((lip_d - 11.0) / 1.6) ** 2) * 1.9
    normals = height_to_normals(height + roll, strength=1.35)

    L = np.array([-0.52, -0.64, 0.56], dtype=np.float32)
    L /= np.linalg.norm(L)
    ndotl = np.clip(np.sum(normals * L, axis=-1), 0.0, 1.0)

    c_base = np.array([17.0, 27.0, 46.0], dtype=np.float32)
    c_lit = np.array([42.0, 60.0, 92.0], dtype=np.float32)
    rgb = c_base + (c_lit - c_base) * (ndotl * (0.95 - 0.20 * u))[..., None]

    cut_edge = np.exp(-(lip_d / 1.4) ** 2)
    lip_hi = np.exp(-((lip_d - 2.4) / 1.4) ** 2)
    rgb *= (1.0 - 0.62 * cut_edge)[..., None]
    rgb += lip_hi[..., None] * np.array([34.0, 44.0, 62.0])

    pocket_rgba = np.zeros((h, w, 4), dtype=np.float32)
    pocket_rgba[..., :3] = np.clip(rgb, 0, 255)
    pocket_rgba[..., 3] = pocket_mask * 255.0

    p_img = Image.fromarray(pocket_rgba.astype(np.uint8), "RGBA")
    dr = ImageDraw.Draw(p_img, "RGBA")
    x_cur = 12.0
    while x_cur + 7.0 < w - 12.0:
        x_next = x_cur + 6.5
        idx0 = min(w - 1, int(round(x_cur)))
        idx1 = min(w - 1, int(round(x_next)))
        sy0 = top_y[0, idx0] + 11.0
        sy1 = top_y[0, idx1] + 11.0
        dr.ellipse([x_cur - 1, sy0 - 1, x_cur + 1, sy0 + 1], fill=(5, 8, 15, 220))
        dr.ellipse([x_next - 1, sy1 - 1, x_next + 1, sy1 + 1], fill=(5, 8, 15, 220))
        dr.line([(x_cur, sy0 + 1), (x_next, sy1 + 1)], fill=(7, 10, 18, 180), width=2)
        dr.line([(x_cur, sy0), (x_next, sy1)], fill=(184, 152, 96, 232), width=2)
        x_cur += 12.0

    canvas = composite_over(canvas, np.array(p_img, dtype=np.float32))
    return save_tex(canvas, "leather_pocket_lip")


# ==============================================================================
# 6. Top Sculpted 5-Stepped Sunburst Cast-Brass Clipboard Clamp (512 x 224)
# ==============================================================================

def build_brass_clipboard_clamp():
    w, h = 512, 224
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    cx = w * 0.5
    dx = np.abs(xx - cx)

    brush = fbm_2d(h, w, 2.0, 34.0, 3, 811)
    patina = fbm_2d(h, w, 14.0, 18.0, 3, 823) * 0.55
    canvas = np.zeros((h, w, 4), dtype=np.float32)

    rear_outer = (dx <= 154.0) & (yy >= 80.0) & (yy <= 122.0) & ((dx - 146.0) + np.maximum(0.0, 88.0 - yy) <= 8.0)
    rear_cut = (dx <= 122.0) & (yy >= 93.0) & (yy <= 112.0)
    brackets = (np.abs(dx - 110.0) <= 13.0) & (yy >= 72.0) & (yy <= 128.0)
    rear_solid = (rear_outer & (~rear_cut)) | brackets
    rear_mask = cv2.GaussianBlur(rear_solid.astype(np.float32), (3, 3), 0.65)

    canvas = composite_over(canvas, make_soft_shadow(rear_mask, 4, 10, 7.0, 0.55, (10, 7, 3)))
    rear_dist = cv2.distanceTransform(rear_solid.astype(np.uint8), cv2.DIST_L2, 5)
    rear_h = np.clip(rear_dist / 4.5, 0.0, 1.0) ** 0.7 * 8.0
    rear_n = height_to_normals(rear_h, strength=1.6)
    rear_rgba = pbr_shade_brass(rear_n, rear_mask, xx / w, yy / h, brush, patina + 0.35,
                                light_dir=(-0.55, -0.65, 0.52), antique_darkness=0.58)
    canvas = composite_over(canvas, rear_rgba)

    jaw_y0, jaw_y1 = 124.0, 184.0
    t_jaw = np.clip((yy - jaw_y0) / (jaw_y1 - jaw_y0), 0.0, 1.0)
    jaw_half_w = 132.0 + 84.0 * (np.sin(np.clip(t_jaw * 1.25, 0.0, 1.0) * math.pi * 0.5) ** 1.3)
    bot_round = np.maximum(0.0, yy - (jaw_y1 - 12.0)) / 12.0
    jaw_half_w -= 12.0 * (1.0 - np.sqrt(np.maximum(0.0, 1.0 - bot_round * bot_round)))
    in_jaw = (yy >= jaw_y0) & (yy <= jaw_y1) & (dx <= jaw_half_w)

    fan_oy = 154.0
    f_dx = xx - cx
    f_dy = fan_oy - yy
    f_r = np.sqrt(f_dx * f_dx + f_dy * f_dy)
    f_ang = np.abs(np.arctan2(f_dx, np.maximum(1.0, f_dy)))

    tier0 = (f_ang <= 0.135) & (f_r <= 140.0) & (yy <= fan_oy)
    tier1 = (f_ang > 0.135) & (f_ang <= 0.275) & (f_r <= 122.0) & (yy <= fan_oy)
    tier2 = (f_ang > 0.275) & (f_ang <= 0.425) & (f_r <= 103.0) & (yy <= fan_oy)
    tier3 = (f_ang > 0.425) & (f_ang <= 0.575) & (f_r <= 84.0) & (yy <= fan_oy)
    in_fan = tier0 | tier1 | tier2 | tier3

    front_solid = in_jaw | in_fan
    front_mask = cv2.GaussianBlur(front_solid.astype(np.float32), (3, 3), 0.65)

    canvas = composite_over(canvas, make_soft_shadow(front_mask, 4, 13, 9.5, 0.54, (28, 19, 8)))
    canvas = composite_over(canvas, make_soft_shadow(front_mask, 2, 5, 3.5, 0.52, (20, 13, 5)))

    f_dist = cv2.distanceTransform(front_solid.astype(np.uint8), cv2.DIST_L2, 5)
    h_front = np.clip(f_dist / 6.5, 0.0, 1.0) ** 0.68 * 12.0

    jaw_camber = np.sin(np.clip(t_jaw, 0.0, 1.0) * math.pi) * 6.5 * in_jaw
    bottom_lip = np.exp(-((yy - (jaw_y1 - 6.5)) / 3.2) ** 2) * 5.0 * in_jaw
    bottom_groove = -np.exp(-((yy - (jaw_y1 - 14.0)) / 2.2) ** 2) * 3.2 * in_jaw
    h_front += jaw_camber + bottom_lip + bottom_groove

    fan_boost = (tier0 * 6.0 + tier1 * 4.8 + tier2 * 3.6 + tier3 * 2.4).astype(np.float32)
    ray_grooves = np.zeros_like(h_front)
    for b_ang in (0.0, 0.135, 0.275, 0.425):
        arc_dist = np.abs(f_ang - b_ang) * f_r
        w_g = 1.6 if b_ang == 0.0 else 2.2
        d_g = 2.6 if b_ang == 0.0 else 4.5
        ray_grooves += np.exp(-(arc_dist / w_g) ** 2) * d_g * in_fan
    h_front += fan_boost - ray_grooves

    boss_d = np.abs(f_dx) * 0.72 + np.abs(yy - 148.0) * 1.15
    in_boss = boss_d <= 26.0
    h_front += np.clip((26.0 - boss_d) / 5.0, 0.0, 1.0) * 5.5 * in_boss
    h_front -= np.exp(-((boss_d - 24.5) / 1.5) ** 2) * 3.0

    front_n = height_to_normals(h_front, strength=1.65)
    extra_patina = np.clip(patina + ray_grooves * 0.12 + np.maximum(0.0, -bottom_groove) * 0.12, 0.0, 1.0)
    front_rgba = pbr_shade_brass(front_n, front_mask, xx / w * 0.55 + 0.15, yy / h * 0.55,
                                 brush, extra_patina, light_dir=(-0.56, -0.62, 0.55), antique_darkness=0.42)
    canvas = composite_over(canvas, front_rgba)
    return save_tex(canvas, "brass_clipboard_clamp")


# ==============================================================================
# 7. Stacked Cotton-Rag Dossier Paper Sheet + Postmark + Stamp + Plaques + Coupons
# ==============================================================================

def draw_dossier_art_deco_border(img: Image.Image, x0: int, y0: int, x1: int, y1: int):
    dr = ImageDraw.Draw(img, "RGBA")
    c_dark = (104, 82, 50, 224)
    c_mid = (128, 102, 64, 175)
    c_soft = (146, 118, 76, 120)

    m1, m2, m3 = 22, 30, 36
    bx0, by0, bx1, by1 = x0 + m1, y0 + m1, x1 - m1, y1 - m1

    dr.rectangle([bx0, by0, bx1, by1], outline=c_dark, width=2)
    dr.rectangle([x0 + m2, y0 + m2, x1 - m2, y1 - m2], outline=c_mid, width=2)
    dr.rectangle([x0 + m3, y0 + m3, x1 - m3, y1 - m3], outline=c_soft, width=1)

    cs = 54
    for cx, cy, sx, sy in [(bx0, by0, 1, 1), (bx1, by0, -1, 1), (bx0, by1, 1, -1), (bx1, by1, -1, -1)]:
        for s_box, col, lw in [(cs, c_dark, 2), (int(cs * 0.72), c_dark, 2),
                               (int(cs * 0.46), c_mid, 2), (int(cs * 0.22), c_mid, 2)]:
            dr.rectangle([min(cx, cx + sx * s_box), min(cy, cy + sy * s_box),
                          max(cx, cx + sx * s_box), max(cy, cy + sy * s_box)], outline=col, width=lw)
        w_ext, w_th = int(cs * 1.38), 14
        dr.rectangle([min(cx + sx * cs, cx + sx * w_ext), min(cy, cy + sy * w_th),
                      max(cx + sx * cs, cx + sx * w_ext), max(cy, cy + sy * w_th)], outline=c_mid, width=2)
        dr.rectangle([min(cx, cx + sx * w_th), min(cy + sy * cs, cy + sy * w_ext),
                      max(cx, cx + sx * w_th), max(cy + sy * cs, cy + sy * w_ext)], outline=c_mid, width=2)

    mid_y = (by0 + by1) // 2
    for cx_side, sx in [(bx0, 1), (bx1, -1)]:
        for span, depth, col, lw in [(34, 24, c_dark, 2), (22, 15, c_mid, 2), (11, 7, c_soft, 2)]:
            dr.line([(cx_side, mid_y - span), (cx_side + sx * depth, mid_y), (cx_side, mid_y + span)],
                    fill=col, width=lw)

    mid_x = (bx0 + bx1) // 2
    for span, depth, col, lw in [(38, 24, c_dark, 2), (25, 15, c_mid, 2), (12, 7, c_soft, 2)]:
        dr.line([(mid_x - span, by1), (mid_x, by1 - depth), (mid_x + span, by1)], fill=col, width=lw)


def build_dossier_sheet():
    S = 1024
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    canvas = np.zeros((S, S, 4), dtype=np.float32)

    fibers = fbm_2d(S, S, 2.2, 6.0, octaves=3, seed=907)
    patchy = fbm_2d(S, S, 70.0, 70.0, octaves=3, seed=919)
    deckle = (fbm_2d(S, S, 8.0, 8.0, octaves=2, seed=929) - 0.5) * 2.2

    def make_sheet_layer(x0, y0, x1, y1, tilt_rad, c_top, c_bot, sh_ox, sh_oy, sh_blur, sh_op):
        cx_s, cy_s = (x0 + x1) * 0.5, (y0 + y1) * 0.5
        hw, hh = (x1 - x0) * 0.5, (y1 - y0) * 0.5
        ca, sa = math.cos(tilt_rad), math.sin(tilt_rad)
        lx = (xx - cx_s) * ca + (yy - cy_s) * sa
        ly = -(xx - cx_s) * sa + (yy - cy_s) * ca
        sdf = np.maximum(np.abs(lx) - hw, np.abs(ly) - hh) + deckle * 0.75
        mask = np.clip(0.5 - sdf / 1.2, 0.0, 1.0)

        u_s = np.clip((lx + hw) / (2.0 * hw), 0.0, 1.0)
        v_s = np.clip((ly + hh) / (2.0 * hh), 0.0, 1.0)
        t = np.clip(0.38 * u_s + 0.62 * v_s + (patchy - 0.5) * 0.14, 0.0, 1.0)
        rgb = (c_top + (c_bot - c_top) * t[..., None]) * (0.965 + 0.07 * fibers)[..., None]

        ed = np.clip(-sdf, 0.0, 26.0)
        rim = (1.0 - ed / 26.0) ** 2.2 * 0.24
        rgb = rgb * (1.0 - rim[..., None]) + np.array([156.0, 132.0, 96.0]) * rim[..., None]

        sh = make_soft_shadow(mask, sh_ox, sh_oy, sh_blur, sh_op, (3, 5, 12))
        layer = np.zeros((S, S, 4), dtype=np.float32)
        layer[..., :3] = np.clip(rgb, 0, 255)
        layer[..., 3] = mask * 255.0
        return sh, layer

    sh3, l3 = make_sheet_layer(22, 22, S - 10, S - 10, 0.011,
                               np.array([208.0, 193.0, 166.0]), np.array([186.0, 169.0, 139.0]),
                               8, 10, 9.0, 0.60)
    canvas = composite_over(canvas, sh3)
    canvas = composite_over(canvas, l3)

    sh2, l2 = make_sheet_layer(16, 12, S - 16, S - 16, -0.007,
                               np.array([224.0, 211.0, 187.0]), np.array([204.0, 188.0, 160.0]),
                               4, 5, 4.5, 0.44)
    canvas = composite_over(canvas, sh2)
    canvas = composite_over(canvas, l2)

    mx0, my0, mx1, my1 = 12, 16, S - 24, S - 22
    sh1, l1 = make_sheet_layer(mx0, my0, mx1, my1, 0.0,
                               np.array([240.0, 232.0, 215.0]), np.array([223.0, 211.0, 189.0]),
                               3, 4, 3.5, 0.38)
    canvas = composite_over(canvas, sh1)

    main_img = Image.fromarray(l1.astype(np.uint8), "RGBA")
    draw_dossier_art_deco_border(main_img, mx0, my0, mx1, my1)
    canvas = composite_over(canvas, np.array(main_img, dtype=np.float32))
    return save_tex(canvas, "dossier_sheet")


def build_postmark_red():
    w, h = 360, 180
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dr = ImageDraw.Draw(img, "RGBA")

    cx, cy, R = 266, 90, 68
    ink = (168, 48, 38, 222)
    ink_soft = (168, 48, 38, 188)

    dr.ellipse([cx - R, cy - R, cx + R, cy + R], outline=ink, width=3)
    r2 = int(R * 0.84)
    dr.ellipse([cx - r2, cy - r2, cx + r2, cy + r2], outline=ink_soft, width=2)
    r3 = int(R * 0.62)
    dr.ellipse([cx - r3, cy - r3, cx + r3, cy + r3], outline=ink, width=2)

    d1, d2, d3 = int(R * 0.56), int(R * 0.34), int(R * 0.16)
    for d, lw in [(d1, 3), (d2, 2), (d3, 2)]:
        dr.polygon([(cx, cy - d), (cx + d, cy), (cx, cy + d), (cx - d, cy)], outline=ink, width=lw)
    s_diag = int(R * 0.30)
    dr.rectangle([cx - s_diag, cy - s_diag, cx + s_diag, cy + s_diag], outline=ink_soft, width=2)
    dr.line([(cx - d1, cy), (cx + d1, cy)], fill=ink_soft, width=2)
    dr.line([(cx, cy - d1), (cx, cy + d1)], fill=ink_soft, width=2)

    for deg in range(0, 360, 15):
        if 145 <= deg <= 215:
            continue
        rad = math.radians(deg)
        dr.line([(cx + math.cos(rad) * (r2 + 3), cy + math.sin(rad) * (r2 + 3)),
                 (cx + math.cos(rad) * (R - 4), cy + math.sin(rad) * (R - 4))], fill=ink_soft, width=2)

    for i in range(4):
        base_y = cy + (i - 1.5) * 19.0
        pts = []
        for x in range(14, cx - r3 + 6, 3):
            if (x - cx) ** 2 + (base_y - cy) ** 2 < (r2 - 2) ** 2:
                break
            pts.append((x, base_y + math.sin((x - 14) * 0.082) * 6.5))
        if len(pts) >= 2:
            dr.line(pts, fill=ink, width=3)

    arr = np.array(img, dtype=np.float32)
    grain = fbm_2d(h, w, 2.2, 2.2, octaves=3, seed=1013)
    fine = value_noise_2d(h, w, 1.0, 1.0, seed=1021)
    arr[..., 3] *= np.clip(0.45 + 0.72 * grain + 0.25 * fine, 0.22, 1.0)
    return save_tex(arr, "postmark_red")


def build_wax_seal():
    S = 128
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32)
    cx, cy = S * 0.5, S * 0.5
    dx, dy = xx - cx, yy - cy
    r = np.sqrt(dx * dx + dy * dy)
    ang = np.arctan2(dy, dx)

    wobble = 2.6 * np.sin(ang * 5.0 + 0.6) + 1.5 * np.cos(ang * 8.0 - 1.1) + 0.9 * np.sin(ang * 13.0)
    outer_r = 52.0 + wobble
    sdf = r - outer_r
    mask = np.clip(0.5 - sdf / 1.3, 0.0, 1.0)

    rn = r / np.maximum(1.0, outer_r)
    bolster = np.exp(-((rn - 0.84) / 0.11) ** 2) * 14.0
    well = (rn < 0.74).astype(np.float32) * 4.5
    inner_ring = np.exp(-((r - 36.0) / 1.6) ** 2) * 4.0
    wax_tex = fbm_2d(S, S, 6.0, 6.0, 2, 1103) * 1.2
    h_wax = (bolster + well + inner_ring + wax_tex) * mask

    normals = height_to_normals(h_wax, strength=1.55)
    L = np.array([-0.58, -0.60, 0.55], dtype=np.float32)
    L /= np.linalg.norm(L)
    H = L + np.array([0.0, 0.0, 1.0], dtype=np.float32)
    H /= np.linalg.norm(H)
    ndotl = np.clip(np.sum(normals * L, axis=-1), 0.0, 1.0)
    ndoth = np.clip(np.sum(normals * H, axis=-1), 0.0, 1.0)

    lum = (115.0 + 115.0 * ndotl) + (ndoth ** 18.0) * 95.0
    rgb = np.stack([lum, lum, lum], axis=-1)
    ring_w = np.exp(-((r - 36.0) / 1.6) ** 2)
    rgb = rgb * (1.0 - 0.35 * ring_w[..., None]) + np.array([255.0, 232.0, 172.0]) * (0.55 * ring_w[..., None])

    canvas = make_soft_shadow(mask, 3, 4, 3.8, 0.56, (16, 10, 4))
    layer = np.zeros((S, S, 4), dtype=np.float32)
    layer[..., :3] = np.clip(rgb, 0, 255)
    layer[..., 3] = mask * 255.0
    canvas = composite_over(canvas, layer)
    return save_tex(canvas, "wax_seal")


def build_postage_stamp_frame():
    w, h = 256, 288
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    x0, y0, x1, y1 = 12.0, 12.0, w - 16.0, h - 16.0
    sdf = np.maximum(np.maximum(x0 - xx, xx - x1), np.maximum(y0 - yy, yy - y1))

    pitch, pr = 18.0, 5.4
    for ty in (y0, y1):
        k = np.round((xx - x0) / pitch)
        tcx = x0 + k * pitch
        valid = (tcx >= x0 + 6.0) & (tcx <= x1 - 6.0)
        sdf = np.where(valid, np.maximum(sdf, pr - np.sqrt((xx - tcx) ** 2 + (yy - ty) ** 2)), sdf)
    for tx in (x0, x1):
        k = np.round((yy - y0) / pitch)
        tcy = y0 + k * pitch
        valid = (tcy >= y0 + 6.0) & (tcy <= y1 - 6.0)
        sdf = np.where(valid, np.maximum(sdf, pr - np.sqrt((xx - tx) ** 2 + (yy - tcy) ** 2)), sdf)

    mask = np.clip(0.5 - sdf / 1.15, 0.0, 1.0)
    fibers = fbm_2d(h, w, 2.0, 5.0, 3, 1151)
    u = np.clip((xx - x0) / (x1 - x0), 0, 1)
    v = np.clip((yy - y0) / (y1 - y0), 0, 1)

    c_top = np.array([250.0, 243.0, 226.0], dtype=np.float32)
    c_bot = np.array([228.0, 214.0, 186.0], dtype=np.float32)
    rgb = (c_top + (c_bot - c_top) * (0.4 * u + 0.6 * v)[..., None]) * (0.96 + 0.08 * fibers)[..., None]

    ed = np.clip(-sdf, 0.0, 14.0)
    rim = (1.0 - ed / 14.0) ** 2.0 * 0.25
    rgb = rgb * (1.0 - rim[..., None]) + np.array([152.0, 126.0, 86.0]) * rim[..., None]

    canvas = make_soft_shadow(mask, 4, 6, 4.5, 0.45, (32, 22, 10))
    layer = np.zeros((h, w, 4), dtype=np.float32)
    layer[..., :3] = np.clip(rgb, 0, 255)
    layer[..., 3] = mask * 255.0
    canvas = composite_over(canvas, layer)
    return save_tex(canvas, "postage_stamp_frame")


def build_item_card_deco():
    w, h = 384, 160
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    x0, y0, x1, y1 = 8.0, 7.0, w - 12.0, h - 13.0
    rad = 8.0
    cx_c, cy_c = (x0 + x1) * 0.5, (y0 + y1) * 0.5
    hw, hh = (x1 - x0) * 0.5, (y1 - y0) * 0.5

    qx = np.maximum(np.abs(xx - cx_c) - (hw - rad), 0.0)
    qy = np.maximum(np.abs(yy - cy_c) - (hh - rad), 0.0)
    sdf = np.sqrt(qx * qx + qy * qy) + np.minimum(np.maximum(np.abs(xx - cx_c) - (hw - rad),
                                                             np.abs(yy - cy_c) - (hh - rad)), 0.0) - rad
    mask = np.clip(0.5 - sdf / 1.15, 0.0, 1.0)

    fibers = fbm_2d(h, w, 2.0, 6.0, 3, 1201)
    patchy = fbm_2d(h, w, 30.0, 40.0, 2, 1213)
    u = np.clip((xx - x0) / (x1 - x0), 0, 1)
    v = np.clip((yy - y0) / (y1 - y0), 0, 1)

    c_top = np.array([239.0, 229.0, 208.0], dtype=np.float32)
    c_bot = np.array([218.0, 204.0, 178.0], dtype=np.float32)
    rgb = (c_top + (c_bot - c_top) * (0.35 * u + 0.65 * v + (patchy - 0.5) * 0.12)[..., None]) * (0.96 + 0.08 * fibers)[..., None]

    ed = np.clip(-sdf, 0.0, 12.0)
    lip = np.exp(-((ed - 1.3) / 1.1) ** 2)
    is_tl = ((xx - cx_c) * 0.35 + (yy - cy_c) * 0.65) < 0
    rgb += np.where(is_tl, 16.0, -14.0)[..., None] * lip[..., None]

    canvas = make_soft_shadow(mask, 4, 6, 4.8, 0.42, (46, 33, 16))
    canvas = composite_over(canvas, make_soft_shadow(mask, 1, 2, 1.8, 0.32, (36, 24, 10)))

    layer = np.zeros((h, w, 4), dtype=np.float32)
    layer[..., :3] = np.clip(rgb, 0, 255)
    layer[..., 3] = mask * 255.0

    img = Image.fromarray(layer.astype(np.uint8), "RGBA")
    dr = ImageDraw.Draw(img, "RGBA")
    c_dark = (106, 84, 50, 226)
    c_mid = (132, 106, 66, 175)

    bx0, by0, bx1, by1 = int(x0) + 9, int(y0) + 9, int(x1) - 9, int(y1) - 9
    dr.rectangle([bx0, by0, bx1, by1], outline=c_dark, width=2)
    dr.rectangle([bx0 + 5, by0 + 5, bx1 - 5, by1 - 5], outline=c_mid, width=2)

    cs = 18
    for cx, cy, sx, sy in [(bx0, by0, 1, 1), (bx1, by0, -1, 1), (bx0, by1, 1, -1), (bx1, by1, -1, -1)]:
        for sb, col in [(cs, c_dark), (11, c_mid), (5, c_mid)]:
            dr.rectangle([min(cx, cx + sx * sb), min(cy, cy + sy * sb),
                          max(cx, cx + sx * sb), max(cy, cy + sy * sb)], outline=col, width=2)

    canvas = composite_over(canvas, np.array(img, dtype=np.float32))
    return save_tex(canvas, "item_card_deco")


def build_coupon_strip_deco():
    w, h = 768, 112
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    x0, y0, x1, y1 = 8.0, 7.0, w - 12.0, h - 11.0
    tw, th = x1 - x0, y1 - y0
    mid_y = (y0 + y1) * 0.5

    sdf = np.maximum(np.maximum(x0 - xx, xx - x1), np.maximum(y0 - yy, yy - y1))

    for tx in (x0, x1):
        sdf = np.maximum(sdf, 10.5 - np.sqrt((xx - tx) ** 2 + (yy - mid_y) ** 2))
        for off in (-26.0, 26.0):
            sdf = np.maximum(sdf, 3.5 - np.sqrt((xx - tx) ** 2 + (yy - (mid_y + off)) ** 2))

    seg_w = tw / 4.0
    for i in range(1, 4):
        sx = x0 + i * seg_w
        for ty in (y0, y1):
            sdf = np.maximum(sdf, 7.5 - np.sqrt((xx - sx) ** 2 + (yy - ty) ** 2))

    for nick_x, nick_w, nick_d in [(x0 + seg_w * 0.82, 4.5, 8.5), (x0 + seg_w * 2.86, 5.0, 9.5)]:
        d_nick = nick_d * (1.0 - np.abs(xx - nick_x) / nick_w) - (yy - y0)
        sdf = np.where(np.abs(xx - nick_x) < nick_w, np.maximum(sdf, d_nick), sdf)

    mask = np.clip(0.5 - sdf / 1.15, 0.0, 1.0)
    fibers = fbm_2d(h, w, 1.8, 7.0, 3, 1301)
    patchy = fbm_2d(h, w, 24.0, 36.0, 3, 1319)
    u = np.clip((xx - x0) / tw, 0, 1)
    v = np.clip((yy - y0) / th, 0, 1)

    c_top = np.array([237.0, 226.0, 203.0], dtype=np.float32)
    c_bot = np.array([213.0, 198.0, 169.0], dtype=np.float32)
    rgb = (c_top + (c_bot - c_top) * (0.3 * u + 0.7 * v + (patchy - 0.5) * 0.16)[..., None]) * (0.95 + 0.09 * fibers)[..., None]

    for fx in (x0 + seg_w * 0.82, x0 + seg_w * 2.86):
        cr = np.exp(-((xx - fx + (yy - mid_y) * 0.12) / 1.8) ** 2)
        rgb = rgb * (1.0 - 0.12 * cr[..., None]) + np.array([150.0, 124.0, 86.0]) * (0.12 * cr[..., None])

    canvas = make_soft_shadow(mask, 3, 5, 4.2, 0.40, (46, 33, 16))
    layer = np.zeros((h, w, 4), dtype=np.float32)
    layer[..., :3] = np.clip(rgb, 0, 255)
    layer[..., 3] = mask * 255.0

    img = Image.fromarray(layer.astype(np.uint8), "RGBA")
    dr = ImageDraw.Draw(img, "RGBA")
    c_dark = (106, 84, 50, 220)
    c_mid = (134, 108, 68, 165)

    for i in range(4):
        sx0 = int(round(x0 + i * seg_w)) + 9
        sx1 = int(round(x0 + (i + 1) * seg_w)) - 9
        sy0, sy1 = int(y0) + 8, int(y1) - 8
        dr.rectangle([sx0, sy0, sx1, sy1], outline=c_dark, width=2)
        dr.rectangle([sx0 + 4, sy0 + 4, sx1 - 4, sy1 - 4], outline=c_mid, width=1)
        if i > 0:
            px = int(round(x0 + i * seg_w))
            for py in range(int(y0) + 14, int(y1) - 10, 7):
                dr.ellipse([px - 2, py - 2, px + 2, py + 2], fill=c_dark)

    canvas = composite_over(canvas, np.array(img, dtype=np.float32))
    return save_tex(canvas, "coupon_strip_deco")


# ==============================================================================
# 8. Sculpted Brushed-Brass Plaque Buttons & Distressed Rubber Stamp Frames
# ==============================================================================

def build_ui_controls_and_stamps():
    # A) Brushed-brass & inlaid navy-enamel header plaque button (256 x 64) + square button (64 x 64)
    for name, w, h, primary in [("brass_plate_btn", 256, 64, False),
                                ("brass_plate_btn_lit", 256, 64, True),
                                ("brass_square_btn", 64, 64, False)]:
        yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
        x0, y0, x1, y1 = 4.0, 4.0, w - 6.0, h - 7.0
        cham = 9.0
        cx, cy = (x0 + x1) * 0.5, (y0 + y1) * 0.5
        hw, hh = (x1 - x0) * 0.5, (y1 - y0) * 0.5
        dx = np.abs(xx - cx)
        dy = np.abs(yy - cy)
        sdf = np.maximum(np.maximum(dx - hw, dy - hh), (dx - (hw - cham) + dy - (hh - cham)) / math.sqrt(2.0))
        mask = np.clip(0.5 - sdf / 1.15, 0.0, 1.0)

        canvas = make_soft_shadow(mask, 2, 4, 3.0, 0.58, (5, 3, 2))
        ed = np.clip(-sdf, 0.0, 16.0)
        brush = fbm_2d(h, w, 1.8, 28.0, 3, 1409)
        pat = fbm_2d(h, w, 10.0, 14.0, 2, 1423) * 0.40

        if primary:
            # Full solid brushed antique gold-brass plaque
            h_map = np.clip(ed / 5.0, 0.0, 1.0) ** 0.72 * 8.5 - np.exp(-((ed - 7.0) / 1.1) ** 2) * 2.0
            if w > 100:
                for rx in (x0 + 14.0, x1 - 14.0):
                    rr = np.sqrt((xx - rx) ** 2 + (yy - cy) ** 2)
                    h_map += np.sqrt(np.maximum(0.0, 1.0 - np.clip(rr / 3.8, 0, 1) ** 2)) * 4.0 * (rr < 3.8)
            n_m = height_to_normals(h_map, strength=1.6)
            layer = pbr_shade_brass(n_m, mask, xx / w * 0.4, yy / h * 0.4, brush, pat, antique_darkness=0.20)
        else:
            # Cast-brass outer bezel + deep Prussian enamel/leather inlay center!
            rim_mask = (ed <= 6.2)
            h_map = np.clip(ed / 3.8, 0.0, 1.0) ** 0.75 * 7.5 - np.exp(-((ed - 5.8) / 1.1) ** 2) * 3.2
            if w > 100:
                for rx in (x0 + 13.0, x1 - 13.0):
                    rr = np.sqrt((xx - rx) ** 2 + (yy - cy) ** 2)
                    h_map += np.sqrt(np.maximum(0.0, 1.0 - np.clip(rr / 3.2, 0, 1) ** 2)) * 3.5 * (rr < 3.2)
            n_m = height_to_normals(h_map, strength=1.65)
            brass_bezel = pbr_shade_brass(n_m, mask, xx / w * 0.45, yy / h * 0.45, brush, pat, antique_darkness=0.28)

            inlay_t = np.clip((ed - 5.2) / 1.4, 0.0, 1.0)
            v_loc = np.clip((yy - y0) / (y1 - y0), 0.0, 1.0)
            inlay_rgb = np.array([29.0, 44.0, 72.0]) * (1.0 - v_loc[..., None] * 0.42) * (0.94 + 0.12 * brush[..., None])
            layer = brass_bezel.copy()
            layer[..., :3] = brass_bezel[..., :3] * (1.0 - inlay_t[..., None]) + inlay_rgb * inlay_t[..., None]

        canvas = composite_over(canvas, layer)
        save_tex(canvas, name)

    # B) Distressed double-border rubber stamp plaque (white grayscale ink so vertex color tints red or steel-blue!)
    sw, sh = 224, 88
    img = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    dr = ImageDraw.Draw(img, "RGBA")
    dr.rounded_rectangle([6, 6, sw - 6, sh - 6], radius=6, outline=(255, 255, 255, 236), width=4)
    dr.rounded_rectangle([13, 13, sw - 13, sh - 13], radius=3, outline=(255, 255, 255, 195), width=2)
    arr = np.array(img, dtype=np.float32)
    grain = fbm_2d(sh, sw, 2.2, 2.2, octaves=3, seed=1511)
    fine = value_noise_2d(sh, sw, 1.0, 1.0, seed=1523)
    arr[..., 3] *= np.clip(0.42 + 0.75 * grain + 0.25 * fine, 0.18, 1.0)
    save_tex(arr, "rubber_stamp_frame")


def build_contact_sheet():
    desk = build_walnut_desk().copy()
    lamp = build_brass_desk_lamp()
    board = build_leather_board()
    spine = build_ledger_spine()
    corners = build_brass_corners()
    strap = build_leather_spine_strap()
    clasp = build_brass_clasp_deco()
    sclip = build_brass_spine_clip()
    build_brass_bookmark_tabs()
    t_iv_a = build_single_ticket("ticket_ivory_a", "ivory", 101)
    t_iv_b = build_single_ticket("ticket_ivory_b", "ivory", 207)
    t_burg = build_single_ticket("ticket_burgundy", "burgundy", 313)
    t_gold = build_single_ticket("ticket_gold_selected", "gold", 419)
    pocket = build_leather_pocket_lip()
    clamp = build_brass_clipboard_clamp()
    sheet = build_dossier_sheet()
    postmark = build_postmark_red()
    build_wax_seal()
    build_postage_stamp_frame()
    icard = build_item_card_deco()
    cstrip = build_coupon_strip_deco()
    build_ui_controls_and_stamps()

    W, H = 1280, 720
    comp = desk.resize((W, H), Image.LANCZOS).convert("RGBA")

    bx, by, bw, bh = 175, 58, 1035, 616
    comp.alpha_composite(board.resize((bw, bh), Image.LANCZOS), (bx, by))

    for idx in range(7):
        ty = by + 64 + idx * 72
        if idx == 2:
            rib = Image.open(OUT_DIR / "ribbon_bookmark_active.png")
            comp.alpha_composite(rib.resize((104, 40), Image.LANCZOS), (bx - 52, ty - 2))
        else:
            tb = Image.open(OUT_DIR / f"brass_tab_{idx % 3}.png")
            comp.alpha_composite(tb.resize((88, 36), Image.LANCZOS), (bx - 48, ty))

    # Left leather spine strap + TOP-LAYER vertical brass spine clip + brass triangular clasp!
    comp.alpha_composite(strap.resize((138, bh - 24), Image.LANCZOS), (bx + 18, by + 12))
    comp.alpha_composite(sclip.resize((34, 54), Image.LANCZOS), (bx + 10, by + 64 + 1 * 72 - 9))
    comp.alpha_composite(clasp.resize((44, 68), Image.LANCZOS), (bx + 144, by + bh // 2 - 34))

    csz = 54
    comp.alpha_composite(corners["tl"].resize((csz, csz), Image.LANCZOS), (bx - 3, by - 3))
    comp.alpha_composite(corners["tr"].resize((csz, csz), Image.LANCZOS), (bx + bw - csz + 3, by - 3))
    comp.alpha_composite(corners["bl"].resize((csz, csz), Image.LANCZOS), (bx - 3, by + bh - csz + 3))
    comp.alpha_composite(corners["br"].resize((csz, csz), Image.LANCZOS), (bx + bw - csz + 3, by + bh - csz + 3))

    comp.alpha_composite(spine.resize((64, bh - 8), Image.LANCZOS), (bx + 476, by + 4))

    tickets = [t_gold, t_burg, t_iv_a, t_iv_b, t_burg, t_iv_a]
    for i, tk in enumerate(tickets):
        comp.alpha_composite(tk.resize((290, 88), Image.LANCZOS), (bx + 174 + (i % 2) * 3, by + 36 + i * 86))
    comp.alpha_composite(pocket.resize((306, 96), Image.LANCZOS), (bx + 168, by + bh - 108))

    sx, sy, sw, sh_p = bx + 530, by + 24, 482, bh - 44
    comp.alpha_composite(sheet.resize((sw, sh_p), Image.LANCZOS), (sx, sy))
    comp.alpha_composite(postmark.resize((160, 80), Image.LANCZOS), (sx + sw - 196, sy + 42))
    for r in range(2):
        for c in range(2):
            comp.alpha_composite(icard.resize((192, 82), Image.LANCZOS), (sx + 42 + c * 206, sy + 240 + r * 96))
    comp.alpha_composite(cstrip.resize((398, 60), Image.LANCZOS), (sx + 42, sy + 448))
    comp.alpha_composite(clamp.resize((224, 98), Image.LANCZOS), (sx + sw // 2 - 112, by - 30))

    comp.alpha_composite(lamp.resize((184, 184), Image.LANCZOS), (0, 0))

    preview_path = PREVIEW_DIR / "pbr_assets_mockup_v2.png"
    comp.save(preview_path)
    print("Saved V2 visual QA mockup to:", preview_path.resolve())


if __name__ == "__main__":
    build_contact_sheet()
