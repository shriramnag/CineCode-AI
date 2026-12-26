"""Offline unit tests for cinecode_core (Identity, 3-Layer Memory, Model Registry, Orchestrator)."""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import identity_guard as ig  # noqa: E402
import memory_manager as mm  # noqa: E402
import studio_orchestrator as so  # noqa: E402


class TestCineCodeCore(unittest.TestCase):
    def test_immutable_identity_and_integrity(self) -> None:
        ident = ig.load_identity()
        self.assertEqual(ident.project_name, "CineCode-AI")
        self.assertEqual(ident.creator_name_en, "Shriram Nag")
        self.assertEqual(ident.creator_handle, "shriramnag")
        self.assertIn("श्री राम नाग", ident.response_hi)

        # Tampered hash must raise
        with self.assertRaises(RuntimeError):
            ig.load_identity(expected_sha256="0" * 64)

        # Tampered creator name must raise
        with tempfile.TemporaryDirectory() as td:
            bad = Path(td) / "identity_core.json"
            bad.write_text(
                json.dumps({"immutable": True, "creator": {"name_en": "Someone Else", "handle": "x"}}),
                encoding="utf-8",
            )
            with self.assertRaises(RuntimeError):
                ig.load_identity(bad)

        hdr = ig.build_identity_prompt_header("writer", ident)
        self.assertIn("श्री राम नाग", hdr)
        self.assertIn("Shriram Nag", hdr)

    def test_three_layer_memory_and_lesson_recall(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            mgr = mm.MemoryManager(memory_dir=Path(td) / "mem")
            mgr.update_active_project({"project_name": "Kailash Short", "provider": "kaggle_t4x2"})
            mgr.set_preference("subtitles_default", "off_opt_in")
            mgr.add_channel_rule("Keep 9:16 visual frames clean without burned subtitles.")
            mgr.record_lesson("Maven HTTP 429 on Gradle classpath", "Rerun failed CI job once cooled down.", category="ci")
            mgr.record_lesson("Zip-Slip attack vector", "Validate canonical target path inside root.", category="security")

            self.assertEqual(mgr.get_active_project()["project_name"], "Kailash Short")
            self.assertEqual(mgr.get_episodic()["preferences"]["subtitles_default"], "off_opt_in")
            hits = mgr.recall_lessons("maven 429 gradle")
            self.assertEqual(len(hits), 1)
            self.assertIn("Rerun", hits[0]["solution"])

            ctx = mgr.build_context("maven 429")
            self.assertIn("Kailash Short", ctx)
            self.assertIn("off_opt_in", ctx)
            self.assertIn("Rerun", ctx)

    def test_orchestrator_prompt_registry_and_sandbox(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            mgr = mm.MemoryManager(memory_dir=Path(td) / "mem")
            orch = so.StudioOrchestrator(memory=mgr)

            # All 5 roles assemble prompt with immutable identity at top
            for role in ("writer", "director", "editor", "sound", "coder"):
                prompt = orch.build_agent_prompt(role, f"Do {role} task")
                self.assertTrue(prompt.startswith("[IMMUTABLE IDENTITY"))
                self.assertIn("Shriram Nag", prompt)
                self.assertIn("Draft Session off", prompt)

            # Model registry lookup + secret rejection
            self.assertEqual(orch.select_model("chat_reasoning")["id"], "google_antigravity")
            self.assertEqual(orch.select_model("video_generation")["id"], "google_flow")
            with self.assertRaises(ValueError):
                orch.register_custom_model("chat_reasoning", {"id": "future_agi", "api_key": "leaked"})
            updated = orch.register_custom_model("chat_reasoning", {"id": "future_agi_2050", "enabled": True, "priority": 0})
            self.assertTrue(any(m["id"] == "future_agi_2050" for m in updated))

            # Sandbox blocks destructive main push
            ok_bad, _ = orch.check_sandbox_command("git push --force origin main")
            self.assertFalse(ok_bad)
            ok_good, _ = orch.check_sandbox_command("python3 -m unittest")
            self.assertTrue(ok_good)


if __name__ == "__main__":
    unittest.main()
