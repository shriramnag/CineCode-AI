"""Dual-mode (`offline_free` + `paid_cloud`) adapter for `viral-shorts-pack` in CineCode-AI.

- `offline_free` (100% Free & Local / Android-friendly):
  Uses user's own KikiVoice/recording, Android HD Hindi TTS, optional `edge-tts`,
  Wikimedia Commons public-domain photos (`photos.mjs`), archive.org clips (`clips.mjs`),
  Natural Earth India POV `world.json`, procedural SFX (`sfx.mjs`), and free Flow/Kaggle GPU.
- `paid_cloud` (Opt-in ONLY using user's OWN env/Settings API keys):
  Supports ElevenLabs / OpenAI TTS / Google Cloud Neural2 TTS and optional cloud video APIs.
  Automatically falls back cleanly to `offline_free` if keys are missing or quota/network fails.

Zero hardcoded API keys, emails, or personal URLs. Clean video frames (`burn_subtitles=False`) by default.
Credit: The AI Learning (`theailearning.in`, `@theailearning`) — SIL OFL Devanagari fonts + Natural Earth.
"""

from __future__ import annotations

import json
import os
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Dict, List, Mapping, Optional

SUPPORTED_MODES = ("offline_free", "paid_cloud")
SUPPORTED_STYLES = (
    "map_documentary",
    "vox_explainer",
    "inside_view",
    "history_timeline",
    "photo_collage",
    "old_footage",
    "comparison",
)


@dataclass(frozen=True)
class ViralShortsPlan:
    requested_mode: str
    active_mode: str
    fallback_reason: str
    voice_provider: str
    visual_provider: str
    renderer: str
    burn_subtitles: bool
    aspect_ratio: str
    short_json: dict


def resolve_voice_provider(
    mode: str,
    env: Optional[Mapping[str, str]] = None,
    has_local_voice_file: bool = False,
) -> tuple[str, str, str]:
    """Returns `(active_mode, voice_provider, fallback_reason)` without leaking or hardcoding secrets."""
    source = os.environ if env is None else env
    req = mode if mode in SUPPORTED_MODES else "offline_free"

    if req == "paid_cloud":
        if source.get("ELEVENLABS_API_KEY", "").strip():
            return "paid_cloud", "elevenlabs", ""
        if source.get("OPENAI_API_KEY", "").strip():
            return "paid_cloud", "openai_tts", ""
        if source.get("GOOGLE_TTS_API_KEY", "").strip():
            return "paid_cloud", "google_cloud_tts", ""
        reason = "paid_api_key_missing_fallback_to_offline_free"
        fallback_voice = "local_recording_kikivoice" if has_local_voice_file else "android_hd_hindi_or_edge_tts"
        return "offline_free", fallback_voice, reason

    if has_local_voice_file:
        return "offline_free", "local_recording_kikivoice", ""
    if source.get("GEMINI_API_KEY", "").strip():
        return "offline_free", "gemini_free_natural_tts", ""
    return "offline_free", "android_hd_hindi_or_edge_tts", ""


def resolve_visual_provider(
    active_mode: str,
    style: str = "vox_explainer",
    env: Optional[Mapping[str, str]] = None,
) -> str:
    source = os.environ if env is None else env
    if active_mode == "paid_cloud":
        if source.get("RUNWAY_API_KEY", "").strip():
            return "runway_cloud"
        if source.get("KLING_API_KEY", "").strip():
            return "kling_cloud"
        if source.get("FAL_KEY", "").strip():
            return "fal_cloud"
    if style == "map_documentary":
        return "natural_earth_india_pov_plus_wikimedia"
    if style == "old_footage":
        return "archive_org_public_domain"
    return "wikimedia_commons_plus_procedural_motion"


def build_short_json(
    title: str,
    scenes: List[dict],
    style: str = "vox_explainer",
    lang: str = "hi",
    voice_file: str = "",
    burn_subtitles: bool = False,
) -> dict:
    """Converts CineCode-AI storyboard scenes into a `viral-shorts-pack` compatible `short.json`."""
    safe_style = style if style in SUPPORTED_STYLES else "vox_explainer"
    out_scenes = []
    for idx, sc in enumerate(scenes, start=1):
        say_text = str(sc.get("narration") or sc.get("say") or "").strip()
        if not say_text:
            continue
        out_scenes.append(
            {
                "id": f"s{idx}",
                "type": sc.get("type") or safe_style,
                "say": say_text,
                "duration_sec": float(sc.get("duration_sec", 4.0)),
                "camera": str(sc.get("camera_angle") or sc.get("camera") or "slow dolly-in"),
                "sfx": str(sc.get("sfx_hint") or sc.get("sfx") or "whoosh"),
                "caption": say_text if burn_subtitles else "",
            }
        )
    spec = {
        "title": title.strip() or "CineCode Short",
        "lang": lang,
        "aspect": "9:16",
        "style": safe_style,
        "burn_subtitles": bool(burn_subtitles),
        "font": "Mukta_800ExtraBold",
        "credits_required": "The AI Learning (theailearning.in, @theailearning) · SIL OFL Fonts · Natural Earth",
        "scenes": out_scenes,
    }
    if voice_file.strip():
        spec["voice"] = voice_file.strip()
    return spec


def build_dual_mode_plan(
    title: str,
    scenes: List[dict],
    mode: str = "offline_free",
    style: str = "vox_explainer",
    lang: str = "hi",
    voice_file: str = "",
    burn_subtitles: bool = False,
    desktop_playwright_available: bool = False,
    env: Optional[Mapping[str, str]] = None,
) -> ViralShortsPlan:
    """Builds a unified execution plan for both Free/Offline and Paid/Cloud modes."""
    req_mode = mode if mode in SUPPORTED_MODES else "offline_free"
    active_mode, voice_provider, fallback_reason = resolve_voice_provider(
        mode=req_mode,
        env=env,
        has_local_voice_file=bool(voice_file.strip()),
    )
    visual_provider = resolve_visual_provider(active_mode=active_mode, style=style, env=env)
    renderer = "node_cli_playwright" if desktop_playwright_available else "ffmpeg_android_offline"
    spec = build_short_json(
        title=title,
        scenes=scenes,
        style=style,
        lang=lang,
        voice_file=voice_file,
        burn_subtitles=burn_subtitles,
    )
    return ViralShortsPlan(
        requested_mode=req_mode,
        active_mode=active_mode,
        fallback_reason=fallback_reason,
        voice_provider=voice_provider,
        visual_provider=visual_provider,
        renderer=renderer,
        burn_subtitles=bool(burn_subtitles),
        aspect_ratio="9:16",
        short_json=spec,
    )


def export_short_json(plan: ViralShortsPlan, output_path: Path | str) -> Path:
    out = Path(output_path)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(plan.short_json, ensure_ascii=False, indent=2), encoding="utf-8")
    return out


def plan_to_dict(plan: ViralShortsPlan) -> Dict[str, object]:
    return asdict(plan)
