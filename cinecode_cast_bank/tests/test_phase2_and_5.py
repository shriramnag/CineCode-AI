"""Offline unit tests for Phase 2 (Cast Bank, Storyboard, Opt-in Captions) and Phase 5 (Brand Kit, Audio Ducking)."""

from __future__ import annotations

import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "cinecode_cast_bank"))
sys.path.insert(0, str(ROOT / "cinecode_storyboard"))
sys.path.insert(0, str(ROOT / "cinecode_captions"))
sys.path.insert(0, str(ROOT / "cinecode_brand_kit"))
sys.path.insert(0, str(ROOT / "cinecode_audio_mix"))

import brand_kit as bk  # noqa: E402
import caption_presets as cp  # noqa: E402
import cast_bank as cb  # noqa: E402
import ducking_cleaner as dc  # noqa: E402
import timeline_builder as tb  # noqa: E402


class TestPhase2And5Modules(unittest.TestCase):
    def test_cast_bank_upsert_filter_and_prompt_lock(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            bank = cb.CastBank(Path(td) / "cast_bank.json")
            saved = bank.upsert(
                cb.CharacterProfile(
                    character_id="arjun_hero",
                    name="Arjun",
                    channel="Maha Pauranik",
                    visual_traits="2D modern cel-shaded warrior, calm intense eyes",
                    outfit_lock="saffron shawl and iron armguard",
                    voice_profile="Shriram KikiVoice Hindi",
                    seed_hint=42,
                )
            )
            self.assertEqual(saved.character_id, "arjun_hero")
            self.assertEqual(len(bank.list_by_channel("Maha Pauranik")), 1)
            self.assertEqual(len(bank.list_by_channel("SRNDocs")), 0)
            lock = bank.build_prompt_lock("arjun_hero")
            self.assertIn("saffron shawl", lock)
            self.assertIn("Shriram KikiVoice Hindi", lock)
            self.assertTrue(bank.delete("arjun_hero"))
            self.assertIsNone(bank.get("arjun_hero"))

    def test_storyboard_and_opt_in_captions(self) -> None:
        script = "आधी रात का सन्नाटा टूट गया। अचानक पुराने मंदिर में शंख गूँज उठा।"
        tl = tb.build_timeline(script, title="Night Mystery", aspect_ratio="9:16")
        self.assertEqual(tl["total_scenes"], 2)
        self.assertFalse(tl["burn_subtitles_default"])
        self.assertEqual(tl["scenes"][0]["sfx_hint"], "horror/creepy_wind")
        self.assertEqual(tl["scenes"][1]["sfx_hint"], "mythology_history/shankh")

        # Captions stay strictly OFF by default
        self.assertEqual(cp.build_srt(tl["scenes"]), "")
        srt = cp.build_srt(tl["scenes"], preset_id="shorts_bold_gold", enabled=True)
        self.assertIn("00:00:00,000 -->", srt)

        with tempfile.TemporaryDirectory() as td:
            html_path = tb.export_storyboard_html(tl, Path(td) / "preview.html")
            self.assertTrue(html_path.exists())
            self.assertIn("Night Mystery", html_path.read_text(encoding="utf-8"))

    def test_six_channel_brand_kit_and_ffmpeg_ducking(self) -> None:
        names = bk.list_channel_names()
        self.assertEqual(
            set(names),
            {"SRNDocs", "Maha Pauranik", "PAISA WALA", "Shriram Nag", "YT CREATOR LABIN", "AIRA TV"},
        )
        kit = bk.get_brand_kit("srndocs")
        self.assertIsNotNone(kit)
        assert kit is not None
        self.assertEqual(kit["logo_drive_file_id"], "")

        cmd = dc.build_ducking_mix_command("voice.wav", "bgm.mp3", "out.m4a", bgm_volume=0.25, target_lufs=-14.0)
        self.assertEqual(cmd[0], "ffmpeg")
        joined = " ".join(cmd)
        self.assertIn("sidechaincompress", joined)
        self.assertIn("loudnorm=I=-14.0", joined)


if __name__ == "__main__":
    unittest.main()
