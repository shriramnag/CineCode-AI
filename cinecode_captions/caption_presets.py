"""Phase 2: Opt-in Caption / Subtitle Preset Generator (OFF by default to keep video frames clean)."""

from __future__ import annotations

from typing import Dict, List

PRESETS: Dict[str, dict] = {
    "clean_off": {
        "enabled": False,
        "label": "बंद (डिफ़ॉल्ट — साफ़ फ़्रेम)",
        "font": "NotoSansDevanagari-Bold",
        "font_size": 0,
        "primary_color": "#FFFFFF",
        "accent_color": "#F5A623",
    },
    "shorts_bold_gold": {
        "enabled": True,
        "label": "Shorts बोल्ड गोल्ड (ऑप्ट-इन)",
        "font": "NotoSansDevanagari-Bold",
        "font_size": 68,
        "primary_color": "#FFFFFF",
        "accent_color": "#F5A623",
    },
    "documentary_clean": {
        "enabled": True,
        "label": "डॉक्यूमेंट्री क्लीन (ऑप्ट-इन)",
        "font": "NotoSansDevanagari-Medium",
        "font_size": 46,
        "primary_color": "#F4F6FB",
        "accent_color": "#06B6D4",
    },
}


def _fmt_srt_time(seconds: float) -> str:
    ms = int(round(max(0.0, seconds) * 1000))
    h, rem = divmod(ms, 3_600_000)
    m, rem = divmod(rem, 60_000)
    s, ms = divmod(rem, 1000)
    return f"{h:02d}:{m:02d}:{s:02d},{ms:03d}"


def build_srt(scenes: List[dict], preset_id: str = "clean_off", enabled: bool = False) -> str:
    """Returns empty string unless user explicitly enables opt-in captions (`enabled=True`)."""
    preset = PRESETS.get(preset_id, PRESETS["clean_off"])
    if not enabled or not preset.get("enabled", False):
        return ""
    cur = 0.0
    blocks: List[str] = []
    for idx, scene in enumerate(scenes, start=1):
        dur = float(scene.get("duration_sec", 3.0))
        text = str(scene.get("narration", "")).strip()
        if not text:
            cur += dur
            continue
        blocks.append(f"{idx}\n{_fmt_srt_time(cur)} --> {_fmt_srt_time(cur + dur)}\n{text}\n")
        cur += dur
    return "\n".join(blocks).strip() + ("\n" if blocks else "")
