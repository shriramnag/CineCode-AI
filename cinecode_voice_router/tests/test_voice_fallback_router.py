"""Offline unit tests for KikiVoice -> Google Colab Auto-Fallback Voice Router."""

from __future__ import annotations

import unittest
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parent.parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from cinecode_voice_router.voice_fallback_router import (
    DEFAULT_CHUNK_MAX_CHARS,
    PROVIDER_COLAB,
    PROVIDER_KIKIVOICE,
    build_ffmpeg_concat_plan,
    clean_and_extract_tags,
    mark_chunk_done,
    plan_voice_route,
    split_into_sentence_chunks,
    trigger_colab_fallback,
)


class VoiceFallbackRouterTest(unittest.TestCase):
    def test_clean_extracts_tags_removes_markdown_and_converts_digits(self) -> None:
        raw = (
            "[00:00] **नमस्ते भारत!** [tone: serious] [pause: 0.8s] "
            "1947 में 100% लोगों ने देखा। [BGM: तानपूरा] [SFX: वूश]"
        )
        cleaned, tags = clean_and_extract_tags(raw)
        self.assertNotIn("[00:00]", cleaned)
        self.assertNotIn("**", cleaned)
        self.assertNotIn("[pause", cleaned)
        self.assertNotIn("1947", cleaned)
        self.assertIn("उन्नीस सौ सैंतालीस", cleaned)
        self.assertIn("सौ प्रतिशत", cleaned)
        self.assertEqual([t.kind for t in tags], ["tone", "pause", "bgm", "sfx"])

    def test_splits_12000_char_script_safely_on_sentence_boundaries(self) -> None:
        sentence = "यह प्राचीन भारत की एक रहस्यमयी कहानी है जिसे सुनकर हर कोई चौंक जाता है।"
        long_script = " ".join([sentence] * 200)
        self.assertGreater(len(long_script), 12_000)

        chunks = split_into_sentence_chunks(long_script, max_chars=DEFAULT_CHUNK_MAX_CHARS)
        self.assertGreaterEqual(len(chunks), 7)
        for ch in chunks:
            self.assertLessEqual(len(ch), DEFAULT_CHUNK_MAX_CHARS)
            self.assertTrue(ch.endswith("।"))

    def test_auto_fallback_preserves_done_kikivoice_chunks_and_routes_rest_to_colab(self) -> None:
        sentence = "महादेव की कथा हमें गहराई और शांत मन का रास्ता दिखाती है।"
        long_script = " ".join([sentence] * 140)
        plan = plan_voice_route(long_script, max_chunk_chars=2_000, kikivoice_remaining_chars=4_200)
        self.assertTrue(plan.fallback_triggered)
        self.assertEqual(plan.chunks[0].provider, PROVIDER_KIKIVOICE)
        self.assertTrue(plan.uses_colab)
        self.assertIn("Disconnect and delete runtime", plan.shutdown_reminder)

        # Simulate runtime quota hit after chunk 0 finishes.
        plan2 = plan_voice_route(long_script, max_chunk_chars=2_000)
        mark_chunk_done(plan2, 0, "/tmp/chunk_0.mp3")
        switched = trigger_colab_fallback(plan2, failed_chunk_index=1, reason="quota_exhausted")
        self.assertEqual(plan2.chunks[0].provider, PROVIDER_KIKIVOICE)
        self.assertEqual(plan2.chunks[0].status, "done")
        self.assertEqual(plan2.chunks[0].audio_path, "/tmp/chunk_0.mp3")
        self.assertTrue(len(switched) >= 2)
        self.assertTrue(all(c.provider == PROVIDER_COLAB for c in switched))
        self.assertIn("OFF", plan2.shutdown_reminder)

    def test_ffmpeg_concat_plan_uses_safe_argv_without_shell(self) -> None:
        cfg = build_ffmpeg_concat_plan(
            ["/sdcard/Download/c1.mp3", "/sdcard/Download/c2's.mp3"],
            "/sdcard/Download/final.mp3",
            "/sdcard/Download/list.txt",
        )
        self.assertEqual(cfg["argv"][0], "ffmpeg")
        self.assertIn("c2'\\''s.mp3", cfg["list_content"])


if __name__ == "__main__":
    unittest.main()
