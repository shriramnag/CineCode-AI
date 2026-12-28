"""Phase 2: Lightweight Character & Voice Lock Bank for CineCode-AI.

Stores character visual traits, reference Drive File IDs (no hardcoded personal accounts),
seed hints, and locked voice profiles in a compact JSON bank safe for 4 GB RAM Android devices.
"""

from __future__ import annotations

import json
import re
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Dict, List, Optional

DEFAULT_BANK_PATH = Path.home() / ".config" / "cinecode" / "cast_bank.json"


def _slug(name: str) -> str:
    clean = re.sub(r"[^a-zA-Z0-9]+", "_", name.strip().lower()).strip("_")
    return clean or "character"


@dataclass
class CharacterProfile:
    character_id: str
    name: str
    channel: str
    visual_traits: str
    outfit_lock: str = ""
    voice_profile: str = ""
    drive_ref_file_id: str = ""
    seed_hint: Optional[int] = None
    notes: str = ""
    tags: List[str] = field(default_factory=list)


class CastBank:
    """JSON-backed character & voice consistency bank (zero paid APIs, < 1 MB)."""

    def __init__(self, bank_path: Path | str = DEFAULT_BANK_PATH) -> None:
        self.bank_path = Path(bank_path)

    def _load_raw(self) -> Dict[str, dict]:
        if not self.bank_path.exists():
            return {}
        try:
            data = json.loads(self.bank_path.read_text(encoding="utf-8"))
            return data.get("characters", {}) if isinstance(data, dict) else {}
        except Exception:
            return {}

    def _save_raw(self, chars: Dict[str, dict]) -> None:
        self.bank_path.parent.mkdir(parents=True, exist_ok=True)
        payload = {"schema_version": "1.0.0", "characters": chars}
        self.bank_path.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")

    def upsert(self, profile: CharacterProfile) -> CharacterProfile:
        chars = self._load_raw()
        cid = profile.character_id or _slug(profile.name)
        saved = CharacterProfile(
            character_id=cid,
            name=profile.name.strip(),
            channel=profile.channel.strip(),
            visual_traits=profile.visual_traits.strip(),
            outfit_lock=profile.outfit_lock.strip(),
            voice_profile=profile.voice_profile.strip(),
            drive_ref_file_id=profile.drive_ref_file_id.strip(),
            seed_hint=profile.seed_hint,
            notes=profile.notes.strip(),
            tags=[t.strip() for t in profile.tags if t.strip()],
        )
        chars[cid] = asdict(saved)
        self._save_raw(chars)
        return saved

    def get(self, character_id: str) -> Optional[CharacterProfile]:
        raw = self._load_raw().get(character_id)
        if not raw:
            return None
        return CharacterProfile(**raw)

    def list_by_channel(self, channel: Optional[str] = None) -> List[CharacterProfile]:
        chars = [CharacterProfile(**v) for v in self._load_raw().values()]
        if channel:
            low = channel.strip().lower()
            chars = [c for c in chars if c.channel.lower() == low]
        return sorted(chars, key=lambda c: (c.channel.lower(), c.name.lower()))

    def build_prompt_lock(self, character_id: str) -> str:
        """Returns a compact consistency snippet to prepend to image/video prompts."""
        p = self.get(character_id)
        if p is None:
            return ""
        parts = [f"Character: {p.name}", f"Traits: {p.visual_traits}"]
        if p.outfit_lock:
            parts.append(f"Outfit lock: {p.outfit_lock}")
        if p.seed_hint is not None:
            parts.append(f"Seed: {p.seed_hint}")
        if p.voice_profile:
            parts.append(f"Voice lock: {p.voice_profile}")
        return " | ".join(parts)

    def delete(self, character_id: str) -> bool:
        chars = self._load_raw()
        if character_id not in chars:
            return False
        del chars[character_id]
        self._save_raw(chars)
        return True
