"""3-Layer Lightweight Memory Manager + SQLite FTS5 Search for CineCode-AI.

Layers stored locally in `$HOME/.config/cinecode/memory/` (`0600`, never committed to git):
  1. `active_project.json`   (Short-Term)    — Current video/code session context.
  2. `episodic_memory.json`  (Long-Term)     — User preferences, style & channel rules.
  3. `lessons_learned.json`  (Self-Learning) — Past errors & verified working fixes.
  4. `memory_index.db`       (FTS5 Index)    — Instant (< 1s) full-text search across scripts,
                                               rules, and lessons (with safe LIKE fallback).

Pure Python standard library only (4GB RAM friendly).
"""

from __future__ import annotations

import json
import os
import re
import sqlite3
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


def _safe_fts_query(query: str) -> str:
    tokens = [t for t in re.findall(r"[\w\u0900-\u097F]+", query.lower()) if len(t) >= 2]
    if not tokens:
        return ""
    return " OR ".join(f'"{t}"*' for t in tokens[:10])


class MemoryManager:
    """Manages Short-Term, Long-Term, Self-Learning layers and SQLite FTS5 index."""

    def __init__(self, memory_dir: Path | str = DEFAULT_MEMORY_DIR) -> None:
        self.memory_dir = Path(memory_dir)
        self.memory_dir.mkdir(parents=True, exist_ok=True)
        self.active_path = self.memory_dir / "active_project.json"
        self.episodic_path = self.memory_dir / "episodic_memory.json"
        self.lessons_path = self.memory_dir / "lessons_learned.json"
        self.fts_db_path = self.memory_dir / "memory_index.db"
        self._fts_enabled = False
        self._init_index()

    def _connect_index(self) -> sqlite3.Connection:
        conn = sqlite3.connect(str(self.fts_db_path))
        conn.row_factory = sqlite3.Row
        return conn

    def _init_index(self) -> None:
        with self._connect_index() as conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS mem_docs (
                    doc_id TEXT PRIMARY KEY,
                    layer TEXT NOT NULL,
                    title TEXT NOT NULL,
                    content TEXT NOT NULL,
                    updated_at REAL NOT NULL
                )
                """
            )
            try:
                conn.execute(
                    """
                    CREATE VIRTUAL TABLE IF NOT EXISTS mem_fts
                    USING fts5(doc_id UNINDEXED, layer UNINDEXED, title, content, tokenize='unicode61')
                    """
                )
                self._fts_enabled = True
            except sqlite3.OperationalError:
                self._fts_enabled = False
            conn.commit()

    def index_document(self, doc_id: str, layer: str, title: str, content: str) -> None:
        now = round(time.time(), 2)
        with self._connect_index() as conn:
            conn.execute(
                """
                INSERT INTO mem_docs (doc_id, layer, title, content, updated_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(doc_id) DO UPDATE SET
                    layer=excluded.layer, title=excluded.title,
                    content=excluded.content, updated_at=excluded.updated_at
                """,
                (doc_id, layer, title, content, now),
            )
            if self._fts_enabled:
                conn.execute("DELETE FROM mem_fts WHERE doc_id = ?", (doc_id,))
                conn.execute(
                    "INSERT INTO mem_fts (doc_id, layer, title, content) VALUES (?, ?, ?, ?)",
                    (doc_id, layer, title, content),
                )
            conn.commit()

    def fts_search(
        self,
        query: str,
        layer: Optional[str] = None,
        limit: int = 8,
    ) -> List[Dict[str, Any]]:
        """Instant full-text search across indexed scripts, rules, and lessons."""
        q_clean = (query or "").strip()
        if not q_clean:
            return []
        with self._connect_index() as conn:
            if self._fts_enabled:
                fts_q = _safe_fts_query(q_clean)
                if fts_q:
                    try:
                        if layer:
                            rows = conn.execute(
                                """
                                SELECT doc_id, layer, title, content, bm25(mem_fts) AS rank
                                FROM mem_fts WHERE mem_fts MATCH ? AND layer = ?
                                ORDER BY rank LIMIT ?
                                """,
                                (fts_q, layer, int(limit)),
                            ).fetchall()
                        else:
                            rows = conn.execute(
                                """
                                SELECT doc_id, layer, title, content, bm25(mem_fts) AS rank
                                FROM mem_fts WHERE mem_fts MATCH ?
                                ORDER BY rank LIMIT ?
                                """,
                                (fts_q, int(limit)),
                            ).fetchall()
                        return [dict(r) for r in rows]
                    except sqlite3.OperationalError:
                        pass
            like_q = f"%{q_clean}%"
            if layer:
                rows = conn.execute(
                    """
                    SELECT doc_id, layer, title, content, 0.0 AS rank
                    FROM mem_docs WHERE layer = ? AND (title LIKE ? OR content LIKE ?)
                    ORDER BY updated_at DESC LIMIT ?
                    """,
                    (layer, like_q, like_q, int(limit)),
                ).fetchall()
            else:
                rows = conn.execute(
                    """
                    SELECT doc_id, layer, title, content, 0.0 AS rank
                    FROM mem_docs WHERE title LIKE ? OR content LIKE ?
                    ORDER BY updated_at DESC LIMIT ?
                    """,
                    (like_q, like_q, int(limit)),
                ).fetchall()
            return [dict(r) for r in rows]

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
        self.index_document(
            "active_project",
            "short_term",
            cur.get("project_name") or "active_project",
            json.dumps(cur, ensure_ascii=False),
        )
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
        self.index_document(f"pref:{key.strip()}", "episodic", key.strip(), str(value))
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
        if clean:
            self.index_document(f"rule:{abs(hash(clean)) % 10**9}", "channel_rule", "channel_rule", clean)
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
        lessons = lessons[-200:]
        _atomic_write_json(self.lessons_path, {"lessons": lessons})
        doc_id = f"lesson:{entry['category']}:{re.sub(r'[^a-z0-9]+', '_', err_clean.lower())[:40]}"
        self.index_document(doc_id, "lesson", err_clean, f"{entry['category']} | {err_clean} -> {sol_clean}")
        return entry

    def recall_lessons(self, query: str, limit: int = 5) -> List[Dict[str, Any]]:
        fts_hits = self.fts_search(query, layer="lesson", limit=limit)
        if fts_hits:
            out: List[Dict[str, Any]] = []
            all_lessons = self.get_lessons()
            by_err = {str(it.get("error_pattern", "")).lower(): it for it in all_lessons}
            for h in fts_hits:
                match = by_err.get(str(h.get("title", "")).lower())
                if match and match not in out:
                    out.append(match)
            if out:
                return out[:limit]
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
