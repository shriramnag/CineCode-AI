"""Offline unit tests for 4-role Autonomous Pipeline, ProjectMemoryStore, and GoalRunner."""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parent.parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from cinecode_core.autonomous_pipeline import run_4_role_pipeline
from cinecode_core.goal_runner import GoalRunner
from cinecode_core.project_memory import ProjectMemoryStore


class AutonomousMultiAgentTest(unittest.TestCase):
    def test_project_memory_persists_hooks_and_pronunciation_fixes(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            store = ProjectMemoryStore(Path(tmp) / "project_memory.json")
            store.record_video_outcome(
                channel_id="mahapauranik",
                category="mythology_documentary",
                tone_profile="serious_calm",
                hook="क्या आप जानते हैं काशी के इस रहस्य के बारे में?",
                summary="काशी रहस्य वीडियो",
                voice_provider="kikivoice",
                pronunciation_fixes={"AI": "ए आई"},
            )
            self.assertTrue(store.is_hook_duplicate("mahapauranik", "क्या आप जानते हैं काशी के इस रहस्य के बारे में?"))
            self.assertFalse(store.is_hook_duplicate("mahapauranik", "हिमालय की चोटी पर मिला एक प्राचीन संदेश"))
            self.assertEqual(store.apply_pronunciation_fixes("mahapauranik", "नया AI युग"), "नया ए आई युग")

    def test_four_role_pipeline_passes_clean_script_and_blocks_duplicate_hook(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            store = ProjectMemoryStore(Path(tmp) / "project_memory.json")
            script = (
                "क्या समय वाकई उल्टा चल सकता है?\n"
                "[tone: serious] [pause: 0.8s] 1947 के बाद इतिहास ने एक नया मोड़ लिया। "
                "[BGM: धीमा तानपूरा] इस घटना ने सबको सोचने पर मजबूर कर दिया।\n"
                "फ़ैक्ट-चेक नोट: मुख्य स्रोत ऐतिहासिक अभिलेख हैं।"
            )
            res1 = run_4_role_pipeline(
                topic="भारतीय इतिहास रहस्य डॉक्यूमेंट्री",
                raw_script=script,
                channel_id="doc_ch",
                memory_store=store,
                kikivoice_remaining_chars=10,  # forces Colab fallback
            )
            self.assertTrue(res1.passed, f"Unexpected issues: {res1.critic_report.issues}")
            self.assertTrue(res1.memory_updated)
            self.assertEqual(res1.research.category, "mythology_documentary")
            self.assertTrue(res1.voice_plan.uses_colab)
            self.assertIn("Disconnect and delete runtime", res1.shutdown_reminder)
            self.assertIn("उन्नीस सौ सैंतालीस", res1.directed.cleaned_script)
            self.assertTrue(res1.directed.bgm_sfx_cues)

            # Second run with the exact same hook must be rejected by Critic anti-repeat gate.
            res2 = run_4_role_pipeline(
                topic="भारतीय इतिहास रहस्य डॉक्यूमेंट्री भाग दो",
                raw_script=script,
                channel_id="doc_ch",
                memory_store=store,
            )
            self.assertFalse(res2.passed)
            self.assertIn("duplicate_hook_in_project_memory", res2.critic_report.issues)

    def test_goal_runner_self_heals_minor_error_and_stops_on_captcha(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            cp = Path(tmp) / "goal_checkpoint.json"
            runner = GoalRunner(checkpoint_path=cp, max_retries=3)
            state_box = {"fixed": False}

            def executor(step):
                if step.step_id == "clean" and not state_box["fixed"]:
                    return False, "raw_digits_in_tts"
                return True, "ok"

            def healer(step, err):
                if err == "raw_digits_in_tts":
                    state_box["fixed"] = True
                    return True, "digits converted to Hindi words"
                return False, ""

            res = runner.run(
                goal="Hindi Short Video Ready",
                step_titles=[("research", "रिसर्च"), ("clean", "स्क्रिप्ट सफ़ाई"), ("critic", "क्रिटिक जाँच")],
                executor=executor,
                healer=healer,
            )
            self.assertTrue(res.is_complete)
            self.assertEqual(res.steps[1].status, "healed")
            self.assertEqual(res.steps[1].attempts, 2)
            self.assertTrue(cp.exists())

            # Captcha must halt immediately without burning retries.
            res_cap = runner.run(
                goal="Generate Clip",
                step_titles=[("gen", "वीडियो जनरेट")],
                executor=lambda _s: (False, "captcha detected on page"),
                healer=lambda _s, _e: (True, "should never run"),
            )
            self.assertFalse(res_cap.is_complete)
            self.assertEqual(res_cap.steps[0].status, "needs_user")
            self.assertEqual(res_cap.steps[0].attempts, 1)


if __name__ == "__main__":
    unittest.main()
