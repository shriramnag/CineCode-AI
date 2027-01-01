"""Lightweight per-channel Project Memory (`project_memory.json`) for CineCode-AI.

Remembers tone, recent successful hooks (anti-repetition), TTS pronunciation fixes,
and last voice provider in a tiny JSON file (~5-20 KB). Pure Python stdlib only.
Never commits private channel data into git.
"""

from __future__ import annotations

import json
import os
import re
import time
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Dict, List, Optional

DEFAULT_MEMORY_PATH = Path.home() / ".config" / "cinecode" / "project_memory.json"
MAX_HOOKS_PER_CHANNEL = 20
MAX_AVOID_PHRASES = 30


def _normalize_key(text: str) -> str:
    cleaned = re.sub(r"[^\w\u0900-\u097F\s]+", " ", (text or "").lower())
    return re.sub(r"\s+", " ", cleaned).strip()


@dataclass
class ChannelMemory:
    channel_id: str
    category: str = "general"
    tone_profile: str = "natural_conversational"
    successful_hooks: List[str] = field(default_factory=list)
    avoid_phrases: List[str] = field(default_factory=list)
    tts_pronunciation_fixes: Dict[str, str] = field(default_factory=dict)
    last_voice_provider: str = "kikivoice"
    last_video_summary: str = ""
    updated_at: float = field(default_factory=time.time)


class ProjectMemoryStore:
    """Atomic JSON store safe for 4 GB RAM phones (no background daemon)."""

    def __init__(self, path: Optional[Path] = None) -> None:
        self.path = Path(path) if path is not None else DEFAULT_MEMORY_PATH

    def _load_all(self) -> Dict[str, Dict[str, object]]:
        if not self.path.exists():
            return {}
        try:
            raw = json.loads(self.path.read_text(encoding="utf-8"))
            if isinstance(raw, dict) and isinstance(raw.get("channels"), dict):
                return raw["channels"]
        except (OSError, json.JSONDecodeError):
            pass
        return {}

    def _save_all(self, channels: Dict[str, Dict[str, object]]) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        payload = {"schema_version": "1.0.0", "channels": channels}
        tmp = self.path.with_suffix(".json.part")
        tmp.write_text(json.dumps(payload, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        try:
            os.chmod(tmp, 0o600)
        except OSError:
            pass
        os.replace(tmp, self.path)

    def get_channel(self, channel_id: str) -> ChannelMemory:
        key = channel_id.strip().lower() or "default"
        row = self._load_all().get(key)
        if not isinstance(row, dict):
            return ChannelMemory(channel_id=key)
        return ChannelMemory(
            channel_id=key,
            category=str(row.get("category", "general")),
            tone_profile=str(row.get("tone_profile", "natural_conversational")),
            successful_hooks=list(row.get("successful_hooks", []))[-MAX_HOOKS_PER_CHANNEL:],
            avoid_phrases=list(row.get("avoid_phrases", []))[-MAX_AVOID_PHRASES:],
            tts_pronunciation_fixes={
                str(k): str(v) for k, v in dict(row.get("tts_pronunciation_fixes", {})).items()
            },
            last_voice_provider=str(row.get("last_voice_provider", "kikivoice")),
            last_video_summary=str(row.get("last_video_summary", "")),
            updated_at=float(row.get("updated_at", time.time())),
        )

    def save_channel(self, memory: ChannelMemory) -> None:
        channels = self._load_all()
        memory.successful_hooks = memory.successful_hooks[-MAX_HOOKS_PER_CHANNEL:]
        memory.avoid_phrases = memory.avoid_phrases[-MAX_AVOID_PHRASES:]
        memory.updated_at = time.time()
        channels[memory.channel_id] = asdict(memory)
        self._save_all(channels)

    def is_hook_duplicate(self, channel_id: str, candidate_hook: str) -> bool:
        """Detects exact or high-overlap (>80% token match) hook repetition."""
        mem = self.get_channel(channel_id)
        norm = _normalize_key(candidate_hook)
        if not norm:
            return False
        cand_tokens = set(norm.split())
        for prev in mem.successful_hooks:
            p_norm = _normalize_key(prev)
            if p_norm == norm:
                return True
            p_tokens = set(p_norm.split())
            if cand_tokens and p_tokens:
                overlap = len(cand_tokens & p_tokens) / max(len(cand_tokens), len(p_tokens))
                if overlap >= 0.8:
                    return True
        return False

    def apply_pronunciation_fixes(self, channel_id: str, text: str) -> str:
        """Applies saved channel-specific TTS corrections safely (longest key first)."""
        mem = self.get_channel(channel_id)
        out = text
        for src in sorted(mem.tts_pronunciation_fixes.keys(), key=len, reverse=True):
            dst = mem.tts_pronunciation_fixes[src]
            if not src:
                continue
            out = re.sub(rf"(?<!\w){re.escape(src)}(?!\w)", dst, out)
        return out

    def record_video_outcome(
        self,
        channel_id: str,
        category: str,
        tone_profile: str,
        hook: str,
        summary: str,
        voice_provider: str,
        pronunciation_fixes: Optional[Dict[str, str]] = None,
    ) -> ChannelMemory:
        mem = self.get_channel(channel_id)
        mem.category = category or mem.category
        mem.tone_profile = tone_profile or mem.tone_profile
        mem.last_voice_provider = voice_provider or mem.last_voice_provider
        mem.last_video_summary = summary.strip()[:240]
        clean_hook = hook.strip()[:180]
        if clean_hook and not self.is_hook_duplicate(channel_id, clean_hook):
            mem.successful_hooks.append(clean_hook)
        if pronunciation_fixes:
            mem.tts_pronunciation_fixes.update(pronunciation_fixes)
        self.save_channel(mem)
        return mem
