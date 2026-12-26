"""Offline unit tests for cinecode_job_queue/job_queue.py."""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

_ROOT = Path(__file__).resolve().parent.parent.parent
sys.path.insert(0, str(_ROOT))
from cinecode_cloud_gpu.provider_router import CloudGpuRouter  # noqa: E402
from cinecode_job_queue.job_queue import JobQueue  # noqa: E402


class TestJobQueue(unittest.TestCase):
    def test_retry_backoff_failover_and_auto_clean(self) -> None:
        now = [2000.0]
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            cache_dir = root / "temp_edit_cache"
            cache_dir.mkdir()
            (cache_dir / "scene_1.mp3").write_bytes(b"audio-bytes")

            router = CloudGpuRouter(
                env_path=root / "none.env",
                kaggle_env_path=root / "none2.env",
                clock=lambda: now[0],
            )
            q = JobQueue(
                db_path=root / "jobs.db",
                temp_cache_dir=cache_dir,
                router=router,
                base_delay_s=2.0,
                clock=lambda: now[0],
            )

            job = q.enqueue(
                "Haunted haveli corridor, 480p 5s",
                preferred_provider="kaggle_t4x2",
                max_retries=2,
                explicit_chain=["kaggle_t4x2", "google_colab"],
            )
            self.assertEqual(job.status, "pending")
            self.assertTrue(job.gpu_shutdown_required)

            # Claim and fail with retryable transient error -> exponential backoff
            claimed = q.claim_next_ready()
            assert claimed is not None
            self.assertEqual(claimed.attempts, 1)
            retried = q.mark_failure(claimed.job_id, "tunnel dropped", retryable=True)
            self.assertEqual(retried.status, "retrying")
            self.assertEqual(retried.next_retry_at, 2002.0)

            # Before backoff expires it cannot be claimed
            self.assertIsNone(q.claim_next_ready())

            # Advance clock, fail with failover -> instantly switches to google_colab
            now[0] += 5.0
            claimed2 = q.claim_next_ready()
            assert claimed2 is not None
            sw = q.mark_failure(claimed2.job_id, "HTTP 429 quota", retryable=True, failover_provider=True, cooldown_s=60)
            self.assertEqual(sw.active_provider, "google_colab")
            self.assertEqual(sw.status, "retrying")

            # Finish job -> cache auto-cleaned & shutdown warning preserved until confirmed
            claimed3 = q.claim_next_ready()
            assert claimed3 is not None
            done = q.mark_done(claimed3.job_id, output_path="/tmp/out.mp4", gpu_shutdown_confirmed=False)
            self.assertEqual(done.status, "done")
            self.assertEqual(done.last_error, "PENDING_GPU_SHUTDOWN_CONFIRMATION")
            self.assertFalse(cache_dir.exists())

            # Confirm mandatory GPU shutdown
            confirmed = q.confirm_gpu_shutdown(done.job_id)
            self.assertTrue(confirmed.gpu_shutdown_confirmed)
            self.assertEqual(confirmed.last_error, "")

            # Export JSON snapshot
            snap = q.export_json(root / "jobs.json")
            data = json.loads(snap.read_text(encoding="utf-8"))
            self.assertEqual(len(data), 1)
            self.assertEqual(data[0]["active_provider"], "google_colab")

    def test_non_retryable_failure_cleans_cache(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            cache_dir = root / "temp_edit_cache"
            cache_dir.mkdir()
            (cache_dir / "clip.mp4").write_bytes(b"temp")
            q = JobQueue(db_path=root / "jobs.db", temp_cache_dir=cache_dir)
            job = q.enqueue("test", explicit_chain=["google_flow"])
            q.claim_next_ready()
            failed = q.mark_failure(job.job_id, "bad prompt", retryable=False)
            self.assertEqual(failed.status, "failed")
            self.assertFalse(cache_dir.exists())


if __name__ == "__main__":
    unittest.main()
