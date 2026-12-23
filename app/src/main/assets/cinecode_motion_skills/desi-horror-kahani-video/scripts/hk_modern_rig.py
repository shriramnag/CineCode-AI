"""Modern 2D Horror, Animation & Lip-Sync Plugin engine for Desi Horror Stories.

Zero external dependencies: pure Pillow + NumPy.
Designed for 4GB RAM Android devices using pre-rendered layered cel-shaded sprites
+ fast per-frame affine bone transforms (breathing, blinking, trembling, walk cycle,
talking hand gestures, 4-viseme audio FFT lip-sync, flashlight/rim/fog VFX, and
auto speaker close-up camera).
"""
import math
import subprocess
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageChops

from hk_draw import (
    Canvas, FW, FH, CW, CH, OX, OY, SS, C,
    shade, mix, rgba, grunge_layer, darken_texture
)
from hk_chars import SKIN, bez, arch_pts, nose, wrinkles
from hk_scenes import draw_bg, draw_prop

DEFAULT_MODERN_CFG = {
    "enabled": False,
    "characterKind": "mummy",
    "celShading": True,
    "breathing": True,
    "blinking": True,
    "trembling": True,
    "walking": False,
    "handGestures": True,
    "lipSyncEnabled": True,
    "lipSyncSensitivity": 1.35,
    "flashlightEnabled": True,
    "flashlightIntensity": 0.78,
    "rimLighting": True,
    "castShadows": True,
    "glowEyesMode": "red",  # "off" | "red" | "blue"
    "fogDensity": 0.62,
    "autoSpeakerZoom": True,
    "cameraPan": True,
    "cameraShake": True,
}


def resolve_modern_cfg(st, sh=None):
    """Merge default plugin config with story-level and shot-level overrides."""
    raw = st.get("modern_2d_plugin", False)
    if isinstance(raw, bool):
        cfg = dict(DEFAULT_MODERN_CFG, enabled=raw)
    elif isinstance(raw, dict):
        cfg = dict(DEFAULT_MODERN_CFG, **raw)
        cfg.setdefault("enabled", True)
    else:
        cfg = dict(DEFAULT_MODERN_CFG)
    if sh and isinstance(sh.get("modern_2d_plugin"), dict):
        cfg.update(sh["modern_2d_plugin"])
    elif sh and isinstance(sh.get("modern_2d_plugin"), bool):
        cfg["enabled"] = sh["modern_2d_plugin"]
    return cfg


def is_modern_enabled(st, sh=None):
    if sh and sh.get("type") in ("card", "season_card"):
        return False
    return bool(resolve_modern_cfg(st, sh).get("enabled", False))


# ------------------------------------------------------------------ Lip-Sync Audio Analyzer
def extract_lipsync_timeline(vo, vo_range, fps, nframes, sensitivity=1.35, sr=48000):
    """Compute per-frame (amplitude 0..1, viseme_name) from shot voiceover slice.

    Uses time-domain RMS envelope + low-vs-mid FFT energy ratio to map syllables
    into 4 zero-lag visemes: 'closed', 'slightly_open', 'wide_open', 'round_o'.
    """
    if vo is None or vo_range is None or len(vo) == 0:
        return [(0.0, "closed")] * nframes

    a_sec, b_sec = vo_range
    s0 = max(0, int(a_sec * sr))
    s1 = min(len(vo), int(b_sec * sr))
    seg = vo[s0:s1]
    if len(seg) < 64:
        return [(0.0, "closed")] * nframes

    seg_peak = float(np.max(np.abs(seg))) or 1.0
    norm_seg = seg / seg_peak
    win_n = max(512, int(sr / fps))
    raw_amps = []
    ratios = []

    for fi in range(nframes):
        center = int((fi + 0.5) * len(norm_seg) / max(1, nframes))
        lo = max(0, center - win_n // 2)
        hi = min(len(norm_seg), lo + win_n)
        chunk = norm_seg[lo:hi]
        if len(chunk) < 32:
            raw_amps.append(0.0)
            ratios.append(0.0)
            continue
        rms = float(np.sqrt(np.mean(chunk * chunk)))
        amp = min(1.0, rms * 2.9 * float(sensitivity))
        raw_amps.append(amp)

        # Lightweight spectral vowel classifier (300-850Hz vs 900-3500Hz)
        if amp >= 0.24:
            spec = np.abs(np.fft.rfft(chunk * np.hanning(len(chunk))))
            freqs = np.fft.rfftfreq(len(chunk), 1.0 / sr)
            lo_e = float(np.mean(spec[(freqs >= 250) & (freqs < 850)])) if np.any((freqs >= 250) & (freqs < 850)) else 0.0
            mid_e = float(np.mean(spec[(freqs >= 850) & (freqs < 3200)])) if np.any((freqs >= 850) & (freqs < 3200)) else 0.0
            ratios.append(lo_e / max(1e-5, mid_e))
        else:
            ratios.append(0.0)

    # Exponential smoothing to eliminate jitter while preserving consonant snaps (CLOSED / AH / OH / EE)
    out = []
    smooth = 0.0
    for fi, (amp, ratio) in enumerate(zip(raw_amps, ratios)):
        smooth = smooth * 0.42 + amp * 0.58
        if smooth < 0.08:
            v = "closed"
        elif ratio > 1.38 and smooth < 0.70:
            v = "round_o"  # OH vowel
        elif smooth >= 0.42:
            v = "wide_open"  # AH open vowel
        else:
            v = "slightly_open"  # EE / mid consonant-vowel articulation
        out.append((smooth, v))
    return out


def solve_2bone_ik(dx, dy, l1, l2, bend_sign=1.0):
    """Lightweight analytical 2-bone IK solver with anatomical joint angle limits."""
    dist_sq = dx * dx + dy * dy
    dist = math.sqrt(max(1e-4, dist_sq))
    max_reach = max(4.0, (l1 + l2) * 0.985)
    min_reach = abs(l1 - l2) + 4.0
    d = max(min_reach, min(max_reach, dist))

    cos_a = max(-1.0, min(1.0, (l1 * l1 + d * d - l2 * l2) / max(1e-4, 2.0 * l1 * d)))
    cos_b = max(-1.0, min(1.0, (l1 * l1 + l2 * l2 - d * d) / max(1e-4, 2.0 * l1 * l2)))
    base_ang = math.atan2(dx, dy)
    theta1 = base_ang - bend_sign * math.acos(cos_a)
    theta2 = bend_sign * (math.pi - math.acos(cos_b))
    return math.degrees(theta1), math.degrees(theta2)


# ------------------------------------------------------------------ Cel-Shaded Layered Rig
def _cel_shade_head_region(head_img, hx, hy, rx, ry, pal_skin, rim_on=True):
    """Apply crisp 2-tone cel shadow + optional moonlight rim edge onto head sprite."""
    arr = np.asarray(head_img, dtype=np.uint8).copy()
    alpha = arr[..., 3] > 20
    yy, xx = np.ogrid[:arr.shape[0], :arr.shape[1]]
    sx, sy = (hx + OX) * SS, (hy + OY) * SS
    srx, sry = max(1.0, rx * SS), max(1.0, ry * SS)

    # Right/lower crescent cel shadow on the right cheek + jawline
    nx = (xx - sx) / srx
    ny = (yy - sy) / sry
    shadow_mask = alpha & ((nx * 0.88 + ny * 0.45) > 0.34)
    arr[shadow_mask, 0] = np.clip(arr[shadow_mask, 0].astype(np.int32) * 76 // 100, 0, 255).astype(np.uint8)
    arr[shadow_mask, 1] = np.clip(arr[shadow_mask, 1].astype(np.int32) * 72 // 100, 0, 255).astype(np.uint8)
    arr[shadow_mask, 2] = np.clip(arr[shadow_mask, 2].astype(np.int32) * 78 // 100, 0, 255).astype(np.uint8)

    if rim_on:
        # Slim edge-only cyan moonlight highlight along left cheek/jaw silhouette
        rad = np.sqrt(nx * nx + ny * ny)
        rim_mask = alpha & (rad > 0.965) & (rad < 1.012) & (nx < -0.58) & (ny > -0.18) & (ny < 0.46)
        arr[rim_mask, 0] = np.clip(arr[rim_mask, 0].astype(np.int32) + 32, 0, 255).astype(np.uint8)
        arr[rim_mask, 1] = np.clip(arr[rim_mask, 1].astype(np.int32) + 98, 0, 255).astype(np.uint8)
        arr[rim_mask, 2] = np.clip(arr[rim_mask, 2].astype(np.int32) + 158, 0, 255).astype(np.uint8)

    return Image.fromarray(arr, "RGBA")


def _draw_mouth_sprite(rx, ry, viseme, mood, skin):
    """Build tight RGBA crop containing 4 crisp comic phonemes: CLOSED, AH, OH, EE."""
    pw = max(28, int(rx * 1.05 * SS))
    ph = max(24, int(ry * 0.62 * SS))
    img = Image.new("RGBA", (pw, ph), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx, cy = pw / 2.0, ph / 2.0
    mw = rx * 0.34 * SS
    lw = max(2, int(rx * 0.038 * SS))
    dark = (42, 10, 14, 255)
    outline = (22, 12, 12, 255)

    # Alias normalization (supports both canonical AH/OH/EE and wide_open/round_o/slightly_open)
    key = {
        "ah": "wide_open",
        "oh": "round_o",
        "ee": "slightly_open",
    }.get(str(viseme).lower(), viseme)

    if key == "closed":
        if mood in ("scared", "sad"):
            d.arc([cx - mw, cy - ry * 0.04 * SS, cx + mw, cy + ry * 0.14 * SS], 195, 345, fill=outline, width=lw)
        elif mood == "smile":
            d.arc([cx - mw, cy - ry * 0.12 * SS, cx + mw, cy + ry * 0.08 * SS], 15, 165, fill=outline, width=lw)
        else:
            d.line([(cx - mw * 0.85, cy), (cx, cy + lw * 0.4), (cx + mw * 0.85, cy)], fill=outline, width=lw)
    elif key == "round_o":
        # OH shape: rounded pursed lips with interior darkness & slight upper teeth tip
        orx, ory = max(5, mw * 0.48), max(6, ry * 0.145 * SS)
        d.ellipse([cx - orx, cy - ory, cx + orx, cy + ory], fill=dark, outline=outline, width=lw)
        d.rounded_rectangle([cx - orx * 0.55, cy - ory * 0.78, cx + orx * 0.55, cy - ory * 0.36], radius=2, fill=(240, 234, 224, 255))
    elif key == "slightly_open":
        # EE phoneme: tense horizontal grimace/smile showing upper & lower teeth cleanly
        open_w = mw * 1.02
        open_h = max(4, ry * 0.082 * SS)
        d.rounded_rectangle(
            [cx - open_w, cy - open_h, cx + open_w, cy + open_h],
            radius=max(3, int(open_h * 0.65)), fill=(244, 238, 230, 255), outline=outline, width=lw
        )
        d.line([(cx - open_w * 0.82, cy), (cx + open_w * 0.82, cy)], fill=shade(skin, 0.48) + (180,), width=max(1, lw // 2))
    else:
        # AH phoneme: full drop-jaw oval with upper teeth + curled tongue
        open_w = mw * 0.96
        open_h = max(6, ry * 0.18 * SS)
        d.ellipse([cx - open_w, cy - open_h * 0.68, cx + open_w, cy + open_h * 1.15], fill=dark)
        d.rounded_rectangle(
            [cx - open_w * 0.72, cy - open_h * 0.58, cx + open_w * 0.72, cy - open_h * 0.06],
            radius=max(2, int(lw)), fill=(244, 238, 230, 255)
        )
        d.chord(
            [cx - open_w * 0.58, cy + open_h * 0.16, cx + open_w * 0.58, cy + open_h * 1.1],
            180, 360, fill=(186, 74, 90, 255)
        )
        d.ellipse([cx - open_w, cy - open_h * 0.68, cx + open_w, cy + open_h * 1.15], outline=outline, width=lw)

    return img.resize((max(14, pw // SS), max(12, ph // SS)), Image.LANCZOS)


def _draw_arm_sprite(arm_len, thickness, cloth_col, skin_col, is_right=False, hold_flashlight=False):
    """Pre-render articulated upper+lower arm sprite + optional handheld horror flashlight."""
    pad = int(thickness * 2.2)
    w = int(thickness * 4.4 + pad * 2)
    h = int((arm_len + thickness * 2.8) + pad)
    img = Image.new("RGBA", (w * SS, h * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx = (w * SS) / 2.0
    tw = thickness * SS
    al = arm_len * SS
    outline = (14, 14, 18, 255)
    lw = max(2, int(tw * 0.14))

    # Upper arm sleeve with hoodie cuff fold
    d.rounded_rectangle(
        [cx - tw * 0.68, tw * 0.2, cx + tw * 0.68, al * 0.56],
        radius=max(4, int(tw * 0.5)), fill=cloth_col + (255,), outline=outline, width=lw
    )
    bend = -tw * 0.35 if is_right else tw * 0.35
    d.rounded_rectangle(
        [cx + bend - tw * 0.46, al * 0.48, cx + bend + tw * 0.46, al * 0.96],
        radius=max(4, int(tw * 0.4)), fill=skin_col + (255,), outline=outline, width=lw
    )
    hx_p, hy_p = cx + bend, al * 1.02 + tw * 0.2
    d.ellipse(
        [hx_p - tw * 0.56, al * 0.90, hx_p + tw * 0.56, al * 1.08 + tw * 0.42],
        fill=skin_col + (255,), outline=outline, width=lw
    )
    if hold_flashlight:
        # Cel-shaded tactical torch grip & glowing lens pointing forward
        tx = hx_p - tw * 0.9
        ty = hy_p - tw * 0.32
        d.rounded_rectangle([tx, ty, tx + tw * 1.9, ty + tw * 0.68], radius=max(3, int(tw * 0.2)), fill=(46, 52, 62, 255), outline=outline, width=lw)
        d.polygon([(tx + tw * 1.75, ty - tw * 0.18), (tx + tw * 2.25, ty - tw * 0.32), (tx + tw * 2.25, ty + tw * 1.0), (tx + tw * 1.75, ty + tw * 0.86)], fill=(70, 78, 92, 255), outline=outline, width=lw)
        d.ellipse([tx + tw * 2.05, ty - tw * 0.26, tx + tw * 2.38, ty + tw * 0.92], fill=(255, 240, 175, 255), outline=outline, width=max(1, lw // 2))
    small = img.resize((w, h), Image.LANCZOS)
    return small, (w // 2, int(tw * 0.5))


def _draw_leg_sprite(leg_len, thickness, pant_col=(36, 44, 62)):
    """Pre-render articulated thigh + knee + calf + sneaker sprite anchored at hip pivot."""
    pad = int(thickness * 1.6)
    w = int(thickness * 3.4 + pad * 2)
    h = int(leg_len + thickness * 2.2 + pad)
    img = Image.new("RGBA", (w * SS, h * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx = (w * SS) / 2.0
    tw = thickness * SS
    ll = leg_len * SS
    outline = (14, 14, 18, 255)
    lw = max(2, int(tw * 0.14))

    d.rounded_rectangle([cx - tw * 0.62, tw * 0.2, cx + tw * 0.62, ll * 0.52], radius=max(4, int(tw * 0.4)), fill=pant_col + (255,), outline=outline, width=lw)
    d.rounded_rectangle([cx - tw * 0.52, ll * 0.48, cx + tw * 0.52, ll * 0.94], radius=max(4, int(tw * 0.35)), fill=shade(pant_col, 0.84) + (255,), outline=outline, width=lw)
    # Sneaker with crisp white sole
    d.rounded_rectangle([cx - tw * 0.65, ll * 0.90, cx + tw * 0.95, ll * 1.06], radius=max(4, int(tw * 0.25)), fill=(90, 94, 86, 255), outline=outline, width=lw)
    d.line([(cx - tw * 0.58, ll * 1.02), (cx + tw * 0.88, ll * 1.02)], fill=(235, 236, 232, 255), width=max(2, int(tw * 0.18)))
    small = img.resize((w, h), Image.LANCZOS)
    return small, (w // 2, int(tw * 0.5))


def _resolve_clothes(kind, opts):
    if kind in ("mummy",):
        return opts.get("cloth", C["green_saree"]), (217, 177, 59)
    if kind == "bua":
        return (150, 34, 52), (226, 182, 80)
    if kind == "dadi":
        return C["cream"], C["maroon"]
    if kind == "girl":
        return opts.get("shirt", (184, 72, 92)), (245, 196, 81)
    if kind == "boy":
        return opts.get("shirt", C["blue_shirt"]), (96, 165, 250)
    if kind == "papa":
        return C["kurta_blue"], (147, 197, 253)
    if kind == "baba":
        return C["saffron"], (246, 214, 158)
    if kind == "chudail":
        return (212, 214, 206), (62, 68, 64)
    if kind in ("ghost_child", "brahmarakshas"):
        return shade(SKIN.get(kind, (150, 155, 160)), 0.78), (220, 60, 70)
    return (36, 40, 52), (100, 120, 150)


class RiggedCharAssets:
    """Cached cel-shaded hierarchical sprite rig for one character in a shot."""

    def __init__(self, kind, cx, base_y, h, mood, cfg, opts):
        self.kind = kind
        self.cx = cx
        self.base_y = base_y
        self.h = h
        self.mood = mood
        self.cfg = cfg

        # Modern graphic-novel human proportions: head ~1/4 height, torso ~1/3, articulated legs+shoes ~1/3
        self.hx = cx
        self.hy = base_y - h * 0.74
        self.rx = h * 0.105
        self.ry = h * 0.132
        self.skin = SKIN.get(kind, (154, 102, 68))
        if mood == "evil" and kind not in ("ghost_child", "brahmarakshas", "chudail"):
            self.skin = mix(self.skin, (110, 110, 112), 0.45)
        elif mood == "possessed":
            self.skin = mix(self.skin, (170, 175, 180), 0.5)

        cloth, border = _resolve_clothes(kind, opts)

        # 1. Shadow layer (cropped tight bbox for 4GB RAM & Turbo speed)
        self.shadow = None
        if cfg.get("castShadows", True):
            scv = Canvas()
            scv.soft(
                lambda c: c.ellipse(cx, min(CH - 30, base_y - 6), self.rx * 2.5, self.rx * 0.52, (0, 0, 0, 185)),
                blur=16, alpha=0.82
            )
            self.shadow = _crop_layer(scv.final())

        # 2. Body/Torso layer (pallu + saree/kurta + neck) with cel rim highlight
        tcv = Canvas()
        if kind in ("mummy", "dadi", "bua", "chudail"):
            w = self.rx * 1.55
            outer = arch_pts(self.hx, self.hy - self.ry * 1.55, base_y + 60, w + self.rx * 0.14, 1.0 if kind == "dadi" else 0.3)
            inner = arch_pts(self.hx, self.hy - self.ry * 1.42, base_y + 60, w, 1.0 if kind == "dadi" else 0.3)
            tcv.poly(outer, border)
            tcv.poly(inner, cloth)
            tcv.ellipse(self.hx, self.hy - self.ry * 0.05, self.rx * 1.16, self.ry * 1.18, shade(cloth, 0.72))
            if cfg.get("rimLighting", True):
                tcv.line(outer[:8], (138, 198, 255, 165), width=max(3, self.rx * 0.045))
        tcv.rect(self.hx - self.rx * 0.28, self.hy + self.ry * 0.7, self.hx + self.rx * 0.28, self.hy + self.ry * 1.32, shade(self.skin, 0.82))
        is_full_drape = kind in ("mummy", "dadi", "bua", "chudail", "baba")
        torso_bot = (base_y - h * 0.04) if is_full_drape else (base_y - h * 0.31)
        sh_w = self.rx * (1.42 if is_full_drape else 1.16)
        hip_w = self.rx * (1.60 if is_full_drape else 0.98)
        sh_y = self.hy + self.ry * 1.24
        pts = (
            [(self.hx - sh_w * 0.94, sh_y + 10)]
            + bez((self.hx - sh_w * 0.94, sh_y + 10), (self.hx, self.hy + self.ry * 0.92), (self.hx + sh_w * 0.94, sh_y + 10))
            + [(self.hx + sh_w, sh_y + 26), (self.hx + hip_w, torso_bot), (self.hx - hip_w, torso_bot), (self.hx - sh_w, sh_y + 26)]
        )
        tcv.poly(pts, cloth, outline=(14, 14, 18), width=max(2, int(self.rx * 0.04)))
        if cfg.get("celShading", True):
            sh_pts = [
                (self.hx + self.rx * 0.14, self.hy + self.ry * 1.05),
                (self.hx + sh_w, sh_y + 24),
                (self.hx + hip_w, torso_bot),
                (self.hx + self.rx * 0.10, torso_bot),
            ]
            tcv.poly(sh_pts, shade(cloth, 0.74))
        if not is_full_drape:
            tcv.line([(self.hx, self.hy + self.ry * 1.08), (self.hx, torso_bot - 4)], (18, 22, 30), width=max(2, int(self.rx * 0.032)))
        if cfg.get("rimLighting", True):
            tcv.line([(self.hx - sh_w, sh_y + 26), (self.hx - hip_w, torso_bot)], (118, 198, 255, 160), width=max(3, self.rx * 0.05))
        self.body_img = _crop_layer(tcv.final())

        # 3. Articulated Legs (Hip->Knee->Ankle->Sneaker) + Arms (Shoulder->Elbow->Wrist + Flashlight)
        leg_len = h * 0.31
        leg_thick = self.rx * 0.40
        pant_col = (28, 36, 52) if kind in ("boy", "papa", "girl") else shade(cloth, 0.72)
        self.l_leg, self.l_leg_anchor = _draw_leg_sprite(leg_len, leg_thick, pant_col)
        self.r_leg, self.r_leg_anchor = _draw_leg_sprite(leg_len, leg_thick, pant_col)
        self.l_hip = (self.hx + OX - self.rx * 0.48, torso_bot + OY - 10)
        self.r_hip = (self.hx + OX + self.rx * 0.48, torso_bot + OY - 10)

        arm_len = h * 0.31
        arm_thick = self.rx * 0.33
        use_torch = bool(cfg.get("flashlightEnabled", True))
        self.l_arm, self.l_arm_anchor = _draw_arm_sprite(arm_len, arm_thick, cloth, self.skin, is_right=False, hold_flashlight=use_torch)
        self.r_arm, self.r_arm_anchor = _draw_arm_sprite(arm_len, arm_thick, cloth, self.skin, is_right=True, hold_flashlight=False)
        self.l_shoulder = (self.hx + OX - sh_w * 0.96, sh_y + OY + 18)
        self.r_shoulder = (self.hx + OX + sh_w * 0.96, sh_y + OY + 18)

        # 4. Cel-shaded Head Sprite (without mouth so 4 visemes composite cleanly!)
        hcv = Canvas()
        hair = C["grey_hair"] if kind == "dadi" else C["hair"]
        hcv.ellipse(self.hx, self.hy - self.ry * 0.18, self.rx * 1.06, self.ry * 0.96, hair)
        for side in (-1, 1):
            hcv.ellipse(self.hx + side * self.rx * 0.98, self.hy + self.ry * 0.02, self.rx * 0.13, self.ry * 0.15, shade(self.skin, 0.88))
        hcv.ellipse(self.hx, self.hy, self.rx, self.ry, self.skin, outline=(18, 12, 10), width=max(2, self.rx * 0.03))
        hcv.chord(self.hx, self.hy - self.ry * 0.54, self.rx * 1.0, self.ry * 0.48, 180, 360, hair)
        if kind in ("boy", "ghost_child"):
            # Messy anime/comic bangs spikes across forehead
            for sx_off, sw_k, sh_k in ((-0.55, 0.25, 0.34), (-0.15, 0.28, 0.42), (0.28, 0.26, 0.36), (0.62, 0.22, 0.28)):
                hcv.poly([
                    (self.hx + (sx_off - sw_k) * self.rx, self.hy - 0.56 * self.ry),
                    (self.hx + sx_off * self.rx, self.hy - (0.56 - sh_k) * self.ry),
                    (self.hx + (sx_off + sw_k) * self.rx, self.hy - 0.56 * self.ry),
                ], hair)
        if mood == "scared" and kind not in ("chudail", "brahmarakshas", "ghost_child"):
            # Tense comic sweat drop on temple
            hcv.ellipse(self.hx - self.rx * 0.68, self.hy - self.ry * 0.14, self.rx * 0.045, self.ry * 0.085, (186, 230, 253))
        if kind == "dadi":
            wrinkles(hcv, self.hx, self.hy, self.rx, self.ry, self.skin)
        if kind in ("mummy", "dadi", "bua", "girl"):
            hcv.circle(self.hx, self.hy - self.ry * 0.40, self.rx * 0.05, C["sindoor"] if mood != "evil" else (24, 10, 10))
        if kind == "papa":
            my = self.hy + self.ry * 0.40
            hcv.poly([(self.hx - self.rx * 0.34, my + self.ry * 0.06), (self.hx, my - self.ry * 0.04), (self.hx + self.rx * 0.34, my + self.ry * 0.06)], (20, 14, 12))
        nose(hcv, self.hx, self.hy, self.rx, self.ry, self.skin)

        # Open sclera + iris + brows inside head sprite
        ex = self.rx * 0.40
        ey = self.hy - self.ry * 0.06
        ew, eh = self.rx * 0.24, self.ry * 0.145
        for side in (-1, 1):
            x = self.hx + side * ex
            k = 1.15 if mood == "scared" else 1.0
            hcv.ellipse(x, ey, ew * k, eh * k, C["eye_white"], outline=(18, 12, 10), width=max(1.5, self.rx * 0.025))
            ir = eh * (0.45 if mood == "scared" else 0.62)
            hcv.circle(x, ey, ir, C["iris"])
            hcv.circle(x, ey, ir * 0.52, (10, 8, 8))
            hcv.circle(x - ir * 0.28, ey - ir * 0.28, ir * 0.22, (255, 255, 255))
            # Expressive brows
            bw = ew * 1.1
            by = ey - eh * (2.0 if mood == "scared" else 1.6)
            inner, outer = x - side * bw * 0.9, x + side * bw
            pts_b = [(inner, by - eh * 0.42), (outer, by + eh * 0.25)] if mood in ("scared", "sad") else [(inner, by + eh * 0.05), (x, by - eh * 0.22), (outer, by + eh * 0.1)]
            hcv.line(pts_b, hair, width=max(2.5, self.rx * 0.055))

        if cfg.get("celShading", True):
            self.head_img = _crop_layer(_cel_shade_head_region(hcv.img, self.hx, self.hy, self.rx, self.ry, self.skin, rim_on=cfg.get("rimLighting", True)).resize((CW, CH), Image.LANCZOS))
        else:
            self.head_img = _crop_layer(hcv.final())

        # 5. 3-Frame Eye Blink Layers (OPEN / HALF / CLOSED) + Glowing Red/Blue eyes overlay
        hcv_half = Canvas()
        bcv = Canvas()
        for side in (-1, 1):
            x = self.hx + side * ex
            # Half-blink upper drooping eyelid (50% closure)
            hcv_half.chord(x, ey - eh * 0.15, ew * 1.24, eh * 1.25, 180, 360, self.skin)
            hcv_half.line([(x - ew * 1.15, ey - eh * 0.05), (x + ew * 1.15, ey - eh * 0.05)], shade(self.skin, 0.40), width=max(2, int(self.rx * 0.04)))
            # Full closed lid + lash curve
            bcv.ellipse(x, ey, ew * 1.25, eh * 1.25, self.skin)
            bcv.arc(x, ey, ew * 1.05, eh * 0.72, 10, 170, shade(self.skin, 0.42), width=max(2.5, self.rx * 0.04))
        self.half_blink_img = _crop_layer(hcv_half.final())
        self.blink_img = _crop_layer(bcv.final())

        glow_mode = cfg.get("glowEyesMode", "red")
        self.glow_eyes_img = None
        if glow_mode in ("red", "blue") or mood in ("evil", "possessed"):
            gcol = (56, 189, 248, 255) if glow_mode == "blue" else (255, 36, 56, 255)
            gcv = Canvas()
            for side in (-1, 1):
                x = self.hx + side * ex
                gcv.glow(lambda c, x=x: c.circle(x, ey, ew * 0.42, gcol), radius=ew * 1.15, strength=1.8)
            self.glow_eyes_img = _crop_layer(gcv.final())

        # 6. Pre-render 4 phoneme viseme mouth sprites in Canvas coords (+OX, +OY)
        self.mouth_anchor = (int(self.hx + OX), int(self.hy + OY + self.ry * 0.50))
        self.mouths = {
            v: _draw_mouth_sprite(self.rx, self.ry, v, mood, self.skin)
            for v in ("closed", "slightly_open", "wide_open", "round_o")
        }


def _crop_layer(img):
    """Crop an RGBA layer to its non-transparent bbox -> (cropped_img, (x0, y0)) or None."""
    if img is None:
        return None
    bb = img.getbbox()
    if not bb:
        return None
    return img.crop(bb), (bb[0], bb[1])


def _paste_cropped(dst_rgb, layer_pair, dx=0, dy=0):
    """Fast C-level paste of a cropped RGBA layer onto an RGB or RGBA canvas."""
    if layer_pair is None:
        return
    src, (bx, by) = layer_pair
    dst_rgb.paste(src, (int(round(bx + dx)), int(round(by + dy))), src)
def _safe_composite(dst, src, dx, dy):
    """Paste/composite src onto RGB or RGBA dst safely even when dx/dy are out of bounds."""
    ix, iy = int(round(dx)), int(round(dy))
    if dst.mode == "RGB":
        dst.paste(src, (ix, iy), src)
        return
    sx = max(0, -ix)
    sy = max(0, -iy)
    dx_clamped = max(0, ix)
    dy_clamped = max(0, iy)
    cw = min(src.width - sx, dst.width - dx_clamped)
    ch = min(src.height - sy, dst.height - dy_clamped)
    if cw <= 0 or ch <= 0:
        return
    dst.alpha_composite(src, dest=(dx_clamped, dy_clamped), source=(sx, sy, sx + cw, sy + ch))


def _paste_centered(dst, src, center_xy):
    _safe_composite(dst, src, center_xy[0] - src.width / 2.0, center_xy[1] - src.height / 2.0)


_ROT_CACHE = {}


def _paste_rotated_pivot(dst, sprite, pivot_in_sprite, dst_pivot, angle_deg):
    q_ang = round(float(angle_deg) * 2.0) * 0.5  # 0.5-deg cache granularity keeps motion silky & turbo-fast
    if abs(q_ang) < 0.25:
        _safe_composite(dst, sprite, dst_pivot[0] - pivot_in_sprite[0], dst_pivot[1] - pivot_in_sprite[1])
        return
    key = (id(sprite), q_ang)
    cached = _ROT_CACHE.get(key)
    if cached is None:
        px, py = pivot_in_sprite
        max_r = int(max(sprite.width, sprite.height) * 1.12)
        box = Image.new("RGBA", (max_r * 2, max_r * 2), (0, 0, 0, 0))
        box.paste(sprite, (max_r - px, max_r - py))
        rot = box.rotate(-q_ang, resample=Image.BILINEAR)
        bb = rot.getbbox()
        if bb is None:
            return
        cropped = rot.crop(bb)
        anchor = (max_r - bb[0], max_r - bb[1])
        if len(_ROT_CACHE) > 256:
            _ROT_CACHE.clear()
        _ROT_CACHE[key] = (cropped, anchor)
    else:
        cropped, anchor = cached
    _safe_composite(dst, cropped, dst_pivot[0] - anchor[0], dst_pivot[1] - anchor[1])


# ------------------------------------------------------------------ VFX Generators
def build_flashlight_sprite(strength=0.78):
    """Pre-render volumetric flashlight beam cone on canvas size."""
    w, h = CW // 2, CH // 2
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    ox, oy = w * 0.16, h * 0.20
    dx, dy = xx - ox, yy - oy
    dist = np.sqrt(dx * dx + dy * dy)
    ang = np.arctan2(dy, dx)
    target_ang = math.atan2(h * 0.52 - oy, w * 0.50 - ox)
    d_ang = np.abs(np.arctan2(np.sin(ang - target_ang), np.cos(ang - target_ang)))
    cone = np.clip(1.0 - d_ang / 0.36, 0.0, 1.0) ** 1.6
    falloff = np.clip(1.0 - dist / (w * 0.85), 0.0, 1.0) ** 1.15
    alpha = np.clip(cone * falloff * 0.42 * float(strength), 0.0, 0.72)

    rgba_arr = np.zeros((h, w, 4), dtype=np.uint8)
    rgba_arr[..., 0] = 255
    rgba_arr[..., 1] = 232
    rgba_arr[..., 2] = 178
    rgba_arr[..., 3] = (alpha * 255).astype(np.uint8)
    return Image.fromarray(rgba_arr, "RGBA").resize((CW, CH), Image.BILINEAR)


def build_fog_strip(density=0.62, seed=5):
    """Wide wrap-around horizontal mist cloud ribbon (CW*2 x CH//2)."""
    w, h = CW, CH // 2
    rng = np.random.default_rng(seed)
    acc = np.zeros((h, w), dtype=np.float32)
    for k, scale in enumerate((10, 22, 40)):
        noise = rng.random((max(4, h // scale), max(4, w // scale))).astype(np.float32)
        im = Image.fromarray((noise * 255).astype(np.uint8)).resize((w, h), Image.BICUBIC)
        acc += np.asarray(im, np.float32) / 255.0 * (0.55 ** k)
    acc = np.clip((acc - 0.65) * 1.9, 0.0, 1.0)
    # Fade softly near top of strip
    grad = np.linspace(0.0, 1.0, h, dtype=np.float32)[:, None] ** 1.4
    alpha = np.clip(acc * grad * 0.34 * float(density), 0.0, 0.55)
    out = np.zeros((h, w, 4), dtype=np.uint8)
    out[..., 0], out[..., 1], out[..., 2] = 165, 190, 222
    out[..., 3] = (alpha * 255).astype(np.uint8)
    return Image.fromarray(out, "RGBA").resize((CW, int(CH * 0.62)), Image.BILINEAR)


# ------------------------------------------------------------------ Public Render Hooks
def _build_bg_and_props(st, sh, layer_name="back"):
    cv = Canvas((0, 0, 0, 255) if layer_name == "back" else None)
    if layer_name == "back":
        draw_bg(cv, sh.get("bg", st.get("default_bg", "room_night")), **sh.get("bg_opts", {}))
    for p in sh.get("props", []):
        if p.get("layer", "back") == layer_name:
            draw_prop(cv, p["name"], p.get("x", 960), p.get("y", 540), p.get("size", 400), **p.get("opts", {}))
    return cv.final()


def render_modern_preview_frame(st, sh, char_geom_fn):
    """Build single modern preview frame for hk_render.py --preview."""
    cfg = resolve_modern_cfg(st, sh)
    cast = st.get("cast", {})
    base = _build_bg_and_props(st, sh, "back")
    chars = sh.get("chars", [])
    autos = ["left", "right"] if len(chars) == 2 else ["far_left", "center", "far_right"]
    is_vertical = (str(cfg.get("aspectRatio") or st.get("aspect") or "16:9").strip() == "9:16")
    for i, c in enumerate(chars):
        c = dict(c)
        who = c.get("who")
        if who and who in cast:
            c.setdefault("kind", cast[who]["kind"])
        c.setdefault("kind", who or cfg.get("characterKind", "mummy"))
        if len(chars) > 1 and "pos" not in c and "x" not in c:
            c["pos"] = autos[i] if i < len(autos) else "center"
        x, y, h = char_geom_fn(c, len(chars))
        if is_vertical:
            h = min(h, int(FH * 0.68))
            y = min(y, int(FH * 0.92))
        rig = RiggedCharAssets(c["kind"], x, y, h, c.get("mood", "scared"), cfg, c.get("opts", {}))
        if rig.shadow:
            _paste_cropped(base, rig.shadow)
        _paste_rotated_pivot(base, rig.l_leg, rig.l_leg_anchor, rig.l_hip, 4)
        _paste_rotated_pivot(base, rig.r_leg, rig.r_leg_anchor, rig.r_hip, -4)
        _paste_rotated_pivot(base, rig.l_arm, rig.l_arm_anchor, rig.l_shoulder, 14)
        _paste_rotated_pivot(base, rig.r_arm, rig.r_arm_anchor, rig.r_shoulder, -14)
        _paste_cropped(base, rig.body_img)
        _paste_cropped(base, rig.head_img)
        if rig.glow_eyes_img:
            _paste_cropped(base, rig.glow_eyes_img)
        _paste_centered(base, rig.mouths["slightly_open"], rig.mouth_anchor)
    front_props = _build_bg_and_props(st, sh, "front")
    base.alpha_composite(front_props)
    if cfg.get("flashlightEnabled", True):
        base.alpha_composite(build_flashlight_sprite(cfg.get("flashlightIntensity", 0.78)))
    if float(cfg.get("fogDensity", 0.62)) > 0.02:
        fog = build_fog_strip(cfg.get("fogDensity", 0.62))
        base.alpha_composite(fog, dest=(0, CH - fog.height))
    base.alpha_composite(grunge_layer((64, 62, 78), 0.14))
    return base.crop((int(OX), int(OY), int(OX) + FW, int(OY) + FH))


def render_modern_shot(job, OverlaysCls, CaptionCls, cam_state_fn, event_time_fn, char_geom_fn, FPS=30):
    """Render an entire shot at high speed with layered 2D rig, audio lip-sync, VFX & cinematic cam."""
    import random
    st, p, path, seed = job["st"], job["p"], job["path"], job["seed"]
    vo_slice = job.get("vo_slice")
    sh = st["shots"][p["i"]]
    cfg = resolve_modern_cfg(st, sh)
    nframes = max(1, job["f1"] - job["f0"])
    dur = nframes / FPS

    lip_range = (0.0, len(vo_slice) / 48000.0) if vo_slice is not None and len(vo_slice) else None
    lip_frames = (
        extract_lipsync_timeline(vo_slice, lip_range, FPS, nframes, sensitivity=cfg.get("lipSyncSensitivity", 1.35))
        if cfg.get("lipSyncEnabled", True)
        else [(0.0, "closed")] * nframes
    )

    bg_img = _build_bg_and_props(st, sh, "back")
    front_props = _build_bg_and_props(st, sh, "front")
    cast = st.get("cast", {})
    chars = sh.get("chars", [])
    autos = ["left", "right"] if len(chars) == 2 else ["far_left", "center", "far_right"]
    rigs = []
    rigs_swap = []
    is_vertical = (str(cfg.get("aspectRatio") or st.get("aspect") or "16:9").strip() == "9:16")
    for i, c in enumerate(chars):
        c = dict(c)
        who = c.get("who")
        if who and who in cast:
            c.setdefault("kind", cast[who]["kind"])
        c.setdefault("kind", who or cfg.get("characterKind", "mummy"))
        if len(chars) > 1 and "pos" not in c and "x" not in c:
            c["pos"] = autos[i] if i < len(autos) else "center"
        x, y, h = char_geom_fn(c, len(chars))
        if is_vertical:
            # Frame full body cleanly inside center 608x1080 vertical Shorts column (head -> hands -> flashlight -> shoes)
            h = min(h, int(FH * 0.62))
            y = min(y, int(FH * 0.92))
        mood = c.get("mood", "scared")
        rigs.append(RiggedCharAssets(c["kind"], x, y, h, mood, cfg, c.get("opts", {})))
        if sh.get("swap") and sh["swap"].get("who") in (who, c["kind"]):
            rigs_swap.append(RiggedCharAssets(c["kind"], x, y, h, sh["swap"].get("mood", "evil"), cfg, c.get("opts", {})))
        else:
            rigs_swap.append(rigs[-1])

    swap_t = event_time_fn(p, sh["swap"]) if sh.get("swap") else 1e9
    ov = OverlaysCls()
    caps = [dict(c, obj=CaptionCls(c["text"])) for c in p.get("caps", [])] if job.get("draw_captions", False) else []
    rnd = random.Random(seed)
    fx = [dict(f) if isinstance(f, dict) else {"type": f} for f in sh.get("fx", [])]
    for f in fx:
        f["t"] = event_time_fn(p, f)
    if sh.get("swap"):
        fx.append({"type": "red_flash", "t": swap_t})

    cam = sh.get("cam", "static" if is_vertical else "push_in")
    default_focus = [rigs[0].hx, rigs[0].base_y - rigs[0].h * 0.44] if rigs else [960, 520]
    focus = sh.get("focus", default_focus)
    fade_in = sh.get("fade_in", p["i"] == 0 or sh.get("trans") == "fade")
    fade_out = sh.get("fade_out", False)
    dust = [(rnd.uniform(0, FW), rnd.uniform(0, FH), rnd.uniform(-6, 6), rnd.uniform(-18, -6)) for _ in range(22)]

    blinks = {}
    if cfg.get("blinking", True):
        bt = rnd.uniform(0.8, 2.0)
        while bt < dur:
            bf = int(bt * FPS)
            # Natural 3-state blink sequence: HALF -> CLOSED -> CLOSED -> HALF -> OPEN
            blinks[bf] = "half"
            blinks[bf + 1] = "closed"
            blinks[bf + 2] = "closed"
            blinks[bf + 3] = "half"
            bt += rnd.uniform(2.2, 4.0)

    flick = [1.0] * (nframes + 3)
    if any(f["type"] == "flicker" for f in fx):
        k = 0
        while k < nframes:
            if rnd.random() < 0.18:
                d = rnd.randint(1, 4)
                for j in range(k, min(nframes, k + d)):
                    flick[j] = rnd.uniform(0.25, 0.6)
                k += d
            k += 1

    flashlight_crop = _crop_layer(build_flashlight_sprite(cfg.get("flashlightIntensity", 0.78))) if cfg.get("flashlightEnabled", True) else None
    fog_strip = build_fog_strip(cfg.get("fogDensity", 0.62), seed=seed) if float(cfg.get("fogDensity", 0.62)) > 0.02 else None
    front_crop = _crop_layer(front_props)
    bg_img.alpha_composite(grunge_layer((64, 62, 78), 0.14))
    bg_img.alpha_composite(darken_texture(0.22))
    bg_rgb = bg_img.convert("RGB")

    cmd = [
        "ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24",
        "-s", "%dx%d" % (FW, FH), "-r", str(FPS), "-i", "-",
        "-c:v", "libx264", "-preset", "ultrafast", "-crf", "19", "-pix_fmt", "yuv420p", "-r", str(FPS), path
    ]
    enc = subprocess.Popen(cmd, stdin=subprocess.PIPE)
    black = Image.new("RGB", (FW, FH), (0, 0, 0))
    smooth_zoom = 0.0

    for fi in range(nframes):
        t = fi / FPS
        u = t / dur
        amp, viseme = lip_frames[fi]
        active_rigs = rigs_swap if t >= swap_t else rigs

        canvas_rgb = bg_rgb.copy()

        # Compose each rigged character layer-by-layer with fast tight-bbox C paste
        for idx, rig in enumerate(active_rigs):
            if rig.shadow:
                _paste_cropped(canvas_rgb, rig.shadow)

            walk_bob = abs(math.sin(t * 5.2)) * -7.0 if cfg.get("walking", False) else 0.0
            breath_dy = math.sin(t * 2.3 + idx) * -4.0 if cfg.get("breathing", True) else 0.0
            trem_dx = (math.sin(t * 42) * 2.2 + math.cos(t * 27) * 1.4) if cfg.get("trembling", True) else 0.0
            body_dy = int(round(breath_dy + walk_bob))
            head_dx = int(round(trem_dx))
            head_dy = int(round(breath_dy * 1.25 + walk_bob))

            walk_ang = math.sin(t * 5.2 + idx) * 12.0 if cfg.get("walking", False) else 0.0
            talk_ang = amp * 22.0 if cfg.get("handGestures", True) else 0.0
            # Analytical 2-bone IK target oscillation for scared trembling hand / torch sweep
            ik_dx = math.sin(t * 2.4 + idx) * 28.0 + (trem_dx * 3.5)
            ik_dy = rig.h * 0.30 + math.cos(t * 3.1) * 14.0
            l_ik_ang, _ = solve_2bone_ik(-ik_dx, ik_dy, rig.h * 0.18, rig.h * 0.17, bend_sign=-1.0)
            l_ang = max(-65.0, min(65.0, l_ik_ang * 0.35 + 14.0 + walk_ang - talk_ang * (0.65 + 0.35 * math.sin(t * 6.5))))
            r_ang = -12.0 - walk_ang + talk_ang * (0.65 + 0.35 * math.cos(t * 5.9))
            leg_swing = math.sin(t * 5.2 + idx) * 18.0 if cfg.get("walking", False) else (math.sin(t * 18.0) * 1.6 if cfg.get("trembling", True) else 0.0)

            _paste_rotated_pivot(
                canvas_rgb, rig.l_leg, rig.l_leg_anchor,
                (rig.l_hip[0] + head_dx * 0.25, rig.l_hip[1] + walk_bob * 0.4), leg_swing
            )
            _paste_rotated_pivot(
                canvas_rgb, rig.r_leg, rig.r_leg_anchor,
                (rig.r_hip[0] + head_dx * 0.25, rig.r_hip[1] + walk_bob * 0.4), -leg_swing
            )
            _paste_rotated_pivot(
                canvas_rgb, rig.l_arm, rig.l_arm_anchor,
                (rig.l_shoulder[0] + head_dx * 0.3, rig.l_shoulder[1] + body_dy), l_ang
            )
            _paste_rotated_pivot(
                canvas_rgb, rig.r_arm, rig.r_arm_anchor,
                (rig.r_shoulder[0] + head_dx * 0.3, rig.r_shoulder[1] + body_dy), r_ang
            )
            _paste_cropped(canvas_rgb, rig.body_img, 0, body_dy)
            _paste_cropped(canvas_rgb, rig.head_img, head_dx, head_dy)

            blink_state = blinks.get(fi) if cfg.get("blinking", True) else None
            if blink_state == "closed":
                _paste_cropped(canvas_rgb, rig.blink_img, head_dx, head_dy)
            elif blink_state == "half":
                _paste_cropped(canvas_rgb, rig.half_blink_img, head_dx, head_dy)
            elif rig.glow_eyes_img and (t >= swap_t or cfg.get("glowEyesMode", "red") in ("red", "blue")):
                _paste_cropped(canvas_rgb, rig.glow_eyes_img, head_dx, head_dy)

            mouth_sprite = rig.mouths.get(viseme, rig.mouths["closed"])
            _paste_centered(
                canvas_rgb, mouth_sprite,
                (rig.mouth_anchor[0] + head_dx, rig.mouth_anchor[1] + head_dy)
            )

        _paste_cropped(canvas_rgb, front_crop)
        if flashlight_crop:
            beam_dx = int(round(math.sin(t * 2.1) * 34.0))
            beam_dy = int(round(math.cos(t * 2.6) * 18.0))
            _paste_cropped(canvas_rgb, flashlight_crop, beam_dx, beam_dy)
        if fog_strip:
            fog_shift = int((t * 48) % CW)
            canvas_rgb.paste(fog_strip, (fog_shift - CW, CH - fog_strip.height), fog_strip)
            canvas_rgb.paste(fog_strip, (fog_shift, CH - fog_strip.height), fog_strip)

        # Cinematic 2D Camera: base cam_state + speaker close-up zoom + pan + scary shake
        s, cx, cy = cam_state_fn(cam, u, focus)
        if is_vertical:
            s = min(s, 1.04)
        if cfg.get("autoSpeakerZoom", True):
            target_z = (0.05 if is_vertical else 0.14) if amp > 0.14 else 0.0
            smooth_zoom = smooth_zoom * 0.88 + target_z * 0.12
            s *= (1.0 + smooth_zoom)
            cx += (focus[0] - cx) * (smooth_zoom * 1.4)
            cy += (focus[1] - cy) * (smooth_zoom * 1.4)
        if cfg.get("cameraPan", True):
            cx += math.sin(t * 0.65) * 18.0

        sx = sy = 0.0
        for f in fx:
            dt = t - f["t"]
            if f["type"] in ("red_flash", "punch") and 0 <= dt < 0.6:
                s *= 1 + 0.05 * math.exp(-dt * 7)
            if cfg.get("cameraShake", True) and f["type"] in ("shake", "red_flash") and 0 <= dt < f.get("dur", 0.55):
                shake_amp = f.get("amp", 14) * (1 - dt / f.get("dur", 0.55))
                sx += rnd.uniform(-shake_amp, shake_amp)
                sy += rnd.uniform(-shake_amp, shake_amp)

        w, h = FW / s, FH / s
        x0 = min(max(cx + OX - w / 2 + sx, 0), CW - w)
        y0 = min(max(cy + OY - h / 2 + sy, 0), CH - h)
        fr = canvas_rgb.transform((FW, FH), Image.AFFINE, (w / FW, 0, x0, 0, h / FH, y0), resample=Image.BILINEAR)

        for (dx, dy, vx, vy) in dust:
            px = int((dx + vx * t) % FW)
            py = int((dy + vy * t) % FH)
            fr.paste(ov.dot, (px, py), ov.dot)
        og = ov.frames[fi % len(ov.frames)]
        fr.paste(og, (0, 0), og)

        for f in fx:
            dt = t - f["t"]
            if f["type"] == "red_flash" and 0 <= dt < 0.45:
                fr = Image.blend(fr, Image.new("RGB", (FW, FH), (200, 10, 20)), 0.55 * (1 - dt / 0.45))
            if f["type"] == "white_flash" and 0 <= dt < 0.3:
                fr = Image.blend(fr, Image.new("RGB", (FW, FH), (255, 255, 255)), 0.8 * (1 - dt / 0.3))
            if f["type"] == "lightning" and (0 <= dt < 0.12 or 0.22 <= dt < 0.36):
                fr = Image.blend(fr, Image.new("RGB", (FW, FH), (235, 240, 255)), 0.7)
            if f["type"] == "darken" and dt >= 0:
                fr = Image.blend(fr, black, min(0.6, dt / max(0.1, dur - f["t"]) * 0.6))

        if flick[fi] < 1:
            fr = Image.blend(fr, black, 1 - flick[fi])

        a = 1.0
        if fade_in and t < 0.35:
            a = min(a, t / 0.35)
        if fade_out and dur - t < 0.35:
            a = min(a, (dur - t) / 0.35)
        if a < 1:
            fr = Image.blend(black, fr, max(0, a))

        for c in caps:
            if c["start"] <= t < c["end"]:
                ci = c["obj"].frame(t, c["start"], c["reveal"])
                fr.paste(ci, c["obj"].pos, ci)

        enc.stdin.write(fr.tobytes())

    enc.stdin.close()
    enc.wait()
    return path
