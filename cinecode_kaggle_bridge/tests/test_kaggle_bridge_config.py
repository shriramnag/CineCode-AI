"""Unit tests for cinecode_kaggle_bridge/kaggle_bridge_config.py."""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import kaggle_bridge_config as kbc  # noqa: E402


class TestKaggleBridgeConfig(unittest.TestCase):
    def test_no_personal_profile_hardcoded(self) -> None:
        self.assertEqual(kbc.DEFAULT_KAGGLE_ENTRY_URL, "https://www.kaggle.com/code")
        skill_text = (kbc.TEMPLATES_DIR.parent / "SKILL.md").read_text(encoding="utf-8")
        self.assertNotIn("kaggle.com/shriramnag", skill_text.lower())
        self.assertIn("Draft Session off", skill_text)

    def test_validate_kaggle_url(self) -> None:
        self.assertEqual(kbc.validate_kaggle_url(""), "https://www.kaggle.com/code")
        self.assertEqual(
            kbc.validate_kaggle_url("https://www.kaggle.com/code/user/my-notebook"),
            "https://www.kaggle.com/code/user/my-notebook",
        )
        with self.assertRaises(ValueError):
            kbc.validate_kaggle_url("https://evil.example.com/phish")
        with self.assertRaises(ValueError):
            kbc.validate_kaggle_url("http://www.kaggle.com/code")

    def test_model_and_variant_selection(self) -> None:
        primary = kbc.choose_model_and_variant()
        self.assertEqual(primary["model"], "ltx_2_5_22b_distilled_int8")
        self.assertEqual(primary["steps"], 8)

        fallback = kbc.choose_model_and_variant(ltx_available=False)
        self.assertEqual(fallback["model"], "minimax_h3_turbo_int8")
        self.assertEqual(fallback["h3_variant"], "pdmd")

        ref_clone = kbc.choose_model_and_variant(needs_reference_images=True, needs_voice_clone=True)
        self.assertEqual(ref_clone["model"], "minimax_h3_turbo_int8")
        self.assertEqual(ref_clone["h3_variant"], "fused")

    def test_templates_exist_and_rebranded(self) -> None:
        for key, path in kbc.TEMPLATES.items():
            self.assertTrue(path.is_file(), f"Missing template {key}: {path}")
            raw = path.read_text(encoding="utf-8")
            nb = json.loads(raw)
            self.assertIn("cells", nb)
            self.assertNotIn("aiquest.site", raw.lower())
            self.assertNotIn("youtube.com/@aiquestacademy", raw.lower())
            self.assertIn("CineCode-AI", raw)

    def test_verify_mp4_file(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            bad = Path(td) / "bad.mp4"
            bad.write_bytes(b"not-a-video" * 200)
            ok_bad, _ = kbc.verify_mp4_file(bad)
            self.assertFalse(ok_bad)

            good = Path(td) / "good.mp4"
            good.write_bytes(b"\x00\x00\x00\x20ftypisom\x00\x00\x02\x00" + b"\x00" * 2048)
            ok_good, msg = kbc.verify_mp4_file(good)
            self.assertTrue(ok_good, msg)

    def test_both_provider_mode_and_chat_prompt(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            env = Path(td) / "kaggle_bridge.env"
            self.assertEqual(kbc.resolve_provider(env), "both")
            self.assertTrue(kbc.should_ask_provider_in_chat(env))

            env.write_text("VIDEO_PROVIDER=kaggle_t4x2\n", encoding="utf-8")
            self.assertEqual(kbc.resolve_provider(env), "kaggle_t4x2")
            self.assertFalse(kbc.should_ask_provider_in_chat(env))

            env.write_text("VIDEO_PROVIDER=google_flow\n", encoding="utf-8")
            self.assertEqual(kbc.resolve_provider(env), "google_flow")
            self.assertFalse(kbc.should_ask_provider_in_chat(env))

            env.write_text("VIDEO_PROVIDER=both\n", encoding="utf-8")
            self.assertEqual(kbc.resolve_provider(env), "both")
            self.assertTrue(kbc.should_ask_provider_in_chat(env))
            self.assertIn("[1] Google Flow", kbc.RUNTIME_CHOICE_PROMPT_HI)
            self.assertIn("[2] Kaggle Dual T4 GPU", kbc.RUNTIME_CHOICE_PROMPT_HI)


if __name__ == "__main__":
    unittest.main()
