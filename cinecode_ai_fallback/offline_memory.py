"""Persistent offline long-term memory & zero-quota prompt cache backed by SQLite FTS5.

Designed strictly for 4GB RAM / 64GB storage Android/Termux phones:
- Pure Python stdlib (`sqlite3`), zero vector DB bloat.
- Caps SQLite page cache to ~2 MB RAM (`PRAGMA cache_size = -2000`).
- Supports keyword/FTS5 search with safe fallback for Devanagari & punctuation.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import sqlite3
import time
from pathlib import Path
from typing import Any

BASE_DIR = Path(__file__).resolve().parent
DEFAULT_DB_PATH = BASE_DIR / "data" / "cinecode_memory.db"


def normalize_prompt(text: str) -> str:
    return " ".join(text.strip().lower().split())


def compute_prompt_hash(prompt: str, system_prompt: str = "", task_type: str = "general") -> str:
    payload = f"{task_type.strip().lower()}\n{normalize_prompt(system_prompt)}\n{normalize_prompt(prompt)}"
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


def _build_safe_fts_query(raw_query: str) -> str:
    tokens = re.findall(r"[\w\u0900-\u097F]+", raw_query.strip(), flags=re.UNICODE)
    cleaned = [t for t in tokens if len(t) >= 1][:12]
    if not cleaned:
        return ""
    return " OR ".join(f'"{t}"*' for t in cleaned)


class OfflineMemory:
    """SQLite + FTS5 persistent memory and offline prompt response cache."""

    def __init__(self, db_path: Path = DEFAULT_DB_PATH) -> None:
        self.db_path = Path(db_path)
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        self._fts_enabled = False
        self._conn = sqlite3.connect(str(self.db_path), timeout=10.0, check_same_thread=False)
        self._conn.row_factory = sqlite3.Row
        self._configure_and_init()

    def _configure_and_init(self) -> None:
        cur = self._conn.cursor()
        cur.execute("PRAGMA journal_mode=WAL;")
        cur.execute("PRAGMA synchronous=NORMAL;")
        cur.execute("PRAGMA temp_store=MEMORY;")
        cur.execute("PRAGMA cache_size=-2000;")  # ~2 MB max SQLite RAM cache

        cur.execute(
            """
            CREATE TABLE IF NOT EXISTS memories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                category TEXT NOT NULL DEFAULT 'general',
                title TEXT NOT NULL,
                content TEXT NOT NULL,
                tags TEXT NOT NULL DEFAULT '',
                created_at REAL NOT NULL,
                updated_at REAL NOT NULL
            )
            """
        )
        cur.execute(
            """
            CREATE TABLE IF NOT EXISTS prompt_cache (
                prompt_hash TEXT PRIMARY KEY,
                task_type TEXT NOT NULL DEFAULT 'general',
                normalized_prompt TEXT NOT NULL,
                response_text TEXT NOT NULL,
                provider_id TEXT NOT NULL,
                model TEXT NOT NULL,
                hits INTEGER NOT NULL DEFAULT 0,
                created_at REAL NOT NULL,
                updated_at REAL NOT NULL
            )
            """
        )
        cur.execute("CREATE INDEX IF NOT EXISTS idx_memories_category ON memories(category, updated_at DESC)")

        try:
            cur.execute(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS memories_fts USING fts5(
                    title,
                    content,
                    tags,
                    content='memories',
                    content_rowid='id'
                )
                """
            )
            cur.execute(
                """
                CREATE TRIGGER IF NOT EXISTS memories_ai AFTER INSERT ON memories BEGIN
                    INSERT INTO memories_fts(rowid, title, content, tags)
                    VALUES (new.id, new.title, new.content, new.tags);
                END
                """
            )
            cur.execute(
                """
                CREATE TRIGGER IF NOT EXISTS memories_ad AFTER DELETE ON memories BEGIN
                    INSERT INTO memories_fts(memories_fts, rowid, title, content, tags)
                    VALUES ('delete', old.id, old.title, old.content, old.tags);
                END
                """
            )
            cur.execute(
                """
                CREATE TRIGGER IF NOT EXISTS memories_au AFTER UPDATE ON memories BEGIN
                    INSERT INTO memories_fts(memories_fts, rowid, title, content, tags)
                    VALUES ('delete', old.id, old.title, old.content, old.tags);
                    INSERT INTO memories_fts(rowid, title, content, tags)
                    VALUES (new.id, new.title, new.content, new.tags);
                END
                """
            )
            self._fts_enabled = True
        except sqlite3.OperationalError:
            self._fts_enabled = False
        self._conn.commit()

    @property
    def fts_enabled(self) -> bool:
        return self._fts_enabled

    def close(self) -> None:
        self._conn.close()

    def __enter__(self) -> "OfflineMemory":
        return self

    def __exit__(self, *args: object) -> None:
        self.close()

    def save_memory(
        self,
        title: str,
        content: str,
        category: str = "general",
        tags: str = "",
    ) -> int:
        if not content or not content.strip():
            raise ValueError("Memory content cannot be empty")
        now = time.time()
        clean_title = (title.strip() or content.strip()[:60])
        cur = self._conn.execute(
            """
            INSERT INTO memories (category, title, content, tags, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?)
            """,
            (category.strip() or "general", clean_title, content.strip(), tags.strip(), now, now),
        )
        self._conn.commit()
        return int(cur.lastrowid)

    def search_memory(
        self,
        query: str,
        limit: int = 5,
        category: str | None = None,
    ) -> list[dict[str, Any]]:
        safe_limit = max(1, min(int(limit), 50))
        q = query.strip()
        if not q:
            return self.get_recent_context(limit=safe_limit, category=category)

        rows: list[sqlite3.Row] = []
        if self._fts_enabled:
            fts_q = _build_safe_fts_query(q)
            if fts_q:
                try:
                    if category:
                        rows = self._conn.execute(
                            """
                            SELECT m.id, m.category, m.title, m.content, m.tags, m.created_at, m.updated_at,
                                   bm25(memories_fts) AS rank
                            FROM memories_fts
                            JOIN memories m ON m.id = memories_fts.rowid
                            WHERE memories_fts MATCH ? AND m.category = ?
                            ORDER BY rank ASC, m.updated_at DESC
                            LIMIT ?
                            """,
                            (fts_q, category, safe_limit),
                        ).fetchall()
                    else:
                        rows = self._conn.execute(
                            """
                            SELECT m.id, m.category, m.title, m.content, m.tags, m.created_at, m.updated_at,
                                   bm25(memories_fts) AS rank
                            FROM memories_fts
                            JOIN memories m ON m.id = memories_fts.rowid
                            WHERE memories_fts MATCH ?
                            ORDER BY rank ASC, m.updated_at DESC
                            LIMIT ?
                            """,
                            (fts_q, safe_limit),
                        ).fetchall()
                except sqlite3.OperationalError:
                    rows = []

        if not rows:
            like_term = f"%{q}%"
            if category:
                rows = self._conn.execute(
                    """
                    SELECT id, category, title, content, tags, created_at, updated_at
                    FROM memories
                    WHERE category = ? AND (title LIKE ? OR content LIKE ? OR tags LIKE ?)
                    ORDER BY updated_at DESC
                    LIMIT ?
                    """,
                    (category, like_term, like_term, like_term, safe_limit),
                ).fetchall()
            else:
                rows = self._conn.execute(
                    """
                    SELECT id, category, title, content, tags, created_at, updated_at
                    FROM memories
                    WHERE title LIKE ? OR content LIKE ? OR tags LIKE ?
                    ORDER BY updated_at DESC
                    LIMIT ?
                    """,
                    (like_term, like_term, like_term, safe_limit),
                ).fetchall()

        return [
            {
                "id": int(r["id"]),
                "category": r["category"],
                "title": r["title"],
                "content": r["content"],
                "tags": r["tags"],
                "created_at": r["created_at"],
                "updated_at": r["updated_at"],
            }
            for r in rows
        ]

    def get_recent_context(
        self,
        limit: int = 5,
        category: str | None = None,
        max_chars: int = 2400,
    ) -> list[dict[str, Any]]:
        safe_limit = max(1, min(int(limit), 50))
        if category:
            rows = self._conn.execute(
                """
                SELECT id, category, title, content, tags, created_at, updated_at
                FROM memories
                WHERE category = ?
                ORDER BY updated_at DESC, id DESC
                LIMIT ?
                """,
                (category, safe_limit),
            ).fetchall()
        else:
            rows = self._conn.execute(
                """
                SELECT id, category, title, content, tags, created_at, updated_at
                FROM memories
                ORDER BY updated_at DESC, id DESC
                LIMIT ?
                """,
                (safe_limit,),
            ).fetchall()

        out: list[dict[str, Any]] = []
        used = 0
        for r in rows:
            item_len = len(r["title"]) + len(r["content"])
            if out and used + item_len > max_chars:
                break
            out.append(
                {
                    "id": int(r["id"]),
                    "category": r["category"],
                    "title": r["title"],
                    "content": r["content"],
                    "tags": r["tags"],
                    "created_at": r["created_at"],
                    "updated_at": r["updated_at"],
                }
            )
            used += item_len
        return out

    def format_context_block(
        self,
        limit: int = 5,
        category: str | None = None,
        max_chars: int = 1600,
    ) -> str:
        items = self.get_recent_context(limit=limit, category=category, max_chars=max_chars)
        if not items:
            return ""
        lines = ["Saved CineCode-AI local memory context:"]
        for item in items:
            lines.append(f"- [{item['category']}] {item['title']}: {item['content'][:320]}")
        return "\n".join(lines)[:max_chars]

    def delete_memory(self, memory_id: int) -> bool:
        cur = self._conn.execute("DELETE FROM memories WHERE id = ?", (int(memory_id),))
        self._conn.commit()
        return cur.rowcount > 0

    def get_cached_response(
        self,
        prompt: str,
        system_prompt: str = "",
        task_type: str = "general",
        max_age_seconds: float | None = None,
    ) -> dict[str, Any] | None:
        key = compute_prompt_hash(prompt, system_prompt=system_prompt, task_type=task_type)
        row = self._conn.execute(
            """
            SELECT prompt_hash, task_type, response_text, provider_id, model, hits, created_at, updated_at
            FROM prompt_cache
            WHERE prompt_hash = ?
            """,
            (key,),
        ).fetchone()
        if row is None:
            return None
        if max_age_seconds is not None and (time.time() - float(row["updated_at"])) > max_age_seconds:
            return None
        self._conn.execute(
            "UPDATE prompt_cache SET hits = hits + 1 WHERE prompt_hash = ?",
            (key,),
        )
        self._conn.commit()
        return {
            "prompt_hash": row["prompt_hash"],
            "task_type": row["task_type"],
            "text": row["response_text"],
            "provider_id": row["provider_id"],
            "model": row["model"],
            "hits": int(row["hits"]) + 1,
            "updated_at": row["updated_at"],
        }

    def save_cached_response(
        self,
        prompt: str,
        response_text: str,
        provider_id: str,
        model: str,
        system_prompt: str = "",
        task_type: str = "general",
    ) -> str:
        if not response_text or not response_text.strip():
            return ""
        key = compute_prompt_hash(prompt, system_prompt=system_prompt, task_type=task_type)
        now = time.time()
        self._conn.execute(
            """
            INSERT INTO prompt_cache
                (prompt_hash, task_type, normalized_prompt, response_text, provider_id, model, hits, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?)
            ON CONFLICT(prompt_hash) DO UPDATE SET
                response_text = excluded.response_text,
                provider_id = excluded.provider_id,
                model = excluded.model,
                updated_at = excluded.updated_at
            """,
            (key, task_type.strip().lower(), normalize_prompt(prompt)[:500], response_text.strip(), provider_id, model, now, now),
        )
        self._conn.commit()
        return key

    def clear_cache(self) -> int:
        cur = self._conn.execute("DELETE FROM prompt_cache")
        self._conn.commit()
        return int(cur.rowcount)

    def stats(self) -> dict[str, Any]:
        mem_count = int(self._conn.execute("SELECT COUNT(*) FROM memories").fetchone()[0])
        cache_count = int(self._conn.execute("SELECT COUNT(*) FROM prompt_cache").fetchone()[0])
        cache_hits = int(self._conn.execute("SELECT COALESCE(SUM(hits), 0) FROM prompt_cache").fetchone()[0])
        db_bytes = self.db_path.stat().st_size if self.db_path.is_file() else 0
        return {
            "db_path": str(self.db_path),
            "fts5_enabled": self._fts_enabled,
            "memories": mem_count,
            "cached_prompts": cache_count,
            "total_cache_hits": cache_hits,
            "db_size_bytes": db_bytes,
        }


def main() -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI Persistent Offline SQLite Memory (FTS5)")
    parser.add_argument("--db", type=Path, default=DEFAULT_DB_PATH)
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_save = sub.add_parser("save", help="Save a memory record")
    p_save.add_argument("--title", required=True)
    p_save.add_argument("--content", required=True)
    p_save.add_argument("--category", default="general")
    p_save.add_argument("--tags", default="")

    p_search = sub.add_parser("search", help="Search memories using FTS5")
    p_search.add_argument("query")
    p_search.add_argument("--limit", type=int, default=5)
    p_search.add_argument("--category", default=None)

    p_recent = sub.add_parser("recent", help="Fetch recent memory records")
    p_recent.add_argument("--limit", type=int, default=5)
    p_recent.add_argument("--category", default=None)

    sub.add_parser("stats", help="Show database stats")
    sub.add_parser("clear-cache", help="Clear prompt response cache")

    args = parser.parse_args()
    with OfflineMemory(db_path=args.db) as mem:
        if args.cmd == "save":
            mid = mem.save_memory(args.title, args.content, args.category, args.tags)
            print(json.dumps({"ok": True, "id": mid}, ensure_ascii=False))
        elif args.cmd == "search":
            print(json.dumps(mem.search_memory(args.query, args.limit, args.category), indent=2, ensure_ascii=False))
        elif args.cmd == "recent":
            print(json.dumps(mem.get_recent_context(args.limit, args.category), indent=2, ensure_ascii=False))
        elif args.cmd == "stats":
            print(json.dumps(mem.stats(), indent=2, ensure_ascii=False))
        elif args.cmd == "clear-cache":
            print(json.dumps({"ok": True, "deleted": mem.clear_cache()}))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
