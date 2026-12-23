"""CineCode-AI Multi-Scene & Multi-Character 2D Horror Story Director (v11).

Standalone plug-and-play module extending horror_cel_v11.py & horror_story_mp3_v11.py
with ZERO edits to any locked legacy files:
  - 4 atmospheric Indian horror backgrounds (zero PyCairo, pure Pillow + NumPy):
      * haveli    — Cracked Indian haveli corridor with barred wooden door & arched window
      * kitchen   — Dark Indian night kitchen with tiles, steel shelf dabbas & pendant bulb
      * courtyard — Haunted village aangan under full pale moon, neem tree & tulsi chaura
      * forest    — Misty Indian jungle trail with layered gnarled trees & moonlight haze
  - Automatic multi-scene & multi-character switching (--auto-scenes) that snaps
    scene cuts to quiet pause boundaries in ANY full-story MP3
  - Custom JSON scene plan (--plan scenes.json) for script-driven story directing
  - Smooth cross-dissolve fade transitions between scenes
  - Lazy low-RAM caching (4GB RAM / 64GB phone safe) + 1/4-res fast VFX + live ETA progress
  - Clean 9:16 vertical export (NO burned-in subtitles)
"""
from __future__ import annotations

import argparse
import dataclasses
import json
import math
import shutil
import subprocess
import sys
import time
from pathlib import Path
from typing import Dict, List, Optional, Tuple

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import horror_cel_v11 as v11
import horror_story_mp3_v11 as story_v11

SCENES_4 = ("haveli", "kitchen", "courtyard", "forest")
DEFAULT_AUTO_ROTATION = (
    ("haveli", "young_man"),
    ("courtyard", "elder_man"),
    ("kitchen", "saree_woman"),
    ("forest", "young_man"),
    ("haveli", "hooded_ghost"),
)


@dataclasses.dataclass
class SceneSegment:
    start: float
    end: float
    scene: str
    preset: str
    facing: Optional[str] = None
    shot_mode: str = "auto"  # auto | wide | medium | closeup


# ---------------------------------------------------------------------------
# 3 New Atmospheric Indian Horror Backgrounds (plus haveli from v11)
# ---------------------------------------------------------------------------
def build_indian_kitchen_bg(w: int, h: int) -> Image.Image:
    """Dark Indian kitchen at night: cracked tile backsplash, steel dabbas, moonlight window."""
    y_grad = np.linspace(0.0, 1.0, h, dtype=np.float32)[:, None]
    arr = np.zeros((h, w, 4), dtype=np.uint8)
    arr[..., 0] = np.clip(18 + 16 * y_grad, 0, 255).astype(np.uint8)
    arr[..., 1] = np.clip(24 + 18 * y_grad, 0, 255).astype(np.uint8)
    arr[..., 2] = np.clip(28 + 16 * y_grad, 0, 255).astype(np.uint8)
    arr[..., 3] = 255
    img = Image.fromarray(arr, "RGBA")
    d = ImageDraw.Draw(img)

    counter_y = int(h * 0.56)
    floor_y = int(h * 0.72)

    # Dark tiled backsplash wall above counter
    tile_top = int(h * 0.34)
    d.rectangle([0, tile_top, w, counter_y], fill=(38, 46, 48, 255))
    tw, th = max(24, w // 12), max(18, h // 32)
    for gy in range(tile_top, counter_y, th):
        d.line([(0, gy), (w, gy)], fill=(20, 24, 26, 210), width=2)
    for gx in range(0, w, tw):
        d.line([(gx, tile_top), (gx, counter_y)], fill=(20, 24, 26, 210), width=2)

    # Moonlit barred kitchen window on upper right
    wx0, wy0, wx1, wy1 = int(w * 0.62), int(h * 0.14), int(w * 0.90), int(h * 0.38)
    wl = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(wl).rectangle([wx0, wy0, wx1, wy1], fill=(104, 174, 210, 145))
    img.alpha_composite(wl.filter(ImageFilter.GaussianBlur(max(12, w // 26))))
    img.alpha_composite(wl)
    d = ImageDraw.Draw(img)
    d.rectangle([wx0, wy0, wx1, wy1], outline=(16, 20, 24, 255), width=max(4, w // 160))
    for frac in (0.28, 0.52, 0.76):
        bx = int(wx0 + (wx1 - wx0) * frac)
        d.line([(bx, wy0), (bx, wy1)], fill=(18, 22, 26, 240), width=max(3, w // 220))
    d.line([(wx0, int((wy0 + wy1) * 0.5)), (wx1, int((wy0 + wy1) * 0.5))], fill=(18, 22, 26, 235), width=max(3, w // 220))

    # Hanging wooden/steel rack on left with steel dabbas & hanging ladle
    rx0, rx1, ry = int(w * 0.06), int(w * 0.50), int(h * 0.30)
    d.rectangle([rx0, ry, rx1, ry + max(10, h // 95)], fill=(54, 42, 34, 255), outline=(14, 14, 16, 255), width=3)
    for ix, bw_f, bh_f in ((0.10, 0.09, 0.065), (0.22, 0.075, 0.08), (0.33, 0.11, 0.055)):
        bx0 = int(w * ix)
        by0 = int(ry - h * bh_f)
        bx1 = int(bx0 + w * bw_f)
        d.rounded_rectangle([bx0, by0, bx1, ry], radius=6, fill=(84, 92, 98, 255), outline=(16, 18, 22, 255), width=3)
        d.line([(bx0 + 6, by0 + 8), (bx0 + 6, ry - 6)], fill=(168, 186, 198, 120), width=3)

    # Dark arched kitchen doorway silhouette on right-back
    d.rounded_rectangle([int(w * 0.72), int(h * 0.42), int(w * 0.96), floor_y], radius=16, fill=(14, 16, 20, 255), outline=(28, 32, 36, 255), width=4)

    # Hanging dark pendant bulb in upper center (faint eerie halo)
    blx, bly = int(w * 0.42), int(h * 0.12)
    d.line([(blx, 0), (blx, bly)], fill=(16, 18, 20, 255), width=max(3, w // 220))
    d.polygon([(blx - 16, bly + 10), (blx + 16, bly + 10), (blx + 7, bly), (blx - 7, bly)], fill=(38, 42, 46, 255))
    bl = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(bl).ellipse([blx - 42, bly + 2, blx + 42, bly + 72], fill=(255, 204, 118, 95))
    img.alpha_composite(bl.filter(ImageFilter.GaussianBlur(max(12, w // 28))))
    d = ImageDraw.Draw(img)
    d.ellipse([blx - 8, bly + 8, blx + 8, bly + 24], fill=(255, 232, 168, 240))

    # Granite kitchen counter slab + lower cabinet shadows + gas stove silhouette
    d.rectangle([0, counter_y, w, counter_y + max(18, h // 48)], fill=(34, 38, 42, 255), outline=(12, 14, 16, 255), width=3)
    d.rectangle([0, counter_y + max(18, h // 48), w, floor_y], fill=(26, 30, 34, 255))
    for cx in (0.25, 0.50, 0.72):
        d.line([(int(w * cx), counter_y + max(18, h // 48)), (int(w * cx), floor_y)], fill=(14, 16, 18, 220), width=3)
    # Faint steel pot on counter
    d.rounded_rectangle([int(w * 0.56), counter_y - int(h * 0.05), int(w * 0.70), counter_y + 2], radius=8, fill=(68, 74, 80, 255), outline=(14, 16, 18, 255), width=3)

    # Dark floor with perspective seams
    d.polygon([(0, floor_y), (w, floor_y), (w, h), (0, h)], fill=(32, 34, 38, 255))
    for i in range(1, 5):
        fy = int(floor_y + (h - floor_y) * ((i / 4.0) ** 1.35))
        d.line([(0, fy), (w, fy)], fill=(16, 18, 20, 195), width=2)
    return img


def build_indian_courtyard_bg(w: int, h: int) -> Image.Image:
    """Haunted Indian village aangan at night under pale full moon & neem tree silhouette."""
    y_grad = np.linspace(0.0, 1.0, h, dtype=np.float32)[:, None]
    arr = np.zeros((h, w, 4), dtype=np.uint8)
    arr[..., 0] = np.clip(10 + 18 * y_grad, 0, 255).astype(np.uint8)
    arr[..., 1] = np.clip(18 + 26 * y_grad, 0, 255).astype(np.uint8)
    arr[..., 2] = np.clip(32 + 34 * y_grad, 0, 255).astype(np.uint8)
    arr[..., 3] = 255
    img = Image.fromarray(arr, "RGBA")

    # Full pale blue-white moon + misty halo
    mx, my, mr = int(w * 0.68), int(h * 0.20), max(38, w // 9)
    ml = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    md = ImageDraw.Draw(ml)
    md.ellipse([mx - mr * 2.4, my - mr * 2.4, mx + mr * 2.4, my + mr * 2.4], fill=(116, 168, 212, 58))
    md.ellipse([mx - mr * 1.4, my - mr * 1.4, mx + mr * 1.4, my + mr * 1.4], fill=(178, 214, 240, 82))
    img.alpha_composite(ml.filter(ImageFilter.GaussianBlur(max(18, w // 22))))
    d = ImageDraw.Draw(img)
    d.ellipse([mx - mr, my - mr, mx + mr, my + mr], fill=(224, 238, 248, 255))
    # Subtle craters
    d.ellipse([mx - mr // 3, my - mr // 4, mx + mr // 6, my + mr // 6], fill=(192, 212, 228, 170))
    d.ellipse([mx + mr // 5, my + mr // 8, mx + mr // 2, my + mr // 2], fill=(186, 206, 224, 150))

    # Drifting night clouds across sky
    cl = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    cld = ImageDraw.Draw(cl)
    for cx, cy, rx, ry in ((0.28, 0.16, 0.22, 0.045), (0.76, 0.26, 0.26, 0.04), (0.50, 0.34, 0.32, 0.05)):
        cld.ellipse([int(w * (cx - rx)), int(h * (cy - ry)), int(w * (cx + rx)), int(h * (cy + ry))], fill=(46, 62, 78, 120))
    img.alpha_composite(cl.filter(ImageFilter.GaussianBlur(max(10, w // 36))))
    d = ImageDraw.Draw(img)

    wall_y = int(h * 0.56)
    floor_y = int(h * 0.68)

    # Crumbling courtyard boundary wall
    d.rectangle([0, wall_y, w, floor_y], fill=(38, 42, 48, 255), outline=(14, 16, 20, 255), width=3)
    d.rectangle([0, wall_y - 10, w, wall_y + 4], fill=(50, 56, 64, 255), outline=(14, 16, 20, 255), width=2)
    # Stone courtyard ground
    d.polygon([(0, floor_y), (w, floor_y), (w, h), (0, h)], fill=(32, 36, 42, 255))
    for i in range(1, 6):
        fy = int(floor_y + (h - floor_y) * ((i / 5.0) ** 1.4))
        d.line([(0, fy), (w, fy)], fill=(18, 20, 26, 185), width=2)

    # Gnarled neem tree silhouette leaning in from upper-left
    tree = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    td = ImageDraw.Draw(tree)
    td.polygon([(0, floor_y), (int(w * 0.14), floor_y), (int(w * 0.10), int(h * 0.22)), (0, int(h * 0.14))], fill=(14, 18, 24, 255))
    td.line([(int(w * 0.08), int(h * 0.24)), (int(w * 0.34), int(h * 0.11)), (int(w * 0.46), int(h * 0.07))], fill=(14, 18, 24, 255), width=max(10, w // 48))
    td.line([(int(w * 0.08), int(h * 0.30)), (int(w * 0.28), int(h * 0.26))], fill=(14, 18, 24, 255), width=max(7, w // 68))
    for cx, cy, rx, ry in ((0.16, 0.12, 0.22, 0.09), (0.34, 0.10, 0.18, 0.07), (0.08, 0.22, 0.18, 0.08), (0.26, 0.24, 0.14, 0.06)):
        td.ellipse([int(w * (cx - rx)), int(h * (cy - ry)), int(w * (cx + rx)), int(h * (cy + ry))], fill=(16, 24, 30, 240))
    img.alpha_composite(tree)
    d = ImageDraw.Draw(img)

    # Old tulsi chaura / stone pedestal silhouette on right mid-ground
    tx0, ty0 = int(w * 0.66), int(h * 0.56)
    d.rectangle([tx0, ty0, tx0 + int(w * 0.18), floor_y + 10], fill=(28, 32, 38, 255), outline=(12, 14, 18, 255), width=3)
    d.rectangle([tx0 - 12, ty0 - 12, tx0 + int(w * 0.18) + 12, ty0 + 8], fill=(38, 44, 52, 255), outline=(12, 14, 18, 255), width=3)

    # Verandah pillar frames on far edges
    pw = max(20, w // 18)
    d.rectangle([0, 0, pw, h], fill=(22, 24, 28, 255))
    d.rectangle([w - pw, 0, w, h], fill=(22, 24, 28, 255))
    return img


def build_haunted_forest_bg(w: int, h: int) -> Image.Image:
    """Misty Indian jungle trail at night with layered gnarled trunks & pale blue haze."""
    y_grad = np.linspace(0.0, 1.0, h, dtype=np.float32)[:, None]
    arr = np.zeros((h, w, 4), dtype=np.uint8)
    arr[..., 0] = np.clip(8 + 20 * (1.0 - np.abs(y_grad - 0.55) * 1.4), 0, 255).astype(np.uint8)
    arr[..., 1] = np.clip(18 + 32 * (1.0 - np.abs(y_grad - 0.55) * 1.4), 0, 255).astype(np.uint8)
    arr[..., 2] = np.clip(26 + 36 * (1.0 - np.abs(y_grad - 0.55) * 1.4), 0, 255).astype(np.uint8)
    arr[..., 3] = 255
    img = Image.fromarray(arr, "RGBA")

    # Eerie glowing mist gap deep down the forest path
    glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(glow).ellipse([int(w * 0.24), int(h * 0.28), int(w * 0.80), int(h * 0.72)], fill=(116, 174, 198, 92))
    img.alpha_composite(glow.filter(ImageFilter.GaussianBlur(max(22, w // 18))))
    d = ImageDraw.Draw(img)

    horizon_y = int(h * 0.65)
    # Far silhouette trees
    for fx, fw, col in ((0.18, 0.04, (16, 26, 30, 220)), (0.34, 0.032, (18, 28, 32, 200)), (0.58, 0.035, (18, 28, 32, 205)), (0.76, 0.045, (15, 24, 28, 225)), (0.90, 0.05, (14, 22, 26, 235))):
        x0 = int(w * (fx - fw * 0.5))
        x1 = int(w * (fx + fw * 0.5))
        d.rectangle([x0, 0, x1, horizon_y + int(h * 0.05)], fill=col)

    # Winding muddy trail receding into mist
    d.polygon([(0, horizon_y), (w, horizon_y), (w, h), (0, h)], fill=(20, 26, 28, 255))
    d.polygon([
        (int(w * 0.44), horizon_y), (int(w * 0.58), horizon_y),
        (int(w * 0.88), h), (int(w * 0.06), h),
    ], fill=(38, 38, 36, 255))

    # Foreground thick gnarled jungle trunks + overhanging branches/vines
    fg_trees = [
        (0.0, 0.11, 1),
        (0.87, 0.13, -1),
    ]
    for fx, fw, sgn in fg_trees:
        x0 = int(w * fx)
        x1 = int(w * (fx + fw))
        d.polygon([(x0, 0), (x1, 0), (x1 + sgn * 8, h), (x0 - sgn * 6, h)], fill=(12, 16, 18, 255))
        # Branches reaching across top
        bx = x1 if sgn == 1 else x0
        d.line([(bx, int(h * 0.18)), (bx + sgn * int(w * 0.34), int(h * 0.10))], fill=(12, 16, 18, 255), width=max(8, w // 56))
        d.line([(bx, int(h * 0.28)), (bx + sgn * int(w * 0.22), int(h * 0.24))], fill=(12, 16, 18, 255), width=max(6, w // 76))
        # Hanging vine strands
        for vf in (0.14, 0.24):
            vx = bx + sgn * int(w * vf)
            d.line([(vx, int(h * 0.14)), (vx + sgn * 6, int(h * 0.32))], fill=(18, 26, 24, 210), width=max(2, w // 240))

    # Subtle glowing fireflies in the forest mist
    for fx, fy in ((0.64, 0.44), (0.72, 0.56), (0.56, 0.52), (0.78, 0.40), (0.36, 0.38)):
        px, py = int(w * fx), int(h * fy)
        d.ellipse([px - 4, py - 4, px + 4, py + 4], fill=(212, 248, 168, 175))
    return img


def build_scene_bg(scene: str, w: int, h: int) -> Image.Image:
    if scene == "kitchen":
        return build_indian_kitchen_bg(w, h)
    if scene == "courtyard":
        return build_indian_courtyard_bg(w, h)
    if scene == "forest":
        return build_haunted_forest_bg(w, h)
    return v11.build_haveli_corridor_bg(w, h)


def _bake_scene_bg(scene: str, w: int, h: int, char_cx: int, gy: int) -> Image.Image:
    bg = build_scene_bg(scene, w, h)
    shadow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).ellipse(
        [char_cx - int(w * 0.22), gy - int(h * 0.018), char_cx + int(w * 0.22), gy + int(h * 0.02)],
        fill=(0, 0, 0, 178),
    )
    bg.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(max(10, w // 45))))

    vig = v11._get_vignette(w, h)
    arr = np.asarray(bg, dtype=np.float32)
    arr[..., 0] *= vig
    arr[..., 1] *= vig
    arr[..., 2] *= vig
    return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), "RGBA")


# ---------------------------------------------------------------------------
# Auto-Scene Planner (snaps cuts to quiet pauses in voiceover!) & JSON Plan Loader
# ---------------------------------------------------------------------------
def build_auto_scene_plan(
    timeline: List[Tuple[float, str]],
    duration: float,
    fps: int,
    target_scene_sec: float = 5.5,
) -> List[SceneSegment]:
    """Slice story audio into contiguous scenes, snapping cuts to quiet pauses."""
    if duration <= 0.05:
        return [SceneSegment(0.0, max(0.1, duration), "haveli", "young_man")]

    # For very short clips (< 6s), showcase 3 clean beats so users immediately see switching
    if duration <= 5.5:
        cuts = [0.0, duration * 0.34, duration * 0.68, duration]
    else:
        cuts = [0.0]
        cur = 0.0
        win = max(1, int(round(fps * 1.2)))
        while cur + target_scene_sec < duration - 1.5:
            ideal_idx = int(round((cur + target_scene_sec) * fps))
            lo = max(int(round((cur + 2.0) * fps)), ideal_idx - win)
            hi = min(len(timeline) - 1, ideal_idx + win)
            if lo < hi:
                best_idx = min(range(lo, hi + 1), key=lambda idx: timeline[idx][0])
            else:
                best_idx = min(len(timeline) - 1, ideal_idx)
            nxt = best_idx / float(max(1, fps))
            if nxt <= cur + 1.0 or nxt >= duration - 0.8:
                break
            cuts.append(nxt)
            cur = nxt
        cuts.append(duration)

    segments: List[SceneSegment] = []
    for i in range(len(cuts) - 1):
        scene, preset = DEFAULT_AUTO_ROTATION[i % len(DEFAULT_AUTO_ROTATION)]
        segments.append(SceneSegment(start=cuts[i], end=cuts[i + 1], scene=scene, preset=preset))
    return segments


def load_scene_plan_json(plan_path: Path, total_duration: float) -> List[SceneSegment]:
    """Load & validate user-authored JSON scene plan."""
    data = json.loads(Path(plan_path).read_text(encoding="utf-8"))
    if not isinstance(data, list) or not data:
        raise ValueError("Scene plan JSON must be a non-empty list of scene objects")

    segs: List[SceneSegment] = []
    for idx, item in enumerate(data):
        if not isinstance(item, dict):
            raise ValueError(f"Scene entry #{idx} must be an object")
        scene = str(item.get("scene", "haveli"))
        preset = str(item.get("preset", "young_man"))
        if scene not in SCENES_4:
            raise ValueError(f"Unknown scene '{scene}' (choices: {SCENES_4})")
        if preset not in v11.PRESET_CAST_V11:
            raise ValueError(f"Unknown preset '{preset}' (choices: {tuple(v11.PRESET_CAST_V11.keys())})")
        start = float(item.get("start", 0.0))
        end = float(item.get("end", total_duration))
        if end <= start:
            raise ValueError(f"Scene #{idx} end ({end}) must be > start ({start})")
        facing = item.get("facing")
        if facing not in (None, "left", "right"):
            raise ValueError(f"Invalid facing '{facing}' in scene #{idx}")
        segs.append(SceneSegment(
            start=max(0.0, start),
            end=min(total_duration, end) if total_duration > 0 else end,
            scene=scene,
            preset=preset,
            facing=facing,
            shot_mode=str(item.get("shot_mode", "auto")),
        ))
    segs.sort(key=lambda s: s.start)
    return segs


def _render_single_layer_frame(
    seg: SceneSegment,
    t: float,
    amp: float,
    viseme: str,
    w: int,
    h: int,
    char_cx: int,
    gy: int,
    bg_cache: Dict[str, Image.Image],
    puppet_cache: Dict[Tuple[str, Optional[str]], v11.CelPuppetV11],
    fog_puff: Image.Image,
    auto_camera: bool,
    shot_len: float,
) -> Image.Image:
    if seg.scene not in bg_cache:
        bg_cache[seg.scene] = _bake_scene_bg(seg.scene, w, h, char_cx, gy)
    pkey = (seg.preset, seg.facing)
    if pkey not in puppet_cache:
        base_dna = v11.PRESET_CAST_V11[seg.preset]
        dna = dataclasses.replace(base_dna, facing=seg.facing) if seg.facing else base_dna
        puppet_cache[pkey] = v11.CelPuppetV11(dna)
    puppet = puppet_cache[pkey]

    scale = h * 0.62 / puppet.ORIGIN_Y
    px = int(char_cx - puppet.ORIGIN_X * scale)
    py = int(h * 0.88 - puppet.ORIGIN_Y * scale)
    sw = int(puppet.LOGICAL_W * scale)
    sh = int(puppet.LOGICAL_H * scale)
    head_cy = int(py + (puppet.ORIGIN_Y - 455 * puppet.bh) * scale)

    frame = bg_cache[seg.scene].copy()
    blink = v11.get_blink_state_3(t, offset=1.8, interval=3.2)
    p_img, tip_local = puppet.render_pose(t=t, viseme=viseme, blink_state=blink, tremble=True)
    frame.alpha_composite(p_img.resize((sw, sh), Image.Resampling.BILINEAR), (px, py))

    tip_world = (px + tip_local[0] * scale, py + tip_local[1] * scale)
    frame = story_v11._apply_fast_vfx(frame, tip_world, puppet.dna.facing, t=t, prop=puppet.dna.prop, fog_puff=fog_puff)

    if auto_camera:
        if seg.shot_mode == "wide":
            crop_box = (0, 0, w, h)
        elif seg.shot_mode == "medium":
            crop_box = story_v11.compute_story_camera_crop(w, h, t=shot_len * 1.3, amp=amp, char_cx=char_cx, head_cy=head_cy, shot_len=shot_len)
        elif seg.shot_mode == "closeup":
            crop_box = story_v11.compute_story_camera_crop(w, h, t=shot_len * 2.3, amp=amp, char_cx=char_cx, head_cy=head_cy, shot_len=shot_len)
        else:
            crop_box = story_v11.compute_story_camera_crop(w, h, t=t, amp=amp, char_cx=char_cx, head_cy=head_cy, shot_len=shot_len)
        if crop_box != (0, 0, w, h):
            frame = frame.crop(crop_box).resize((w, h), Image.Resampling.BILINEAR)
    return frame


def render_multiscene_story_video(
    audio_path: Path,
    out_path: Path,
    plan_path: Optional[Path] = None,
    bgm_path: Optional[Path] = None,
    bgm_volume: float = 0.14,
    fps: int = 18,
    size: Tuple[int, int] = (1080, 1920),
    target_scene_sec: float = 5.5,
    fade_sec: float = 0.28,
    shot_len: float = 5.0,
    max_seconds: Optional[float] = None,
    auto_camera: bool = True,
    verbose: bool = True,
) -> Dict[str, object]:
    """Render full-story MP3 with automatic multi-scene & multi-character switching."""
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        raise RuntimeError("ffmpeg is not available on PATH")

    t_start = time.monotonic()
    audio_src = Path(audio_path)
    timeline, eff_dur = story_v11.stream_viseme_timeline_6(audio_src, fps=fps, max_seconds=max_seconds)
    nframes = len(timeline)

    if plan_path is not None:
        segments = load_scene_plan_json(plan_path, eff_dur)
    else:
        segments = build_auto_scene_plan(timeline, eff_dur, fps=fps, target_scene_sec=target_scene_sec)

    w, h = size
    char_cx = int(w * 0.34)
    gy = int(h * 0.875)
    fog_puff = story_v11._make_fog_puff_sprite(w, h, density=0.58)
    bg_cache: Dict[str, Image.Image] = {}
    puppet_cache: Dict[Tuple[str, Optional[str]], v11.CelPuppetV11] = {}

    def find_seg_idx(ts: float) -> int:
        for i, s in enumerate(segments):
            if s.start <= ts < s.end:
                return i
        return len(segments) - 1

    out_path = Path(out_path)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    cmd: List[str] = [
        ffmpeg, "-y", "-hide_banner", "-loglevel", "error",
        "-f", "rawvideo", "-pix_fmt", "rgb24",
        "-s", f"{w}x{h}", "-r", str(fps), "-i", "-",
        "-i", str(audio_src),
    ]
    if bgm_path is not None and Path(bgm_path).exists():
        cmd += [
            "-stream_loop", "-1", "-i", str(bgm_path),
            "-filter_complex",
            f"[1:a]volume=1.0[vo];[2:a]volume={bgm_volume:.3f}[bg];[vo][bg]amix=inputs=2:duration=first:dropout_transition=2[aout]",
            "-map", "0:v:0", "-map", "[aout]",
        ]
    else:
        cmd += ["-map", "0:v:0", "-map", "1:a:0"]

    cmd += [
        "-c:v", "libx264", "-pix_fmt", "yuv420p",
        "-preset", "veryfast", "-crf", "23",
        "-c:a", "aac", "-b:a", "128k",
        "-t", f"{eff_dur:.3f}", "-shortest",
        "-movflags", "+faststart",
        str(out_path),
    ]

    proc = subprocess.Popen(cmd, stdin=subprocess.PIPE)
    assert proc.stdin is not None
    last_pct = -1
    try:
        for fi in range(nframes):
            t = fi / float(fps)
            amp, viseme = timeline[fi]
            si = find_seg_idx(t)
            cur_seg = segments[si]

            frame = _render_single_layer_frame(
                cur_seg, t, amp, viseme, w, h, char_cx, gy,
                bg_cache, puppet_cache, fog_puff, auto_camera, shot_len,
            )

            # Smooth cross-dissolve into current scene from previous scene
            if fade_sec > 0.0 and si > 0 and (t - cur_seg.start) < fade_sec:
                prev_seg = segments[si - 1]
                alpha = v11.clamp((t - cur_seg.start) / fade_sec, 0.0, 1.0)
                prev_frame = _render_single_layer_frame(
                    prev_seg, t, amp, viseme, w, h, char_cx, gy,
                    bg_cache, puppet_cache, fog_puff, auto_camera, shot_len,
                )
                frame = Image.blend(prev_frame, frame, alpha)

            proc.stdin.write(frame.convert("RGB").tobytes())

            if verbose and nframes >= 10:
                pct = int(((fi + 1) * 100) / nframes)
                if pct >= last_pct + 10 or fi + 1 == nframes:
                    last_pct = pct
                    elapsed = time.monotonic() - t_start
                    eta = (elapsed / (fi + 1)) * (nframes - (fi + 1))
                    print(f"[{pct:3d}%] {fi + 1}/{nframes} | {cur_seg.scene}/{cur_seg.preset} | ETA {eta:.1f}s", flush=True)
    finally:
        proc.stdin.close()
        rc = proc.wait()

    if rc != 0:
        raise RuntimeError(f"ffmpeg exited with code {rc}")
    return {
        "output": str(out_path),
        "duration": round(eff_dur, 3),
        "frames": nframes,
        "scenes_count": len(segments),
        "scenes": [(s.scene, s.preset, round(s.start, 2), round(s.end, 2)) for s in segments],
        "render_seconds": round(time.monotonic() - t_start, 2),
        "bgm_used": bool(bgm_path is not None and Path(bgm_path).exists()),
    }


def render_4_scenes_showcase(out_path: Path) -> Path:
    """Render 2x2 showcase JPG featuring all 4 backgrounds + all 4 horror characters."""
    cw, ch = 540, 960
    pairs = (
        ("haveli", "young_man", "1. Haveli + Aarav"),
        ("kitchen", "saree_woman", "2. Kitchen + Meera"),
        ("courtyard", "elder_man", "3. Courtyard + Dadaji"),
        ("forest", "hooded_ghost", "4. Forest + Chhaya"),
    )
    fog_puff = story_v11._make_fog_puff_sprite(cw, ch, density=0.58)
    bg_cache: Dict[str, Image.Image] = {}
    puppet_cache: Dict[Tuple[str, Optional[str]], v11.CelPuppetV11] = {}
    grid = Image.new("RGBA", (cw * 2, ch * 2), (10, 12, 16, 255))

    try:
        font = ImageFont.truetype("/system/fonts/Roboto-Bold.ttf", 26)
    except Exception:
        font = ImageFont.load_default()

    for idx, (sc, pr, label) in enumerate(pairs):
        seg = SceneSegment(0.0, 1.0, sc, pr)
        fr = _render_single_layer_frame(
            seg, t=0.8, amp=0.45, viseme="open_a" if pr != "hooded_ghost" else "closed",
            w=cw, h=ch, char_cx=int(cw * 0.36), gy=int(ch * 0.875),
            bg_cache=bg_cache, puppet_cache=puppet_cache, fog_puff=fog_puff,
            auto_camera=False, shot_len=5.0,
        )
        d = ImageDraw.Draw(fr)
        d.rounded_rectangle([18, 18, 360, 62], radius=10, fill=(14, 18, 26, 215), outline=(92, 184, 220, 190), width=2)
        d.text((32, 26), label, fill=(242, 246, 250, 255), font=font)
        gx = (idx % 2) * cw
        gy = (idx // 2) * ch
        grid.alpha_composite(fr, (gx, gy))

    gd = ImageDraw.Draw(grid)
    gd.line([(cw, 0), (cw, ch * 2)], fill=(96, 214, 255, 255), width=4)
    gd.line([(0, ch), (cw * 2, ch)], fill=(96, 214, 255, 255), width=4)
    out_path = Path(out_path)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    grid.convert("RGB").save(out_path, quality=92)
    return out_path


def _parse_args() -> argparse.Namespace:
    ap = argparse.ArgumentParser(description="CineCode-AI Multi-Scene & Multi-Character Horror Director v11")
    ap.add_argument("--audio", type=Path, help="Full story MP3/WAV/M4A voiceover")
    ap.add_argument("--out", type=Path, help="Output 9:16 MP4 path")
    ap.add_argument("--plan", type=Path, default=None, help="Optional JSON scene plan")
    ap.add_argument("--bgm", type=Path, default=None, help="Optional quiet horror BGM")
    ap.add_argument("--bgm-volume", type=float, default=0.14)
    ap.add_argument("--fps", type=int, default=18)
    ap.add_argument("--width", type=int, default=1080)
    ap.add_argument("--height", type=int, default=1920)
    ap.add_argument("--scene-sec", type=float, default=5.5, help="Target seconds per auto scene")
    ap.add_argument("--fade-sec", type=float, default=0.28, help="Cross-dissolve fade seconds")
    ap.add_argument("--max-seconds", type=float, default=None)
    ap.add_argument("--no-auto-camera", action="store_true")
    ap.add_argument("--showcase-4", type=Path, help="Render 2x2 showcase JPG of all 4 scenes & characters")
    return ap.parse_args()


if __name__ == "__main__":
    args = _parse_args()
    if args.showcase_4:
        p = render_4_scenes_showcase(args.showcase_4)
        print(f"SHOWCASE_OK: {p}")
    if args.audio and args.out:
        stats = render_multiscene_story_video(
            audio_path=args.audio,
            out_path=args.out,
            plan_path=args.plan,
            bgm_path=args.bgm,
            bgm_volume=args.bgm_volume,
            fps=args.fps,
            size=(args.width, args.height),
            target_scene_sec=args.scene_sec,
            fade_sec=args.fade_sec,
            max_seconds=args.max_seconds,
            auto_camera=not args.no_auto_camera,
        )
        print(f"MULTISCENE_VIDEO_OK: {stats}")
