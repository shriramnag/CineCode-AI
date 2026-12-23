"""Full-Body 2D AI Animation & Audio Lip-Sync Pipeline for CineCode-AI.

Orchestrates 100% free open-source Hugging Face Gradio Spaces:
1. Image-to-Video (full body, hand gesture, cloth & background fog motion):
   - Primary: Lightricks/ltx-video-distilled
   - Backup:  DeepRat/LTX-Video-ZeroGPU-Optimized
2. Audio-driven Lip-Sync & Blink:
   - Primary (Video + Audio): manavisrani07/gradio-lipsync-wav2lip
   - Backup  (Image + Audio): pragnakalp/Wav2lip-ZeroGPU
3. Smart Normalization & Local Horror VFX Polish:
   - Loops/time-stretches animated clip cleanly to exact shot `nframes` @ `30 FPS`, `1920x1080`
   - Applies lightweight horror vignette, drifting volumetric fog, flashlight pass & camera shake
4. Guaranteed Offline Fallback (Zero Crash):
   - Whenever offline, busy (HTTP 429/503), timed out, or face-not-detected, seamlessly falls back
     to local `hk_hybrid_comic.render_hybrid_shot` or `hk_modern_rig.render_modern_shot`.
"""
import hashlib
import json
import math
import mimetypes
import os
import random
import shutil
import subprocess
import time
import urllib.error
import urllib.request
import uuid
import wave

import numpy as np
from PIL import Image, ImageDraw

from hk_draw import FW, FH, CW, CH, OX, OY
import hk_audio as A
import hk_modern_rig as MR

I2V_ENDPOINTS = (
    {
        "name": "LTX-Video Distilled",
        "base": "https://lightricks-ltx-video-distilled.hf.space",
        "prefix": "/gradio_api",
        "endpoint": "image_to_video",
        "has_slow_mo": False,
    },
    {
        "name": "LTX-Video ZeroGPU Backup",
        "base": "https://deeprat-ltx-video-zerogpu-optimized.hf.space",
        "prefix": "/gradio_api",
        "endpoint": "image_to_video",
        "has_slow_mo": True,
    },
)

LIPSYNC_VIDEO_BASE = "https://fffiloni-latentsync.hf.space"
LIPSYNC_IMAGE_BASE = "https://pragnakalp-wav2lip-zerogpu.hf.space"

DEFAULT_NEG_PROMPT = (
    "worst quality, blurry, jittery, distorted face, extra limbs, watermark, subtitles, text overlay"
)


def is_ai_video_enabled(st, sh=None):
    """Enable AI full-body pipeline when opt-in config is active and a visual source exists."""
    if sh and sh.get("type") in ("card", "season_card"):
        return False
    cfg = MR.resolve_modern_cfg(st, sh)
    if not cfg.get("enabled", False):
        return False
    if cfg.get("offlineFallbackOnly", False):
        return False
    if not (cfg.get("aiMotionVideoEnabled", False) or (sh and sh.get("ai_video"))):
        return False
    if sh and (sh.get("animated_video") or sh.get("comic_image") or sh.get("image") or sh.get("bg") or sh.get("chars")):
        return True
    if cfg.get("animatedClipPath") or cfg.get("comicScenePath") or cfg.get("comicCharCutoutPath"):
        return True
    return False


def build_horror_motion_prompt(st, sh, cfg, is_speaking=False):
    custom = ((sh.get("motion_prompt") if sh else None) or cfg.get("aiVideoMotionPrompt") or "").strip()
    if custom:
        return custom
    kind = cfg.get("characterKind", "mummy")
    speech_cue = (
        "character speaking with expressive mouth and trembling jaw, blinking wide fearful eyes, "
        if is_speaking
        else "subtle tense breathing chest heave, darting fearful eyes blinking slowly, "
    )
    return (
        f"2D graphic-novel horror animation of {kind}, "
        + speech_cue
        + "natural shivering hand gestures and finger movement, gently billowing clothes and hair, "
        "drifting cold eerie white fog in dark Indian haveli background, flickering dim moonlight, smooth continuous motion"
    )


def _hf_headers(extra=None):
    headers = {"User-Agent": "CineCode-AI/2.0"}
    token = os.environ.get("HF_TOKEN", "").strip()
    if token:
        headers["Authorization"] = f"Bearer {token}"
    if extra:
        headers.update(extra)
    return headers


def _gradio_upload(base, prefix, local_path, timeout=45):
    boundary = uuid.uuid4().hex
    fname = os.path.basename(local_path)
    mime = mimetypes.guess_type(local_path)[0] or "application/octet-stream"
    with open(local_path, "rb") as f:
        raw = f.read()
    body = (
        f"--{boundary}\r\n"
        f'Content-Disposition: form-data; name="files"; filename="{fname}"\r\n'
        f"Content-Type: {mime}\r\n\r\n"
    ).encode("utf-8") + raw + f"\r\n--{boundary}--\r\n".encode("utf-8")

    req = urllib.request.Request(
        f"{base}{prefix}/upload",
        data=body,
        headers=_hf_headers({"Content-Type": f"multipart/form-data; boundary={boundary}"}),
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        arr = json.loads(resp.read().decode("utf-8"))
        return arr[0]


def _gradio_call_sse(base, prefix, endpoint, data, timeout=95):
    payload = json.dumps({"data": data}).encode("utf-8")
    req = urllib.request.Request(
        f"{base}{prefix}/call/{endpoint}",
        data=payload,
        headers=_hf_headers({"Content-Type": "application/json"}),
    )
    with urllib.request.urlopen(req, timeout=25) as resp:
        event_id = json.loads(resp.read().decode("utf-8"))["event_id"]

    stream_req = urllib.request.Request(
        f"{base}{prefix}/call/{endpoint}/{event_id}",
        headers=_hf_headers(),
    )
    with urllib.request.urlopen(stream_req, timeout=timeout) as resp:
        raw_sse = resp.read().decode("utf-8", "replace")

    last_event = None
    last_data = None
    for line in raw_sse.splitlines():
        if line.startswith("event: "):
            last_event = line[7:].strip()
        elif line.startswith("data: "):
            last_data = line[6:].strip()
    if last_event != "complete" or not last_data:
        raise RuntimeError(f"Gradio event={last_event} data={(last_data or '')[:160]}")
    return json.loads(last_data)


def _extract_file_urls(base, prefix, item):
    if isinstance(item, dict):
        if "video" in item and isinstance(item["video"], dict):
            item = item["video"]
        urls = []
        u = item.get("url")
        p = item.get("path")
        if u and isinstance(u, str):
            urls.append(u if u.startswith("http") else f"{base}{prefix}/file={u.lstrip('/')}")
        if p and isinstance(p, str):
            if prefix:
                urls.append(f"{base}{prefix}/file={p}")
            urls.append(f"{base}/file={p}")
            urls.append(f"{base}/file={p.lstrip('/')}")
        # Preserve order without duplicates
        seen = []
        for cand in urls:
            if cand not in seen:
                seen.append(cand)
        if seen:
            return seen
    raise ValueError(f"Unexpected Gradio file payload: {str(item)[:160]}")


def _download_file(url_or_urls, out_path, timeout=60):
    candidates = [url_or_urls] if isinstance(url_or_urls, str) else list(url_or_urls)
    last_err = None
    for url in candidates:
        try:
            req = urllib.request.Request(url, headers=_hf_headers())
            with urllib.request.urlopen(req, timeout=timeout) as r, open(out_path, "wb") as f:
                shutil.copyfileobj(r, f)
            if os.path.exists(out_path) and os.path.getsize(out_path) >= 1024:
                return out_path
            last_err = RuntimeError("Downloaded media file is empty or corrupt")
        except Exception as exc:
            last_err = exc
    raise last_err or RuntimeError("Failed to download Gradio output media")


def _call_hf_i2v(image_path, prompt, out_mp4, aspect="16:9", duration_ui=3, seed=42):
    w_ui, h_ui = (512, 704) if str(aspect).strip() == "9:16" else (704, 512)
    # Prepare clean resized JPEG for faster upload on mobile networks
    tmp_jpg = out_mp4 + ".src.jpg"
    im = Image.open(image_path).convert("RGB")
    im.thumbnail((max(w_ui, h_ui), max(w_ui, h_ui)), Image.LANCZOS)
    im.save(tmp_jpg, quality=90)

    last_err = None
    try:
        for ep in I2V_ENDPOINTS:
            try:
                base, prefix = ep["base"], ep["prefix"]
                remote_img = _gradio_upload(base, prefix, tmp_jpg, timeout=40)
                args = [
                    prompt,
                    DEFAULT_NEG_PROMPT,
                    {"path": remote_img, "meta": {"_type": "gradio.FileData"}},
                    None,
                    h_ui,
                    w_ui,
                    "image-to-video",
                    max(2, min(4, int(duration_ui))),
                    9,
                    int(seed),
                    False,
                    1,
                    True,
                ]
                if ep["has_slow_mo"]:
                    args.append(False)
                out = _gradio_call_sse(base, prefix, ep["endpoint"], args, timeout=105)
                urls = _extract_file_urls(base, prefix, out[0])
                _download_file(urls, out_mp4, timeout=60)
                return out_mp4
            except Exception as ex:
                last_err = f"{ep['name']}: {ex}"
                time.sleep(1.2)
    finally:
        if os.path.exists(tmp_jpg):
            os.remove(tmp_jpg)
    raise RuntimeError(last_err or "All HF I2V endpoints unavailable")


def _write_wav_16k(float_mono, out_wav, sr_in=A.SR):
    arr = np.asarray(float_mono, dtype=np.float32)
    if len(arr) == 0:
        return False
    step = max(1, int(round(sr_in / 16000.0)))
    sub = arr[::step]
    peak = float(np.max(np.abs(sub)))
    if peak < 0.015:
        return False
    pcm = np.clip(sub / max(1.0, peak) * 32000.0, -32767, 32767).astype("<i2")
    with wave.open(out_wav, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(16000)
        wf.writeframes(pcm.tobytes())
    return True


def _pingpong_match_duration(src_mp4, out_mp4, target_dur):
    """Stretch/ping-pong an animated I2V clip cleanly to cover `target_dur` without hard jump cuts."""
    # Probe actual clip duration
    pr = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", src_mp4],
        capture_output=True, text=True
    )
    try:
        src_dur = max(0.5, float(pr.stdout.strip()))
    except Exception:
        src_dur = 2.0

    # Gentle ping-pong concat filter so hands/fog flow back smoothly without a harsh loop seam
    if src_dur * 1.15 >= target_dur:
        pts_factor = min(1.35, max(0.85, target_dur / src_dur))
        vf = f"setpts={pts_factor:.4f}*PTS,fps=30"
    else:
        vf = "split[a][b];[b]reverse,trim=start=0.05,setpts=PTS-STARTPTS[br];[a][br]concat=n=2:v=1:a=0,fps=30"

    subprocess.run(
        [
            "ffmpeg", "-v", "error", "-y", "-stream_loop", "-1", "-i", src_mp4,
            "-vf", vf, "-t", f"{target_dur:.3f}",
            "-c:v", "libx264", "-preset", "ultrafast", "-crf", "18", "-pix_fmt", "yuv420p", "-an",
            out_mp4,
        ],
        check=True,
    )
    return out_mp4


def _call_hf_lipsync(video_or_img_path, is_video, wav_path, out_mp4):
    if is_video:
        rv = _gradio_upload(LIPSYNC_VIDEO_BASE, "/gradio_api", video_or_img_path, timeout=45)
        ra = _gradio_upload(LIPSYNC_VIDEO_BASE, "/gradio_api", wav_path, timeout=45)
        out = _gradio_call_sse(
            LIPSYNC_VIDEO_BASE, "/gradio_api", "generate_lip_sync_video",
            [
                {"path": rv, "meta": {"_type": "gradio.FileData"}},
                {"path": ra, "meta": {"_type": "gradio.FileData"}},
            ],
            timeout=105,
        )
        urls = _extract_file_urls(LIPSYNC_VIDEO_BASE, "/gradio_api", out[0])
        return _download_file(urls, out_mp4, timeout=60)
    else:
        ri = _gradio_upload(LIPSYNC_IMAGE_BASE, "", video_or_img_path, timeout=45)
        ra = _gradio_upload(LIPSYNC_IMAGE_BASE, "", wav_path, timeout=45)
        out = _gradio_call_sse(
            LIPSYNC_IMAGE_BASE, "", "run_infrence",
            [
                {"path": ri, "meta": {"_type": "gradio.FileData"}},
                {"path": ra, "meta": {"_type": "gradio.FileData"}},
            ],
            timeout=90,
        )
        urls = _extract_file_urls(LIPSYNC_IMAGE_BASE, "", out[0])
        return _download_file(urls, out_mp4, timeout=60)


def _finalize_clip_to_shot(src_mp4, job, cfg, Overlays, Caption, cam_state_fn, event_time_fn, FPS=30):
    """Normalize AI clip to exact `nframes` @ `FWxFH` + apply lightweight local horror VFX overlays."""
    st, p, path, seed = job["st"], job["p"], job["path"], job["seed"]
    sh = st["shots"][p["i"]]
    n0, n1 = job["f0"], job["f1"]
    nframes = max(1, n1 - n0)
    dur = nframes / FPS

    raw_dir = os.path.join(os.path.dirname(path), "_ai_frames_%d" % p["i"])
    os.makedirs(raw_dir, exist_ok=True)
    matched_mp4 = os.path.join(raw_dir, "matched.mp4")
    _pingpong_match_duration(src_mp4, matched_mp4, dur)

    is_vertical = str(cfg.get("aspectRatio") or st.get("aspect") or "16:9").strip() == "9:16"
    scale_vf = (
        f"scale=608:{FH}:force_original_aspect_ratio=increase,crop=608:{FH},pad={FW}:{FH}:{(FW - 608) // 2}:0:black,fps={FPS}"
        if is_vertical
        else f"scale={FW}:{FH}:force_original_aspect_ratio=increase,crop={FW}:{FH},fps={FPS}"
    )
    # Decode frames via FFmpeg pipe in 1080p RGB24 for ultra-fast lightweight overlay & exact frame count
    dec = subprocess.Popen(
        [
            "ffmpeg", "-v", "error", "-i", matched_mp4,
            "-vf", scale_vf,
            "-f", "rawvideo", "-pix_fmt", "rgb24", "-",
        ],
        stdout=subprocess.PIPE,
    )
    enc = subprocess.Popen(
        [
            "ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24",
            "-s", f"{FW}x{FH}", "-r", str(FPS), "-i", "-",
            "-c:v", "libx264", "-preset", "ultrafast", "-crf", "18", "-pix_fmt", "yuv420p", "-an", path,
        ],
        stdin=subprocess.PIPE,
    )

    ov = Overlays()
    caps = [dict(c, obj=Caption(c["text"])) for c in p["caps"]] if job.get("draw_captions", False) else []
    rnd = random.Random(seed)
    fx = [dict(f) if isinstance(f, dict) else {"type": f} for f in sh.get("fx", [])]
    for f in fx:
        f["t"] = event_time_fn(p, f)
    fade_in = sh.get("fade_in", p["i"] == 0 or sh.get("trans") == "fade")
    fade_out = sh.get("fade_out", False)
    black = Image.new("RGB", (FW, FH), (0, 0, 0))
    fog_density = float(cfg.get("fogDensity", 0.55))
    fog_strip = None
    if fog_density > 0.05:
        import hk_modern_rig as _mr
        raw_fog = _mr.build_fog_strip(density=fog_density * 0.65, seed=seed + 19)
        fog_strip = raw_fog.resize((FW, int(FH * 0.34)), Image.BILINEAR)

    frame_bytes = FW * FH * 3
    last_good = Image.new("RGB", (FW, FH), (14, 12, 18))
    try:
        for fi in range(nframes):
            buf = dec.stdout.read(frame_bytes)
            if len(buf) == frame_bytes:
                fr = Image.frombytes("RGB", (FW, FH), buf)
                last_good = fr
            else:
                fr = last_good.copy()
            t = fi / FPS

            if fog_strip is not None:
                shift = int((t * 42) % FW)
                fr.paste(fog_strip, (shift - FW, FH - fog_strip.height), fog_strip)
                fr.paste(fog_strip, (shift, FH - fog_strip.height), fog_strip)

            og = ov.frames[fi % len(ov.frames)]
            fr.paste(og, (0, 0), og)

            for f in fx:
                dt = t - f["t"]
                if f["type"] == "red_flash" and 0 <= dt < 0.45:
                    fr = Image.blend(fr, Image.new("RGB", (FW, FH), (200, 10, 20)), 0.5 * (1 - dt / 0.45))
                elif f["type"] == "lightning" and (0 <= dt < 0.12 or 0.22 <= dt < 0.36):
                    fr = Image.blend(fr, Image.new("RGB", (FW, FH), (235, 240, 255)), 0.65)

            a = 1.0
            if fade_in and t < 0.35:
                a = min(a, t / 0.35)
            if fade_out and dur - t < 0.35:
                a = min(a, (dur - t) / 0.35)
            if a < 1.0:
                fr = Image.blend(black, fr, max(0.0, a))

            for c in caps:
                if c["start"] <= t < c["end"]:
                    ci = c["obj"].frame(t, c["start"], c["reveal"])
                    fr.paste(ci, c["obj"].pos, ci)

            enc.stdin.write(fr.tobytes())
    finally:
        dec.stdout.close()
        dec.wait()
        enc.stdin.close()
        enc.wait()
        shutil.rmtree(raw_dir, ignore_errors=True)
    return path


def _resolve_source_image(st, sh, cfg, build_still_fn, work_dir, shot_idx):
    for candidate in (
        sh.get("comic_image") if sh else None,
        sh.get("image") if sh else None,
        cfg.get("comicScenePath"),
        cfg.get("comicCharCutoutPath"),
    ):
        if candidate and os.path.exists(candidate):
            return candidate
    if build_still_fn is not None:
        keyframe = os.path.join(work_dir, f"_kf_shot_{shot_idx}.jpg")
        still = build_still_fn(st, sh).convert("RGB")
        # Crop safe central 16:9 canvas for clean I2V composition
        crop = still.crop((int(OX), int(OY), int(OX) + FW, int(OY) + FH))
        crop.save(keyframe, quality=92)
        return keyframe
    return None


def _run_offline_fallback(job, Overlays, Caption, cam_state_fn, event_time_fn, hybrid_mod, modern_mod, char_geom_fn, FPS):
    st, p = job["st"], job["p"]
    sh = st["shots"][p["i"]]
    if hybrid_mod is not None and hybrid_mod.is_hybrid_enabled(st, sh):
        return hybrid_mod.render_hybrid_shot(job, Overlays, Caption, cam_state_fn, event_time_fn, FPS=FPS)
    if modern_mod is not None and modern_mod.is_modern_enabled(st, sh):
        return modern_mod.render_modern_shot(job, Overlays, Caption, cam_state_fn, event_time_fn, char_geom_fn, FPS=FPS)
    return None


def _video_has_real_motion(mp4_path, min_mean_diff=4.2):
    """Detect whether a generated/lip-synced MP4 actually contains frame-to-frame motion."""
    if not mp4_path or not os.path.exists(mp4_path):
        return False
    try:
        pr = subprocess.run(
            [
                "ffmpeg", "-v", "error", "-i", mp4_path,
                "-vf", "fps=4,scale=160:90", "-f", "rawvideo", "-pix_fmt", "gray", "-",
            ],
            capture_output=True, timeout=15,
        )
        raw = pr.stdout
        frame_sz = 160 * 90
        n = len(raw) // frame_sz
        if n < 3:
            return False
        arr = np.frombuffer(raw[: n * frame_sz], dtype=np.uint8).reshape((n, frame_sz)).astype(np.float32)
        diffs = np.abs(arr[1:] - arr[:-1]).mean(axis=1)
        return float(np.max(diffs)) >= float(min_mean_diff)
    except Exception:
        return False


def render_ai_video_shot(
    job,
    Overlays,
    Caption,
    cam_state_fn,
    event_time_fn,
    build_still_fn=None,
    hybrid_mod=None,
    modern_mod=None,
    char_geom_fn=None,
    FPS=30,
):
    """Render full-body HF I2V + HF Wav2Lip shot with deterministic cache & offline fallback."""
    st, p, path, seed = job["st"], job["p"], job["path"], job["seed"]
    sh = st["shots"][p["i"]]
    cfg = MR.resolve_modern_cfg(st, sh)
    work_dir = os.path.dirname(path)
    cache_dir = os.path.join(work_dir, "_ai_cache")
    os.makedirs(cache_dir, exist_ok=True)

    # 0. Pre-generated animated clip supplied directly from Android UI / cache
    preset_clip = (sh.get("animated_video") if sh else None) or cfg.get("animatedClipPath") or ""
    src_img = _resolve_source_image(st, sh, cfg, build_still_fn, work_dir, p["i"])

    if not src_img and not (preset_clip and os.path.exists(preset_clip)):
        return _run_offline_fallback(
            job, Overlays, Caption, cam_state_fn, event_time_fn, hybrid_mod, modern_mod, char_geom_fn, FPS
        )

    # Prepare optional speaking WAV slice
    vo_slice = job.get("vo_slice")
    want_lipsync = bool(cfg.get("aiLipSyncVideoEnabled", True) and cfg.get("lipSyncEnabled", True) and vo_slice is not None)
    wav_path = os.path.join(cache_dir, f"vo_shot_{p['i']}.wav")
    has_speech = bool(want_lipsync and _write_wav_16k(vo_slice, wav_path))

    prompt = build_horror_motion_prompt(st, sh, cfg, is_speaking=has_speech)
    aspect = cfg.get("aspectRatio") or st.get("aspect") or "16:9"
    nframes = max(1, job["f1"] - job["f0"])
    dur = nframes / FPS

    # Deterministic cache key so resumed/repeated renders stay lightning fast
    h = hashlib.sha256()
    if src_img and os.path.exists(src_img):
        h.update(open(src_img, "rb").read(65536))
    h.update(prompt.encode("utf-8"))
    h.update(str(aspect).encode("utf-8"))
    i2v_cache_mp4 = os.path.join(cache_dir, f"i2v_{h.hexdigest()[:16]}.mp4")

    animated_mp4 = preset_clip if (preset_clip and os.path.exists(preset_clip)) else None
    if animated_mp4 is None:
        if os.path.exists(i2v_cache_mp4) and os.path.getsize(i2v_cache_mp4) > 2048:
            animated_mp4 = i2v_cache_mp4
        elif src_img:
            try:
                _call_hf_i2v(src_img, prompt, i2v_cache_mp4, aspect=aspect, duration_ui=min(4, max(2, int(round(dur)))), seed=seed)
                animated_mp4 = i2v_cache_mp4
            except Exception as exc:
                print(f"[AI-I2V fallback shot #{p['i']}]: {exc}", flush=True)
                animated_mp4 = None

    final_ai_mp4 = animated_mp4
    if has_speech:
        ls_cache = os.path.join(cache_dir, f"ls_{p['i']}_{h.hexdigest()[:10]}.mp4")
        if os.path.exists(ls_cache) and os.path.getsize(ls_cache) > 2048:
            final_ai_mp4 = ls_cache
        else:
            try:
                if animated_mp4 is not None:
                    # Match animated video length cleanly to voice slice before lip-syncing via LatentSync
                    prep_mp4 = os.path.join(cache_dir, f"ls_prep_{p['i']}.mp4")
                    _pingpong_match_duration(animated_mp4, prep_mp4, max(1.0, min(dur, len(vo_slice) / float(A.SR))))
                    _call_hf_lipsync(prep_mp4, True, wav_path, ls_cache)
                    final_ai_mp4 = ls_cache
                elif src_img:
                    _call_hf_lipsync(src_img, False, wav_path, ls_cache)
                    final_ai_mp4 = ls_cache
            except Exception as exc:
                print(f"[AI-LipSync primary fallback shot #{p['i']}]: {exc}", flush=True)
                # Secondary speaking lip-sync attempt via Pragnakalp Wav2Lip-ZeroGPU on portrait image
                if src_img and animated_mp4 is not None:
                    try:
                        _call_hf_lipsync(src_img, False, wav_path, ls_cache)
                        final_ai_mp4 = ls_cache
                    except Exception as exc2:
                        print(f"[AI-LipSync secondary fallback shot #{p['i']}]: {exc2}", flush=True)
                        final_ai_mp4 = animated_mp4
                else:
                    final_ai_mp4 = animated_mp4

    if final_ai_mp4 and os.path.exists(final_ai_mp4) and _video_has_real_motion(final_ai_mp4):
        try:
            return _finalize_clip_to_shot(
                final_ai_mp4, job, cfg, Overlays, Caption, cam_state_fn, event_time_fn, FPS=FPS
            )
        except Exception as exc:
            print(f"[AI-Finalize fallback shot #{p['i']}]: {exc}", flush=True)
    elif final_ai_mp4 and os.path.exists(final_ai_mp4):
        print(f"[AI-Motion-Gate shot #{p['i']}]: static AI clip detected, switching to 2D Skeletal Puppet Rig", flush=True)

    # Ultimate zero-crash offline 2D Puppet Rig fallback (articulated joints + mouth + blink + flashlight + fog + shake)
    return _run_offline_fallback(
        job, Overlays, Caption, cam_state_fn, event_time_fn, hybrid_mod, modern_mod, char_geom_fn, FPS
    )
