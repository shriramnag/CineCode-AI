"""CineCode-AI Upgraded 2D Horror Cel-Shaded Puppet Engine (v11).

Standalone, zero-external-dependency engine using only Pillow + NumPy (no PyCairo needed).
Optimized for 4GB RAM / 64GB storage Android & Termux devices:
  - Pre-renders supersampled (2x) cropped RGBA puppet layers once per character
  - Applies variable-weight comic ink contours + crisp inner fold lines
  - Applies FULL-BODY 2-tone cel shading (head, hair, torso, sleeves, hands, legs, shoes)
  - Applies DUAL horror lighting: cool cyan moonlight rim + warm amber flashlight/diya bounce
  - Supports 3-state blinking ('open', 'half', 'closed') and 6 lip-sync visemes
    ('closed', 'half', 'open_a', 'round_o', 'wide_e', 'frown_sh')
  - Procedural fear micro-animation (breathing, shoulder trembling, head tilt,
    flashlight tremor/beam flicker, hair sway, drifting fog & dust motes)
  - Includes a lightweight FFT+RMS 6-viseme audio analyzer for Hindi/Hinglish voiceovers
  - Does NOT modify any locked legacy files (horror_engine.py / hk_chars.py / hk_modern_rig.py).
"""
from __future__ import annotations

import argparse
import dataclasses
import math
import shutil
import subprocess
from pathlib import Path
from typing import Dict, List, Optional, Sequence, Tuple

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

# ---------------------------------------------------------------------------
# Color & math helpers
# ---------------------------------------------------------------------------
ColorRGB = Tuple[int, int, int]
ColorRGBA = Tuple[int, int, int, int]

VISEMES_6 = ("closed", "half", "open_a", "round_o", "wide_e", "frown_sh")
BLINK_STATES_3 = ("open", "half", "closed")
FACE_SHAPES = ("oval", "round", "square", "long", "sharp")
BODY_BUILDS = ("slim", "average", "broad", "stout")
OUTFIT_STYLES = ("hoodie", "jacket", "kurta_placket", "collared_shirt", "saree", "salwar_dupatta")
HAIR_STYLES = (
    "short_male", "parted_male", "curly_male", "balding_elder", "turban",
    "cap_worker", "long_loose", "bun", "braid", "bob_cut", "hooded_saree",
)
EMOTIONS = ("neutral", "scared", "angry", "sad", "human_villain", "sinister", "possessed")


def hex_rgb(val: str) -> ColorRGB:
    s = val.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16))


def rgb_shade(col: ColorRGB, factor: float) -> ColorRGB:
    return tuple(max(0, min(255, int(c * factor))) for c in col)  # type: ignore[return-value]


def rgb_mix(a: ColorRGB, b: ColorRGB, t: float) -> ColorRGB:
    t = max(0.0, min(1.0, t))
    return tuple(int(a[i] * (1.0 - t) + b[i] * t) for i in range(3))  # type: ignore[return-value]


def clamp(v: float, lo: float, hi: float) -> float:
    return lo if v < lo else (hi if v > hi else v)


def _smooth_poly(pts: Sequence[Tuple[float, float]], segs: int = 6) -> List[Tuple[float, float]]:
    """Smooth closed polygon using quadratic midpoint curves without corner cutouts."""
    n = len(pts)
    if n < 3:
        return list(pts)
    out: List[Tuple[float, float]] = []
    for i in range(n):
        p0 = pts[(i - 1) % n]
        p1 = pts[i]
        p2 = pts[(i + 1) % n]
        ax, ay = (p0[0] + p1[0]) * 0.5, (p0[1] + p1[1]) * 0.5
        bx, by = (p1[0] + p2[0]) * 0.5, (p1[1] + p2[1]) * 0.5
        for s in range(segs):
            t = s / float(segs)
            mt = 1.0 - t
            out.append((mt * mt * ax + 2 * mt * t * p1[0] + t * t * bx,
                        mt * mt * ay + 2 * mt * t * p1[1] + t * t * by))
    return out


# ---------------------------------------------------------------------------
# Character DNA dataclass
# ---------------------------------------------------------------------------
@dataclasses.dataclass
class CharacterDNAv11:
    name: str = "Aarav"
    skin: str = "#BC8058"
    hair: str = "#161419"
    outfit: str = "#3E6772"          # Teal-slate hoodie / kurta / saree
    outfit_inner: str = "#7C8E92"    # Inner tee / blouse / border
    outfit_accent: str = "#D4A44C"   # Gold saree border / zipper / button
    lower_outfit: str = "#262C37"    # Trousers / pyjama / petticoat
    shoe_color: str = "#423C36"
    face_shape: str = "oval"
    body_build: str = "average"
    hair_style: str = "short_male"
    outfit_style: str = "hoodie"
    beard_style: str = "none"        # none | stubble | full_beard | goatee | elder_beard
    mustache_style: str = "none"     # none | thin | handlebar | thick
    glasses_style: str = "none"      # none | round | square | half_rim
    bindi_color: Optional[str] = None
    tilak: bool = False
    emotion: str = "scared"
    prop: str = "flashlight"         # flashlight | diya | none
    red_eyes: bool = False
    glow_eyes_mode: str = "off"      # off | red | blue
    sweat: bool = True
    tears: bool = False
    fear_level: float = 0.85         # 0..1 controls trembling, brow pinch, pupil shrink
    facing: str = "right"            # right | left
    rim_color: ColorRGB = (110, 212, 255)    # cool moonlight cyan
    bounce_color: ColorRGB = (255, 198, 108) # warm flashlight/diya amber
    ink_color: ColorRGB = (14, 15, 20)


PRESET_CAST_V11: Dict[str, CharacterDNAv11] = {
    "young_man": CharacterDNAv11(
        name="Aarav", skin="#BE825A", hair="#16141A", outfit="#416B76",
        outfit_inner="#7D8F94", lower_outfit="#252C38", shoe_color="#413A34",
        face_shape="oval", body_build="average", hair_style="short_male",
        outfit_style="hoodie", emotion="scared", prop="flashlight", sweat=True,
    ),
    "saree_woman": CharacterDNAv11(
        name="Meera", skin="#B47652", hair="#141114", outfit="#7C2634",
        outfit_inner="#4E1822", outfit_accent="#DFB256", lower_outfit="#5E1D28",
        face_shape="oval", body_build="slim", hair_style="long_loose",
        outfit_style="saree", bindi_color="#C41E2A", emotion="scared", prop="diya", sweat=True,
    ),
    "elder_man": CharacterDNAv11(
        name="Dadaji", skin="#A66E4C", hair="#CFCAC2", outfit="#D7CFB9",
        outfit_inner="#9C927E", outfit_accent="#8A6E4A", lower_outfit="#B9B09A",
        face_shape="long", body_build="average", hair_style="balding_elder",
        outfit_style="kurta_placket", beard_style="elder_beard", mustache_style="thick",
        glasses_style="round", emotion="scared", prop="flashlight", sweat=True,
    ),
    "hooded_ghost": CharacterDNAv11(
        name="Chhaya", skin="#8E969C", hair="#0D0E12", outfit="#232830",
        outfit_inner="#16191E", lower_outfit="#181C22", face_shape="sharp",
        body_build="slim", hair_style="hooded_saree", emotion="possessed",
        prop="none", red_eyes=True, glow_eyes_mode="red", sweat=False,
        rim_color=(128, 224, 255), bounce_color=(255, 86, 86),
    ),
}


# ---------------------------------------------------------------------------
# Audio-driven 6-viseme lip-sync analyzer + 3-state blink helper
# ---------------------------------------------------------------------------
def get_blink_state_3(t: float, offset: float = 0.0, interval: float = 3.4) -> str:
    """Natural 3-frame eyelid blink: open -> half -> closed -> half -> open."""
    phase = (t + offset) % max(1.2, interval)
    dur = 0.22
    if phase < interval - dur:
        return "open"
    u = (phase - (interval - dur)) / dur
    if u < 0.24 or u > 0.76:
        return "half"
    return "closed"


def extract_viseme_timeline_6(
    pcm: Optional[np.ndarray],
    sr: int,
    fps: int,
    nframes: int,
    sensitivity: float = 1.35,
) -> List[Tuple[float, str]]:
    """Classify mono PCM float/int audio into 6 visemes using RMS + FFT spectral bands."""
    if pcm is None or len(pcm) < 64 or nframes <= 0:
        return [(0.0, "closed")] * max(0, nframes)

    arr = np.asarray(pcm, dtype=np.float32)
    peak = float(np.max(np.abs(arr)))
    if peak < 1e-6:
        return [(0.0, "closed")] * nframes
    arr = arr / peak

    win = max(256, int(sr / max(1, fps)))
    smooth = 0.0
    out: List[Tuple[float, str]] = []
    for fi in range(nframes):
        center = int((fi + 0.5) * len(arr) / nframes)
        lo = max(0, center - win // 2)
        hi = min(len(arr), lo + win)
        chunk = arr[lo:hi]
        if len(chunk) < 32:
            smooth *= 0.5
            out.append((smooth, "closed"))
            continue

        rms = float(np.sqrt(np.mean(chunk * chunk)))
        amp = clamp(rms * 2.8 * sensitivity, 0.0, 1.0)
        smooth = smooth * 0.38 + amp * 0.62

        if smooth < 0.075:
            out.append((smooth, "closed"))
            continue

        spec = np.abs(np.fft.rfft(chunk * np.hanning(len(chunk))))
        freqs = np.fft.rfftfreq(len(chunk), 1.0 / max(1, sr))
        m_lo = (freqs >= 220) & (freqs < 750)
        m_mid = (freqs >= 750) & (freqs < 2100)
        m_hi = (freqs >= 2100) & (freqs < 4800)
        e_lo = float(np.mean(spec[m_lo])) if np.any(m_lo) else 0.0
        e_mid = float(np.mean(spec[m_mid])) if np.any(m_mid) else 0.0
        e_hi = float(np.mean(spec[m_hi])) if np.any(m_hi) else 0.0

        total = e_lo + e_mid + e_hi + 1e-6
        r_lo, r_mid, r_hi = e_lo / total, e_mid / total, e_hi / total

        if r_hi > 0.42:
            viseme = "frown_sh" if r_mid < 0.30 and smooth < 0.78 else "wide_e"
        elif r_lo > 0.44 and smooth >= 0.22:
            viseme = "round_o"
        elif r_hi > 0.29 and r_mid > 0.30 and smooth >= 0.20:
            viseme = "wide_e"
        elif smooth >= 0.48:
            viseme = "open_a"
        else:
            viseme = "half"
        out.append((smooth, viseme))
    return out


# ---------------------------------------------------------------------------
# Full-body Cel-Shading + Dual Rim/Bounce Lighting + Variable Ink Filter
# ---------------------------------------------------------------------------
def _shift_alpha(alpha: np.ndarray, dx: int, dy: int) -> np.ndarray:
    h, w = alpha.shape
    out = np.zeros_like(alpha)
    sx0, sx1 = max(0, -dx), min(w, w - dx)
    sy0, sy1 = max(0, -dy), min(h, h - dy)
    tx0, tx1 = max(0, dx), min(w, w + dx)
    ty0, ty1 = max(0, dy), min(h, h + dy)
    if sx1 > sx0 and sy1 > sy0:
        out[ty0:ty1, tx0:tx1] = alpha[sy0:sy1, sx0:sx1]
    return out


def apply_cel_and_dual_light(
    img: Image.Image,
    rim_color: ColorRGB = (110, 212, 255),
    bounce_color: ColorRGB = (255, 198, 108),
    ink_color: ColorRGB = (14, 15, 20),
    shadow_dx: int = 12,
    shadow_dy: int = 8,
    rim_px: int = 5,
    bounce_px: int = 7,
    outer_ink_px: int = 5,
    add_bounce: bool = True,
    add_rim: bool = True,
    shadow_strength: float = 0.32,
) -> Image.Image:
    """Turn any flat RGBA polygon sprite into crisp comic cel-shaded art (bbox-optimized)."""
    rgba = img.convert("RGBA")
    bbox = rgba.getbbox()
    if bbox is None:
        return img

    pad = max(outer_ink_px + 4, abs(shadow_dx) * 2 + 4, abs(shadow_dy) * 2 + 4, rim_px + 4, bounce_px + 4)
    w_full, h_full = rgba.size
    cx0, cy0 = max(0, bbox[0] - pad), max(0, bbox[1] - pad)
    cx1, cy1 = min(w_full, bbox[2] + pad), min(h_full, bbox[3] + pad)
    crop = rgba.crop((cx0, cy0, cx1, cy1))

    arr = np.asarray(crop, dtype=np.uint8).copy()
    mask = arr[..., 3] > 32
    if not np.any(mask):
        return img

    lum = (
        arr[..., 0].astype(np.int32) * 299
        + arr[..., 1].astype(np.int32) * 587
        + arr[..., 2].astype(np.int32) * 114
    ) // 1000
    is_paint = mask & (lum > 36)

    # 1. Hard-edged 2-tone cel shadow on the side away from the front flashlight
    front_lit = _shift_alpha(mask, -shadow_dx, -shadow_dy)
    cel_shadow = is_paint & (~front_lit)
    rgb = arr[..., :3].astype(np.float32)

    if np.any(cel_shadow):
        sh_f = 1.0 - shadow_strength
        rgb[cel_shadow, 0] *= sh_f * 0.90
        rgb[cel_shadow, 1] *= sh_f * 0.95
        rgb[cel_shadow, 2] *= sh_f * 1.08

    # Deep secondary shadow band along back contour for graphic-novel depth
    far_lit = _shift_alpha(mask, -shadow_dx * 2, -shadow_dy * 2)
    deep_sh = cel_shadow & (~far_lit)
    if np.any(deep_sh):
        rgb[deep_sh, 0] *= 0.84
        rgb[deep_sh, 1] *= 0.86
        rgb[deep_sh, 2] *= 0.94

    # 2. Cool cyan moonlight rim light strictly along back-left silhouette
    if add_rim and rim_px > 0:
        back_edge = is_paint & (~_shift_alpha(mask, rim_px, max(1, rim_px // 2)))
        if np.any(back_edge):
            rc = np.array(rim_color, dtype=np.float32)
            rgb[back_edge] = rgb[back_edge] * 0.48 + rc * 0.52

    # 3. Warm amber bounce light strictly along front-right silhouette facing flashlight/diya
    if add_bounce and bounce_px > 0:
        front_edge = is_paint & (~_shift_alpha(mask, -bounce_px, -max(1, bounce_px // 3)))
        if np.any(front_edge):
            bc = np.array(bounce_color, dtype=np.float32)
            rgb[front_edge] = rgb[front_edge] * 0.56 + bc * 0.44

    arr[..., :3] = np.clip(rgb, 0, 255).astype(np.uint8)
    shaded = Image.fromarray(arr, "RGBA")

    # 4. Variable-weight comic outer ink contour
    if outer_ink_px > 0:
        k = outer_ink_px * 2 + 1
        dilated = shaded.getchannel("A").filter(ImageFilter.MaxFilter(k))
        ink_layer = Image.new("RGBA", shaded.size, ink_color + (0,))
        ink_layer.putalpha(dilated)
        ink_layer.alpha_composite(shaded)
        shaded = ink_layer

    out_full = Image.new("RGBA", rgba.size, (0, 0, 0, 0))
    out_full.paste(shaded, (cx0, cy0))
    return out_full


def _crop_rgba(img: Image.Image) -> Optional[Tuple[Image.Image, Tuple[int, int]]]:
    bbox = img.getbbox()
    if bbox is None:
        return None
    return img.crop(bbox), (bbox[0], bbox[1])


def _paste_rgba(dst: Image.Image, item: Optional[Tuple[Image.Image, Tuple[int, int]]], dx: int = 0, dy: int = 0) -> None:
    if item is None:
        return
    spr, (x0, y0) = item
    dst.alpha_composite(spr, (x0 + dx, y0 + dy))


def _paste_rotated(
    dst: Image.Image,
    spr: Image.Image,
    pivot_in_spr: Tuple[float, float],
    target_pos: Tuple[float, float],
    angle_deg: float,
) -> None:
    w, h = spr.size
    px, py = pivot_in_spr
    rad = int(math.ceil(math.hypot(max(px, w - px), max(py, h - py)))) + 4
    box = Image.new("RGBA", (rad * 2, rad * 2), (0, 0, 0, 0))
    box.alpha_composite(spr, (int(round(rad - px)), int(round(rad - py))))
    rot = box.rotate(-angle_deg, resample=Image.Resampling.BICUBIC, expand=False)
    dst.alpha_composite(rot, (int(round(target_pos[0] - rad)), int(round(target_pos[1] - rad))))


def _rot_pt(x: float, y: float, angle_deg: float) -> Tuple[float, float]:
    r = math.radians(angle_deg)
    c, s = math.cos(r), math.sin(r)
    return (x * c - y * s, x * s + y * c)


# ---------------------------------------------------------------------------
# Puppet v11 Sprite Builder & Fast Per-Frame Compositor
# ---------------------------------------------------------------------------
class CelPuppetV11:
    """Pre-rendered layered full-body 2D comic cel-shaded horror puppet (zero PyCairo)."""

    LOGICAL_W = 400
    LOGICAL_H = 600
    ORIGIN_X = 185
    ORIGIN_Y = 562
    SS = 2

    def __init__(self, dna: CharacterDNAv11):
        self.dna = dna
        self.skin = hex_rgb(dna.skin)
        self.hair = hex_rgb(dna.hair)
        self.outfit = hex_rgb(dna.outfit)
        self.inner = hex_rgb(dna.outfit_inner)
        self.accent = hex_rgb(dna.outfit_accent)
        self.lower = hex_rgb(dna.lower_outfit)
        self.shoe = hex_rgb(dna.shoe_color)
        self.ink = dna.ink_color
        self.has_light = dna.prop in ("flashlight", "diya")

        build_mul = {
            "slim": (0.89, 1.00),
            "average": (1.00, 1.00),
            "broad": (1.14, 1.00),
            "stout": (1.22, 0.96),
        }.get(dna.body_build, (1.0, 1.0))
        self.bw, self.bh = build_mul

        self.back_hair = self._build_back_hair()
        self.back_leg = self._build_leg(is_front=False)
        self.front_leg = self._build_leg(is_front=True)
        # Anatomically accurate 3/4 view facing RIGHT:
        #   - Far arm (behind right edge of torso): defensive raised trembling hand
        #   - Near arm (starts cleanly at left shoulder!): bends forward holding flashlight/diya
        self.far_arm_upper, self.far_arm_lower = self._build_arm_segments(holds_prop=False)
        self.near_arm_upper, self.near_arm_lower, self.prop_tip_local = self._build_arm_segments(holds_prop=True)
        self.torso = self._build_torso()
        self.head_base = self._build_head_base()
        self.front_hair = self._build_front_hair()
        self.eyes = {s: self._build_eyes(s) for s in BLINK_STATES_3}
        self.mouths = {v: self._build_mouth(v) for v in VISEMES_6}
        self.sweat_drop = self._build_sweat() if dna.sweat else None
        self.glow_eyes = self._build_glow_eyes() if (dna.red_eyes or dna.glow_eyes_mode != "off") else None

        # Joint anchors in logical coords (origin = feet center)
        self.head_pivot = (self.ORIGIN_X + 2, self.ORIGIN_Y - int(416 * self.bh))
        self.far_shoulder = (self.ORIGIN_X + int(34 * self.bw), self.ORIGIN_Y - int(356 * self.bh))
        self.near_shoulder = (self.ORIGIN_X - int(34 * self.bw), self.ORIGIN_Y - int(356 * self.bh))

    def _new_ss(self) -> Tuple[Image.Image, ImageDraw.ImageDraw]:
        img = Image.new("RGBA", (self.LOGICAL_W * self.SS, self.LOGICAL_H * self.SS), (0, 0, 0, 0))
        return img, ImageDraw.Draw(img)

    def _pt(self, x: float, y: float) -> Tuple[float, float]:
        return ((self.ORIGIN_X + x) * self.SS, (self.ORIGIN_Y + y) * self.SS)

    def _pts(self, seq: Sequence[Tuple[float, float]]) -> List[Tuple[float, float]]:
        return [self._pt(x, y) for x, y in seq]

    def _finish_layer(
        self,
        img: Image.Image,
        outer_ink_px: int = 5,
        shadow_dx: int = 12,
        shadow_dy: int = 8,
        add_rim: bool = True,
        add_bounce: Optional[bool] = None,
        shadow_strength: float = 0.32,
    ) -> Optional[Tuple[Image.Image, Tuple[int, int]]]:
        bounce = self.has_light if add_bounce is None else add_bounce
        shaded = apply_cel_and_dual_light(
            img,
            rim_color=self.dna.rim_color,
            bounce_color=self.dna.bounce_color,
            ink_color=self.ink,
            shadow_dx=shadow_dx,
            shadow_dy=shadow_dy,
            rim_px=5,
            bounce_px=6,
            outer_ink_px=outer_ink_px,
            add_rim=add_rim,
            add_bounce=bounce,
            shadow_strength=shadow_strength,
        )
        small = shaded.resize((self.LOGICAL_W, self.LOGICAL_H), Image.Resampling.LANCZOS)
        return _crop_rgba(small)

    def _build_back_hair(self) -> Optional[Tuple[Image.Image, Tuple[int, int]]]:
        hs = self.dna.hair_style
        img, d = self._new_ss()
        h = self.bh
        if hs in ("long_loose", "braid", "hooded_saree"):
            pts = _smooth_poly([
                (-38, -486 * h), (-52, -430 * h), (-56, -356 * h),
                (-34, -322 * h), (16, -334 * h), (34, -400 * h),
                (34, -486 * h), (-4, -518 * h),
            ], 5)
            d.polygon(self._pts(pts), fill=rgb_shade(self.hair, 0.72) + (255,))
            for kx in (-32, -16, 4):
                d.line(self._pts([(kx, -445 * h), (kx - 8, -360 * h)]), fill=self.ink + (200,), width=3)
        elif hs == "bob_cut":
            pts = _smooth_poly([(-40, -490 * h), (-46, -424 * h), (38, -424 * h), (36, -490 * h)], 5)
            d.polygon(self._pts(pts), fill=rgb_shade(self.hair, 0.74) + (255,))
        elif hs == "balding_elder":
            d.polygon(self._pts([(-38, -480 * h), (-42, -444 * h), (22, -444 * h), (26, -480 * h)]),
                      fill=rgb_shade(self.hair, 0.78) + (255,))
        else:
            # Tapered comic nape hair tucked cleanly behind neck/ear
            pts = [
                (-39, -492 * h), (-47, -464 * h), (-40, -442 * h), (-30, -428 * h),
                (-16, -430 * h), (26, -444 * h), (33, -492 * h), (-4, -518 * h),
            ]
            d.polygon(self._pts(pts), fill=rgb_shade(self.hair, 0.76) + (255,))
        if hs == "bun":
            x0, y0 = self._pt(-52, -484 * h)
            x1, y1 = self._pt(-18, -446 * h)
            d.ellipse([x0, y0, x1, y1], fill=rgb_shade(self.hair, 0.80) + (255,))
        return self._finish_layer(img, outer_ink_px=4, shadow_dx=10, shadow_dy=6, shadow_strength=0.28)

    def _build_leg(self, is_front: bool) -> Optional[Tuple[Image.Image, Tuple[int, int]]]:
        img, d = self._new_ss()
        w, h = self.bw, self.bh
        pant_col = self.lower if is_front else rgb_shade(self.lower, 0.80)
        shoe_col = self.shoe if is_front else rgb_shade(self.shoe, 0.82)
        crease_col = rgb_shade(pant_col, 0.56) + (225,)

        if self.dna.outfit_style == "saree":
            if not is_front:
                return None
            pts = [(-44 * w, -242 * h), (44 * w, -242 * h), (54 * w, -20), (-50 * w, -20)]
            d.polygon(self._pts(pts), fill=self.outfit + (255,))
            d.polygon(self._pts([(-49 * w, -50), (53 * w, -50), (54 * w, -20), (-50 * w, -20)]), fill=self.accent + (255,))
            for px in (-22, -6, 10, 26):
                d.line(self._pts([(px * w, -230 * h), ((px + 4) * w, -24)]), fill=rgb_shade(self.outfit, 0.50) + (230,), width=4)
            for fx in (-22, 22):
                d.rounded_rectangle([self._pt(fx - 12, -24), self._pt(fx + 22, -2)],
                                    radius=10, fill=rgb_shade(self.skin, 0.90) + (255,), outline=self.ink + (255,), width=4)
            return self._finish_layer(img, outer_ink_px=5, shadow_dx=14, shadow_dy=6)

        if not is_front:
            hip_x, knee_x, ankle_x = -20 * w, -34 * w, -48 * w
            thigh = [(hip_x - 20 * w, -252 * h), (hip_x + 22 * w, -252 * h), (knee_x + 19 * w, -132 * h), (knee_x - 19 * w, -132 * h)]
            calf = [(knee_x - 18 * w, -138 * h), (knee_x + 18 * w, -138 * h), (ankle_x + 14 * w, -24), (ankle_x - 15 * w, -24)]
            d.polygon(self._pts(thigh), fill=pant_col + (255,))
            d.polygon(self._pts(calf), fill=pant_col + (255,))
            # Rounded knee fill
            kx0, ky0 = self._pt(knee_x - 19 * w, -148 * h)
            kx1, ky1 = self._pt(knee_x + 19 * w, -118 * h)
            d.ellipse([kx0, ky0, kx1, ky1], fill=pant_col + (255,))
            d.line(self._pts([(knee_x - 13 * w, -130 * h), (knee_x + 10 * w, -124 * h)]), fill=crease_col, width=4)
            d.line(self._pts([(ankle_x - 11 * w, -46), (ankle_x + 11 * w, -40)]), fill=crease_col, width=3)
            shoe_pts = _smooth_poly([
                (ankle_x - 17 * w, -26), (ankle_x + 14 * w, -26),
                (ankle_x + 38 * w, -11), (ankle_x + 38 * w, -1), (ankle_x - 19 * w, -1),
            ], 4)
            d.polygon(self._pts(shoe_pts), fill=shoe_col + (255,))
            d.polygon(self._pts([(ankle_x - 18 * w, -8), (ankle_x + 38 * w, -8), (ankle_x + 38 * w, -1), (ankle_x - 18 * w, -1)]), fill=(182, 186, 190, 255))
        else:
            hip_x, knee_x, ankle_x = 18 * w, 46 * w, 34 * w
            thigh = [(hip_x - 21 * w, -252 * h), (hip_x + 23 * w, -252 * h), (knee_x + 20 * w, -132 * h), (knee_x - 20 * w, -132 * h)]
            calf = [(knee_x - 19 * w, -138 * h), (knee_x + 19 * w, -138 * h), (ankle_x + 15 * w, -22), (ankle_x - 14 * w, -22)]
            d.polygon(self._pts(thigh), fill=pant_col + (255,))
            d.polygon(self._pts(calf), fill=pant_col + (255,))
            kx0, ky0 = self._pt(knee_x - 20 * w, -148 * h)
            kx1, ky1 = self._pt(knee_x + 20 * w, -118 * h)
            d.ellipse([kx0, ky0, kx1, ky1], fill=pant_col + (255,))
            d.line(self._pts([(hip_x - 8 * w, -214 * h), (hip_x + 14 * w, -196 * h)]), fill=crease_col, width=4)
            d.line(self._pts([(knee_x - 15 * w, -134 * h), (knee_x + 14 * w, -122 * h)]), fill=crease_col, width=4)
            d.line(self._pts([(knee_x - 6 * w, -112 * h), (knee_x + 12 * w, -94 * h)]), fill=crease_col, width=3)
            d.line(self._pts([(ankle_x - 10 * w, -42), (ankle_x + 13 * w, -36)]), fill=crease_col, width=3)
            shoe_pts = _smooth_poly([
                (ankle_x - 16 * w, -24), (ankle_x + 15 * w, -24),
                (ankle_x + 42 * w, -9), (ankle_x + 42 * w, 0), (ankle_x - 18 * w, 0),
            ], 4)
            d.polygon(self._pts(shoe_pts), fill=shoe_col + (255,))
            d.polygon(self._pts([(ankle_x - 18 * w, -7), (ankle_x + 42 * w, -7), (ankle_x + 42 * w, 0), (ankle_x - 18 * w, 0)]), fill=(208, 210, 214, 255))
            d.line(self._pts([(ankle_x + 12 * w, -18), (ankle_x + 28 * w, -12)]), fill=self.ink + (220,), width=3)

        return self._finish_layer(img, outer_ink_px=5, shadow_dx=14, shadow_dy=6)

    def _build_torso(self) -> Optional[Tuple[Image.Image, Tuple[int, int]]]:
        img, d = self._new_ss()
        w, h = self.bw, self.bh
        style = self.dna.outfit_style
        fold_col = rgb_shade(self.outfit, 0.56) + (235,)
        shadow_patch = rgb_shade(self.outfit, 0.78) + (255,)

        # Neck + cast chin shadow
        d.polygon(self._pts([(-15, -426 * h), (16, -426 * h), (22, -372 * h), (-20, -372 * h)]), fill=rgb_shade(self.skin, 0.90) + (255,))
        d.polygon(self._pts([(-15, -426 * h), (16, -426 * h), (14, -402 * h), (-14, -396 * h)]), fill=rgb_shade(self.skin, 0.62) + (255,))

        if style == "kurta_placket":
            hem = -194 * h
            d.rounded_rectangle([self._pt(-48 * w, -382 * h), self._pt(46 * w, hem)], radius=24, fill=self.outfit + (255,))
            d.rectangle([self._pt(0, -380 * h), self._pt(14, -296 * h)], fill=self.inner + (255,), outline=self.ink + (220,), width=3)
            for by in (-360, -338, -316):
                bx, y = self._pt(7, by * h)
                d.ellipse([bx - 4, y - 4, bx + 4, y + 4], fill=self.accent + (255,))
            d.line(self._pts([(-30 * w, -336 * h), (-22 * w, -230 * h)]), fill=fold_col, width=4)
            d.line(self._pts([(26 * w, -316 * h), (36 * w, -226 * h)]), fill=fold_col, width=4)
        elif style == "saree":
            d.rounded_rectangle([self._pt(-44 * w, -378 * h), self._pt(44 * w, -236 * h)], radius=20, fill=self.inner + (255,))
            pallu = [(-44 * w, -378 * h), (-6 * w, -382 * h), (44 * w, -242 * h), (-44 * w, -236 * h)]
            d.polygon(self._pts(pallu), fill=self.outfit + (255,))
            d.line(self._pts([(-6 * w, -380 * h), (42 * w, -244 * h)]), fill=self.accent + (255,), width=14)
            d.line(self._pts([(-6 * w, -380 * h), (42 * w, -244 * h)]), fill=self.ink + (235,), width=3)
            for t in (0.28, 0.56, 0.78):
                d.line(self._pts([(-40 * w, (-350 + t * 110) * h), ((22 * t) * w, (-280 + t * 44) * h)]), fill=fold_col, width=4)
        else:
            # Clean curved hoodie/jacket torso (NO bottom-right corner notch!)
            d.rounded_rectangle(
                [self._pt(-48 * w, -384 * h), self._pt(46 * w, -242 * h)],
                radius=28, fill=self.outfit + (255,),
            )
            # Crisp straight bottom waist ribbing band overlapping cleanly
            d.rounded_rectangle(
                [self._pt(-47 * w, -262 * h), self._pt(45 * w, -242 * h)],
                radius=12, fill=rgb_shade(self.outfit, 0.70) + (255,),
            )
            # Hoodie bunched collar behind neck
            collar = _smooth_poly([
                (-42 * w, -378 * h), (-28 * w, -408 * h), (16 * w, -408 * h),
                (38 * w, -380 * h), (18 * w, -366 * h), (-18 * w, -366 * h),
            ], 4)
            d.polygon(self._pts(collar), fill=rgb_shade(self.outfit, 0.86) + (255,), outline=self.ink + (225,), width=4)

            # Inner tee panel exposed down front
            d.polygon(self._pts([(-8 * w, -378 * h), (22 * w, -378 * h), (17 * w, -246 * h), (-6 * w, -246 * h)]), fill=self.inner + (255,))
            d.polygon(self._pts([(-8 * w, -378 * h), (0, -378 * h), (-1 * w, -246 * h), (-6 * w, -246 * h)]), fill=rgb_shade(self.inner, 0.72) + (255,))
            d.line(self._pts([(-8 * w, -376 * h), (-6 * w, -246 * h)]), fill=self.ink + (245,), width=4)
            d.line(self._pts([(22 * w, -376 * h), (17 * w, -246 * h)]), fill=self.ink + (245,), width=4)

            # Metallic zipper teeth + drawstrings
            for zy in range(-366, -252, 12):
                p0 = self._pt(20 * w - (zy + 378) * -0.036, zy * h)
                d.line([(p0[0] - 2, p0[1]), (p0[0] + 3, p0[1])], fill=(216, 224, 232, 255), width=3)
            d.line(self._pts([(-14 * w, -374 * h), (-17 * w, -328 * h)]), fill=(210, 218, 222, 255), width=4)
            d.line(self._pts([(26 * w, -374 * h), (29 * w, -328 * h)]), fill=(210, 218, 222, 255), width=4)

            # Left chest cel shadow + clean fabric folds
            d.polygon(self._pts([(-45 * w, -356 * h), (-22 * w, -342 * h), (-24 * w, -262 * h), (-45 * w, -262 * h)]), fill=shadow_patch)
            d.line(self._pts([(-38 * w, -338 * h), (-22 * w, -310 * h)]), fill=fold_col, width=4)
            d.line(self._pts([(-40 * w, -284 * h), (-16 * w, -268 * h)]), fill=fold_col, width=3)
            d.line(self._pts([(28 * w, -326 * h), (39 * w, -296 * h)]), fill=fold_col, width=4)
            d.line(self._pts([(25 * w, -290 * h), (40 * w, -274 * h)]), fill=fold_col, width=3)

        return self._finish_layer(img, outer_ink_px=5, shadow_dx=14, shadow_dy=8)

    def _make_segment_sprite(
        self,
        draw_fn,
        canvas_w: int = 230,
        canvas_h: int = 130,
        pivot: Tuple[int, int] = (46, 65),
        outer_ink_px: int = 5,
    ) -> Tuple[Image.Image, Tuple[float, float]]:
        img = Image.new("RGBA", (canvas_w * self.SS, canvas_h * self.SS), (0, 0, 0, 0))
        d = ImageDraw.Draw(img)
        px, py = pivot[0] * self.SS, pivot[1] * self.SS
        draw_fn(d, px, py, self.SS)
        shaded = apply_cel_and_dual_light(
            img,
            rim_color=self.dna.rim_color,
            bounce_color=self.dna.bounce_color,
            ink_color=self.ink,
            shadow_dx=8,
            shadow_dy=8,
            rim_px=4,
            bounce_px=6,
            outer_ink_px=outer_ink_px,
            add_rim=True,
            add_bounce=self.has_light,
        )
        small = shaded.resize((canvas_w, canvas_h), Image.Resampling.LANCZOS)
        return small, (float(pivot[0]), float(pivot[1]))

    def _build_arm_segments(self, holds_prop: bool):
        sleeve_col = self.outfit if holds_prop else rgb_shade(self.outfit, 0.80)
        fold_col = rgb_shade(sleeve_col, 0.56) + (235,)
        skin_col = self.skin if holds_prop else rgb_shade(self.skin, 0.86)
        u_len = 66  # pivot-to-pivot upper arm length

        def draw_upper(d: ImageDraw.ImageDraw, px: int, py: int, s: int):
            # Rounded capsule sleeve (ZERO sharp protruding corners when rotated!)
            r0, r1 = 19 * s, 16 * s
            d.ellipse([px - r0, py - r0, px + r0, py + r0], fill=sleeve_col + (255,))
            d.polygon([
                (px, py - r0), (px + u_len * s, py - r1),
                (px + u_len * s, py + r1), (px, py + r0),
            ], fill=sleeve_col + (255,))
            d.ellipse([px + u_len * s - r1, py - r1, px + u_len * s + r1, py + r1], fill=sleeve_col + (255,))
            # Thin inner fabric folds
            d.line([(px + 22 * s, py - 9 * s), (px + 28 * s, py + 11 * s)], fill=fold_col, width=4)
            d.line([(px + 48 * s, py - 10 * s), (px + 52 * s, py + 10 * s)], fill=fold_col, width=4)

        upper = self._make_segment_sprite(draw_upper, canvas_w=175, canvas_h=120, pivot=(46, 60))

        prop_tip = (138.0, -2.0)

        def draw_lower(d: ImageDraw.ImageDraw, px: int, py: int, s: int):
            r0, r1 = 15 * s, 13 * s
            f_len = 62
            # Seamless rounded elbow cap + forearm sleeve + ribbed cuff
            d.ellipse([px - r0, py - r0, px + r0, py + r0], fill=sleeve_col + (255,))
            d.polygon([
                (px, py - r0), (px + f_len * s, py - r1),
                (px + f_len * s, py + r1), (px, py + r0),
            ], fill=sleeve_col + (255,))
            d.rounded_rectangle(
                [px + (f_len - 10) * s, py - (r1 + 1), px + (f_len + 2) * s, py + (r1 + 1)],
                radius=4 * s, fill=rgb_shade(sleeve_col, 0.72) + (255,),
            )
            d.line([(px + 26 * s, py - 8 * s), (px + 32 * s, py + 10 * s)], fill=fold_col, width=3)

            if holds_prop and self.dna.prop == "flashlight":
                # Clear metallic flashlight body + large flared glowing head extending forward
                d.rounded_rectangle([px + 61 * s, py - 8 * s, px + 80 * s, py + 9 * s], radius=4 * s, fill=skin_col + (255,))
                d.rounded_rectangle(
                    [px + 64 * s, py - 9 * s, px + 116 * s, py + 9 * s],
                    radius=3 * s, fill=(64, 70, 80, 255), outline=self.ink + (255,), width=3,
                )
                for rx in (72, 78, 96, 104):
                    d.line([(px + rx * s, py - 8 * s), (px + rx * s, py + 8 * s)], fill=(36, 40, 48, 255), width=2)
                # Flared heavy lamp head
                d.polygon([
                    (px + 112 * s, py - 15 * s), (px + 138 * s, py - 21 * s),
                    (px + 138 * s, py + 17 * s), (px + 112 * s, py + 12 * s),
                ], fill=(82, 90, 102, 255), outline=self.ink + (255,), width=3)
                # Bright amber-white glass lens
                d.ellipse([px + 132 * s, py - 19 * s, px + 143 * s, py + 15 * s], fill=(255, 248, 206, 255), outline=self.ink + (220,), width=2)
                # Fingers gripping handle
                for fi in range(4):
                    fx = px + (70 + fi * 8.2) * s
                    d.rounded_rectangle([fx, py - 12 * s, fx + 7.8 * s, py + 9 * s],
                                        radius=4 * s, fill=skin_col + (255,), outline=self.ink + (255,), width=2)
                d.rounded_rectangle([px + 64 * s, py - 16 * s, px + 85 * s, py - 5 * s],
                                    radius=4 * s, fill=skin_col + (255,), outline=self.ink + (255,), width=2)
            elif holds_prop and self.dna.prop == "diya":
                d.polygon([
                    (px + 60 * s, py - 6 * s), (px + 86 * s, py - 8 * s),
                    (px + 94 * s, py + 4 * s), (px + 82 * s, py + 12 * s), (px + 60 * s, py + 10 * s),
                ], fill=skin_col + (255,), outline=self.ink + (255,), width=3)
                d.chord([px + 72 * s, py - 10 * s, px + 108 * s, py + 12 * s], 0, 180,
                        fill=(148, 72, 42, 255), outline=self.ink + (255,), width=3)
                d.polygon([(px + 90 * s, py - 24 * s), (px + 98 * s, py - 7 * s), (px + 82 * s, py - 7 * s)], fill=(255, 212, 92, 255))
            else:
                # Defensive trembling open hand with cleanly rounded finger tips
                d.rounded_rectangle([px + 60 * s, py - 10 * s, px + 82 * s, py + 12 * s], radius=8 * s, fill=skin_col + (255,))
                for angle, ln in ((-36, 18), (-12, 22), (10, 21), (30, 16)):
                    r = math.radians(angle)
                    x0, y0 = px + 76 * s, py + (angle * 0.22) * s
                    x1, y1 = x0 + math.cos(r) * ln * s, y0 + math.sin(r) * ln * s
                    d.line([(x0, y0), (x1, y1)], fill=self.ink + (255,), width=int(6.8 * s))
                    d.line([(x0, y0), (x1, y1)], fill=skin_col + (255,), width=int(4.2 * s))

        lower = self._make_segment_sprite(draw_lower, canvas_w=228, canvas_h=126, pivot=(40, 63))
        if holds_prop:
            if self.dna.prop == "diya":
                prop_tip = (90.0, -16.0)
            elif self.dna.prop == "none":
                prop_tip = (0.0, 0.0)
            return upper, lower, prop_tip
        return upper, lower

    def _face_polygon(self) -> List[Tuple[float, float]]:
        h = self.bh
        fs = self.dna.face_shape
        w_mul = {"oval": 1.0, "round": 1.12, "square": 1.08, "long": 0.90, "sharp": 0.95}.get(fs, 1.0)
        jaw_y = {"oval": -416, "round": -422, "square": -418, "long": -410, "sharp": -413}.get(fs, -416)
        chin_x = 12 if fs != "sharp" else 14
        pts = [
            (-26 * w_mul, -496 * h),
            (22 * w_mul, -496 * h),
            (36 * w_mul, -468 * h),
            (37 * w_mul, -442 * h),
            (29 * w_mul, -424 * h),
            (chin_x, jaw_y * h),
            (-16 * w_mul, -422 * h),
            (-32 * w_mul, -448 * h),
            (-33 * w_mul, -474 * h),
        ]
        return _smooth_poly(pts, 5)

    def _build_head_base(self) -> Optional[Tuple[Image.Image, Tuple[int, int]]]:
        img, d = self._new_ss()
        h = self.bh
        # Left ear visible in 3/4 view
        ex0, ey0 = self._pt(-41, -466 * h)
        ex1, ey1 = self._pt(-25, -438 * h)
        d.ellipse([ex0, ey0, ex1, ey1], fill=rgb_shade(self.skin, 0.88) + (255,), outline=self.ink + (255,), width=4)
        d.arc([ex0 + 6, ey0 + 10, ex1 - 6, ey1 - 10], 110, 265, fill=rgb_shade(self.skin, 0.54) + (255,), width=3)

        # Face silhouette
        d.polygon(self._pts(self._face_polygon()), fill=self.skin + (255,))

        # Soft 3/4 comic nose shadow + delicate ink tip (no harsh scratch lines)
        nose_sh = [(15, -460 * h), (21, -443 * h), (13, -441 * h)]
        d.polygon(self._pts(nose_sh), fill=rgb_shade(self.skin, 0.78) + (255,))
        d.line(self._pts([(18, -451 * h), (21, -443 * h), (15, -441 * h)]), fill=self.ink + (230,), width=3)

        # Beard / mustache
        if self.dna.beard_style == "elder_beard":
            bpts = _smooth_poly([(-24, -446 * h), (-28, -416 * h), (8, -396 * h), (30, -416 * h), (29, -444 * h), (12, -430 * h), (-10, -430 * h)], 4)
            d.polygon(self._pts(bpts), fill=self.hair + (255,), outline=self.ink + (220,), width=3)
        elif self.dna.beard_style == "full_beard":
            bpts = _smooth_poly([(-22, -446 * h), (-22, -420 * h), (10, -410 * h), (28, -422 * h), (27, -442 * h), (10, -432 * h)], 4)
            d.polygon(self._pts(bpts), fill=rgb_shade(self.hair, 0.92) + (255,))
        if self.dna.mustache_style in ("thin", "thick", "handlebar"):
            mw = 7 if self.dna.mustache_style == "thick" else 4
            d.line(self._pts([(-3, -434 * h), (13, -438 * h), (26, -433 * h)]), fill=self.hair + (255,), width=mw)

        if self.dna.bindi_color:
            bx, by = self._pt(11, -476 * h)
            d.ellipse([bx - 5, by - 5, bx + 5, by + 5], fill=hex_rgb(self.dna.bindi_color) + (255,))
        if self.dna.tilak:
            tx, ty = self._pt(11, -478 * h)
            d.line([(tx, ty - 14), (tx, ty + 4)], fill=(210, 42, 34, 255), width=6)

        return self._finish_layer(img, outer_ink_px=5, shadow_dx=10, shadow_dy=6, shadow_strength=0.25)

    def _build_front_hair(self) -> Optional[Tuple[Image.Image, Tuple[int, int]]]:
        img, d = self._new_ss()
        h = self.bh
        hs = self.dna.hair_style
        hc = self.hair + (255,)
        hi_col = rgb_mix(self.hair, self.dna.rim_color, 0.34) + (215,)

        if hs == "turban":
            pts = _smooth_poly([
                (-42, -474 * h), (-38, -518 * h), (0, -536 * h),
                (38, -520 * h), (42, -476 * h), (12, -488 * h), (-18, -484 * h),
            ], 5)
            d.polygon(self._pts(pts), fill=rgb_shade(self.outfit, 1.05) + (255,))
            d.line(self._pts([(-32, -504 * h), (16, -516 * h)]), fill=self.ink + (220,), width=4)
            d.line(self._pts([(-24, -490 * h), (34, -502 * h)]), fill=self.ink + (220,), width=4)
        elif hs == "balding_elder":
            d.polygon(self._pts([(-36, -496 * h), (-40, -456 * h), (-26, -464 * h), (-26, -490 * h)]), fill=hc)
            d.polygon(self._pts([(26, -496 * h), (36, -480 * h), (33, -460 * h), (22, -474 * h)]), fill=hc)
        elif hs in ("long_loose", "braid", "bob_cut", "hooded_saree"):
            pts = _smooth_poly([
                (-40, -468 * h), (-38, -508 * h), (0, -526 * h),
                (36, -508 * h), (39, -466 * h), (28, -482 * h),
                (12, -496 * h), (-10, -486 * h), (-28, -462 * h),
            ], 5)
            d.polygon(self._pts(pts), fill=hc)
            d.arc([self._pt(-26, -514 * h), self._pt(24, -488 * h)], 205, 330, fill=hi_col, width=5)
        else:
            # Sharp comic anime messy locks (NOT a puffy helmet!)
            pts = [
                (-38, -458 * h), (-44, -476 * h), (-36, -492 * h),
                (-44, -502 * h), (-28, -512 * h), (-26, -524 * h),
                (-10, -518 * h), (2, -534 * h), (14, -520 * h),
                (30, -522 * h), (34, -506 * h), (44, -498 * h),
                (38, -484 * h), (43, -474 * h), (34, -468 * h),
                (30, -482 * h), (20, -468 * h), (14, -484 * h),
                (3, -472 * h), (-4, -486 * h), (-18, -470 * h),
                (-26, -482 * h), (-30, -458 * h),
            ]
            d.polygon(self._pts(pts), fill=hc)
            # Crisp cyan-tinted hair strand highlights + pen flicks
            d.line(self._pts([(-24, -508 * h), (-2, -522 * h), (22, -512 * h)]), fill=hi_col, width=5)
            d.line(self._pts([(-14, -514 * h), (-5, -488 * h)]), fill=self.ink + (220,), width=3)
            d.line(self._pts([(10, -516 * h), (16, -486 * h)]), fill=self.ink + (220,), width=3)

        return self._finish_layer(img, outer_ink_px=4, shadow_dx=8, shadow_dy=5, shadow_strength=0.22)

    def _build_eyes(self, state: str) -> Optional[Tuple[Image.Image, Tuple[int, int]]]:
        img, d = self._new_ss()
        h = self.bh
        emo = self.dna.emotion
        sclera_col = (242, 240, 236, 255)
        iris_col = (72, 42, 24, 255)
        eyes_spec = [(-7, -460 * h, 10.2, 7.6), (23, -459 * h, 8.6, 7.2)]
        for idx, (ex, ey, rx, ry) in enumerate(eyes_spec):
            if emo in ("scared", "possessed"):
                ry *= 1.15
            x0, y0 = self._pt(ex - rx, ey - ry)
            x1, y1 = self._pt(ex + rx, ey + ry)
            if state == "closed":
                d.arc([x0, y0 + 2, x1, y1 + 4], 10, 170, fill=self.ink + (255,), width=6)
            elif state == "half":
                d.pieslice([x0, y0, x1, y1], 0, 180, fill=sclera_col, outline=self.ink + (255,), width=4)
                px, py = self._pt(ex + 2, ey + 2)
                d.ellipse([px - 6, py - 4, px + 6, py + 6], fill=iris_col)
                d.line([self._pt(ex - rx - 1, ey), self._pt(ex + rx + 1, ey)], fill=self.ink + (255,), width=7)
            else:
                d.ellipse([x0, y0, x1, y1], fill=sclera_col, outline=self.ink + (255,), width=4)
                d.arc([x0 - 2, y0 - 2, x1 + 2, y1], 190, 355, fill=self.ink + (255,), width=7)
                ir = (4.8 if emo == "scared" else 6.6) * (0.9 if idx == 1 else 1.0)
                px, py = self._pt(ex + 2.5, ey)
                d.ellipse([px - ir * 1.4, py - ir * 1.4, px + ir * 1.4, py + ir * 1.4], fill=iris_col)
                d.ellipse([px - ir * 0.72, py - ir * 0.72, px + ir * 0.72, py + ir * 0.72], fill=(10, 10, 12, 255))
                d.ellipse([px - ir * 0.9, py - ir * 0.9, px - ir * 0.25, py - ir * 0.25], fill=(255, 255, 255, 255))

        brow_col = self.hair + (255,)
        if emo == "scared":
            l_b = [(-18, -472 * h), (-7, -479 * h), (4, -482 * h)]
            r_b = [(16, -481 * h), (26, -476 * h), (33, -470 * h)]
        elif emo in ("angry", "human_villain", "sinister"):
            l_b = [(-18, -478 * h), (-6, -475 * h), (5, -470 * h)]
            r_b = [(16, -469 * h), (26, -474 * h), (33, -478 * h)]
        elif emo == "sad":
            l_b = [(-18, -472 * h), (4, -480 * h)]
            r_b = [(16, -480 * h), (32, -471 * h)]
        else:
            l_b = [(-18, -475 * h), (-6, -478 * h), (5, -476 * h)]
            r_b = [(16, -476 * h), (26, -478 * h), (33, -474 * h)]
        d.line(self._pts(l_b), fill=brow_col, width=8)
        d.line(self._pts(r_b), fill=brow_col, width=7)

        if self.dna.glasses_style != "none":
            gc = (205, 212, 220, 235)
            for ex, ey, rx, ry in eyes_spec:
                x0, y0 = self._pt(ex - rx - 3, ey - ry - 3)
                x1, y1 = self._pt(ex + rx + 3, ey + ry + 3)
                if self.dna.glasses_style == "square":
                    d.rectangle([x0, y0, x1, y1], outline=gc, width=4)
                else:
                    d.ellipse([x0, y0, x1, y1], outline=gc, width=4)
            d.line(self._pts([(4, -460 * h), (13, -460 * h)]), fill=gc, width=4)

        small = img.resize((self.LOGICAL_W, self.LOGICAL_H), Image.Resampling.LANCZOS)
        return _crop_rgba(small)

    def _build_glow_eyes(self) -> Optional[Tuple[Image.Image, Tuple[int, int]]]:
        img, d = self._new_ss()
        h = self.bh
        col = (64, 210, 255, 255) if self.dna.glow_eyes_mode == "blue" else (255, 42, 54, 255)
        for ex, ey in ((-7, -460 * h), (23, -459 * h)):
            cx, cy = self._pt(ex + 2, ey)
            d.ellipse([cx - 12, cy - 8, cx + 12, cy + 8], fill=col)
        glow = img.filter(ImageFilter.GaussianBlur(10))
        glow.alpha_composite(img)
        small = glow.resize((self.LOGICAL_W, self.LOGICAL_H), Image.Resampling.LANCZOS)
        return _crop_rgba(small)

    def _build_mouth(self, viseme: str) -> Optional[Tuple[Image.Image, Tuple[int, int]]]:
        img, d = self._new_ss()
        h = self.bh
        mx, my = 10, -430 * h
        dark = (44, 14, 18, 255)
        teeth = (242, 236, 228, 255)
        tongue = (182, 72, 86, 255)
        lip_sh = rgb_shade(self.skin, 0.56) + (235,)

        if viseme == "closed":
            pts = [(-1, my + 2), (10, my - 2), (21, my + 2)] if self.dna.emotion in ("scared", "sad") else [(-1, my), (10, my + 1), (21, my - 1)]
            d.line(self._pts(pts), fill=self.ink + (255,), width=5)
            d.line(self._pts([(5, my + 6), (15, my + 6)]), fill=lip_sh, width=3)
        elif viseme == "half":
            x0, y0 = self._pt(mx - 10, my - 4)
            x1, y1 = self._pt(mx + 12, my + 5)
            d.ellipse([x0, y0, x1, y1], fill=dark)
            d.rectangle([x0 + 4, y0 + 2, x1 - 4, y0 + 7], fill=teeth)
            d.ellipse([x0, y0, x1, y1], outline=self.ink + (255,), width=4)
        elif viseme == "open_a":
            x0, y0 = self._pt(mx - 11, my - 6)
            x1, y1 = self._pt(mx + 13, my + 10)
            d.ellipse([x0, y0, x1, y1], fill=dark)
            d.rounded_rectangle([x0 + 5, y0 + 2, x1 - 5, y0 + 9], radius=3, fill=teeth)
            d.chord([x0 + 6, y0 + 13, x1 - 6, y1 + 4], 180, 360, fill=tongue)
            d.ellipse([x0, y0, x1, y1], outline=self.ink + (255,), width=4)
        elif viseme == "round_o":
            x0, y0 = self._pt(mx - 7, my - 6)
            x1, y1 = self._pt(mx + 8, my + 9)
            d.ellipse([x0, y0, x1, y1], fill=dark, outline=self.ink + (255,), width=5)
            d.arc([x0 + 4, y1 - 8, x1 - 4, y1 - 2], 180, 360, fill=tongue, width=5)
        elif viseme == "wide_e":
            x0, y0 = self._pt(mx - 14, my - 4)
            x1, y1 = self._pt(mx + 15, my + 6)
            d.rounded_rectangle([x0, y0, x1, y1], radius=7, fill=dark)
            d.rectangle([x0 + 4, y0 + 2, x1 - 4, y0 + 9], fill=teeth)
            d.line([(x0 + 4, (y0 + y1) // 2 + 1), (x1 - 4, (y0 + y1) // 2 + 1)], fill=(208, 198, 188, 255), width=2)
            d.rounded_rectangle([x0, y0, x1, y1], radius=7, outline=self.ink + (255,), width=4)
        else:
            x0, y0 = self._pt(mx - 11, my - 3)
            x1, y1 = self._pt(mx + 12, my + 7)
            d.chord([x0, y0, x1, y1 + 8], 185, 355, fill=dark, outline=self.ink + (255,), width=4)
            d.line([(x0 + 6, y0 + 6), (x1 - 6, y0 + 6)], fill=teeth, width=5)

        small = img.resize((self.LOGICAL_W, self.LOGICAL_H), Image.Resampling.LANCZOS)
        return _crop_rgba(small)

    def _build_sweat(self) -> Optional[Tuple[Image.Image, Tuple[int, int]]]:
        img, d = self._new_ss()
        h = self.bh
        sx, sy = -22, -468 * h  # delicate temple bead, NOT next to eye!
        pts = [(sx, sy - 6.5), (sx + 3.0, sy + 1.5), (sx, sy + 4.0), (sx - 3.0, sy + 1.5)]
        d.polygon(self._pts(pts), fill=(198, 236, 255, 195), outline=(36, 56, 72, 185), width=2)
        small = img.resize((self.LOGICAL_W, self.LOGICAL_H), Image.Resampling.LANCZOS)
        return _crop_rgba(small)

    def render_pose(
        self,
        t: float = 0.0,
        viseme: str = "closed",
        blink_state: Optional[str] = None,
        tremble: bool = True,
        walk_phase: float = 0.0,
    ) -> Tuple[Image.Image, Tuple[float, float]]:
        if viseme not in VISEMES_6:
            viseme = "closed"
        if blink_state is None:
            blink_state = get_blink_state_3(t)
        if blink_state not in BLINK_STATES_3:
            blink_state = "open"

        fear = clamp(self.dna.fear_level, 0.0, 1.0)
        breath_y = math.sin(t * 2.4) * 2.8
        shake_x = (math.sin(t * 37.0) * 1.1 + math.cos(t * 23.0) * 0.7) * fear if tremble else 0.0
        shake_y = math.sin(t * 29.0) * 0.7 * fear if tremble else 0.0
        walk_bob = -abs(math.sin(walk_phase * 2.0)) * 6.0 if walk_phase != 0.0 else 0.0
        sway_hair = math.sin(t * 1.9 + 0.6) * (2.0 + fear * 1.6)
        head_tilt = math.sin(t * 1.6) * 1.8 - (2.4 * fear if self.dna.emotion == "scared" else 0.0)

        out = Image.new("RGBA", (self.LOGICAL_W, self.LOGICAL_H), (0, 0, 0, 0))

        # 1. Back hair (behind head & neck)
        _paste_rgba(out, self.back_hair, dx=int(round(shake_x * 0.6 + sway_hair * 0.4)), dy=int(round(breath_y + walk_bob)))

        # 2. Far defensive arm (BEHIND torso!)
        fa_u, fa_u_piv = self.far_arm_upper
        fa_l, fa_l_piv = self.far_arm_lower
        fasx = self.far_shoulder[0] + shake_x * 0.75
        fasy = self.far_shoulder[1] + breath_y + walk_bob
        fa_u_ang = 50.0 + math.sin(t * 2.1) * 3.0 + math.sin(t * 19.0) * 1.2 * fear
        fa_l_ang = -36.0 + math.cos(t * 2.8) * 3.5
        _paste_rotated(out, fa_u, fa_u_piv, (fasx, fasy), fa_u_ang)
        fex, fey = _rot_pt(66.0, 0.0, fa_u_ang)
        _paste_rotated(out, fa_l, fa_l_piv, (fasx + fex, fasy + fey), fa_l_ang)

        # 3. Legs grounded at y=0
        _paste_rgba(out, self.back_leg, dx=0, dy=int(round(walk_bob * 0.25)))
        _paste_rgba(out, self.front_leg, dx=0, dy=0)

        # 4. Torso with breathing & micro-tremble
        _paste_rgba(out, self.torso, dx=int(round(shake_x)), dy=int(round(breath_y + shake_y + walk_bob)))

        # 5. Head assembly
        head_layer = Image.new("RGBA", (self.LOGICAL_W, self.LOGICAL_H), (0, 0, 0, 0))
        _paste_rgba(head_layer, self.head_base)
        _paste_rgba(head_layer, self.eyes[blink_state])
        if self.glow_eyes is not None and blink_state != "closed":
            _paste_rgba(head_layer, self.glow_eyes)
        _paste_rgba(head_layer, self.mouths[viseme])
        if self.sweat_drop is not None:
            _paste_rgba(head_layer, self.sweat_drop, dy=int(round((t * 10.0) % 7.0)))
        _paste_rgba(head_layer, self.front_hair, dx=int(round(sway_hair * 0.22)))
        _paste_rotated(
            out, head_layer, self.head_pivot,
            (self.head_pivot[0] + shake_x * 0.9, self.head_pivot[1] + breath_y * 1.15 + walk_bob),
            head_tilt,
        )

        # 6. Near arm (attached seamlessly at viewer-left shoulder, reaches across waist holding flashlight!)
        na_u, na_u_piv = self.near_arm_upper
        na_l, na_l_piv = self.near_arm_lower
        nasx = self.near_shoulder[0] + shake_x * 0.85
        nasy = self.near_shoulder[1] + breath_y + walk_bob
        na_u_ang = 70.0 + math.sin(t * 2.0) * 2.4 + math.sin(t * 26.0) * 1.2 * fear
        na_l_ang = -8.0 + math.sin(t * 1.5) * 4.2 + math.sin(t * 31.0) * 1.5 * fear
        _paste_rotated(out, na_u, na_u_piv, (nasx, nasy), na_u_ang)
        nex, ney = _rot_pt(66.0, 0.0, na_u_ang)
        elbow_x, elbow_y = nasx + nex, nasy + ney
        _paste_rotated(out, na_l, na_l_piv, (elbow_x, elbow_y), na_l_ang)

        tip_dx, tip_dy = _rot_pt(self.prop_tip_local[0], self.prop_tip_local[1], na_l_ang)
        tip_xy = (elbow_x + tip_dx, elbow_y + tip_dy)

        if self.dna.facing == "left":
            out = out.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
            tip_xy = (self.LOGICAL_W - tip_xy[0], tip_xy[1])
        return out, tip_xy


# ---------------------------------------------------------------------------
# Atmospheric Cracked Indian Haveli Corridor Background + Lighting VFX
# ---------------------------------------------------------------------------
def build_haveli_corridor_bg(w: int, h: int) -> Image.Image:
    """Render rich 2D comic cracked Indian haveli corridor (cached once per video)."""
    y_grad = np.linspace(0.0, 1.0, h, dtype=np.float32)[:, None]
    bg_arr = np.zeros((h, w, 4), dtype=np.uint8)
    bg_arr[..., 0] = np.clip(14 + 20 * y_grad, 0, 255).astype(np.uint8)
    bg_arr[..., 1] = np.clip(20 + 24 * y_grad, 0, 255).astype(np.uint8)
    bg_arr[..., 2] = np.clip(28 + 28 * y_grad, 0, 255).astype(np.uint8)
    bg_arr[..., 3] = 255
    img = Image.fromarray(bg_arr, "RGBA")
    d = ImageDraw.Draw(img)

    horizon_y = int(h * 0.67)
    vp_x = int(w * 0.56)

    # Far deep doorway wall + faint spooky inner hallway shadow
    d.rectangle([0, 0, w, horizon_y], fill=(22, 28, 34, 255))
    d.rectangle([int(w * 0.42), int(h * 0.28), int(w * 0.68), horizon_y], fill=(14, 18, 22, 255))

    # Stone tiled floor with perspective seams
    d.polygon([(0, horizon_y), (w, horizon_y), (w, h), (0, h)], fill=(38, 42, 46, 255))
    for i in range(1, 7):
        fy = int(horizon_y + (h - horizon_y) * ((i / 6.0) ** 1.45))
        d.line([(0, fy), (w, fy)], fill=(18, 20, 24, 210), width=max(2, h // 320))
    for k in range(-3, 5):
        fx = int(vp_x + k * (w * 0.24))
        d.line([(vp_x, horizon_y), (fx, h)], fill=(16, 18, 22, 195), width=max(2, w // 360))

    # Perspective corridor walls
    lw_x, rw_x = int(w * 0.26), int(w * 0.78)
    d.polygon([(0, 0), (lw_x, int(h * 0.22)), (lw_x, horizon_y), (0, h)], fill=(50, 54, 58, 255), outline=(14, 15, 19, 255))
    d.polygon([(rw_x, int(h * 0.22)), (w, 0), (w, h), (rw_x, horizon_y)], fill=(44, 48, 52, 255), outline=(14, 15, 19, 255))

    # Cool blue arched window glow on right corridor wall
    win_pts = [(int(w * 0.84), int(h * 0.22)), (int(w * 0.96), int(h * 0.14)), (int(w * 0.96), int(h * 0.46)), (int(w * 0.84), int(h * 0.48))]
    win_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(win_layer).polygon(win_pts, fill=(108, 178, 216, 148))
    img.alpha_composite(win_layer.filter(ImageFilter.GaussianBlur(max(12, w // 28))))
    img.alpha_composite(win_layer)
    d = ImageDraw.Draw(img)
    d.polygon(win_pts, outline=(18, 22, 28, 255))
    # Window grill bars
    for frac in (0.33, 0.66):
        wx = int(w * (0.84 + 0.12 * frac))
        d.line([(wx, int(h * (0.22 - 0.08 * frac))), (wx, int(h * (0.48 - 0.02 * frac)))], fill=(24, 30, 38, 225), width=max(2, w // 260))

    # Barred wooden haveli door on left corridor wall
    door_pts = [(int(w * 0.05), int(h * 0.24)), (int(w * 0.20), int(h * 0.30)), (int(w * 0.20), int(h * 0.72)), (int(w * 0.05), int(h * 0.78))]
    d.polygon(door_pts, fill=(64, 44, 34, 255), outline=(14, 15, 18, 255))
    for bx in np.linspace(0.08, 0.17, 4):
        d.line([(int(w * bx), int(h * 0.26)), (int(w * bx), int(h * 0.54))], fill=(18, 16, 16, 235), width=max(3, w // 220))
    d.line([(int(w * 0.05), int(h * 0.54)), (int(w * 0.20), int(h * 0.55))], fill=(16, 14, 14, 240), width=max(4, w // 180))

    # Exposed weathered brick patches ONLY on plaster wall (never overlapping wood door or window!)
    for bx, by, cols, rows in ((int(w * 0.21), int(h * 0.52), 2, 4), (int(w * 0.84), int(h * 0.56), 3, 4)):
        bw, bh_b = max(12, w // 38), max(8, h // 92)
        for rr in range(rows):
            off = (bw // 2) if (rr % 2) else 0
            for cc in range(cols):
                x0 = bx + cc * (bw + 2) + off
                y0 = by + rr * (bh_b + 2)
                tint = (114 + (rr * 9 + cc * 5) % 24, 60, 44, 220)
                d.rectangle([x0, y0, x0 + bw, y0 + bh_b], fill=tint, outline=(26, 18, 16, 220), width=2)

    # Solid foreground Indian stone pillars + curved arch spandrels
    arch_w = max(24, w // 15)
    arch_h = int(h * 0.18)
    arch_mask = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ad = ImageDraw.Draw(arch_mask)
    ad.rectangle([0, 0, w, arch_h // 2], fill=(28, 32, 36, 255))
    ad.rectangle([0, 0, arch_w, h], fill=(32, 35, 40, 255))
    ad.rectangle([w - arch_w, 0, w, h], fill=(32, 35, 40, 255))
    # Carve clean rounded arch opening at top
    cut = Image.new("L", (w, h), 255)
    cd = ImageDraw.Draw(cut)
    cd.ellipse([arch_w - 4, int(h * 0.015), w - arch_w + 4, arch_h + int(h * 0.10)], fill=0)
    arch_a = np.minimum(np.asarray(arch_mask.getchannel("A")), np.asarray(cut))
    arch_mask.putalpha(Image.fromarray(arch_a))
    img.alpha_composite(arch_mask)
    d = ImageDraw.Draw(img)
    d.arc([arch_w - 4, int(h * 0.015), w - arch_w + 4, arch_h + int(h * 0.10)], 180, 360, fill=(92, 122, 142, 130), width=max(3, w // 180))

    # Plaster cracks
    for c in (
        [(int(w * 0.29), int(h * 0.26)), (int(w * 0.34), int(h * 0.34)), (int(w * 0.31), int(h * 0.41))],
        [(int(w * 0.68), int(h * 0.30)), (int(w * 0.72), int(h * 0.38)), (int(w * 0.75), int(h * 0.44))],
        [(int(w * 0.14), int(h * 0.80)), (int(w * 0.32), int(h * 0.86)), (int(w * 0.44), int(h * 0.91))],
    ):
        d.line(c, fill=(12, 14, 16, 200), width=max(2, w // 360))

    # Realistic concentric curved cobwebs in top arch corners
    for cx, cy, sx in ((arch_w, int(h * 0.05), 1), (w - arch_w, int(h * 0.05), -1)):
        rad_max = min(w * 0.19, h * 0.14)
        angs = [12, 34, 56, 78]
        for ang in angs:
            r = math.radians(ang)
            d.line([(cx, cy), (cx + sx * math.cos(r) * rad_max, cy + math.sin(r) * rad_max)], fill=(185, 202, 214, 62), width=1)
        for ring in (0.34, 0.62, 0.90):
            rr = rad_max * ring
            pts = [(cx + sx * math.cos(math.radians(a)) * rr, cy + math.sin(math.radians(a)) * rr) for a in angs]
            d.line(pts, fill=(185, 202, 214, 52), width=1)

    return img


_VIG_CACHE: Dict[Tuple[int, int], np.ndarray] = {}


def _get_vignette(w: int, h: int) -> np.ndarray:
    key = (w, h)
    vig = _VIG_CACHE.get(key)
    if vig is None:
        yy, xx = np.ogrid[:h, :w]
        nx = (xx - w * 0.5) / (w * 0.58)
        ny = (yy - h * 0.48) / (h * 0.58)
        vig = np.clip(1.0 - np.clip((nx * nx + ny * ny - 0.55) * 0.42, 0.0, 0.46), 0.54, 1.0).astype(np.float32)
        if len(_VIG_CACHE) > 4:
            _VIG_CACHE.clear()
        _VIG_CACHE[key] = vig
    return vig


def composite_flashlight_and_fog(
    frame: Image.Image,
    tip_xy: Tuple[float, float],
    facing: str,
    t: float,
    prop: str = "flashlight",
    fog_density: float = 0.58,
) -> Image.Image:
    w, h = frame.size
    out = frame.convert("RGBA")

    tx, ty = tip_xy
    if prop == "flashlight":
        flicker = 0.92 + 0.06 * math.sin(t * 17.0) + 0.04 * math.cos(t * 29.0)
        dir_x = 1.0 if facing == "right" else -1.0
        beam_len = w * 0.62
        spread = h * 0.21
        sweep_y = math.sin(t * 1.4) * h * 0.025
        bx = tx + dir_x * beam_len
        by = ty + h * 0.04 + sweep_y

        cone = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        cd = ImageDraw.Draw(cone)
        cd.polygon([(tx, ty - 7), (bx, by - spread), (bx, by + spread), (tx, ty + 7)],
                   fill=(255, 224, 140, int(86 * flicker)))
        cd.polygon([(tx, ty - 4), (bx * 0.85 + tx * 0.15, by - spread * 0.52), (bx * 0.85 + tx * 0.15, by + spread * 0.52), (tx, ty + 4)],
                   fill=(255, 242, 192, int(68 * flicker)))
        cone = cone.filter(ImageFilter.GaussianBlur(max(10, w // 44)))
        hs = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        hr = max(18, w // 22)
        ImageDraw.Draw(hs).ellipse([tx - hr, ty - hr, tx + hr, ty + hr], fill=(255, 250, 214, int(215 * flicker)))
        out.alpha_composite(cone)
        out.alpha_composite(hs.filter(ImageFilter.GaussianBlur(max(8, hr // 2))))

        dust = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        dd = ImageDraw.Draw(dust)
        for i in range(18):
            frac = ((i * 0.173 + t * 0.09) % 0.86) + 0.06
            px = tx + dir_x * beam_len * frac
            py_c = ty + (by - ty) * frac
            off = math.sin(i * 4.13 + t * 1.3) * spread * frac * 0.72
            rad = max(2, (i % 3) + 1)
            alpha = int(185 * (1.0 - frac * 0.70) * flicker)
            dd.ellipse([px - rad, py_c + off - rad, px + rad, py_c + off + rad], fill=(255, 242, 198, alpha))
        out.alpha_composite(dust)
    elif prop == "diya":
        flicker = 0.88 + 0.10 * math.sin(t * 14.0)
        gl = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        rad = max(60, w // 5)
        ImageDraw.Draw(gl).ellipse([tx - rad, ty - rad, tx + rad, ty + rad], fill=(255, 178, 72, int(108 * flicker)))
        out.alpha_composite(gl.filter(ImageFilter.GaussianBlur(max(18, rad // 3))))

    if fog_density > 0.0:
        fog = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        fd = ImageDraw.Draw(fog)
        drift = (t * 28.0) % w
        for i in range(5):
            cx = ((i * w * 0.28 + drift) % (w + w * 0.4)) - w * 0.2
            cy = h * (0.78 + (i % 2) * 0.07)
            fd.ellipse([cx - w * 0.26, cy - h * 0.085, cx + w * 0.26, cy + h * 0.085], fill=(158, 178, 192, int(46 * fog_density)))
        out.alpha_composite(fog.filter(ImageFilter.GaussianBlur(max(18, w // 22))))

    vig = _get_vignette(w, h)
    arr = np.asarray(out, dtype=np.float32)
    arr[..., 0] *= vig
    arr[..., 1] *= vig
    arr[..., 2] *= vig
    return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), "RGBA")


# ---------------------------------------------------------------------------
# Flat BEFORE Renderer (simple uniform-ink geometric vector comparison)
# ---------------------------------------------------------------------------
def render_before_flat_frame(w: int = 640, h: int = 720) -> Image.Image:
    img = Image.new("RGBA", (w, h), (96, 102, 108, 255))
    d = ImageDraw.Draw(img)
    d.polygon([(0, 0), (w, 0), (w, int(h * 0.72)), (0, int(h * 0.72))], fill=(112, 118, 122, 255))
    d.polygon([(0, 0), (int(w * 0.16), int(h * 0.18)), (int(w * 0.16), int(h * 0.68)), (0, h)], fill=(86, 92, 98, 255), outline=(36, 38, 42, 255))
    d.polygon([(0, int(h * 0.72)), (w, int(h * 0.72)), (w, h), (0, h)], fill=(90, 94, 98, 255))
    d.line([(0, int(h * 0.72)), (w, int(h * 0.72))], fill=(36, 38, 42, 255), width=3)

    cx, gy = int(w * 0.44), int(h * 0.87)
    ink = (22, 22, 24, 255)
    d.polygon([(cx + 112, gy - 208), (w, gy - 285), (w, gy - 110)], fill=(238, 220, 148, 145))
    d.ellipse([cx - 64, gy - 14, cx + 64, gy + 14], fill=(64, 68, 72, 255))
    d.rectangle([cx - 32, gy - 170, cx - 4, gy - 12], fill=(48, 54, 64, 255), outline=ink, width=4)
    d.rectangle([cx + 4, gy - 170, cx + 32, gy - 12], fill=(48, 54, 64, 255), outline=ink, width=4)
    d.ellipse([cx - 38, gy - 20, cx + 2, gy + 4], fill=(46, 42, 38, 255), outline=ink, width=4)
    d.ellipse([cx + 2, gy - 20, cx + 42, gy + 4], fill=(46, 42, 38, 255), outline=ink, width=4)
    d.rounded_rectangle([cx - 48, gy - 300, cx + 48, gy - 165], radius=16, fill=(76, 118, 128, 255), outline=ink, width=4)
    d.rectangle([cx - 18, gy - 296, cx + 18, gy - 168], fill=(138, 152, 156, 255))
    d.rounded_rectangle([cx - 66, gy - 286, cx - 38, gy - 182], radius=14, fill=(76, 118, 128, 255), outline=ink, width=4)
    d.rounded_rectangle([cx + 30, gy - 274, cx + 92, gy - 216], radius=14, fill=(76, 118, 128, 255), outline=ink, width=4)
    d.rectangle([cx + 76, gy - 218, cx + 118, gy - 198], fill=(78, 82, 86, 255), outline=ink, width=4)
    d.ellipse([cx - 42, gy - 392, cx + 42, gy - 296], fill=(190, 134, 96, 255), outline=ink, width=4)
    d.chord([cx - 44, gy - 404, cx + 44, gy - 324], 180, 360, fill=(32, 26, 24, 255), outline=ink, width=4)
    d.ellipse([cx - 16, gy - 356, cx - 8, gy - 346], fill=ink)
    d.ellipse([cx + 10, gy - 356, cx + 18, gy - 346], fill=ink)
    d.arc([cx - 14, gy - 328, cx + 16, gy - 310], 195, 345, fill=ink, width=4)
    return img


# ---------------------------------------------------------------------------
# High-level Scene Renderer & CLI Export
# ---------------------------------------------------------------------------
def render_comparison_image(out_path: Path, preset: str = "young_man") -> Path:
    pw, ph = 640, 720
    before = render_before_flat_frame(pw, ph)

    bg = build_haveli_corridor_bg(pw, ph)
    dna = PRESET_CAST_V11.get(preset, PRESET_CAST_V11["young_man"])
    puppet = CelPuppetV11(dna)
    p_img, tip_local = puppet.render_pose(t=0.65, viseme="open_a", blink_state="open", tremble=True)
    scale = 1.05
    sw, sh = int(p_img.width * scale), int(p_img.height * scale)
    p_scaled = p_img.resize((sw, sh), Image.Resampling.LANCZOS)
    px = int(pw * 0.37 - puppet.ORIGIN_X * scale)
    py = int(ph * 0.96 - puppet.ORIGIN_Y * scale)

    shadow = Image.new("RGBA", (pw, ph), (0, 0, 0, 0))
    gx, gy = int(pw * 0.37), int(ph * 0.955)
    ImageDraw.Draw(shadow).ellipse([gx - 115, gy - 20, gx + 115, gy + 24], fill=(0, 0, 0, 178))
    bg.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(14)))
    bg.alpha_composite(p_scaled, (px, py))

    tip_world = (px + tip_local[0] * scale, py + tip_local[1] * scale)
    after = composite_flashlight_and_fog(bg, tip_world, dna.facing, t=0.65, prop=dna.prop)

    canvas = Image.new("RGBA", (pw * 2, ph), (12, 14, 18, 255))
    canvas.alpha_composite(before, (0, 0))
    canvas.alpha_composite(after, (pw, 0))
    cd = ImageDraw.Draw(canvas)
    cd.line([(pw, 0), (pw, ph)], fill=(110, 224, 255, 255), width=5)

    try:
        font = ImageFont.truetype("/system/fonts/Roboto-Bold.ttf", 21)
    except Exception:
        font = ImageFont.load_default()
    for lx, txt, box_w in ((22, "BEFORE: Flat 2D Vector", 290), (pw + 22, "AFTER: Cel-Shaded v11 Engine", 346)):
        cd.rounded_rectangle([lx - 8, 16, lx + box_w, 52], radius=8, fill=(14, 18, 26, 215), outline=(92, 184, 220, 180), width=2)
        cd.text((lx + 6, 22), txt, fill=(242, 246, 250, 255), font=font)

    out_path.parent.mkdir(parents=True, exist_ok=True)
    canvas.convert("RGB").save(out_path, quality=92)
    return out_path


def decode_audio_to_mono_pcm(audio_path: Path, sr: int = 16000) -> Tuple[np.ndarray, float]:
    """Decode any audio file (mp3/wav/m4a/ogg) via ffmpeg into mono float32 PCM."""
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        raise RuntimeError("ffmpeg is not available on PATH")
    src = Path(audio_path)
    if not src.exists():
        raise FileNotFoundError(f"Audio file not found: {src}")
    proc = subprocess.run(
        [
            ffmpeg, "-hide_banner", "-loglevel", "error",
            "-i", str(src), "-vn", "-ac", "1", "-ar", str(sr),
            "-f", "f32le", "-acodec", "pcm_f32le", "-",
        ],
        check=True,
        capture_output=True,
    )
    pcm = np.frombuffer(proc.stdout, dtype=np.float32)
    dur = float(len(pcm)) / float(max(1, sr))
    return pcm, dur


def render_vertical_demo_video(
    out_path: Path,
    duration: Optional[float] = 3.5,
    fps: int = 24,
    size: Tuple[int, int] = (1080, 1920),
    preset: str = "young_man",
    audio_path: Optional[Path] = None,
) -> Path:
    """Render clean 9:16 vertical animated horror video (NO burned subtitles).

    If audio_path is given, decodes voiceover PCM, auto-computes 6-viseme lip-sync
    frame-by-frame, and muxes the real audio track into the output MP4.
    """
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        raise RuntimeError("ffmpeg is not available on PATH")

    sr = 16000
    pcm: Optional[np.ndarray] = None
    audio_src: Optional[Path] = None
    if audio_path is not None:
        audio_src = Path(audio_path)
        pcm, audio_dur = decode_audio_to_mono_pcm(audio_src, sr=sr)
        if audio_dur <= 0.05:
            raise ValueError(f"Decoded audio is empty or too short: {audio_src}")
        eff_duration = audio_dur if duration is None else min(float(duration), audio_dur)
    else:
        eff_duration = 3.5 if duration is None else float(duration)

    w, h = size
    nframes = max(1, int(round(eff_duration * fps)))
    dna = PRESET_CAST_V11.get(preset, PRESET_CAST_V11["young_man"])
    puppet = CelPuppetV11(dna)
    base_bg = build_haveli_corridor_bg(w, h)

    shadow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    char_cx = int(w * 0.34)
    gy = int(h * 0.875)
    ImageDraw.Draw(shadow).ellipse([char_cx - int(w * 0.22), gy - int(h * 0.018), char_cx + int(w * 0.22), gy + int(h * 0.02)], fill=(0, 0, 0, 178))
    base_bg.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(24)))

    if pcm is not None:
        timeline = extract_viseme_timeline_6(pcm[: int(eff_duration * sr)], sr=sr, fps=fps, nframes=nframes)
        visemes = [v for _, v in timeline]
    else:
        seq = ("closed", "half", "open_a", "round_o", "wide_e", "open_a", "frown_sh", "closed", "half", "open_a", "wide_e", "round_o")
        visemes = [seq[(fi // 4) % len(seq)] for fi in range(nframes)]

    scale = h * 0.62 / puppet.ORIGIN_Y

    out_path.parent.mkdir(parents=True, exist_ok=True)
    cmd = [
        ffmpeg, "-y", "-hide_banner", "-loglevel", "error",
        "-f", "rawvideo", "-pix_fmt", "rgb24",
        "-s", f"{w}x{h}", "-r", str(fps), "-i", "-",
    ]
    if audio_src is not None:
        cmd += ["-i", str(audio_src), "-map", "0:v:0", "-map", "1:a:0", "-c:a", "aac", "-b:a", "128k", "-shortest"]
    else:
        cmd += ["-an"]
    cmd += [
        "-c:v", "libx264", "-pix_fmt", "yuv420p",
        "-preset", "veryfast", "-crf", "22",
        "-t", f"{eff_duration:.3f}",
        "-movflags", "+faststart",
        str(out_path),
    ]
    proc = subprocess.Popen(cmd, stdin=subprocess.PIPE)
    assert proc.stdin is not None
    try:
        for fi in range(nframes):
            t = fi / float(fps)
            viseme = visemes[fi]
            blink = get_blink_state_3(t, offset=1.8, interval=2.8)
            frame = base_bg.copy()
            p_img, tip_local = puppet.render_pose(t=t, viseme=viseme, blink_state=blink, tremble=True)
            sw, sh = int(p_img.width * scale), int(p_img.height * scale)
            p_scaled = p_img.resize((sw, sh), Image.Resampling.BILINEAR)
            px = int(char_cx - puppet.ORIGIN_X * scale)
            py = int(h * 0.88 - puppet.ORIGIN_Y * scale)
            frame.alpha_composite(p_scaled, (px, py))
            tip_world = (px + tip_local[0] * scale, py + tip_local[1] * scale)
            final = composite_flashlight_and_fog(frame, tip_world, dna.facing, t=t, prop=dna.prop)
            proc.stdin.write(final.convert("RGB").tobytes())
    finally:
        proc.stdin.close()
        rc = proc.wait()
    if rc != 0:
        raise RuntimeError(f"ffmpeg exited with code {rc}")
    return out_path


def _parse_args() -> argparse.Namespace:
    ap = argparse.ArgumentParser(description="CineCode-AI Cel-Shaded 2D Horror Puppet Engine v11")
    ap.add_argument("--preset", default="young_man", choices=sorted(PRESET_CAST_V11.keys()))
    ap.add_argument("--preview-comparison", type=Path, help="Output side-by-side BEFORE vs AFTER JPG")
    ap.add_argument("--demo-video", type=Path, help="Output clean 9:16 vertical MP4 demo")
    ap.add_argument("--audio", type=Path, default=None, help="Voiceover MP3/WAV/M4A for real 6-viseme lip-sync & mux")
    ap.add_argument("--duration", type=float, default=None, help="Optional duration override in seconds")
    ap.add_argument("--fps", type=int, default=24)
    ap.add_argument("--width", type=int, default=1080)
    ap.add_argument("--height", type=int, default=1920)
    return ap.parse_args()


if __name__ == "__main__":
    args = _parse_args()
    if args.preview_comparison:
        out = render_comparison_image(args.preview_comparison, preset=args.preset)
        print(f"COMPARISON_OK: {out}")
    if args.demo_video:
        out = render_vertical_demo_video(
            args.demo_video, duration=args.duration, fps=args.fps,
            size=(args.width, args.height), preset=args.preset,
            audio_path=args.audio,
        )
        print(f"DEMO_VIDEO_OK: {out}")
