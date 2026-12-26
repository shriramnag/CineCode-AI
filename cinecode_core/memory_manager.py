"""3-Layer Lightweight Memory Manager for CineCode-AI (4GB RAM friendly).

Layers stored locally in `$HOME/.config/cinecode/memory/` (`0600`, never committed to git):
  1. `active_project.json`   (Short-Term)   — Current video/code session context.
  2. `episodic_memory.json`  (Long-Term)    — User preferences, style & channel rules.
  3. `lessons_learned.json`  (Self-Learning)— Past errors & verified working fixes.

Pure Python standard library only.
"""

from __future__ import annotations

import json
import os
import time
from pathlib import Path
from typing import Any, Dict, List, Optional

DEFAULT_MEMORY_DIR = Path.home() / ".config" / "cinecode" / "memory"


def _atomic_write_json(path: Path, data: Any) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(path.suffix + ".part")
    tmp.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    try:
        os.chmod(tmp, 0o600)
    except OSError:
        pass
    os.replace(tmp, path)


def _read_json(path: Path, default: Any) -> Any:
    if not path.is_file():
        return default
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (json.JSONDecodeError, OSError):
        return default


class MemoryManager:
    """Manages Short-Term, Long-Term, and Self-Learning JSON memory layers."""

    def __init__(self, memory_dir: Path | str = DEFAULT_MEMORY_DIR) -> None:
        self.memory_dir = Path(memory_dir)
        self.active_path = self.memory_dir / "active_project.json"
        self.episodic_path = self.memory_dir / "episodic_memory.json"
        self.lessons_path = self.memory_dir / "lessons_learned.json"

    # ---- Layer 1: Short-Term (`active_project.json`) ----
    def get_active_project(self) -> Dict[str, Any]:
        return _read_json(
            self.active_path,
            {"project_name": "", "mode": "video", "provider": "both", "notes": {}, "updated_at": 0},
        )

    def update_active_project(self, updates: Dict[str, Any]) -> Dict[str, Any]:
        cur = self.get_active_project()
        cur.update(updates)
        cur["updated_at"] = round(time.time(), 2)
        _atomic_write_json(self.active_path, cur)
        return cur

    def clear_active_project(self) -> None:
        _atomic_write_json(
            self.active_path,
            {"project_name": "", "mode": "video", "provider": "both", "notes": {}, "updated_at": round(time.time(), 2)},
        )

    # ---- Layer 2: Long-Term (`episodic_memory.json`) ----
    def get_episodic(self) -> Dict[str, Any]:
        return _read_json(
            self.episodic_path,
            {
                "preferences": {
                    "format": "9:16",
                    "resolution": "1080x1920",
                    "subtitles_default": "off_opt_in",
                    "language": "hi-Devanagari",
                },
                "channel_rules": [],
                "updated_at": 0,
            },
        )

    def set_preference(self, key: str, value: Any) -> Dict[str, Any]:
        cur = self.get_episodic()
        cur.setdefault("preferences", {})[key.strip()] = value
        cur["updated_at"] = round(time.time(), 2)
        _atomic_write_json(self.episodic_path, cur)
        return cur

    def add_channel_rule(self, rule: str) -> Dict[str, Any]:
        clean = rule.strip()
        cur = self.get_episodic()
        rules: List[str] = list(cur.get("channel_rules", []))
        if clean and clean not in rules:
            rules.append(clean)
        cur["channel_rules"] = rules[-100:]
        cur["updated_at"] = round(time.time(), 2)
        _atomic_write_json(self.episodic_path, cur)
        return cur

    # ---- Layer 3: Self-Learning (`lessons_learned.json`) ----
    def get_lessons(self) -> List[Dict[str, Any]]:
        data = _read_json(self.lessons_path, {"lessons": []})
        items = data.get("lessons", [])
        return items if isinstance(items, list) else []

    def record_lesson(
        self,
        error_pattern: str,
        solution: str,
        category: str = "general",
        verified: bool = True,
    ) -> Dict[str, Any]:
        err_clean = error_pattern.strip()
        sol_clean = solution.strip()
        if not err_clean or not sol_clean:
            raise ValueError("Both error_pattern and solution are required.")
        lessons = self.get_lessons()
        key = (category.strip().lower(), err_clean.lower())
        entry = {
            "category": category.strip().lower(),
            "error_pattern": err_clean,
            "solution": sol_clean,
            "verified": bool(verified),
            "updated_at": round(time.time(), 2),
        }
        lessons = [
            it for it in lessons
            if (str(it.get("category", "")).lower(), str(it.get("error_pattern", "")).lower()) != key
        ]
        lessons.append(entry)
        lessons = lessons[-200:]  # Keep lightweight on 4GB RAM phones
        _atomic_write_json(self.lessons_path, {"lessons": lessons})
        return entry

    def recall_lessons(self, query: str, limit: int = 5) -> List[Dict[str, Any]]:
        terms = [t for t in query.lower().split() if len(t) >= 2]
        lessons = self.get_lessons()
        if not terms:
            return list(reversed(lessons[-limit:]))
        scored = []
        for it in lessons:
            blob = f"{it.get('category','')} {it.get('error_pattern','')} {it.get('solution','')}".lower()
            score = sum(1 for t in terms if t in blob)
            if score > 0:
                scored.append((score, float(it.get("updated_at", 0)), it))
        scored.sort(key=lambda x: (x[0], x[1]), reverse=True)
        return [x[2] for x in scored[:limit]]

    # ---- Compact combined context for agents ----
    def build_context(self, query: str = "", max_chars: int = 3500) -> str:
        active = self.get_active_project()
        episodic = self.get_episodic()
        lessons = self.recall_lessons(query, limit=4)
        sections = [
            "### Layer 1: Active Project",
            json.dumps(active, ensure_ascii=False),
            "### Layer 2: Preferences & Channel Rules",
            json.dumps(episodic, ensure_ascii=False),
            "### Layer 3: Relevant Lessons Learned",
            json.dumps(lessons, ensure_ascii=False),
        ]
        text = "\n".join(sections)
        if len(text) > max_chars:
            return text[: max_chars - 24] + "\n... [context clipped]"
        return text
