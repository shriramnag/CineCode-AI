"""Lightweight multi-user config & helper module for CineCode-AI Kaggle Dual T4 Video Bridge.

Strict safety rules:
  - ZERO hardcoded personal Kaggle profile URLs (`shriramnag` is NEVER embedded here).
  - Default entry URL is always generic `https://www.kaggle.com/code`.
  - Reads optional per-user config from `$HOME/.config/cinecode/kaggle_bridge.env` (`0600`).
  - Pure Python standard library only.
"""

from __future__ import annotations

import json
import os
import re
import sys
import urllib.parse
from pathlib import Path
from typing import Dict, Optional, Tuple

DEFAULT_KAGGLE_ENTRY_URL = "https://www.kaggle.com/code"
DEFAULT_PROVIDER = "both"  # "google_flow" | "kaggle_t4x2" | "both"
VALID_PROVIDERS = ("google_flow", "kaggle_t4x2", "both")
RUNTIME_CHOICE_PROMPT_HI = (
    "आप यह वीडियो किसमें जनरेट करना चाहते हैं? [1] Google Flow  |  [2] Kaggle Dual T4 GPU"
)
DEFAULT_ENV_PATH = Path.home() / ".config" / "cinecode" / "kaggle_bridge.env"
TEMPLATES_DIR = Path(__file__).resolve().parent.parent / "skills" / "kaggle-video-bridge" / "templates"

TEMPLATES = {
    "ltx_distilled": TEMPLATES_DIR / "cinecode-ltx-2-5-distilled.ipynb",
    "ltx_long": TEMPLATES_DIR / "cinecode-ltx-2-5-long.ipynb",
    "minimax_h3": TEMPLATES_DIR / "cinecode-minimax-h3-turbo.ipynb",
}


def validate_kaggle_url(raw_url: str) -> str:
    """Return a clean `https://www.kaggle.com/...` URL, or generic default if blank."""
    clean = (raw_url or "").strip()
    if not clean:
        return DEFAULT_KAGGLE_ENTRY_URL
    parsed = urllib.parse.urlparse(clean)
    host = (parsed.hostname or "").lower()
    if parsed.scheme != "https" or not (host == "kaggle.com" or host.endswith(".kaggle.com")):
        raise ValueError(f"Only https://www.kaggle.com URLs are allowed, got: {raw_url!r}")
    return clean


def load_user_env(env_path: Path | str = DEFAULT_ENV_PATH) -> Dict[str, str]:
    path = Path(env_path)
    out: Dict[str, str] = {}
    if not path.is_file():
        return out
    for line in path.read_text(encoding="utf-8", errors="ignore").splitlines():
        s = line.strip()
        if not s or s.startswith("#") or "=" not in s:
            continue
        k, v = s.split("=", 1)
        out[k.strip()] = v.strip().strip('"').strip("'")
    return out


def resolve_provider(env_path: Path | str = DEFAULT_ENV_PATH) -> str:
    env = load_user_env(env_path)
    raw = (env.get("VIDEO_PROVIDER") or DEFAULT_PROVIDER).strip().lower()
    return raw if raw in VALID_PROVIDERS else DEFAULT_PROVIDER


def should_ask_provider_in_chat(env_path: Path | str = DEFAULT_ENV_PATH) -> bool:
    """Ask user in chat before generating whenever 'both' mode is active or unset."""
    return resolve_provider(env_path) == "both"


def resolve_kaggle_url(env_path: Path | str = DEFAULT_ENV_PATH) -> str:
    env = load_user_env(env_path)
    return validate_kaggle_url(env.get("KAGGLE_NOTEBOOK_URL", ""))


def choose_model_and_variant(
    needs_reference_images: bool = False,
    needs_voice_clone: bool = False,
    ltx_available: bool = True,
    long_video: bool = False,
) -> Dict[str, object]:
    """Select LTX-2.5 (primary) or MiniMax H3 Turbo (fallback / ref / voice clone)."""
    if not ltx_available or needs_reference_images or needs_voice_clone:
        variant = "fused" if (needs_reference_images or needs_voice_clone) else "pdmd"
        return {
            "model": "minimax_h3_turbo_int8",
            "h3_variant": variant,
            "steps": 4,
            "resolution": "480p",
            "duration_s": 5,
            "output_glob": "/kaggle/working/outputs/h3_*.mp4",
            "template_path": str(TEMPLATES["minimax_h3"]),
            "reason": (
                "reference_or_voice_clone" if (needs_reference_images or needs_voice_clone) else "ltx_fallback"
            ),
        }
    key = "ltx_long" if long_video else "ltx_distilled"
    return {
        "model": "ltx_2_5_22b_distilled_int8",
        "h3_variant": None,
        "steps": 8,
        "resolution": "480p",
        "duration_s": 5,
        "output_glob": "/kaggle/working/outputs/ltx25_*.mp4",
        "template_path": str(TEMPLATES[key]),
        "reason": "primary_ltx",
    }


def verify_mp4_file(path: Path | str, min_bytes: int = 1024) -> Tuple[bool, str]:
    """Lightweight offline MP4 check (existence, size, ISO BMFF `ftyp` header)."""
    p = Path(path)
    if not p.is_file():
        return False, "file_missing"
    size = p.stat().st_size
    if size < min_bytes:
        return False, f"file_too_small ({size} bytes)"
    with p.open("rb") as fh:
        header = fh.read(32)
    if b"ftyp" not in header:
        return False, "invalid_mp4_header"
    return True, f"ok ({size} bytes)"


def build_shutdown_checklist() -> list[str]:
    return [
        "1. Stop Generation / Cell Interrupt",
        "2. Active Events / Session -> Stop Session / Cancel Run",
        "3. Confirm screen displays: 'Draft Session off'",
    ]


def main() -> int:
    provider = resolve_provider()
    url = resolve_kaggle_url()
    print(
        json.dumps(
            {
                "provider": provider,
                "ask_in_chat": should_ask_provider_in_chat(),
                "runtime_prompt": RUNTIME_CHOICE_PROMPT_HI,
                "kaggle_entry_url": url,
                "templates": {k: str(v) for k, v in TEMPLATES.items()},
                "shutdown_checklist": build_shutdown_checklist(),
            },
            ensure_ascii=False,
            indent=2,
        )
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
