"""Offline unit tests for cinecode_core (Identity, 3-Layer Memory + FTS5, Critic, Scheduler, Checkpointing, Approval Gate)."""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import critic_agent as ca  # noqa: E402
import identity_guard as ig  # noqa: E402
import memory_manager as mm  # noqa: E402
import scheduler as sc  # noqa: E402
import studio_orchestrator as so  # noqa: E402


class TestCineCodeCore(unittest.TestCase):
    def test_immutable_identity_and_integrity(self) -> None:
        ident = ig.load_identity()
        self.assertEqual(ident.project_name, "CineCode-AI")
        self.assertEqual(ident.creator_name_en, "Shriram Nag")
        self.assertEqual(ident.creator_handle, "shriramnag")
        self.assertIn("श्री राम नाग", ident.response_hi)

        with self.assertRaises(RuntimeError):
            ig.load_identity(expected_sha256="0" * 64)

        with tempfile.TemporaryDirectory() as td:
            bad = Path(td) / "identity_core.json"
            bad.write_text(
                json.dumps({"immutable": True, "creator": {"name_en": "Someone Else", "handle": "x"}}),
                encoding="utf-8",
            )
            with self.assertRaises(RuntimeError):
                ig.load_identity(bad)

    def test_three_layer_memory_and_fts5_search(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            mgr = mm.MemoryManager(memory_dir=Path(td) / "mem")
            mgr.update_active_project({"project_name": "Kailash Short", "provider": "kaggle_t4x2"})
            mgr.set_preference("subtitles_default", "off_opt_in")
            mgr.add_channel_rule("Keep 9:16 visual frames clean without burned subtitles.")
            mgr.record_lesson("Maven HTTP 429 on Gradle classpath", "Rerun failed CI job once cooled down.", category="ci")
            mgr.index_document("script_01", "script", "कैलाश रहस्य", "रात के तीन बजे बर्फ पर चमकती नीली रोशनी दिखी।")

            self.assertTrue(mgr._fts_enabled)
            hits = mgr.fts_search("maven 429")
            self.assertEqual(len(hits), 1)
            self.assertEqual(hits[0]["layer"], "lesson")

            hi_hits = mgr.fts_search("कैलाश")
            self.assertEqual(len(hi_hits), 1)
            self.assertEqual(hi_hits[0]["doc_id"], "script_01")

    def test_critic_agent_checks(self) -> None:
        critic = ca.CriticAgent()
        bad = critic.review_script("चलिए शुरू करते हैं। आज 1947 की कहानी है।")
        self.assertFalse(bad.passed)
        self.assertIn("raw_digits_in_tts", bad.issues)
        self.assertIn("missing_fact_check_note", bad.issues)

        good = critic.review_script(
            "[गंभीर] आधी रात का सन्नाटा अचानक शंख की गूँज से टूट गया। [pause]\n\n"
            "[धीमा] सन् उन्नीस सौ सैंतालीस की उस रात हवा ठहरी हुई थी।\n\n"
            "फ़ैक्ट-चेक नोट: स्रोत: राष्ट्रीय अभिलेखागार"
        )
        self.assertTrue(good.passed, good.issues)

        bad_plan = critic.review_video_plan({"provider": "kaggle_t4x2", "gpu_shutdown_step": False})
        self.assertFalse(bad_plan.passed)
        self.assertIn("missing_gpu_shutdown_step", bad_plan.issues)

    def test_scheduler_due_and_repeat(self) -> None:
        now = [5000.0]
        with tempfile.TemporaryDirectory() as td:
            sched = sc.LightweightScheduler(db_path=Path(td) / "sched.db", clock=lambda: now[0])
            t1 = sched.schedule_task("Daily Idea Draft", "idea_draft", delay_seconds=10, interval_seconds=86400)
            self.assertEqual(sched.due_tasks(), [])
            now[0] += 15.0
            due = sched.due_tasks()
            self.assertEqual(len(due), 1)
            sched.mark_executed(t1.task_id)
            self.assertEqual(sched.due_tasks(), [])

    def test_orchestrator_checkpoints_approval_and_registry(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            mem_dir = Path(td) / "mem"
            mgr = mm.MemoryManager(memory_dir=mem_dir)
            orch = so.StudioOrchestrator(memory=mgr, checkpoint_db=mem_dir / "cp.db")

            # Durable checkpoint save / reload / clear
            orch.save_checkpoint("run_1", "step_script_done", {"scenes": 4})
            cp = orch.load_checkpoint("run_1")
            assert cp is not None
            self.assertEqual(cp["step_name"], "step_script_done")
            self.assertEqual(cp["state"]["scenes"], 4)
            orch.clear_checkpoint("run_1")
            self.assertIsNone(orch.load_checkpoint("run_1"))

            # Human-in-the-Loop Approval Gate
            req, _ = orch.requires_approval("publish_video")
            self.assertTrue(req)
            req_main, _ = orch.requires_approval("modify_main_branch")
            self.assertTrue(req_main)
            req_safe, _ = orch.requires_approval("draft_outline")
            self.assertFalse(req_safe)

            # Model registry secret guard
            with self.assertRaises(ValueError):
                orch.register_custom_model("chat_reasoning", {"id": "future_agi", "api_key": "leaked"})


if __name__ == "__main__":
    unittest.main()
