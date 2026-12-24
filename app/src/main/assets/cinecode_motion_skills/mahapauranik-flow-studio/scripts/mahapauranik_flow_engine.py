"""@MahaPauranik 3D Google Flow Studio Engine (zero external dependencies).

Pure Python stdlib + FFmpeg/FFprobe (4GB RAM / 64GB Android & Termux safe).
Features:
  1. Duration presets (short_60s / 5m / 10m / 15m / 20m / 30m) + exact Omni 1.1 Flash
     360p credit calculator & hard max_credits safety guard.
  2. Always enforces Omni 1.1 Flash @ 360p, clean watermark-free/no-subtitle frames,
     fixed UE5 mythological CGI style & color hex palette, and Hero-only Avatar lock.
  3. Hybrid Narration + Dialogue Lip-Sync Router:
       - narration beats             -> visual-only Flow clip + Shriram KikiVoice.ai VO
       - dialogue_flow_native beats  -> spoken Hindi dialogue in Flow quotes (native lip-sync, zero BGM/SFX)
       - dialogue_kikivoice_lipsync  -> remote HF Wav2Lip/LatentSync lip-sync hook + safe fallback
  4. Camera angle rotation guaranteeing zero consecutive duplicate angles.
  5. Auto-retry helper (exponential backoff on 429/traffic + automatic PG-13 prompt soften on policy block).
  6. Atomic checkpoint.json save/resume so long 10-30 min renders never waste credits.
  7. Pure Devanagari Hindi script sanitizer checking for English words, digits, and bad symbols.
  8. Deity mantra & 5-mood BGM mapper + YouTube @MahaPauranik SEO pack generator.
  9. Minimal-cut FFmpeg assembler: full 10s beats, gentle xfade cross-dissolve, free local
     360p -> 1080p upscale/sharpen/golden mythic grade, ZERO burned subtitles, BGM audio ducking.
"""
from __future__ import annotations

import argparse
import dataclasses
import json
import os
import re
import shutil
import subprocess
import time
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional, Sequence, Tuple

# ---------------------------------------------------------------------------
# Constants: Google Flow Omni 1.1 Flash 360p credit math (verified schema)
# ---------------------------------------------------------------------------
DEFAULT_MODEL = "Omni 1.1 Flash"
DEFAULT_RESOLUTION = "360p"
CREDIT_COSTS_360P: Dict[int, int] = {4: 4, 6: 5, 8: 6, 10: 7}
CREDIT_COSTS_720P: Dict[int, int] = {4: 7, 6: 10, 8: 12, 10: 15}

DURATION_PRESETS: Dict[str, Dict[str, Any]] = {
    "short_60s": {"seconds": 60, "aspect_ratio": "9:16", "target_size": (1080, 1920), "label_hi": "शॉर्ट वीडियो (1 मिनट, 9:16)"},
    "5m": {"seconds": 300, "aspect_ratio": "16:9", "target_size": (1920, 1080), "label_hi": "लंबा वीडियो (5 मिनट, 16:9)"},
    "10m": {"seconds": 600, "aspect_ratio": "16:9", "target_size": (1920, 1080), "label_hi": "लंबा वीडियो (10 मिनट, 16:9)"},
    "15m": {"seconds": 900, "aspect_ratio": "16:9", "target_size": (1920, 1080), "label_hi": "लंबा वीडियो (15 मिनट, 16:9)"},
    "20m": {"seconds": 1200, "aspect_ratio": "16:9", "target_size": (1920, 1080), "label_hi": "लंबा वीडियो (20 मिनट, 16:9)"},
    "30m": {"seconds": 1800, "aspect_ratio": "16:9", "target_size": (1920, 1080), "label_hi": "महाकाव्य वीडियो (30 मिनट, 16:9)"},
}

HERO_AVATAR_LOCK = (
    "6'7\" tall commanding height, fit athletic muscular build with broad shoulders and flat toned stomach (no belly), "
    "completely clean-shaven smooth face (zero beard, zero moustache, zero stubble), thick neat jet-black hair "
    "(zero white or grey hair), subtle polished camera-ready facial makeup"
)

MASTER_STYLE_LOCK = (
    "Hyper-realistic 3D mythological CGI cinema in Unreal Engine 5 quality, 24fps, 35mm anamorphic lens, "
    "shallow depth of field, chiaroscuro-to-golden-hour lighting, volumetric mist, floating ember and dust particles, "
    "subsurface-scattered skin, ornate antique-gold filigree textures, palette #26292C #C59B43 #E6B85C #FF6B1A #E6DDD0 #2C333B #1C2621"
)

CLEAN_FRAME_GUARD = (
    "clean visual frame, zero visible corner watermarks, zero subtitles, zero captions, zero random text, "
    "zero UI overlays, zero promo end-cards, PG-13 policy-safe mythic framing"
)

CAMERA_ANGLES_8: Tuple[str, ...] = (
    "Wide establishing shot, slow pedestal rise revealing sacred grand architecture",
    "Low-angle forward tracking shot moving steadily alongside the subject",
    "Eye-level medium heroic shot, gentle slow push-in, steady speed",
    "Over-the-shoulder depth shot looking across foreground toward the focal action",
    "Tight dramatic close-up holding intense facial emotion and drifting embers",
    "High aerial crane drop descending smoothly through volumetric mist",
    "Lateral side-profile silhouette truck gliding behind ancient stone pillars",
    "Controlled dramatic dolly push-in building quiet mythic tension",
)

DEITY_MANTRAS: Dict[str, Dict[str, str]] = {
    "shiva": {"label_hi": "महादेव / भगवान शिव", "mantra": "ॐ नमः शिवाय", "alt_mantra": "जटाटवी गलज्जल प्रवाह पावितस्थले"},
    "ganesha": {"label_hi": "भगवान श्री गणेश", "mantra": "वक्रतुण्ड महाकाय सूर्यकोटि समप्रभ", "alt_mantra": "ॐ गं गणपतये नमः"},
    "vishnu": {"label_hi": "भगवान विष्णु / नृसिंह", "mantra": "ॐ नमो भगवते वासुदेवाय", "alt_mantra": "उग्रं वीरं महाविष्णुं ज्वलन्तं सर्वतोमुखम्"},
    "devi": {"label_hi": "माँ दुर्गा / आदिशक्ति", "mantra": "या देवी सर्वभूतेषु शक्तिरूपेण संस्थिता", "alt_mantra": "अयि गिरिनन्दिनि नन्दितमेदिनि"},
    "hanuman": {"label_hi": "श्री हनुमान", "mantra": "ॐ हं हनुमते नमः", "alt_mantra": "मनोजवं मारुततुल्यवेगं"},
    "krishna": {"label_hi": "भगवान श्री कृष्ण", "mantra": "ॐ नमो भगवते वासुदेवाय नमः", "alt_mantra": "यदा यदा हि धर्मस्य ग्लानिर्भवति भारत"},
}

FIVE_MUSIC_MOODS: Tuple[Dict[str, str], ...] = (
    {"stage": "prologue_hook", "label_hi": "रहस्यमयी शुरुआत और हुक", "prompt": "Deep sub-bass drone, slow massive Indian war drums (nagada), tense orchestral strings, sudden silence drop, resonant mythic male chant, no modern pop beat"},
    {"stage": "penance_tension", "label_hi": "तपस्या और रहस्य", "prompt": "Mysterious tanpura drone, desert wind ambience, crackling sacred fire embers, haunting slow bansuri flute and sarangi, rising subtle orchestral tension"},
    {"stage": "divine_manifestation", "label_hi": "दिव्य आगमन और आशीर्वाद", "prompt": "Resonant conch shell (shankhnad), warm temple bells, ethereal celestial choir humming, majestic sitar and soaring violin swell"},
    {"stage": "epic_battle_climax", "label_hi": "महायुद्ध और चरम संघर्ष", "prompt": "High-intensity taiko and Indian dhol war drums, booming brass war horns, rapid orchestral strings, rhythmic Sanskrit male choir chant"},
    {"stage": "resolution_ending", "label_hi": "विजय और आध्यात्मिक अंत", "prompt": "Peaceful victorious orchestral strings, serene bansuri flute melody, soft distant temple bells, calm devotional mantra resonance"},
)

DIGIT_WORDS_HI = {
    "0": "शून्य", "1": "एक", "2": "दो", "3": "तीन", "4": "चार", "5": "पाँच",
    "6": "छह", "7": "सात", "8": "आठ", "9": "नौ", "10": "दस",
}

PG13_SOFTEN_MAP: Tuple[Tuple[str, str], ...] = (
    (r"\bbehead\w*\b", "strike with radiant golden energy burst"),
    (r"\bdecapitat\w*\b", "defeat in a blinding flash of divine light"),
    (r"\bblood\w*\b", "glowing crimson aura and flying embers"),
    (r"\bgore\b|\bgory\b", "dramatic dust and shockwave"),
    (r"\bslaughter\w*\b", "overwhelm in epic energy clash"),
    (r"\bcorpse\w*\b|\bdead bod\w*\b", "fallen ornate armor in mist"),
    (r"\bkill\w*\b|\bmurder\w*\b", "vanquish with sacred light"),
    (r"\bstab\w*\b|\bslice\w*\b", "clash sparks across the air"),
    (r"\bweapon\w*\b", "radiant divine energy staff"),
)

VOICE_PROFILES: Dict[str, Dict[str, Any]] = {
    "narrator": {"label_hi": "सूत्रधार (Shriram मूल आवाज़)", "profile": "Shriram original voice (KikiVoice.ai)", "pitch_semitones": 0.0, "rate": 0.96, "reverb": "subtle_hall"},
    "hero": {"label_hi": "नायक / हीरो", "profile": "Hero clear resonant Hindi male", "pitch_semitones": 0.5, "rate": 1.00, "reverb": "clean"},
    "villain": {"label_hi": "असुर / खलनायक", "profile": "Deep commanding mythic antagonist", "pitch_semitones": -2.5, "rate": 0.92, "reverb": "cavern_low"},
    "deity": {"label_hi": "देव / महाशक्ति", "profile": "Calm serene divine resonant voice", "pitch_semitones": -1.0, "rate": 0.90, "reverb": "celestial_hall"},
    "sage": {"label_hi": "ऋषि / गुरु", "profile": "Warm wise elder Hindi voice", "pitch_semitones": -0.5, "rate": 0.91, "reverb": "soft_temple"},
    "female_divine": {"label_hi": "देवी / नारी पात्र", "profile": "Graceful emotional devotional female voice", "pitch_semitones": 1.5, "rate": 0.95, "reverb": "soft_temple"},
}

CHAPTER_STAGES_HI: Tuple[str, ...] = (
    "रहस्यमयी शुरुआत और हुक",
    "उत्पत्ति और अहंकार की आग",
    "कठोर तपस्या और वरदान",
    "अत्याचार और तीनों लोकों में संकट",
    "दिव्य आगमन और समाधान",
    "महायुद्ध और बुद्धि से विजय",
    "आध्यात्मिक संदेश और जयकारा",
)


# ---------------------------------------------------------------------------
# Credit calculator & Duration Preset Lookup
# ---------------------------------------------------------------------------
def estimate_flow_credits(
    preset_id: str,
    clip_duration: int = 10,
    resolution: str = DEFAULT_RESOLUTION,
    preview_clips: Optional[int] = None,
    hook_720p: bool = False,
) -> Dict[str, Any]:
    if preset_id not in DURATION_PRESETS:
        raise ValueError(f"Unknown duration preset '{preset_id}' (choices: {tuple(DURATION_PRESETS.keys())})")
    if clip_duration not in CREDIT_COSTS_360P:
        raise ValueError(f"Unsupported Flow clip duration '{clip_duration}' (choices: {tuple(CREDIT_COSTS_360P.keys())})")
    if resolution not in ("360p", "720p"):
        raise ValueError("Resolution must be '360p' or '720p'")

    spec = DURATION_PRESETS[preset_id]
    total_sec = int(spec["seconds"])
    clip_count = max(1, (total_sec + clip_duration - 1) // clip_duration)
    if preview_clips is not None:
        clip_count = max(1, min(clip_count, int(preview_clips)))
    cost_per_clip = CREDIT_COSTS_360P[clip_duration] if resolution == "360p" else CREDIT_COSTS_720P[clip_duration]
    hook_cost = CREDIT_COSTS_720P[clip_duration] if (hook_720p and resolution == "360p") else cost_per_clip
    total_credits = hook_cost + max(0, clip_count - 1) * cost_per_clip
    return {
        "preset_id": preset_id,
        "label_hi": spec["label_hi"],
        "aspect_ratio": spec["aspect_ratio"],
        "target_size": list(spec["target_size"]),
        "model": DEFAULT_MODEL,
        "resolution": resolution,
        "hook_720p": bool(hook_720p),
        "clip_duration_sec": clip_duration,
        "clip_count": clip_count,
        "cost_per_clip": cost_per_clip,
        "hook_clip_cost": hook_cost,
        "estimated_credits": total_credits,
    }


def enforce_credit_cap(estimated_credits: int, max_credits: int) -> None:
    if max_credits < 0:
        raise ValueError("max_credits cannot be negative")
    if estimated_credits > max_credits:
        raise ValueError(
            f"Credit cap exceeded: need {estimated_credits} credits > max_credits={max_credits}. "
            "Use 360p, shorter duration preset, or --preview-clips 3 first."
        )


# ---------------------------------------------------------------------------
# Pure Devanagari Voiceover Validator
# ---------------------------------------------------------------------------
def validate_devanagari_voiceover(text: str) -> Dict[str, Any]:
    """Ensure KikiVoice.ai / Hindi VO scripts contain zero English words, raw digits, or junk markup."""
    english_words = re.findall(r"[A-Za-z]+", text)
    digits = re.findall(r"\d+", text)
    bad_symbols = re.findall(r"[\*\[\]\(\)#_`~]", text)

    cleaned = text
    for raw_num in sorted(set(digits), key=len, reverse=True):
        if raw_num in DIGIT_WORDS_HI:
            cleaned = re.sub(rf"\b{re.escape(raw_num)}\b", DIGIT_WORDS_HI[raw_num], cleaned)
    cleaned = re.sub(r"[\*\[\]\(\)#_`~]", " ", cleaned)
    cleaned = re.sub(r"\s+", " ", cleaned).strip()

    return {
        "is_clean": not (english_words or digits or bad_symbols),
        "english_words": english_words,
        "raw_digits": digits,
        "bad_symbols": sorted(set(bad_symbols)),
        "suggested_clean_text": cleaned,
    }


# ---------------------------------------------------------------------------
# Hybrid Narration + Dialogue Lip-Sync Router & Camera Angle Rotation
# ---------------------------------------------------------------------------
def classify_beat_audio_mode(
    line: str,
    lipsync_preference: str = "flow_native",
) -> Tuple[str, Optional[str], str]:
    """Split a script line into (audio_mode, speaker_name, spoken_text).

    Lines formatted as `पात्र: संवाद` or `पात्र : संवाद` are treated as character dialogues;
    everything else is treated as off-screen narration (Shriram's KikiVoice.ai voice).
    """
    stripped = line.strip()
    m = re.match(r"^([^\s:：]{1,28})\s*[:：]\s*(.+)$", stripped)
    if m and m.group(1) not in ("सूत्रधार", "नेरेशन", "वर्णन", "कथाकार"):
        speaker = m.group(1).strip()
        spoken = m.group(2).strip().strip('"“”')
        if lipsync_preference == "kikivoice_lipsync":
            return "dialogue_kikivoice_lipsync", speaker, spoken
        return "dialogue_flow_native", speaker, spoken
    if m:
        return "narration", "सूत्रधार", m.group(2).strip().strip('"“”')
    return "narration", "सूत्रधार", stripped


def pick_rotated_camera_angle(idx: int, prev_idx: int = -1) -> Tuple[int, str]:
    pick = idx % len(CAMERA_ANGLES_8)
    if pick == prev_idx:
        pick = (pick + 1) % len(CAMERA_ANGLES_8)
    return pick, CAMERA_ANGLES_8[pick]


def is_hero_speaker(speaker: str, hero_names: Sequence[str]) -> bool:
    sp = speaker.strip().lower()
    if not sp or sp == "सूत्रधार":
        return False
    return any(hn.strip().lower() in sp for hn in hero_names if hn.strip())


def map_deity_mantra(text: str) -> Dict[str, str]:
    low = text.lower()
    checks = (
        ("shiva", ("शिव", "महादेव", "शंकर", "भोलेनाथ", "कैलाश", "रुद्र", "shiva", "mahadev")),
        ("ganesha", ("गणेश", "गणपति", "गजानन", "एकदंत", "वक्रतुंड", "ganesh", "ganesha")),
        ("vishnu", ("विष्णु", "नृसिंह", "नारायण", "वैकुंठ", "vishnu", "narasimha")),
        ("devi", ("देवी", "दुर्गा", "काली", "शक्ति", "अम्बे", "devi", "durga")),
        ("hanuman", ("हनुमान", "बजरंग", "पवनपुत्र", "hanuman")),
        ("krishna", ("कृष्ण", "कान्हा", "गोविंद", "गीता", "krishna")),
    )
    for key, keys in checks:
        if any(k in low for k in keys):
            return {"deity_key": key, **DEITY_MANTRAS[key]}
    return {"deity_key": "vishnu", **DEITY_MANTRAS["vishnu"]}


def assign_voice_profile(speaker: str, hero_names: Sequence[str]) -> Dict[str, Any]:
    sp = speaker.strip().lower()
    if not sp or sp in ("सूत्रधार", "नेरेशन", "वर्णन", "कथाकार"):
        return {"role": "narrator", **VOICE_PROFILES["narrator"]}
    if is_hero_speaker(speaker, hero_names):
        return {"role": "hero", **VOICE_PROFILES["hero"]}
    if any(k in sp for k in ("असुर", "भस्मासुर", "रावण", "महिषासुर", "हिरण्य", "दानव", "राक्षस", "कंस")):
        return {"role": "villain", **VOICE_PROFILES["villain"]}
    if any(k in sp for k in ("देवी", "दुर्गा", "काली", "पार्वती", "लक्ष्मी", "सीता", "माँ")):
        return {"role": "female_divine", **VOICE_PROFILES["female_divine"]}
    if any(k in sp for k in ("ऋषि", "नारद", "मुनि", "गुरु", "वसिष्ठ", "विश्वामित्र", "ब्राह्मण")):
        return {"role": "sage", **VOICE_PROFILES["sage"]}
    if any(k in sp for k in ("महादेव", "शिव", "विष्णु", "ब्रह्मा", "नारायण", "कृष्ण", "इंद्र", "गणेश", "हनुमान")):
        return {"role": "deity", **VOICE_PROFILES["deity"]}
    return {"role": "hero", **VOICE_PROFILES["hero"]}


def _fmt_mmss(seconds: float) -> str:
    sec = max(0, int(round(seconds)))
    h, rem = divmod(sec, 3600)
    m, s = divmod(rem, 60)
    return f"{h:02d}:{m:02d}:{s:02d}" if h > 0 else f"{m:02d}:{s:02d}"


def generate_youtube_chapters(total_seconds: int) -> List[Dict[str, str]]:
    """Build clean YouTube chapter timestamps across the 7 classical story stages."""
    dur = max(30, int(total_seconds))
    n = 4 if dur <= 90 else len(CHAPTER_STAGES_HI)
    chapters: List[Dict[str, str]] = []
    for i in range(n):
        ts = int(round(dur * i / float(n)))
        title = CHAPTER_STAGES_HI[i if n == len(CHAPTER_STAGES_HI) else min(len(CHAPTER_STAGES_HI) - 1, i * 2)]
        chapters.append({"timestamp": _fmt_mmss(ts), "title_hi": title})
    return chapters


def compute_safe_atempo(audio_dur: float, target_dur: float, min_rate: float = 0.90, max_rate: float = 1.10) -> float:
    """Return natural non-robotic FFmpeg atempo multiplier clamped to [0.90, 1.10]."""
    if audio_dur <= 0.05 or target_dur <= 0.05:
        return 1.0
    return round(max(min_rate, min(max_rate, audio_dur / target_dur)), 4)


def generate_youtube_seo_pack(topic: str, preset_id: str, deity_info: Dict[str, str]) -> Dict[str, Any]:
    is_short = preset_id == "short_60s"
    tag = "#Shorts" if is_short else "#MahaPauranik"
    chapters = generate_youtube_chapters(int(DURATION_PRESETS.get(preset_id, {"seconds": 60})["seconds"]))
    chap_block = "" if is_short else "\n\nअध्याय (Chapters):\n" + "\n".join(f"{c['timestamp']} {c['title_hi']}" for c in chapters)
    return {
        "channel": "@MahaPauranik",
        "title_hi": f"{topic} | अनसुनी पौराणिक कथा | {deity_info['label_hi']} {tag}",
        "description_hi": (
            f"{topic} की यह भव्य और अनसुनी पौराणिक कथा सुनें {deity_info['label_hi']} की दिव्य कृपा के साथ।\n"
            f"मंत्र: {deity_info['mantra']}"
            f"{chap_block}\n\n"
            f"चैनल: @MahaPauranik"
        ),
        "chapters": chapters,
        "hashtags": ["#MahaPauranik", "#SanatanDharma", "#PauranikKatha", "#HindiStory", tag],
        "thumbnail_prompt": (
            f"{MASTER_STYLE_LOCK}. High-contrast dramatic vertical/wide mythological thumbnail depicting {topic}, "
            f"intense rim lighting, glowing embers, zero text, zero watermark."
        ),
    }


def sanitize_prompt_pg13(prompt: str) -> str:
    """Soften graphic/violent phrases into PG-13 mythic cinema language after policy blocks."""
    out = prompt
    for pat, repl in PG13_SOFTEN_MAP:
        out = re.sub(pat, repl, out, flags=re.IGNORECASE)
    if "PG-13" not in out:
        out = f"{out}, PG-13 policy-safe mythic framing"
    return out


# ---------------------------------------------------------------------------
# Auto-Retry Engine (Traffic/429 backoff + Policy PG-13 auto-soften)
# ---------------------------------------------------------------------------
def retry_beat_generation(
    prompt: str,
    generate_fn: Callable[[str], Dict[str, Any]],
    max_retries: int = 3,
    base_backoff_sec: float = 0.0,
    sleep_fn: Callable[[float], None] = time.sleep,
) -> Dict[str, Any]:
    """Retry failed Google Flow calls automatically on traffic/429 or policy blocks."""
    cur_prompt = prompt
    attempts: List[Dict[str, str]] = []
    for attempt in range(max_retries + 1):
        try:
            res = generate_fn(cur_prompt)
            return {"ok": True, "attempts": attempt + 1, "final_prompt": cur_prompt, "result": res, "history": attempts}
        except Exception as exc:
            msg = str(exc)
            low = msg.lower()
            is_policy = any(k in low for k in ("policy", "safety", "blocked", "violat", "moderation", "unsafe"))
            is_transient = any(k in low for k in ("429", "traffic", "busy", "timeout", "rate limit", "network", "503", "500"))
            attempts.append({"attempt": str(attempt + 1), "error": msg, "kind": "policy" if is_policy else ("transient" if is_transient else "other")})
            if attempt >= max_retries:
                break
            if is_policy:
                cur_prompt = sanitize_prompt_pg13(cur_prompt)
            elif is_transient:
                wait = base_backoff_sec * (2 ** attempt)
                if wait > 0:
                    sleep_fn(wait)
            else:
                wait = base_backoff_sec
                if wait > 0:
                    sleep_fn(wait)
    return {"ok": False, "attempts": len(attempts), "final_prompt": cur_prompt, "error": attempts[-1]["error"], "history": attempts}


# ---------------------------------------------------------------------------
# Atomic Checkpoint Store (Zero Wasted Credits on Resume)
# ---------------------------------------------------------------------------
class CheckpointStore:
    def __init__(self, path: Path):
        self.path = Path(path)

    def load(self) -> Dict[str, Any]:
        if not self.path.exists():
            return {"completed": {}, "updated_at": 0}
        return json.loads(self.path.read_text(encoding="utf-8"))

    def mark_completed(self, beat_index: int, filename: str, credits_spent: int = 7, mode: str = "narration") -> None:
        state = self.load()
        state.setdefault("completed", {})[f"{beat_index:03d}"] = {
            "filename": filename,
            "credits_spent": credits_spent,
            "mode": mode,
        }
        state["updated_at"] = int(time.time())
        self.path.parent.mkdir(parents=True, exist_ok=True)
        tmp = self.path.with_suffix(self.path.suffix + ".tmp")
        tmp.write_text(json.dumps(state, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        os.replace(tmp, self.path)

    def pending_beats(self, beats: Sequence[Dict[str, Any]]) -> List[Dict[str, Any]]:
        done = set(self.load().get("completed", {}).keys())
        return [b for b in beats if f"{int(b['beat_index']):03d}" not in done]


# ---------------------------------------------------------------------------
# Full Production Plan Builder (dry-run safe, ready for Google Flow MCP)
# ---------------------------------------------------------------------------
def build_production_plan(
    topic: str,
    script_lines: Sequence[str],
    preset_id: str = "5m",
    hero_names: Sequence[str] = ("अर्जुन", "भीम", "हीरो", "राम", "कृष्ण", "गणेश", "वीर"),
    lipsync_preference: str = "flow_native",
    clip_duration: int = 10,
    resolution: str = DEFAULT_RESOLUTION,
    hook_720p: bool = False,
    max_credits: Optional[int] = None,
    preview_clips: Optional[int] = None,
    character_bible: Optional[Dict[str, str]] = None,
    environment_bible: Optional[Dict[str, str]] = None,
) -> Dict[str, Any]:
    credit_info = estimate_flow_credits(
        preset_id, clip_duration=clip_duration, resolution=resolution,
        preview_clips=preview_clips, hook_720p=hook_720p,
    )
    if max_credits is not None:
        enforce_credit_cap(credit_info["estimated_credits"], max_credits)

    clean_lines = [ln.strip() for ln in script_lines if ln.strip()]
    if not clean_lines:
        clean_lines = [topic]

    deity_info = map_deity_mantra(topic + " " + " ".join(clean_lines))
    script_check = validate_devanagari_voiceover(" ".join(clean_lines))
    clip_count = credit_info["clip_count"]
    aspect = credit_info["aspect_ratio"]

    char_bible = character_bible or {
        "Hero": HERO_AVATAR_LOCK,
        "Antagonist_And_Others": "Distinct mythological facial features, separate silhouettes and attire, NEVER reuse Hero avatar.",
    }
    env_bible = environment_bible or {
        "Primary": f"Grand ancient Indian mythological setting for '{topic}', carved sandstone pillars, drifting incense/ember haze, palette #26292C #C59B43 #E6B85C #FF6B1A #E6DDD0 #2C333B #1C2621.",
    }

    beats: List[Dict[str, Any]] = []
    prev_cam_idx = -1
    for i in range(clip_count):
        beat_idx = i + 1
        line = clean_lines[i % len(clean_lines)]
        audio_mode, speaker, spoken = classify_beat_audio_mode(line, lipsync_preference=lipsync_preference)
        cam_idx, cam_move = pick_rotated_camera_angle(i, prev_cam_idx)
        prev_cam_idx = cam_idx
        hero_beat = is_hero_speaker(speaker or "", hero_names) or (i == 0 and audio_mode == "narration")
        mood = FIVE_MUSIC_MOODS[min(len(FIVE_MUSIC_MOODS) - 1, int(i * len(FIVE_MUSIC_MOODS) / max(1, clip_count)))]
        out_name = f"{beat_idx:03d}_scene.mp4"

        t1 = round(clip_duration * 0.35, 1)
        t2 = round(clip_duration * 0.70, 1)
        hero_clause = f"Hero appearance lock: {HERO_AVATAR_LOCK}. " if hero_beat else "NO Hero Avatar attached (distinct non-Hero face/silhouette). "
        if audio_mode == "dialogue_flow_native":
            audio_clause = f'Spoken Indian Hindi dialogue by {speaker}: "{spoken}". Zero background music, zero sound effects.'
        elif audio_mode == "dialogue_kikivoice_lipsync":
            audio_clause = f'Clear front-to-3/4 talking face for {speaker} matching external KikiVoice.ai lip-sync pass. Zero background music, zero sound effects.'
        else:
            audio_clause = "Visual-only cinematic beat for external Shriram KikiVoice.ai narration overlay. Zero spoken dialogue, zero background music, zero sound effects."

        prompt = (
            f"{MASTER_STYLE_LOCK}. {aspect} aspect ratio, {clip_duration}s duration. "
            f"0.0s-{t1}s: {cam_move}. {t1}s-{t2}s: Story action matching '{spoken}'. "
            f"{t2}s-{clip_duration}.0s: Steady hold ready for smooth cross-dissolve match-cut. "
            f"{hero_clause}Environment: {env_bible.get('Primary', '')} "
            f"{audio_clause} {CLEAN_FRAME_GUARD}."
        )

        beats.append({
            "beat_index": beat_idx,
            "filename": out_name,
            "speaker": speaker,
            "voice_profile": assign_voice_profile(speaker or "", hero_names),
            "spoken_text_hi": spoken,
            "audio_mode": audio_mode,
            "lipsync_engine": (
                "google_flow_native" if audio_mode == "dialogue_flow_native"
                else ("hf_wav2lip_or_latentsync" if audio_mode == "dialogue_kikivoice_lipsync" else "none_offscreen_vo")
            ),
            "lipsync_fallback": "wide_or_back_angle_cut" if audio_mode == "dialogue_kikivoice_lipsync" else "none",
            "attach_hero_avatar": bool(hero_beat),
            "camera_angle": cam_move,
            "mood_stage": mood["stage"],
            "mood_label_hi": mood["label_hi"],
            "flow_request": {
                "model": DEFAULT_MODEL,
                "resolution": "720p" if (hook_720p and beat_idx == 1 and resolution == "360p") else resolution,
                "aspect_ratio": aspect,
                "duration": clip_duration,
                "count": 1,
                "dry_run": True,
                "max_credits": credit_info["hook_clip_cost"] if beat_idx == 1 else credit_info["cost_per_clip"],
                "chain_previous_last_frame": beat_idx > 1,
                "prompt": prompt,
            },
        })

    return {
        "plugin": "mahapauranik-flow-studio",
        "version": "1.0.0",
        "topic": topic,
        "credit_estimate": credit_info,
        "deity_mapping": deity_info,
        "music_moods": list(FIVE_MUSIC_MOODS),
        "consistency_bibles": {"characters": char_bible, "environments": env_bible},
        "voice_profile": {"narrator": "Shriram original voice (KikiVoice.ai)", "lipsync_preference": lipsync_preference},
        "devanagari_check": script_check,
        "sequential_mode": True,
        "max_retries": 3,
        "beats": beats,
        "seo_pack": generate_youtube_seo_pack(topic, preset_id, deity_info),
    }


# ---------------------------------------------------------------------------
# Minimal-Cut Professional FFmpeg Assembler (Free Local Upscale + Ducking)
# ---------------------------------------------------------------------------
def _probe_duration(media_path: Path) -> float:
    ffprobe = shutil.which("ffprobe")
    if not ffprobe:
        raise RuntimeError("ffprobe is not available on PATH")
    res = subprocess.run(
        [ffprobe, "-v", "error", "-show_entries", "format=duration", "-of", "default=noprint_wrappers=1:nokey=1", str(media_path)],
        check=True, capture_output=True, text=True,
    )
    return max(0.05, float(res.stdout.strip()))


def assemble_minimal_cut_video(
    clip_paths: Sequence[Path],
    out_path: Path,
    target_size: Tuple[int, int] = (1080, 1920),
    fps: int = 24,
    fade_sec: float = 0.45,
    narration_audio: Optional[Path] = None,
    bgm_audio: Optional[Path] = None,
    bgm_volume: float = 0.16,
    mythic_grade: bool = True,
    ducking: bool = True,
    normalize_lufs: bool = True,
    fit_vo_tempo: bool = False,
) -> Dict[str, Any]:
    """Join downloaded 360p Flow clips with minimal smooth xfade cuts, free upscale, ducking & -14 LUFS."""
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        raise RuntimeError("ffmpeg is not available on PATH")
    clips = [Path(p) for p in clip_paths]
    if not clips:
        raise ValueError("No clip paths provided")
    for p in clips:
        if not p.exists():
            raise FileNotFoundError(f"Clip not found: {p}")

    w, h = target_size
    durs = [_probe_duration(p) for p in clips]
    out_path = Path(out_path)
    out_path.parent.mkdir(parents=True, exist_ok=True)

    grade = ",eq=saturation=1.08:contrast=1.08,colorbalance=rh=0.04:gh=0.02:bs=-0.02" if mythic_grade else ""
    vf_base = f"scale={w}:{h}:force_original_aspect_ratio=increase:flags=lanczos,crop={w}:{h},unsharp=3:3:0.35:3:3:0.0,fps={fps},format=yuv420p{grade}"

    cmd: List[str] = [ffmpeg, "-y", "-hide_banner", "-loglevel", "error"]
    for p in clips:
        cmd += ["-i", str(p)]
    extra_idx = len(clips)
    vo_idx: Optional[int] = None
    bgm_idx: Optional[int] = None
    if narration_audio is not None and Path(narration_audio).exists():
        cmd += ["-i", str(narration_audio)]
        vo_idx = extra_idx
        extra_idx += 1
    if bgm_audio is not None and Path(bgm_audio).exists():
        cmd += ["-stream_loop", "-1", "-i", str(bgm_audio)]
        bgm_idx = extra_idx
        extra_idx += 1

    filters: List[str] = []
    for i in range(len(clips)):
        filters.append(f"[{i}:v]{vf_base},setpts=PTS-STARTPTS[v{i}]")

    if len(clips) == 1:
        v_out = "[v0]"
        total_dur = durs[0]
    else:
        cur_label = "v0"
        offset = durs[0]
        for i in range(1, len(clips)):
            eff_fade = max(0.08, min(fade_sec, durs[i - 1] * 0.35, durs[i] * 0.35))
            offset = max(0.1, offset - eff_fade)
            nxt_label = f"vx{i}"
            filters.append(f"[{cur_label}][v{i}]xfade=transition=fade:duration={eff_fade:.3f}:offset={offset:.3f}[{nxt_label}]")
            cur_label = nxt_label
            offset += durs[i]
        v_out = f"[{cur_label}]"
        total_dur = offset

    # Real sidechaincompress ducking + safe atempo fit + YouTube -14 LUFS loudness normalization
    atempo_used = 1.0
    lufs_chain = ",loudnorm=I=-14:TP=-1.5:LRA=11" if normalize_lufs else ""
    map_audio: List[str]
    if vo_idx is not None:
        vo_chain = f"[{vo_idx}:a]volume=1.0"
        if fit_vo_tempo and narration_audio is not None:
            vo_dur = _probe_duration(Path(narration_audio))
            atempo_used = compute_safe_atempo(vo_dur, total_dur)
            if abs(atempo_used - 1.0) >= 0.01:
                vo_chain += f",atempo={atempo_used:.4f}"
        if bgm_idx is not None and ducking:
            filters.append(f"{vo_chain},asplit=2[vo_sc][vo_mix]")
            filters.append(f"[{bgm_idx}:a]volume={bgm_volume:.3f}[bg_pre]")
            filters.append("[bg_pre][vo_sc]sidechaincompress=threshold=0.03:ratio=6:attack=40:release=350[bg_duck]")
            filters.append(f"[vo_mix][bg_duck]amix=inputs=2:duration=first:dropout_transition=2{lufs_chain}[aout]")
            map_audio = ["-map", "[aout]", "-c:a", "aac", "-b:a", "128k"]
        elif bgm_idx is not None:
            filters.append(f"{vo_chain}[vo]")
            filters.append(f"[{bgm_idx}:a]volume={bgm_volume:.3f}[bg]")
            filters.append(f"[vo][bg]amix=inputs=2:duration=first:dropout_transition=2{lufs_chain}[aout]")
            map_audio = ["-map", "[aout]", "-c:a", "aac", "-b:a", "128k"]
        else:
            filters.append(f"{vo_chain}{lufs_chain}[aout]")
            map_audio = ["-map", "[aout]", "-c:a", "aac", "-b:a", "128k"]
    elif bgm_idx is not None:
        filters.append(f"[{bgm_idx}:a]volume={bgm_volume:.3f}{lufs_chain}[aout]")
        map_audio = ["-map", "[aout]", "-c:a", "aac", "-b:a", "128k"]
    else:
        map_audio = ["-an"]

    cmd += [
        "-filter_complex", ";".join(filters),
        "-map", v_out,
        *map_audio,
        "-c:v", "libx264", "-preset", "veryfast", "-crf", "22",
        "-t", f"{total_dur:.3f}",
        "-movflags", "+faststart",
        str(out_path),
    ]
    subprocess.run(cmd, check=True)
    return {
        "output": str(out_path),
        "clips_used": len(clips),
        "target_size": [w, h],
        "duration": round(total_dur, 3),
        "fade_sec": fade_sec,
        "atempo_used": atempo_used,
        "ducking": bool(vo_idx is not None and bgm_idx is not None and ducking),
        "loudnorm_lufs": -14 if normalize_lufs and (vo_idx is not None or bgm_idx is not None) else None,
        "subtitles_burned": False,
    }


def run_pre_upload_qa(video_path: Path, run_flash_check: bool = True) -> Dict[str, Any]:
    """Run automated QA: streams, duration, black-frame detection & optional flash_check.py."""
    ffmpeg = shutil.which("ffmpeg")
    ffprobe = shutil.which("ffprobe")
    if not ffmpeg or not ffprobe:
        raise RuntimeError("ffmpeg/ffprobe required for pre-upload QA")
    vp = Path(video_path)
    if not vp.exists():
        raise FileNotFoundError(f"Video not found: {vp}")

    probe = subprocess.run(
        [ffprobe, "-v", "error", "-show_entries", "stream=codec_type,codec_name,width,height:format=duration,size", "-of", "json", str(vp)],
        check=True, capture_output=True, text=True,
    )
    meta = json.loads(probe.stdout)
    streams = meta.get("streams", [])
    has_video = any(s.get("codec_type") == "video" for s in streams)
    has_audio = any(s.get("codec_type") == "audio" for s in streams)
    dur = float(meta.get("format", {}).get("duration", 0.0))

    # Detect unwanted black gaps (>0.4s)
    bd = subprocess.run(
        [ffmpeg, "-hide_banner", "-i", str(vp), "-vf", "blackdetect=d=0.4:pic_th=0.98", "-an", "-f", "null", "-"],
        capture_output=True, text=True, check=False,
    )
    black_hits = re.findall(r"black_start:([0-9.]+)\s+black_end:([0-9.]+)", bd.stderr)

    flash_report: Optional[str] = None
    flash_script = Path(__file__).resolve().parents[2] / "cinematic-still-to-film" / "scripts" / "flash_check.py"
    if run_flash_check and flash_script.exists():
        fc = subprocess.run(["python3", str(flash_script), str(vp)], capture_output=True, text=True, check=False)
        flash_report = (fc.stdout or fc.stderr).strip().splitlines()[-1] if (fc.stdout or fc.stderr).strip() else "ok"

    return {
        "ok": bool(has_video and dur > 0.1 and len(black_hits) == 0),
        "has_video": has_video,
        "has_audio": has_audio,
        "duration": round(dur, 3),
        "black_segments": black_hits,
        "flash_check": flash_report,
    }


def _parse_args() -> argparse.Namespace:
    ap = argparse.ArgumentParser(description="@MahaPauranik 3D Google Flow Studio Engine")
    sub = ap.add_subparsers(dest="cmd", required=True)

    p_plan = sub.add_parser("plan", help="Build dry-run 360p Google Flow production plan JSON")
    p_plan.add_argument("--topic", required=True)
    p_plan.add_argument("--script", type=Path, help="Optional Hindi script txt file (one beat per line)")
    p_plan.add_argument("--duration", default="short_60s", choices=sorted(DURATION_PRESETS.keys()))
    p_plan.add_argument("--lipsync", default="flow_native", choices=("flow_native", "kikivoice_lipsync"))
    p_plan.add_argument("--hook-720p", action="store_true", help="Upgrade only opening 10s hook clip to 720p (+8 credits)")
    p_plan.add_argument("--max-credits", type=int, default=1050)
    p_plan.add_argument("--preview-clips", type=int, default=None)
    p_plan.add_argument("--out", required=True, type=Path)

    p_asm = sub.add_parser("assemble", help="Assemble numbered 360p clips with minimal smooth cuts")
    p_asm.add_argument("--clips-dir", required=True, type=Path)
    p_asm.add_argument("--duration", default="short_60s", choices=sorted(DURATION_PRESETS.keys()))
    p_asm.add_argument("--vo", type=Path, default=None)
    p_asm.add_argument("--bgm", type=Path, default=None)
    p_asm.add_argument("--fit-vo", action="store_true")
    p_asm.add_argument("--qa", action="store_true")
    p_asm.add_argument("--out", required=True, type=Path)

    p_qa = sub.add_parser("qa", help="Run pre-upload QA (black frames, streams, flash_check)")
    p_qa.add_argument("--video", required=True, type=Path)
    return ap.parse_args()


if __name__ == "__main__":
    args = _parse_args()
    if args.cmd == "plan":
        lines = args.script.read_text(encoding="utf-8").splitlines() if args.script and args.script.exists() else [args.topic]
        plan = build_production_plan(
            topic=args.topic, script_lines=lines, preset_id=args.duration,
            lipsync_preference=args.lipsync, hook_720p=args.hook_720p,
            max_credits=args.max_credits, preview_clips=args.preview_clips,
        )
        args.out.parent.mkdir(parents=True, exist_ok=True)
        args.out.write_text(json.dumps(plan, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(f"PLAN_OK: {args.out} | clips={plan['credit_estimate']['clip_count']} | credits={plan['credit_estimate']['estimated_credits']}")
    elif args.cmd == "assemble":
        clips = sorted(args.clips_dir.glob("*.mp4"))
        tsize = tuple(DURATION_PRESETS[args.duration]["target_size"])
        res = assemble_minimal_cut_video(clips, args.out, target_size=tsize, narration_audio=args.vo, bgm_audio=args.bgm, fit_vo_tempo=args.fit_vo)
        if args.qa:
            res["qa"] = run_pre_upload_qa(args.out)
        print(f"ASSEMBLE_OK: {res}")
    elif args.cmd == "qa":
        print(f"QA_OK: {run_pre_upload_qa(args.video)}")
