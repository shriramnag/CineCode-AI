"""Offline unit tests for dual-mode (`offline_free` + `paid_cloud`) viral-shorts-pack adapter."""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "cinecode_viral_shorts"))

import viral_shorts_adapter as vsa  # noqa: E402


class TestViralShortsAdapter(unittest.TestCase):
    SAMPLE_SCENES = [
        {"narration": "क्या आप जानते हैं कि भारत के इस शहर की शुरुआत कैसे हुई?", "duration_sec": 4.2, "sfx_hint": "whoosh"},
        {"narration": "सैकड़ों साल पहले यहाँ सात अलग-अलग द्वीप थे।", "duration_sec": 3.8, "sfx_hint": "paper"},
    ]

    def test_offline_free_mode_defaults_to_clean_frames(self) -> None:
        plan = vsa.build_dual_mode_plan(
            title="Mumbai History",
            scenes=self.SAMPLE_SCENES,
            mode="offline_free",
            style="map_documentary",
            env={},
        )
        self.assertEqual(plan.active_mode, "offline_free")
        self.assertEqual(plan.fallback_reason, "")
        self.assertEqual(plan.visual_provider, "natural_earth_india_pov_plus_wikimedia")
        self.assertEqual(plan.renderer, "ffmpeg_android_offline")
        self.assertFalse(plan.burn_subtitles)
        self.assertEqual(plan.short_json["scenes"][0]["caption"], "")

    def test_paid_cloud_uses_user_key_or_falls_back_gracefully(self) -> None:
        paid_ok = vsa.build_dual_mode_plan(
            title="Paid Explainer",
            scenes=self.SAMPLE_SCENES,
            mode="paid_cloud",
            style="vox_explainer",
            env={"ELEVENLABS_API_KEY": "test_key_placeholder", "RUNWAY_API_KEY": "rw_placeholder"},
            desktop_playwright_available=True,
        )
        self.assertEqual(paid_ok.active_mode, "paid_cloud")
        self.assertEqual(paid_ok.voice_provider, "elevenlabs")
        self.assertEqual(paid_ok.visual_provider, "runway_cloud")
        self.assertEqual(paid_ok.renderer, "node_cli_playwright")

        paid_fallback = vsa.build_dual_mode_plan(
            title="No Key Fallback",
            scenes=self.SAMPLE_SCENES,
            mode="paid_cloud",
            env={},
            voice_file="shriram_cloned_voice_sample.mp3",
        )
        self.assertEqual(paid_fallback.active_mode, "offline_free")
        self.assertEqual(paid_fallback.voice_provider, "local_recording_kikivoice")
        self.assertEqual(paid_fallback.fallback_reason, "paid_api_key_missing_fallback_to_offline_free")

    def test_export_short_json_preserves_hindi_and_credits(self) -> None:
        plan = vsa.build_dual_mode_plan(
            title="इतिहास शॉर्ट",
            scenes=self.SAMPLE_SCENES,
            mode="offline_free",
            burn_subtitles=True,
            env={},
        )
        self.assertTrue(plan.short_json["scenes"][0]["caption"])
        with tempfile.TemporaryDirectory() as td:
            out = vsa.export_short_json(plan, Path(td) / "short.json")
            data = json.loads(out.read_text(encoding="utf-8"))
            self.assertEqual(data["aspect"], "9:16")
            self.assertIn("The AI Learning", data["credits_required"])
            self.assertEqual(len(data["scenes"]), 2)


if __name__ == "__main__":
    unittest.main()
