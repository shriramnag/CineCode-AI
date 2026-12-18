"""Hybrid AI Graphic-Novel Horror & Lip-Sync Engine (Option 1).

Takes high-detail Indian comic-book horror images (generated via FLUX.1-schnell /
SDXL / user gallery + optional ML Kit foreground cutout / LivePortrait keyframe)
and animates them smoothly at 30 FPS on 4GB RAM Android phones with:
- Audio FFT waveform auto lip-sync (4 visemes: closed, slightly_open, wide_open, round_o)
- Natural eye blinking & crimson/blue glowing eye pupils
- Breathing heave, fear trembling, and optional walk sway
- Flashlight cone beam, drifting volumetric fog, vignette & film dust
- Cinematic speaker close-up zoom, smooth pan & scare shake
"""
import math
import os
import subprocess
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageEnhance

from hk_draw import FW, FH, CW, CH, OX, OY
import hk_modern_rig as MR


def is_hybrid_enabled(st, sh=None):
    if sh and sh.get("type") in ("card", "season_card"):
        return False
    cfg = MR.resolve_modern_cfg(st, sh)
    if not cfg.get("enabled", False):
        return False
    has_hybrid = bool(cfg.get("hybridMode", False) or (sh and sh.get("comic_image")))
    if not has_hybrid:
        return False
    scene_p = (sh.get("comic_image") if sh else None) or cfg.get("comicScenePath", "")
    cutout_p = (sh.get("comic_char") if sh else None) or cfg.get("comicCharCutoutPath", "")
    return bool((scene_p and os.path.exists(scene_p)) or (cutout_p and os.path.exists(cutout_p)))


def _sample_skin_tone(rgb_img, nx, ny):
    """Sample local skin/shadow RGB near normalized (nx, ny) for seamless eyelid/mouth edges."""
    w, h = rgb_img.size
    px = max(2, min(w - 3, int(nx * w)))
    py = max(2, min(h - 3, int(ny * h)))
    crop = rgb_img.crop((px - 3, py - 3, px + 3, py + 3))
    arr = np.asarray(crop, dtype=np.float32)
    med = np.median(arr.reshape(-1, 3), axis=0)
    return tuple(int(max(12, min(245, c))) for c in med)


def _fit_cover_rgba(img_path, target_w=CW, target_h=CH):
    im = Image.open(img_path).convert("RGBA")
    iw, ih = im.size
    scale = max(target_w / max(1, iw), target_h / max(1, ih))
    nw, nh = int(round(iw * scale)), int(round(ih * scale))
    resized = im.resize((nw, nh), Image.LANCZOS)
    x0 = max(0, (nw - target_w) // 2)
    y0 = max(0, (nh - target_h) // 2)
    return resized.crop((x0, y0, x0 + target_w, y0 + target_h))


def _fit_contain_cutout(img_path, target_w=CW, target_h=CH):
    im = Image.open(img_path).convert("RGBA")
    iw, ih = im.size
    scale = min((target_w * 0.88) / max(1, iw), (target_h * 0.94) / max(1, ih))
    nw, nh = max(32, int(round(iw * scale))), max(32, int(round(ih * scale)))
    resized = im.resize((nw, nh), Image.LANCZOS)
    canvas = Image.new("RGBA", (target_w, target_h), (0, 0, 0, 0))
    dx = (target_w - nw) // 2
    dy = max(0, target_h - nh)
    canvas.paste(resized, (dx, dy), resized)
    return canvas


def _build_comic_mouth_sprites(rx_px, skin_rgb):
    """Build 4 crisp comic-ink mouth viseme overlays calibrated to portrait scale."""
    pw = max(36, int(rx_px * 2.2))
    ph = max(28, int(rx_px * 1.5))
    cx, cy = pw / 2.0, ph / 2.0
    mw = rx_px * 0.52
    mh = rx_px * 0.36
    ink = (18, 12, 14, 255)
    interior = (44, 12, 16, 245)
    teeth = (238, 234, 226, 255)
    tongue = (176, 68, 82, 255)
    lip_shadow = tuple(max(10, int(c * 0.65)) for c in skin_rgb) + (210,)

    sprites = {}
    for viseme in ("closed", "slightly_open", "wide_open", "round_o"):
        im = Image.new("RGBA", (pw, ph), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        if viseme == "closed":
            # Soft closed comic seam + lip shadow tint so resting lip aligns cleanly
            d.ellipse([cx - mw * 0.85, cy - mh * 0.25, cx + mw * 0.85, cy + mh * 0.28], fill=(skin_rgb[0], skin_rgb[1], skin_rgb[2], 130))
            d.line([(cx - mw * 0.8, cy), (cx, cy + 2), (cx + mw * 0.8, cy)], fill=ink, width=max(2, int(rx_px * 0.05)))
        elif viseme == "round_o":
            # OH vowel
            d.ellipse([cx - mw * 0.9, cy - mh * 0.55, cx + mw * 0.9, cy + mh * 0.6], fill=(skin_rgb[0], skin_rgb[1], skin_rgb[2], 185))
            orx, ory = max(4, mw * 0.45), max(4, mh * 0.52)
            d.ellipse([cx - orx, cy - ory, cx + orx, cy + ory], fill=interior, outline=ink, width=max(2, int(rx_px * 0.05)))
        elif viseme == "slightly_open":
            # EE horizontal phoneme showing upper & lower teeth
            ow, oh = mw * 0.96, max(4, mh * 0.44)
            d.ellipse([cx - mw * 0.98, cy - mh * 0.36, cx + mw * 0.98, cy + oh * 1.1], fill=(skin_rgb[0], skin_rgb[1], skin_rgb[2], 195))
            d.rounded_rectangle([cx - ow, cy - oh, cx + ow, cy + oh], radius=3, fill=teeth, outline=lip_shadow, width=max(2, int(rx_px * 0.045)))
            d.line([(cx - ow * 0.82, cy), (cx + ow * 0.82, cy)], fill=lip_shadow, width=max(1, int(rx_px * 0.03)))
        else:
            # AH wide open phoneme
            ow, oh = mw * 0.95, mh * 0.95
            d.ellipse([cx - mw * 0.98, cy - mh * 0.42, cx + mw * 0.98, cy + oh * 1.18], fill=(skin_rgb[0], skin_rgb[1], skin_rgb[2], 205))
            d.ellipse([cx - ow, cy - oh * 0.45, cx + ow, cy + oh], fill=interior)
            d.rounded_rectangle([cx - ow * 0.68, cy - oh * 0.36, cx + ow * 0.68, cy + oh * 0.05], radius=2, fill=teeth)
            d.chord([cx - ow * 0.52, cy + oh * 0.18, cx + ow * 0.52, cy + oh * 0.96], 180, 360, fill=tongue)
            d.ellipse([cx - ow, cy - oh * 0.45, cx + ow, cy + oh], outline=lip_shadow, width=max(2, int(rx_px * 0.045)))
        sprites[viseme] = im
    return sprites


def _apply_cyan_rim_edge(fg_rgba, strength=0.45):
    """Add crisp cold cyan-blue moonlight rim glow along foreground character silhouette."""
    alpha = np.asarray(fg_rgba.getchannel("A"), dtype=np.float32) / 255.0
    if float(alpha.max()) < 0.05:
        return fg_rgba
    blurred = np.asarray(fg_rgba.getchannel("A").filter(ImageFilter.GaussianBlur(2.2)), dtype=np.float32) / 255.0
    edge = np.clip((alpha - blurred * 0.82) * 3.2, 0.0, 1.0) * (alpha > 0.25)
    arr = np.asarray(fg_rgba, dtype=np.float32).copy()
    arr[..., 0] = np.clip(arr[..., 0] + edge * 56.0 * strength, 0, 255)
    arr[..., 1] = np.clip(arr[..., 1] + edge * 189.0 * strength, 0, 255)
    arr[..., 2] = np.clip(arr[..., 2] + edge * 248.0 * strength, 0, 255)
    return Image.fromarray(arr.astype(np.uint8), "RGBA")


def slice_cutout_into_puppet_parts(fg_rgba, mouth_xy, eyes_y_px):
    """Automatically split a transparent character cutout into articulated Head/Torso/Arms/Legs layers."""
    bb = fg_rgba.getbbox()
    if not bb:
        return None
    x0, y0, x1, y1 = bb
    fw = max(24, x1 - x0)
    fh = max(32, y1 - y0)
    cx = float(mouth_xy[0]) if x0 < mouth_xy[0] < x1 else (x0 + x1) * 0.5
    neck_y = int(max(y0 + fh * 0.16, min(y0 + fh * 0.42, mouth_xy[1] + max(18, (mouth_xy[1] - eyes_y_px) * 0.65))))
    hip_y = int(y0 + fh * 0.64)
    sh_l = int(max(x0 + 8, cx - fw * 0.22))
    sh_r = int(min(x1 - 8, cx + fw * 0.22))

    def _masked_layer(mask_box_fn):
        m = Image.new("L", fg_rgba.size, 0)
        md = ImageDraw.Draw(m)
        mask_box_fn(md)
        m = m.filter(ImageFilter.GaussianBlur(2.5))
        part = fg_rgba.copy()
        pa = np.minimum(np.asarray(part.getchannel("A"), dtype=np.uint16), np.asarray(m, dtype=np.uint16))
        part.putalpha(Image.fromarray(pa.astype(np.uint8)))
        return MR._crop_layer(part)

    head_ov = 14
    head_layer = _masked_layer(lambda d: d.rectangle([0, 0, CW, neck_y + head_ov], fill=255))
    torso_layer = _masked_layer(lambda d: d.rectangle([sh_l - 12, max(0, neck_y - head_ov), sh_r + 12, hip_y + 18], fill=255))
    arm_l_layer = _masked_layer(lambda d: d.rectangle([0, max(0, neck_y - 10), sh_l + 6, hip_y + 36], fill=255))
    arm_r_layer = _masked_layer(lambda d: d.rectangle([sh_r - 6, max(0, neck_y - 10), CW, hip_y + 36], fill=255))
    legs_layer = _masked_layer(lambda d: d.rectangle([0, max(0, hip_y - 12), CW, CH], fill=255))

    return {
        "head": head_layer,
        "head_pivot": (cx, float(neck_y)),
        "torso": torso_layer,
        "arm_l": arm_l_layer,
        "sh_l": (float(sh_l), float(neck_y + 18)),
        "arm_r": arm_r_layer,
        "sh_r": (float(sh_r), float(neck_y + 18)),
        "legs": legs_layer,
    }


def _build_blink_and_glow_patches(eye_rx_px, eye_span_px, skin_rgb, glow_mode):
    pw = max(60, int(eye_span_px * 2 + eye_rx_px * 4))
    ph = max(40, int(eye_rx_px * 3))
    cx, cy = pw / 2.0, ph / 2.0
    half_span = eye_span_px

    # Half-blink patch (50% drooping eyelid -> realistic 3-frame blink cycle OPEN -> HALF -> CLOSED)
    half_im = Image.new("RGBA", (pw, ph), (0, 0, 0, 0))
    hd = ImageDraw.Draw(half_im)
    for side in (-1, 1):
        ex = cx + side * half_span
        hd.chord([ex - eye_rx_px * 1.25, cy - eye_rx_px * 0.78, ex + eye_rx_px * 1.25, cy + eye_rx_px * 0.72], 180, 360, fill=skin_rgb + (232,))
        hd.line([(ex - eye_rx_px * 1.15, cy - 1), (ex + eye_rx_px * 1.15, cy - 1)], fill=(18, 12, 14, 255), width=max(2, int(eye_rx_px * 0.14)))

    # Closed-blink patch (matched forehead skin lids + dark comic lash line)
    blink_im = Image.new("RGBA", (pw, ph), (0, 0, 0, 0))
    bd = ImageDraw.Draw(blink_im)
    for side in (-1, 1):
        ex = cx + side * half_span
        bd.ellipse([ex - eye_rx_px * 1.25, cy - eye_rx_px * 0.72, ex + eye_rx_px * 1.25, cy + eye_rx_px * 0.72],
                   fill=skin_rgb + (235,))
        bd.arc([ex - eye_rx_px * 1.15, cy - eye_rx_px * 0.5, ex + eye_rx_px * 1.15, cy + eye_rx_px * 0.6],
               10, 170, fill=(18, 12, 14, 255), width=max(2, int(eye_rx_px * 0.16)))

    glow_im = None
    if glow_mode in ("red", "blue"):
        col = (56, 189, 248) if glow_mode == "blue" else (255, 42, 58)
        g_raw = Image.new("RGBA", (pw, ph), (0, 0, 0, 0))
        gd = ImageDraw.Draw(g_raw)
        for side in (-1, 1):
            ex = cx + side * half_span
            r_out = max(4, eye_rx_px * 0.55)
            gd.ellipse([ex - r_out, cy - r_out, ex + r_out, cy + r_out], fill=col + (185,))
        glow_im = g_raw.filter(ImageFilter.GaussianBlur(max(2.0, eye_rx_px * 0.35)))
        cd = ImageDraw.Draw(glow_im)
        for side in (-1, 1):
            ex = cx + side * half_span
            r_core = max(2, eye_rx_px * 0.22)
            cd.ellipse([ex - r_core, cy - r_core, ex + r_core, cy + r_core], fill=(255, 255, 255, 225))
    return half_im, blink_im, glow_im


def render_hybrid_preview_frame(st, sh):
    """Build single 1920x1080 preview JPEG for Hybrid Comic AI mode."""
    cfg = MR.resolve_modern_cfg(st, sh)
    scene_p = (sh.get("comic_image") if sh else None) or cfg.get("comicScenePath", "")
    cutout_p = (sh.get("comic_char") if sh else None) or cfg.get("comicCharCutoutPath", "")

    if cutout_p and os.path.exists(cutout_p) and scene_p and os.path.exists(scene_p):
        bg = ImageEnhance.Brightness(_fit_cover_rgba(scene_p).filter(ImageFilter.GaussianBlur(2.5))).enhance(0.68)
        fg = _fit_contain_cutout(cutout_p)
        base = bg.copy()
        base.alpha_composite(fg)
    elif scene_p and os.path.exists(scene_p):
        base = _fit_cover_rgba(scene_p)
    else:
        base = _fit_contain_cutout(cutout_p)

    if cfg.get("flashlightEnabled", True):
        base.alpha_composite(MR.build_flashlight_sprite(cfg.get("flashlightIntensity", 0.78)))
    if float(cfg.get("fogDensity", 0.62)) > 0.02:
        fog = MR.build_fog_strip(cfg.get("fogDensity", 0.62))
        base.alpha_composite(fog, dest=(0, CH - fog.height))
    return base.crop((int(OX), int(OY), int(OX) + FW, int(OY) + FH))


def render_hybrid_shot(job, OverlaysCls, CaptionCls, cam_state_fn, event_time_fn, FPS=30):
    """Animate AI-generated graphic-novel horror artwork with audio lip-sync & VFX."""
    import random
    st, p, path, seed = job["st"], job["p"], job["path"], job["seed"]
    vo_slice = job.get("vo_slice")
    sh = st["shots"][p["i"]]
    cfg = MR.resolve_modern_cfg(st, sh)
    nframes = max(1, job["f1"] - job["f0"])
    dur = nframes / FPS

    lip_range = (0.0, len(vo_slice) / 48000.0) if vo_slice is not None and len(vo_slice) else None
    lip_frames = (
        MR.extract_lipsync_timeline(vo_slice, lip_range, FPS, nframes, sensitivity=cfg.get("lipSyncSensitivity", 1.35))
        if cfg.get("lipSyncEnabled", True)
        else [(0.0, "closed")] * nframes
    )

    scene_p = sh.get("comic_image") or cfg.get("comicScenePath", "")
    cutout_p = sh.get("comic_char") or cfg.get("comicCharCutoutPath", "")
    has_split = bool(cutout_p and os.path.exists(cutout_p) and scene_p and os.path.exists(scene_p))

    if has_split:
        bg_rgba = ImageEnhance.Brightness(_fit_cover_rgba(scene_p).filter(ImageFilter.GaussianBlur(2.5))).enhance(0.68)
        fg_rgba = _fit_contain_cutout(cutout_p)
        fg_crop = MR._crop_layer(fg_rgba)
        sample_src = fg_rgba.convert("RGB")
    elif scene_p and os.path.exists(scene_p):
        bg_rgba = _fit_cover_rgba(scene_p)
        fg_crop = None
        sample_src = bg_rgba.convert("RGB")
    else:
        bg_rgba = _fit_contain_cutout(cutout_p)
        fg_crop = None
        sample_src = bg_rgba.convert("RGB")

    bg_rgb = bg_rgba.convert("RGB")

    mx_norm = float(cfg.get("faceMouthX", 0.50))
    my_norm = float(cfg.get("faceMouthY", 0.60))
    ey_norm = float(cfg.get("faceEyesY", 0.44))
    espan_norm = float(cfg.get("faceEyeSpan", 0.14))

    mouth_xy = (int(OX + mx_norm * FW), int(OY + my_norm * FH))
    eyes_xy = (int(OX + mx_norm * FW), int(OY + ey_norm * FH))
    eye_span_px = max(28, int(espan_norm * FW * 0.5))

    puppet_parts = None
    if has_split:
        fg_lit = _apply_cyan_rim_edge(fg_rgba) if cfg.get("rimLighting", True) else fg_rgba
        puppet_parts = slice_cutout_into_puppet_parts(fg_lit, mouth_xy, eyes_xy[1])
        fg_crop = MR._crop_layer(fg_lit)

    skin_mouth = _sample_skin_tone(sample_src, (mouth_xy[0] + 18) / CW, (mouth_xy[1] - 24) / CH)
    skin_eye = _sample_skin_tone(sample_src, eyes_xy[0] / CW, max(0.05, (eyes_xy[1] - 28) / CH))

    mouth_sprites = _build_comic_mouth_sprites(rx_px=FW * 0.036, skin_rgb=skin_mouth)
    half_blink_patch, blink_patch, glow_patch = _build_blink_and_glow_patches(
        eye_rx_px=FW * 0.016,
        eye_span_px=eye_span_px,
        skin_rgb=skin_eye,
        glow_mode=cfg.get("glowEyesMode", "red")
    )

    flashlight_crop = MR._crop_layer(MR.build_flashlight_sprite(cfg.get("flashlightIntensity", 0.78))) if cfg.get("flashlightEnabled", True) else None
    fog_strip = MR.build_fog_strip(cfg.get("fogDensity", 0.62), seed=seed) if float(cfg.get("fogDensity", 0.62)) > 0.02 else None

    ov = OverlaysCls()
    caps = [dict(c, obj=CaptionCls(c["text"])) for c in p.get("caps", [])] if job.get("draw_captions", False) else []
    rnd = random.Random(seed)
    fx = [dict(f) if isinstance(f, dict) else {"type": f} for f in sh.get("fx", [])]
    for f in fx:
        f["t"] = event_time_fn(p, f)

    cam = sh.get("cam", "push_in")
    focus = sh.get("focus", [mx_norm * FW, ey_norm * FH])
    fade_in = sh.get("fade_in", p["i"] == 0 or sh.get("trans") == "fade")
    fade_out = sh.get("fade_out", False)
    dust = [(rnd.uniform(0, FW), rnd.uniform(0, FH), rnd.uniform(-6, 6), rnd.uniform(-18, -6)) for _ in range(22)]

    blinks = {}
    if cfg.get("blinking", True):
        bt = rnd.uniform(0.9, 2.1)
        while bt < dur:
            bf = int(bt * FPS)
            blinks[bf] = "half"
            blinks[bf + 1] = "closed"
            blinks[bf + 2] = "closed"
            blinks[bf + 3] = "half"
            bt += rnd.uniform(2.3, 4.2)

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

        canvas_rgb = bg_rgb.copy()
        walk_bob = abs(math.sin(t * 5.2)) * -7.0 if cfg.get("walking", False) else 0.0
        breath_dy = math.sin(t * 2.3) * -4.0 if cfg.get("breathing", True) else 0.0
        trem_dx = (math.sin(t * 42) * 2.2 + math.cos(t * 27) * 1.4) if cfg.get("trembling", True) else 0.0
        dx = int(round(trem_dx))
        dy = int(round(breath_dy + walk_bob))

        if puppet_parts is not None:
            talk_ang = amp * 16.0 if cfg.get("handGestures", True) else 0.0
            walk_ang = math.sin(t * 5.2) * 10.0 if cfg.get("walking", False) else 0.0
            arm_l_ang = 5.0 + walk_ang - talk_ang * (0.6 + 0.4 * math.sin(t * 6.5))
            arm_r_ang = -5.0 - walk_ang + talk_ang * (0.6 + 0.4 * math.cos(t * 5.9))
            MR._paste_cropped(canvas_rgb, puppet_parts["legs"], int(round(dx * 0.3)), int(round(walk_bob * 0.5)))
            for arm_key, sh_key, ang in (("arm_l", "sh_l", arm_l_ang), ("arm_r", "sh_r", arm_r_ang)):
                lp = puppet_parts.get(arm_key)
                if lp is not None:
                    sp, (bx, by) = lp
                    sx_p, sy_p = puppet_parts[sh_key]
                    MR._paste_rotated_pivot(canvas_rgb, sp, (int(round(sx_p - bx)), int(round(sy_p - by))), (sx_p + dx * 0.4, sy_p + dy), ang)
            MR._paste_cropped(canvas_rgb, puppet_parts["torso"], int(round(dx * 0.5)), dy)
            MR._paste_cropped(canvas_rgb, puppet_parts["head"], dx, int(round(dy * 1.2)))
        elif fg_crop is not None:
            MR._paste_cropped(canvas_rgb, fg_crop, dx, dy)

        # Overlay synchronized 4-shape mouth viseme & 3-state blink/glow eyes
        if cfg.get("lipSyncEnabled", True) and viseme != "closed":
            m_sp = mouth_sprites.get(viseme, mouth_sprites["slightly_open"])
            canvas_rgb.paste(m_sp, (int(mouth_xy[0] - m_sp.width / 2 + dx), int(mouth_xy[1] - m_sp.height / 2 + dy)), m_sp)

        blink_st = blinks.get(fi) if cfg.get("blinking", True) else None
        if blink_st == "closed":
            canvas_rgb.paste(blink_patch, (int(eyes_xy[0] - blink_patch.width / 2 + dx), int(eyes_xy[1] - blink_patch.height / 2 + dy)), blink_patch)
        elif blink_st == "half":
            canvas_rgb.paste(half_blink_patch, (int(eyes_xy[0] - half_blink_patch.width / 2 + dx), int(eyes_xy[1] - half_blink_patch.height / 2 + dy)), half_blink_patch)
        elif glow_patch is not None:
            canvas_rgb.paste(glow_patch, (int(eyes_xy[0] - glow_patch.width / 2 + dx), int(eyes_xy[1] - glow_patch.height / 2 + dy)), glow_patch)

        if flashlight_crop is not None:
            beam_dx = int(round(math.sin(t * 1.8) * 28.0))
            beam_dy = int(round(math.cos(t * 2.3) * 14.0))
            MR._paste_cropped(canvas_rgb, flashlight_crop, beam_dx, beam_dy)
        if fog_strip is not None:
            fog_shift = int((t * 48) % CW)
            canvas_rgb.paste(fog_strip, (fog_shift - CW, CH - fog_strip.height), fog_strip)
            canvas_rgb.paste(fog_strip, (fog_shift, CH - fog_strip.height), fog_strip)

        s, cx, cy = cam_state_fn(cam, u, focus)
        if cfg.get("autoSpeakerZoom", True):
            target_z = 0.14 if amp > 0.14 else 0.0
            smooth_zoom = smooth_zoom * 0.88 + target_z * 0.12
            s *= (1.0 + smooth_zoom)
            cx += (focus[0] - cx) * (smooth_zoom * 1.8)
            cy += (focus[1] - cy) * (smooth_zoom * 1.8)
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

        for (ddx, ddy, vx, vy) in dust:
            px = int((ddx + vx * t) % FW)
            py = int((ddy + vy * t) % FH)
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
