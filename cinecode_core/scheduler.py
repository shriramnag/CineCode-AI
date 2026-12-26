"""Lightweight Task & Video-Idea Scheduler for CineCode-AI (no heavy daemon).

Stores simple recurring/one-shot tasks (e.g., daily video idea draft, weekly backup
reminder, cache check) in SQLite (`scheduler.db`, ignored by git).
Pure Python standard library only.
"""

from __future__ import annotations

import sqlite3
import time
import uuid
from dataclasses import dataclass
from pathlib import Path
from typing import Callable, List, Optional

DEFAULT_SCHEDULER_DB = Path.home() / ".config" / "cinecode" / "memory" / "scheduler.db"


@dataclass
class ScheduledTask:
    task_id: str
    title: str
    task_type: str
    interval_seconds: int
    next_run_at: float
    payload: str
    enabled: bool


class LightweightScheduler:
    def __init__(
        self,
        db_path: Path | str = DEFAULT_SCHEDULER_DB,
        clock: Optional[Callable[[], float]] = None,
    ) -> None:
        self.db_path = Path(db_path)
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        self._clock = clock or time.time
        with sqlite3.connect(str(self.db_path)) as conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS tasks (
                    task_id TEXT PRIMARY KEY,
                    title TEXT NOT NULL,
                    task_type TEXT NOT NULL,
                    interval_seconds INTEGER NOT NULL DEFAULT 0,
                    next_run_at REAL NOT NULL,
                    payload TEXT NOT NULL DEFAULT '',
                    enabled INTEGER NOT NULL DEFAULT 1
                )
                """
            )
            conn.commit()

    def schedule_task(
        self,
        title: str,
        task_type: str,
        delay_seconds: int = 0,
        interval_seconds: int = 0,
        payload: str = "",
    ) -> ScheduledTask:
        task_id = f"task_{uuid.uuid4().hex[:8]}"
        next_at = float(self._clock()) + max(0, int(delay_seconds))
        with sqlite3.connect(str(self.db_path)) as conn:
            conn.execute(
                """
                INSERT INTO tasks (task_id, title, task_type, interval_seconds, next_run_at, payload, enabled)
                VALUES (?, ?, ?, ?, ?, ?, 1)
                """,
                (task_id, title.strip(), task_type.strip(), max(0, int(interval_seconds)), next_at, payload),
            )
            conn.commit()
        return ScheduledTask(task_id, title.strip(), task_type.strip(), max(0, int(interval_seconds)), next_at, payload, True)

    def due_tasks(self) -> List[ScheduledTask]:
        now = float(self._clock())
        with sqlite3.connect(str(self.db_path)) as conn:
            rows = conn.execute(
                """
                SELECT task_id, title, task_type, interval_seconds, next_run_at, payload, enabled
                FROM tasks WHERE enabled = 1 AND next_run_at <= ? ORDER BY next_run_at ASC
                """,
                (now,),
            ).fetchall()
        return [ScheduledTask(r[0], r[1], r[2], int(r[3]), float(r[4]), r[5], bool(r[6])) for r in rows]

    def mark_executed(self, task_id: str) -> None:
        now = float(self._clock())
        with sqlite3.connect(str(self.db_path)) as conn:
            row = conn.execute("SELECT interval_seconds FROM tasks WHERE task_id = ?", (task_id,)).fetchone()
            if not row:
                return
            interval = int(row[0])
            if interval > 0:
                conn.execute("UPDATE tasks SET next_run_at = ? WHERE task_id = ?", (now + interval, task_id))
            else:
                conn.execute("UPDATE tasks SET enabled = 0 WHERE task_id = ?", (task_id,))
            conn.commit()
