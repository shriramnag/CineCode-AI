#!/usr/bin/env python3
"""Render a desi-horror story video from story.json + voiceover.

usage:
  python3 hk_render.py story.json --preview            # contact sheet of every shot (no voiceover needed)
  python3 hk_render.py story.json --align              # print caption timings found in the voiceover
  python3 hk_render.py story.json --out final.mp4      # full render (1920x1080, 30fps, -14 LUFS)
  options: --workers N   --shots 0-40 (render a range only, for quick checks)
           --max-seconds 500   (stop safely before a sandbox time limit; re-run the same command to resume)
  Changed a shot? delete its clip in _render/ (s<shot>_*.mp4) or the whole folder, then re-run.
"""
import os, sys, json, math, random, argparse, subprocess, shutil, tempfile, time
from multiprocessing import Pool
import numpy as np
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from hk_draw import Canvas, FW, FH, CW, CH, OX, OY, C, grunge_layer, darken_texture, vignette_overlay, grain_overlays, font, is_deva, deva_font
from hk_chars import draw_char, FULL_BODY
from hk_scenes import draw_bg, draw_prop
import hk_audio as A
try:
    import hk_modern_rig as MR
except ImportError:
    MR = None
try:
    import hk_hybrid_comic as HC
except ImportError:
    HC = None
try:
    import hk_ai_video_pipeline as AI_VID
except ImportError:
    AI_VID = None

FPS = 30
WARM_BGS = {"room_warm", "kitchen", "havan", "void"}

# ------------------------------------------------------------------ story helpers
def load_story(path):
    st = json.load(open(path, encoding="utf-8"))
    st["_dir"] = os.path.dirname(os.path.abspath(path))
    return st

def rel(st, p):
    if not p:
        return None
    return p if os.path.isabs(p) else os.path.join(st["_dir"], p)

def is_vo_shot(sh):
    return bool(sh.get("lines"))

POS_X = {"center": 960, "left": 560, "right": 1360, "far_left": 360, "far_right": 1560}
FRAMING = {"bust": (1300, 1250), "medium": (950, 1200), "small": (620, 1130), "tiny": (420, 1100)}

def char_geom(c, n):
    kind = c["kind"]
    pos = c.get("pos") or ("center" if n == 1 else None)
    x = c.get("x", POS_X.get(pos, 960))
    if kind in FULL_BODY:
        h, y = c.get("h", 820), c.get("y", 1000)
    else:
        fr = c.get("framing", "bust" if n == 1 else "medium")
        h, y = FRAMING.get(fr, FRAMING["bust"])
        h, y = c.get("h", h), c.get("y", y)
    return x, y, h

BLINKABLE = {"normal", "smile", "sad", "whisper", "angry"}
NO_BLINK_KINDS = {"ghost_child", "brahmarakshas", "chudail", "shadow", "silhouette"}

def can_blink(st, sh):
    cast = st.get("cast", {})
    for c in sh.get("chars", []):
        k = c.get("kind") or cast.get(c.get("who"), {}).get("kind", c.get("who"))
        if k not in NO_BLINK_KINDS and c.get("mood", "normal") in BLINKABLE:
            return True
    return False

def _tup(v):
    """JSON lists of 3-4 numbers are colours -> tuples (PIL needs tuples)."""
    if isinstance(v, list):
        if len(v) in (3, 4) and all(isinstance(x, (int, float)) for x in v) and all(0 <= x <= 255 for x in v):
            return tuple(int(x) for x in v)
        return [_tup(x) for x in v]
    if isinstance(v, dict):
        return {k: (_tup(x) if k != "toward" else x) for k, x in v.items()}
    return v

def build_still(st, sh, swap=False, blink=False):
    sh = _tup(sh)
    cast = st.get("cast", {})
    cv = Canvas((0, 0, 0, 255))
    if sh.get("type") in ("card", "season_card"):
        draw_bg(cv, "void", tone=sh.get("tone", "red" if sh.get("type") == "season_card" else "black"))
    else:
        draw_bg(cv, sh.get("bg", st.get("default_bg", "room_night")), **sh.get("bg_opts", {}))
    props = sh.get("props", [])
    for p in props:
        if p.get("layer", "back") == "back":
            draw_prop(cv, p["name"], p.get("x", 960), p.get("y", 540), p.get("size", 400), **p.get("opts", {}))
    chars = sh.get("chars", [])
    autos = ["left", "right"] if len(chars) == 2 else ["far_left", "center", "far_right"]
    for i, c in enumerate(chars):
        c = dict(c)
        who = c.get("who")
        if who and who in cast:
            c.setdefault("kind", cast[who]["kind"])
        c.setdefault("kind", who)
        if len(chars) > 1 and "pos" not in c and "x" not in c:
            c["pos"] = autos[i] if i < len(autos) else "center"
        mood = c.get("mood", "normal")
        if swap and sh.get("swap") and sh["swap"].get("who") in (who, c["kind"]):
            mood = sh["swap"].get("mood", "evil")
        if blink and c["kind"] not in NO_BLINK_KINDS and mood in BLINKABLE:
            mood = "closed"
        x, y, h = char_geom(c, len(chars))
        draw_char(cv, c["kind"], x, y, h, mood, **c.get("opts", {}))
    for p in props:
        if p.get("layer") == "front":
            draw_prop(cv, p["name"], p.get("x", 960), p.get("y", 540), p.get("size", 400), **p.get("opts", {}))
    if sh.get("type") == "card":
        draw_prop(cv, "card_text", 960, 520, 26, text=sh.get("text", "PART 1 · KHATAM"), sub=sh.get("sub"))
    if sh.get("type") == "season_card":
        draw_prop(cv, "season_card", 960, 420, 150, **sh.get("card_opts", {}))
    im = cv.final()
    bgname = sh.get("bg", "room_night")
    tint = (82, 60, 42) if bgname in WARM_BGS else (64, 62, 78)
    if sh.get("type") not in ("card", "season_card"):
        im.alpha_composite(grunge_layer(tint, 0.32))
        im.alpha_composite(darken_texture(0.42))
    return im

# ------------------------------------------------------------------ captions
def parse_marked(text):
    """'*word*' -> yellow, '^word^' -> red. Returns [(word, colour)]."""
    out = []; state = None
    for raw in text.split():
        w = raw
        col = state
        if w.startswith("*"):
            col = "y"; w = w[1:]; state = "y"
        elif w.startswith("^"):
            col = "r"; w = w[1:]; state = "r"
        end = False
        if w.endswith("*") or w.endswith("^"):
            w = w[:-1]; end = True
        for mk in ("*", "^"):
            if mk in w:
                w = w.replace(mk, "")
        out.append((w, col))
        if end:
            state = None
    return out

COLS = {None: (246, 243, 236), "y": (245, 184, 46), "r": (232, 50, 60)}

class Caption:
    SIZE = 42
    def __init__(self, text):
        words = parse_marked(text)
        deva = is_deva(text)
        f = deva_font(self.SIZE + 4) if deva else font("Poppins-Bold.ttf", self.SIZE)
        d = ImageDraw.Draw(Image.new("RGBA", (10, 10)))
        space = d.textlength(" ", font=f)
        rows = [[]]; widths = [0]
        for w, col in words:
            wl = d.textlength(w, font=f)
            if rows[-1] and widths[-1] + space + wl > 1450:
                rows.append([]); widths.append(0)
            widths[-1] += (space if rows[-1] else 0) + wl
            rows[-1].append((w, col, wl))
        lh = int(self.SIZE * 1.42); padx, pady = 20, 9
        W = int(max(widths) + padx * 2 + 4); H = int(lh * len(rows) + pady * 2)
        self.box = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        self.txt = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        bd = ImageDraw.Draw(self.box); td = ImageDraw.Draw(self.txt)
        self.word_boxes = []
        for r, row in enumerate(rows):
            rx0 = (W - widths[r]) / 2
            bd.rounded_rectangle([rx0 - padx, pady + r * lh - pady * 0.6, rx0 + widths[r] + padx, pady + (r + 1) * lh + pady * 0.4],
                                 radius=10, fill=(8, 8, 10, 150))
            x = rx0
            for w, col, wl in row:
                y = pady + r * lh + lh / 2
                td.text((x, y), w, font=f, fill=COLS[col] + (255,), anchor="lm")
                self.word_boxes.append((int(x) - 2, int(pady + r * lh), int(x + wl) + 3, int(pady + (r + 1) * lh)))
                x += wl + space
        self.W, self.H = W, H
        self.pos = (int((FW - W) / 2), int(1022 - H))
        self._full = None

    def frame(self, t, start, reveal):
        """RGBA caption image for time t (t>=start)."""
        a_box = min(1.0, (t - start) / 0.08)
        alphas = [min(1.0, max(0.0, (t - rt) / 0.12)) for rt in reveal]
        if all(a >= 1 for a in alphas) and a_box >= 1:
            if self._full is None:
                self._full = self.box.copy(); self._full.alpha_composite(self.txt)
            return self._full
        m = Image.new("L", (self.W, self.H), 0); md = ImageDraw.Draw(m)
        for (x0, y0, x1, y1), a in zip(self.word_boxes, alphas):
            md.rectangle([x0, y0, x1, y1], fill=int(255 * (0.2 + 0.8 * a)))
        txt = self.txt.copy()
        ta = np.minimum(np.asarray(txt.getchannel("A"), np.uint16), np.asarray(m, np.uint16))
        txt.putalpha(Image.fromarray(ta.astype(np.uint8)))
        out = self.box.copy()
        if a_box < 1:
            out.putalpha(out.getchannel("A").point(lambda v: int(v * a_box)))
        out.alpha_composite(txt)
        return out

# ------------------------------------------------------------------ timeline
def build_timeline(st, durations_only=False):
    shots = st["shots"]
    all_lines = []; owner = []
    for i, sh in enumerate(shots):
        for ln in sh.get("lines", []):
            all_lines.append(ln); owner.append(i)
    vo_path = rel(st, st.get("voiceover"))
    vo = None
    if vo_path and os.path.exists(vo_path):
        vo = A.load_audio(vo_path)
        vo_len = len(vo) / A.SR
        srt = rel(st, st.get("srt"))
        cues = A.parse_srt(srt) if srt and os.path.exists(srt) else []
        if cues and len(cues) == len(all_lines):
            times = cues
        else:
            if cues:
                print("! srt has %d cues but story has %d lines - using pause alignment" % (len(cues), len(all_lines)))
            times = A.align_lines(all_lines, A.speech_intervals(vo), vo_len)
    else:
        # no voiceover: estimate 13 chars/sec (preview / dry run only)
        t = 0.3; times = []
        for ln in all_lines:
            d = max(0.9, A.line_weight(ln) / 13.0); times.append((t, t + d)); t += d + 0.35
        vo_len = t + 0.5
    # per-shot VO ranges
    first = {}; last = {}
    for k, i in enumerate(owner):
        first.setdefault(i, k); last[i] = k
    vo_ids = [i for i, sh in enumerate(shots) if is_vo_shot(sh)]
    rng = {}
    for n, i in enumerate(vo_ids):
        a = 0.0 if n == 0 else None
        if n > 0:
            pb = times[last[vo_ids[n - 1]]][1]; na = times[first[i]][0]
            a = max(pb + 0.02, na - min(0.28, max(0.0, (na - pb) / 2)))
        rng[i] = [a, None]
        if n > 0:
            rng[vo_ids[n - 1]][1] = a
    if vo_ids:
        rng[vo_ids[-1]][1] = max(vo_len, times[-1][1]) + float(st.get("tail", 1.2))
    # output timeline
    out_t = 0.0; plan = []
    for i, sh in enumerate(shots):
        if i in rng:
            a, b = rng[i]; d = b - a
            plan.append({"i": i, "start": out_t, "dur": d, "vo": (a, b)})
        else:
            d = float(sh.get("dur", 2.5))
            plan.append({"i": i, "start": out_t, "dur": d, "vo": None})
        out_t += d
    # captions
    for p in plan:
        sh = shots[p["i"]]; caps = []
        if p["vo"]:
            off = p["start"] - p["vo"][0]
            ks = list(range(first[p["i"]], last[p["i"]] + 1))
            for j, k in enumerate(ks):
                s, e = times[k]
                nxt = times[ks[j + 1]][0] if j + 1 < len(ks) else p["vo"][1]
                show_end = nxt if nxt - e < 1.2 else e + 0.5
                caps.append({"text": all_lines[k], "start": s + off - p["start"], "end": min(show_end + off - p["start"], p["dur"]),
                             "reveal": [w + off - p["start"] for w in A.word_times(all_lines[k], s, e)]})
        p["caps"] = caps
    return plan, vo, out_t

def event_time(p, spec):
    """spec: {"line":k} or {"at":sec} relative to the shot -> seconds into the shot."""
    if spec is None:
        return 0.0
    if "at" in spec:
        return float(spec["at"])
    k = spec.get("line")
    if k is not None and p["caps"]:
        k = min(int(k), len(p["caps"]) - 1)
        return max(0.0, p["caps"][k]["start"])
    return 0.0

# ------------------------------------------------------------------ frame rendering
def ease(u):
    return 0.5 - 0.5 * math.cos(math.pi * min(1, max(0, u)))

def cam_state(cam, u, focus):
    fx, fy = focus
    e = ease(u)
    if cam == "push_in":
        s = 1.0 + 0.085 * e; cx = 960 + (fx - 960) * 0.55 * e; cy = 540 + (fy - 540) * 0.55 * e
    elif cam == "pull_out":
        s = 1.085 - 0.085 * e; cx = 960 + (fx - 960) * 0.55 * (1 - e); cy = 540 + (fy - 540) * 0.55 * (1 - e)
    elif cam == "pan_right":
        s = 1.07; cx = 960 - 75 + 150 * e; cy = 540
    elif cam == "pan_left":
        s = 1.07; cx = 960 + 75 - 150 * e; cy = 540
    elif cam == "tilt_up":
        s = 1.07; cx = 960; cy = 540 + 40 - 80 * e
    elif cam == "tilt_down":
        s = 1.07; cx = 960; cy = 540 - 40 + 80 * e
    elif cam == "crash_zoom":
        k = 1 - math.exp(-u * 9); s = 1.0 + 0.22 * k; cx = 960 + (fx - 960) * 0.8 * k; cy = 540 + (fy - 540) * 0.8 * k
    else:  # static / drift
        s = 1.025 + 0.01 * e; cx = 960 + 8 * math.sin(u * 2); cy = 540
    return s, cx, cy

class Overlays:
    def __init__(self):
        vig = vignette_overlay()
        self.frames = []
        for g in grain_overlays(6):
            o = g.copy(); o.alpha_composite(vig); self.frames.append(o)
        dot = Image.new("RGBA", (14, 14), (0, 0, 0, 0))
        ImageDraw.Draw(dot).ellipse([3, 3, 10, 10], fill=(230, 220, 200, 120))
        self.dot = dot

def captions_enabled(st, args=None):
    if args is not None:
        if getattr(args, "captions", False):
            return True
        if getattr(args, "no_captions", False):
            return False
    cap = st.get("captions", False)
    if isinstance(cap, dict):
        return bool(cap.get("enabled", False))
    return bool(cap)

def render_shot(job):
    st, p, path, seed = job["st"], job["p"], job["path"], job["seed"]
    sh = st["shots"][p["i"]]
    if AI_VID is not None and AI_VID.is_ai_video_enabled(st, sh):
        res = AI_VID.render_ai_video_shot(
            job, Overlays, Caption, cam_state, event_time,
            build_still_fn=build_still,
            hybrid_mod=HC,
            modern_mod=MR,
            char_geom_fn=char_geom,
            FPS=FPS,
        )
        if res:
            return res
    if HC is not None and HC.is_hybrid_enabled(st, sh):
        return HC.render_hybrid_shot(job, Overlays, Caption, cam_state, event_time, FPS=FPS)
    if MR is not None and MR.is_modern_enabled(st, sh):
        return MR.render_modern_shot(job, Overlays, Caption, cam_state, event_time, char_geom, FPS=FPS)
    n0, n1 = job["f0"], job["f1"]
    nframes = max(1, n1 - n0); dur = nframes / FPS
    still = build_still(st, sh).convert("RGB")
    still2 = build_still(st, sh, swap=True).convert("RGB") if sh.get("swap") else None
    swap_t = event_time(p, sh["swap"]) if sh.get("swap") else 1e9
    blink_still = build_still(st, sh, blink=True).convert("RGB") if (can_blink(st, sh) and sh.get("blink", True)) else None
    ov = Overlays()
    caps = [dict(c, obj=Caption(c["text"])) for c in p["caps"]] if job.get("draw_captions", False) else []
    rnd = random.Random(seed)
    fx = [dict(f) if isinstance(f, dict) else {"type": f} for f in sh.get("fx", [])]
    for f in fx:
        f["t"] = event_time(p, f)
    if sh.get("swap"):
        fx.append({"type": "red_flash", "t": swap_t})
    cam = sh.get("cam", "push_in" if sh.get("type") not in ("card", "season_card") else "static")
    focus = sh.get("focus", [960, 470])
    fade_in = sh.get("fade_in", sh.get("type") in ("card", "season_card") or p["i"] == 0 or sh.get("trans") == "fade")
    fade_out = sh.get("fade_out", sh.get("type") in ("card", "season_card"))
    dust = [(rnd.uniform(0, FW), rnd.uniform(0, FH), rnd.uniform(-6, 6), rnd.uniform(-18, -6)) for _ in range(22)]
    blinks = set()
    if blink_still is not None:
        bt = rnd.uniform(0.8, 2.0)
        while bt < dur:
            for j in range(4):
                blinks.add(int(bt * FPS) + j)
            bt += rnd.uniform(2.4, 4.8)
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
    cmd = ["ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", "%dx%d" % (FW, FH), "-r", str(FPS), "-i", "-",
           "-c:v", "libx264", "-preset", "veryfast", "-crf", "19", "-pix_fmt", "yuv420p", "-r", str(FPS), path]
    enc = subprocess.Popen(cmd, stdin=subprocess.PIPE)
    black = Image.new("RGB", (FW, FH), (0, 0, 0))
    for fi in range(nframes):
        t = fi / FPS; u = t / dur
        s, cx, cy = cam_state(cam, u, focus)
        sx = sy = 0.0
        for f in fx:
            dt = t - f["t"]
            if f["type"] in ("red_flash", "punch") and 0 <= dt < 0.6:
                s *= 1 + 0.05 * math.exp(-dt * 7)
            if f["type"] in ("shake", "red_flash") and 0 <= dt < f.get("dur", 0.55):
                amp = f.get("amp", 14) * (1 - dt / f.get("dur", 0.55))
                sx += rnd.uniform(-amp, amp); sy += rnd.uniform(-amp, amp)
        w, h = FW / s, FH / s
        x0 = min(max(cx + OX - w / 2 + sx, 0), CW - w); y0 = min(max(cy + OY - h / 2 + sy, 0), CH - h)
        src = still2 if (still2 is not None and t >= swap_t) else (blink_still if fi in blinks and t < swap_t else still)
        fr = src.transform((FW, FH), Image.AFFINE, (w / FW, 0, x0, 0, h / FH, y0), resample=Image.BILINEAR)
        # dust
        for (dx, dy, vx, vy) in dust:
            px = int((dx + vx * t) % FW); py = int((dy + vy * t) % FH)
            fr.paste(ov.dot, (px, py), ov.dot)
        og = ov.frames[fi % len(ov.frames)]
        fr.paste(og, (0, 0), og)
        # effects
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
    enc.stdin.close(); enc.wait()
    return path

# ------------------------------------------------------------------ audio
def build_audio(st, plan, vo, total, out_wav):
    n = int(total * A.SR) + A.SR
    voice = np.zeros(n, np.float32)
    if vo is not None:
        vo = A.norm(vo, 0.95)
        for p in plan:
            if p["vo"]:
                a, b = p["vo"]; s0 = int(p["start"] * A.SR)
                seg = vo[int(a * A.SR):int(b * A.SR)]
                voice[s0:s0 + len(seg)] += seg[:max(0, n - s0)]
    mpath = rel(st, st.get("music"))
    mus = A.music_track(mpath, n / A.SR) if mpath and os.path.exists(mpath) else A.horror_bed(n / A.SR, seed=st.get("seed", 1))
    mus = mus[:n]
    gain = np.full(n, float(st.get("music_level", 0.11)), np.float32)
    sfx_dir = rel(st, st.get("sfx_dir"))
    events = []
    for p in plan:
        sh = st["shots"][p["i"]]
        s0 = p["start"]
        auto = []
        for f in sh.get("fx", []):
            f = f if isinstance(f, dict) else {"type": f}
            tt = event_time(p, f)
            if f["type"] == "red_flash": auto.append(("hit", tt))
            if f["type"] == "lightning": auto.append(("thunder", tt))
            if f["type"] == "shake" and not sh.get("sfx"): auto.append(("hit", tt))
        if sh.get("swap"):
            auto.append(("stinger", event_time(p, sh["swap"])))
        if sh.get("type") in ("card", "season_card"):
            auto.append(("boom", 0.05))
        sfx = sh.get("sfx", [])
        sfx = [sfx] if isinstance(sfx, (str, dict)) else sfx
        for s in sfx:
            s = {"name": s} if isinstance(s, str) else s
            auto.append((s["name"], event_time(p, s), s.get("gain")))
        for ev in auto:
            events.append((ev[0], s0 + ev[1], ev[2] if len(ev) > 2 else None))
            if ev[0] in ("hit", "stinger") and st.get("silence_before_scare", True):
                a = int(max(0, s0 + ev[1] - 0.7) * A.SR); b = int((s0 + ev[1]) * A.SR)
                gain[a:b] = 0.0
        if sh.get("drop_music"):
            gain[int(s0 * A.SR):int((s0 + p["dur"]) * A.SR)] = 0.0
        if sh.get("type") in ("card", "season_card"):
            gain[int(s0 * A.SR):int((s0 + p["dur"]) * A.SR)] *= 1.6
    k = int(0.25 * A.SR)   # smooth the gain curve
    gain = np.convolve(gain, np.ones(k, np.float32) / k, mode="same")
    mix = voice + mus * gain
    cache = {}
    for name, t, g in events:
        if name not in cache:
            cache[name] = A.get_sfx(name, sfx_dir)
        x = cache[name] * (g if g is not None else A.SFX_GAIN.get(name, 0.4))
        s0 = int(t * A.SR)
        if s0 < n:
            mix[s0:s0 + len(x)] += x[:n - s0]
    raw = out_wav + ".raw.wav"
    A.save_wav(raw, A.norm(mix, 0.95))
    A.loudnorm(raw, out_wav, int(st.get("lufs", -14)))
    os.remove(raw)

# ------------------------------------------------------------------ preview
def preview(st, plan, out, draw_captions=False):
    tiles = []
    for p in plan:
        sh = st["shots"][p["i"]]
        if HC is not None and HC.is_hybrid_enabled(st, sh):
            im = HC.render_hybrid_preview_frame(st, sh)
        elif MR is not None and MR.is_modern_enabled(st, sh):
            im = MR.render_modern_preview_frame(st, sh, char_geom)
        else:
            im = build_still(st, sh, swap=bool(sh.get("swap"))).crop((int(OX), int(OY), int(OX) + FW, int(OY) + FH))
        im.alpha_composite(vignette_overlay())
        if draw_captions and p["caps"]:
            c = p["caps"][0]; cap = Caption(c["text"])
            im.alpha_composite(cap.frame(99, 0, [0] * len(c["reveal"])), dest=cap.pos)
        d = ImageDraw.Draw(im)
        d.rectangle([0, 0, 260, 54], fill=(0, 0, 0, 200))
        d.text((12, 8), "#%d  %.1fs" % (p["i"], p["dur"]), font=font(size=34), fill=(255, 255, 0))
        tiles.append(im.convert("RGB").resize((480, 270)))
    per = 24; pages = []
    for k in range(0, len(tiles), per):
        chunk = tiles[k:k + per]
        rows = math.ceil(len(chunk) / 4)
        sheet = Image.new("RGB", (1920, 270 * rows), (0, 0, 0))
        for j, t in enumerate(chunk):
            sheet.paste(t, ((j % 4) * 480, (j // 4) * 270))
        fn = out.replace(".jpg", "_%d.jpg" % (k // per + 1)) if len(tiles) > per else out
        sheet.save(fn, quality=85); pages.append(fn)
    return pages

# ------------------------------------------------------------------ main
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("story"); ap.add_argument("--out", default=None)
    ap.add_argument("--preview", action="store_true"); ap.add_argument("--align", action="store_true")
    ap.add_argument("--workers", type=int, default=max(1, os.cpu_count() or 1))
    ap.add_argument("--shots", default=None, help="e.g. 0-20")
    ap.add_argument("--max-seconds", type=float, default=0, help="pause after this many seconds (resume by re-running)")
    ap.add_argument("--work", default=None, help="folder for rendered shot clips (default: <story dir>/_render)")
    ap.add_argument("--keep", action="store_true", help="keep the _render folder after finishing")
    ap.add_argument("--captions", action="store_true", help="burn animated word-by-word captions onto frames")
    ap.add_argument("--no-captions", action="store_true", help="keep clean visual frames without subtitle overlays")
    ap.add_argument("--aspect", default=None, help="output aspect ratio: 16:9 (default) or 9:16 (Shorts)")
    ap.add_argument("--title", default=None, help="optional MP4 metadata title (e.g. story topic)")
    a = ap.parse_args()
    st = load_story(a.story)
    draw_caps = captions_enabled(st, a)
    out_aspect = (a.aspect or st.get("aspect") or "16:9").strip()
    meta_title = (a.title or st.get("title") or "").strip()
    plan, vo, total = build_timeline(st)
    if a.align:
        for p in plan:
            for c in p["caps"]:
                print("%7.2f  shot %-3d %s" % (p["start"] + c["start"], p["i"], A.clean_caption(c["text"])))
        print("total %.1fs" % total); return
    if a.preview:
        out = a.out or os.path.join(st["_dir"], "preview.jpg")
        for f in preview(st, plan, out, draw_captions=draw_caps):
            print("preview:", f)
        return
    out = a.out or os.path.join(st["_dir"], "final.mp4")
    if vo is None:
        sys.exit("voiceover not found: set \"voiceover\" in story.json (mp3/wav)")
    sel = plan
    if a.shots:
        lo, hi = [int(v) for v in a.shots.split("-")]
        sel = [p for p in plan if lo <= p["i"] <= hi]
    work = a.work or os.path.join(st["_dir"], "_render")
    os.makedirs(work, exist_ok=True)
    jobs = []
    for p in sel:
        f0 = int(round(p["start"] * FPS)); f1 = int(round((p["start"] + p["dur"]) * FPS))
        path = os.path.join(work, "s%04d_%d.mp4" % (p["i"], f1 - f0))
        sh = st["shots"][p["i"]]
        vo_slice = None
        need_vo_slice = (
            (MR is not None and MR.is_modern_enabled(st, sh))
            or (HC is not None and HC.is_hybrid_enabled(st, sh))
            or (AI_VID is not None and AI_VID.is_ai_video_enabled(st, sh))
        )
        if need_vo_slice and vo is not None and p.get("vo"):
            a_s, b_s = p["vo"]
            vo_slice = vo[max(0, int(a_s * A.SR)):max(0, int(b_s * A.SR))]
        jobs.append({"st": st, "p": p, "path": path, "seed": p["i"] * 7 + 1, "f0": f0, "f1": f1, "draw_captions": draw_caps, "vo_slice": vo_slice})
    def complete(j):
        if not os.path.exists(j["path"]):
            return False
        r = subprocess.run(["ffprobe", "-v", "error", "-count_packets", "-show_entries", "stream=nb_read_packets",
                            "-of", "csv=p=0", j["path"]], capture_output=True, text=True)
        try:
            return int(r.stdout.strip().split(",")[0]) >= j["f1"] - j["f0"]
        except Exception:
            return False
    todo = [j for j in jobs if not complete(j)]
    for j in todo:
        if os.path.exists(j["path"]):
            os.remove(j["path"])
    t0 = time.time()
    print("shots: %d total, %d already rendered, %d to render (%.1f s of video), %d workers"
          % (len(jobs), len(jobs) - len(todo), len(todo), sum(j["f1"] - j["f0"] for j in todo) / FPS, a.workers), flush=True)
    stopped = False
    if todo:
        with Pool(a.workers) as pool:
            for k, path in enumerate(pool.imap(render_shot, todo)):
                if k % 10 == 0 or k == len(todo) - 1:
                    print("  shot %d/%d  (%.0fs)" % (k + 1, len(todo), time.time() - t0), flush=True)
                if a.max_seconds and time.time() - t0 > a.max_seconds and k < len(todo) - 1:
                    stopped = True
                    pool.terminate(); break
    if stopped:
        print("PAUSED after %.0fs - run the same command again to continue." % (time.time() - t0)); return
    tmp = tempfile.mkdtemp(prefix="hk_")
    lst = os.path.join(tmp, "list.txt")
    open(lst, "w").write("".join("file '%s'\n" % j["path"] for j in jobs))
    vid = os.path.join(tmp, "video.mp4")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "concat", "-safe", "0", "-i", lst, "-c", "copy", vid], check=True)
    wav = os.path.join(tmp, "audio.wav")
    if a.shots:
        base = sel[0]["start"]; sub = [dict(p, start=p["start"] - base) for p in sel]
        build_audio(st, sub, vo, sum(p["dur"] for p in sel), wav)
    else:
        build_audio(st, plan, vo, total, wav)
    mux_cmd = ["ffmpeg", "-v", "error", "-y", "-i", vid, "-i", wav, "-map", "0:v", "-map", "1:a"]
    if out_aspect == "9:16":
        mux_cmd += ["-vf", "scale=-2:1920:flags=lanczos,crop=1080:1920:(iw-1080)/2:0", "-c:v", "libx264", "-preset", "ultrafast", "-crf", "19", "-pix_fmt", "yuv420p"]
    else:
        mux_cmd += ["-c:v", "copy"]
    mux_cmd += ["-c:a", "aac", "-b:a", "192k", "-metadata", "artist=Shriram Nag", "-metadata", "album=CineCode-AI"]
    if meta_title:
        mux_cmd += ["-metadata", f"title={meta_title}"]
    mux_cmd += ["-shortest", "-movflags", "+faststart", out]
    subprocess.run(mux_cmd, check=True)
    shutil.rmtree(tmp, ignore_errors=True)
    if not a.keep and not a.shots:
        shutil.rmtree(work, ignore_errors=True)
    print("done: %s  (%.0fs)" % (out, time.time() - t0))

if __name__ == "__main__":
    main()
