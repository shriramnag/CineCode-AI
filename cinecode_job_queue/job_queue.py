"""Lightweight SQLite + JSON Auto-Retry Job Queue for CineCode-AI (Phase 1).

Features:
  - Tiny footprint (`sqlite3` stdlib, zero external deps) for 4GB RAM Android/Termux.
  - Persistent states: `pending` -> `running` -> `retrying` -> `done` / `failed` / `cancelled`.
  - Exponential backoff retry on HTTP 429, tunnel drops, cold starts, or network errors.
  - Automatic provider failover across `CloudGpuRouter.choose_provider_chain()`.
  - Mandatory GPU shutdown tracking (`gpu_shutdown_confirmed`) for Kaggle/Colab jobs.
  - Automatic `temp_edit_cache/` cleanup hook when a job finishes (or fails permanently).
"""

from __future__ import annotations

import argparse
import contextlib
import json
import os
import shutil
import sqlite3
import sys
import time
import uuid
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional

_ROOT = Path(__file__).resolve().parent.parent
if str(_ROOT) not in sys.path:
    sys.path.insert(0, str(_ROOT))

from cinecode_cloud_gpu.provider_router import CloudGpuRouter  # noqa: E402

DEFAULT_DB_PATH = Path(__file__).resolve().parent / "temp_jobs" / "cinecode_jobs.db"
DEFAULT_TEMP_CACHE_DIR = _ROOT / "cinecode_free_assets" / "temp_edit_cache"
VALID_STATUSES = ("pending", "running", "retrying", "done", "failed", "cancelled")


@dataclass
class JobRecord:
    job_id: str
    prompt: str
    preferred_provider: str
    active_provider: str
    provider_chain: List[str]
    status: str
    attempts: int
    max_retries: int
    next_retry_at: float
    last_error: str
    output_path: str
    gpu_shutdown_required: bool
    gpu_shutdown_confirmed: bool
    created_at: float
    updated_at: float


class JobQueue:
    """SQLite-backed auto-retry queue with failover and temp cache auto-clean."""

    def __init__(
        self,
        db_path: Path | str = DEFAULT_DB_PATH,
        temp_cache_dir: Path | str = DEFAULT_TEMP_CACHE_DIR,
        router: Optional[CloudGpuRouter] = None,
        base_delay_s: float = 2.0,
        max_delay_s: float = 60.0,
        clock: Optional[Callable[[], float]] = None,
    ) -> None:
        self.db_path = Path(db_path)
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        self.temp_cache_dir = Path(temp_cache_dir)
        self.router = router or CloudGpuRouter()
        self.base_delay_s = float(base_delay_s)
        self.max_delay_s = float(max_delay_s)
        self._clock = clock or time.time
        self._init_db()

    def _connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(str(self.db_path))
        conn.row_factory = sqlite3.Row
        return conn

    def _init_db(self) -> None:
        with self._connect() as conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS jobs (
                    job_id TEXT PRIMARY KEY,
                    prompt TEXT NOT NULL,
                    preferred_provider TEXT NOT NULL,
                    active_provider TEXT NOT NULL,
                    provider_chain_json TEXT NOT NULL,
                    status TEXT NOT NULL,
                    attempts INTEGER NOT NULL DEFAULT 0,
                    max_retries INTEGER NOT NULL DEFAULT 3,
                    next_retry_at REAL NOT NULL DEFAULT 0,
                    last_error TEXT NOT NULL DEFAULT '',
                    output_path TEXT NOT NULL DEFAULT '',
                    gpu_shutdown_required INTEGER NOT NULL DEFAULT 0,
                    gpu_shutdown_confirmed INTEGER NOT NULL DEFAULT 0,
                    created_at REAL NOT NULL,
                    updated_at REAL NOT NULL
                )
                """
            )
            conn.commit()

    def _row_to_job(self, row: sqlite3.Row) -> JobRecord:
        return JobRecord(
            job_id=row["job_id"],
            prompt=row["prompt"],
            preferred_provider=row["preferred_provider"],
            active_provider=row["active_provider"],
            provider_chain=json.loads(row["provider_chain_json"]),
            status=row["status"],
            attempts=int(row["attempts"]),
            max_retries=int(row["max_retries"]),
            next_retry_at=float(row["next_retry_at"]),
            last_error=row["last_error"],
            output_path=row["output_path"],
            gpu_shutdown_required=bool(row["gpu_shutdown_required"]),
            gpu_shutdown_confirmed=bool(row["gpu_shutdown_confirmed"]),
            created_at=float(row["created_at"]),
            updated_at=float(row["updated_at"]),
        )

    def enqueue(
        self,
        prompt: str,
        preferred_provider: str = "both",
        max_retries: int = 3,
        needs_voice_clone_or_ref: bool = False,
        explicit_chain: Optional[List[str]] = None,
    ) -> JobRecord:
        chain = list(explicit_chain) if explicit_chain else self.router.choose_provider_chain(
            preferred=preferred_provider,
            needs_voice_clone_or_ref=needs_voice_clone_or_ref,
        )
        if not chain:
            raise RuntimeError("No eligible cloud GPU provider available (all in cooldown).")
        now = float(self._clock())
        active = chain[0]
        shutdown_req = self.router.get_spec(active).requires_gpu_shutdown
        job_id = f"job_{uuid.uuid4().hex[:10]}"
        with self._connect() as conn:
            conn.execute(
                """
                INSERT INTO jobs (
                    job_id, prompt, preferred_provider, active_provider, provider_chain_json,
                    status, attempts, max_retries, next_retry_at, last_error, output_path,
                    gpu_shutdown_required, gpu_shutdown_confirmed, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, 'pending', 0, ?, 0, '', '', ?, 0, ?, ?)
                """,
                (
                    job_id,
                    prompt.strip(),
                    preferred_provider,
                    active,
                    json.dumps(chain),
                    int(max_retries),
                    int(shutdown_req),
                    now,
                    now,
                ),
            )
            conn.commit()
        return self.get_job(job_id)

    def get_job(self, job_id: str) -> JobRecord:
        with self._connect() as conn:
            row = conn.execute("SELECT * FROM jobs WHERE job_id = ?", (job_id,)).fetchone()
        if row is None:
            raise KeyError(f"Job not found: {job_id}")
        return self._row_to_job(row)

    def list_jobs(self, status: Optional[str] = None) -> List[JobRecord]:
        with self._connect() as conn:
            if status:
                rows = conn.execute(
                    "SELECT * FROM jobs WHERE status = ? ORDER BY created_at DESC", (status,)
                ).fetchall()
            else:
                rows = conn.execute("SELECT * FROM jobs ORDER BY created_at DESC").fetchall()
        return [self._row_to_job(r) for r in rows]

    def claim_next_ready(self) -> Optional[JobRecord]:
        now = float(self._clock())
        with self._connect() as conn:
            row = conn.execute(
                """
                SELECT * FROM jobs
                WHERE status IN ('pending', 'retrying') AND next_retry_at <= ?
                ORDER BY created_at ASC LIMIT 1
                """,
                (now,),
            ).fetchone()
            if row is None:
                return None
            attempts = int(row["attempts"]) + 1
            conn.execute(
                "UPDATE jobs SET status = 'running', attempts = ?, updated_at = ? WHERE job_id = ?",
                (attempts, now, row["job_id"]),
            )
            conn.commit()
        return self.get_job(row["job_id"])

    def cleanup_temp_cache(self) -> int:
        if not self.temp_cache_dir.exists():
            return 0
        freed = 0
        for root, _, files in os.walk(self.temp_cache_dir):
            for name in files:
                with contextlib.suppress(OSError):
                    freed += (Path(root) / name).stat().st_size
        shutil.rmtree(self.temp_cache_dir, ignore_errors=True)
        return freed

    def mark_done(
        self,
        job_id: str,
        output_path: str = "",
        gpu_shutdown_confirmed: bool = False,
        auto_clean_cache: bool = True,
    ) -> JobRecord:
        job = self.get_job(job_id)
        now = float(self._clock())
        # Keep unconfirmed shutdown loudly visible for Kaggle/Colab jobs
        note = ""
        if job.gpu_shutdown_required and not gpu_shutdown_confirmed:
            note = "PENDING_GPU_SHUTDOWN_CONFIRMATION"
        with self._connect() as conn:
            conn.execute(
                """
                UPDATE jobs
                SET status = 'done', output_path = ?, gpu_shutdown_confirmed = ?,
                    last_error = ?, updated_at = ?
                WHERE job_id = ?
                """,
                (output_path, int(gpu_shutdown_confirmed), note, now, job_id),
            )
            conn.commit()
        if auto_clean_cache:
            self.cleanup_temp_cache()
        return self.get_job(job_id)

    def confirm_gpu_shutdown(self, job_id: str) -> JobRecord:
        now = float(self._clock())
        with self._connect() as conn:
            conn.execute(
                "UPDATE jobs SET gpu_shutdown_confirmed = 1, last_error = '', updated_at = ? WHERE job_id = ?",
                (now, job_id),
            )
            conn.commit()
        return self.get_job(job_id)

    def compute_backoff_s(self, attempts: int) -> float:
        return min(self.max_delay_s, self.base_delay_s * (2 ** max(0, attempts - 1)))

    def mark_failure(
        self,
        job_id: str,
        error: str,
        retryable: bool = True,
        failover_provider: bool = False,
        cooldown_s: Optional[int] = None,
        auto_clean_on_final: bool = True,
    ) -> JobRecord:
        job = self.get_job(job_id)
        now = float(self._clock())
        next_provider = job.active_provider
        if failover_provider:
            self.router.mark_cooldown(job.active_provider, seconds=cooldown_s)
            candidates = [p for p in job.provider_chain if p != job.active_provider and not self.router.is_in_cooldown(p)]
            if candidates:
                next_provider = candidates[0]

        can_retry = retryable and (
            job.attempts <= job.max_retries or (failover_provider and next_provider != job.active_provider)
        )
        if can_retry:
            delay = 0.0 if (failover_provider and next_provider != job.active_provider) else self.compute_backoff_s(job.attempts)
            shutdown_req = self.router.get_spec(next_provider).requires_gpu_shutdown
            with self._connect() as conn:
                conn.execute(
                    """
                    UPDATE jobs
                    SET status = 'retrying', active_provider = ?, next_retry_at = ?,
                        last_error = ?, gpu_shutdown_required = ?, updated_at = ?
                    WHERE job_id = ?
                    """,
                    (next_provider, now + delay, error[:500], int(shutdown_req), now, job_id),
                )
                conn.commit()
        else:
            with self._connect() as conn:
                conn.execute(
                    "UPDATE jobs SET status = 'failed', last_error = ?, updated_at = ? WHERE job_id = ?",
                    (error[:500], now, job_id),
                )
                conn.commit()
            if auto_clean_on_final:
                self.cleanup_temp_cache()
        return self.get_job(job_id)

    def export_json(self, out_path: Path | str) -> Path:
        dest = Path(out_path)
        dest.parent.mkdir(parents=True, exist_ok=True)
        payload = [asdict(j) for j in self.list_jobs()]
        dest.write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        return dest


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI Auto-Retry Job Queue")
    parser.add_argument("--db", default=str(DEFAULT_DB_PATH))
    sub = parser.add_subparsers(dest="cmd", required=True)
    p_add = sub.add_parser("add")
    p_add.add_argument("prompt")
    p_add.add_argument("--provider", default="both")
    sub.add_parser("list")
    sub.add_parser("clean-cache")
    args = parser.parse_args(argv)
    q = JobQueue(db_path=args.db)
    if args.cmd == "add":
        print(json.dumps(asdict(q.enqueue(args.prompt, preferred_provider=args.provider)), ensure_ascii=False, indent=2))
        return 0
    if args.cmd == "list":
        print(json.dumps([asdict(j) for j in q.list_jobs()], ensure_ascii=False, indent=2))
        return 0
    if args.cmd == "clean-cache":
        print(json.dumps({"cleaned": True, "bytes_freed": q.cleanup_temp_cache()}))
        return 0
    return 1


if __name__ == "__main__":
    sys.exit(main())
