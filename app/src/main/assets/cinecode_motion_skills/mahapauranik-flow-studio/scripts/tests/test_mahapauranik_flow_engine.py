"""Unit tests for mahapauranik_flow_engine.py."""
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parent.parent
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

import mahapauranik_flow_engine as mp


class TestMahaPauranikFlowEngine(unittest.TestCase):
    def test_duration_presets_and_360p_credit_math(self):
        expected = {
            "short_60s": (6, 42, "9:16"),
            "5m": (30, 210, "16:9"),
            "10m": (60, 420, "16:9"),
            "15m": (90, 630, "16:9"),
            "20m": (120, 840, "16:9"),
            "30m": (180, 1260, "16:9"),
        }
        for preset, (clips, creds, ar) in expected.items():
            info = mp.estimate_flow_credits(preset, clip_duration=10, resolution="360p")
            self.assertEqual(info["model"], "Omni 1.1 Flash")
            self.assertEqual(info["resolution"], "360p")
            self.assertEqual(info["clip_count"], clips)
            self.assertEqual(info["estimated_credits"], creds)
            self.assertEqual(info["aspect_ratio"], ar)

        # Hard credit cap protects 1,050-credit wallet from 30m accidental spend
        with self.assertRaises(ValueError):
            mp.build_production_plan("महादेव और भस्मासुर", ["कथा"], preset_id="30m", max_credits=1050)

        # Preview mode caps clips cleanly (3 clips * 7 = 21 credits)
        prev = mp.estimate_flow_credits("30m", preview_clips=3)
        self.assertEqual(prev["clip_count"], 3)
        self.assertEqual(prev["estimated_credits"], 21)

    def test_hybrid_narration_dialogue_and_avatar_lock(self):
        lines = [
            "हर वरदान के पीछे एक छिपी शर्त होती है।",
            "अर्जुन: मैं धर्म की रक्षा अवश्य करूँगा।",
            "भस्मासुर: आज तीनों लोक मेरे सामने झुकेंगे।",
        ]
        plan = mp.build_production_plan(
            topic="महादेव और भस्मासुर",
            script_lines=lines,
            preset_id="short_60s",
            hero_names=("अर्जुन",),
            lipsync_preference="flow_native",
        )
        b1, b2, b3 = plan["beats"][0], plan["beats"][1], plan["beats"][2]
        self.assertEqual(b1["audio_mode"], "narration")
        self.assertEqual(b1["lipsync_engine"], "none_offscreen_vo")
        self.assertEqual(b2["audio_mode"], "dialogue_flow_native")
        self.assertTrue(b2["attach_hero_avatar"])
        self.assertIn("मैं धर्म की रक्षा अवश्य करूँगा", b2["flow_request"]["prompt"])
        # Villain must NEVER attach Hero Avatar!
        self.assertFalse(b3["attach_hero_avatar"])
        self.assertIn("NO Hero Avatar attached", b3["flow_request"]["prompt"])

        # KikiVoice lip-sync option routes dialogue beats to HF Wav2Lip/LatentSync hook + fallback
        plan_kiki = mp.build_production_plan(
            topic="शिव कथा", script_lines=lines, preset_id="short_60s", lipsync_preference="kikivoice_lipsync"
        )
        self.assertEqual(plan_kiki["beats"][1]["audio_mode"], "dialogue_kikivoice_lipsync")
        self.assertEqual(plan_kiki["beats"][1]["lipsync_engine"], "hf_wav2lip_or_latentsync")
        self.assertEqual(plan_kiki["beats"][1]["lipsync_fallback"], "wide_or_back_angle_cut")

    def test_camera_angles_never_repeat_back_to_back(self):
        plan = mp.build_production_plan("गणेश कथा", ["एक कथा"], preset_id="5m")
        angles = [b["camera_angle"] for b in plan["beats"]]
        self.assertEqual(len(angles), 30)
        for a, b in zip(angles, angles[1:]):
            self.assertNotEqual(a, b)

    def test_auto_retry_traffic_and_policy_pg13_soften(self):
        calls = []

        def flaky_fn(prompt: str):
            calls.append(prompt)
            if len(calls) == 1:
                raise RuntimeError("HTTP 429 high traffic, try again")
            if len(calls) == 2:
                raise RuntimeError("Prompt blocked by safety policy")
            return {"media_id": "ok-123"}

        res = mp.retry_beat_generation(
            "Epic hero beheads demon with blood splatter",
            flaky_fn,
            max_retries=3,
            base_backoff_sec=0.0,
        )
        self.assertTrue(res["ok"])
        self.assertEqual(res["attempts"], 3)
        self.assertNotIn("behead", res["final_prompt"].lower())
        self.assertNotIn("blood", res["final_prompt"].lower())
        self.assertIn("PG-13", res["final_prompt"])

    def test_atomic_checkpoint_resume(self):
        with tempfile.TemporaryDirectory() as td:
            ck = mp.CheckpointStore(Path(td) / "checkpoint.json")
            plan = mp.build_production_plan("विष्णु कथा", ["पंक्ति"], preset_id="short_60s")
            ck.mark_completed(1, "001_scene.mp4", 7, "narration")
            ck.mark_completed(2, "002_scene.mp4", 7, "dialogue_flow_native")
            pending = ck.pending_beats(plan["beats"])
            self.assertEqual([b["beat_index"] for b in pending], [3, 4, 5, 6])

    def test_devanagari_validator_and_mantra_seo(self):
        bad = mp.validate_devanagari_voiceover("आज 3 दिन में Hero *आया*")
        self.assertFalse(bad["is_clean"])
        self.assertIn("Hero", bad["english_words"])
        self.assertIn("3", bad["raw_digits"])
        self.assertIn("*", bad["bad_symbols"])
        self.assertIn("तीन", bad["suggested_clean_text"])

        good = mp.validate_devanagari_voiceover("तीन लोकों में अचानक गहन सन्नाटा छा गया।")
        self.assertTrue(good["is_clean"])

        deity = mp.map_deity_mantra("महादेव और कैलाश का रहस्य")
        self.assertEqual(deity["deity_key"], "shiva")
        seo = mp.generate_youtube_seo_pack("कैलाश का रहस्य", "10m", deity)
        self.assertEqual(seo["channel"], "@MahaPauranik")
        self.assertIn("ॐ नमः शिवाय", seo["description_hi"])

    def test_minimal_cut_ffmpeg_assembly_360p_to_1080p_with_vo_and_bgm(self):
        with tempfile.TemporaryDirectory() as td:
            tpath = Path(td)
            c1 = tpath / "001_scene.mp4"
            c2 = tpath / "002_scene.mp4"
            vo = tpath / "vo.mp3"
            bgm = tpath / "bgm.mp3"
            out = tpath / "final.mp4"

            for c, col in ((c1, "0x26292C"), (c2, "0x5C3B1E")):
                subprocess.run(
                    ["ffmpeg", "-y", "-hide_banner", "-loglevel", "error", "-f", "lavfi", "-i", f"color=c={col}:s=360x640:d=1.2:r=24", "-c:v", "libx264", "-pix_fmt", "yuv420p", str(c)],
                    check=True,
                )
            subprocess.run(
                ["ffmpeg", "-y", "-hide_banner", "-loglevel", "error", "-f", "lavfi", "-i", "sine=frequency=440:duration=2.0", "-c:a", "libmp3lame", str(vo)],
                check=True,
            )
            subprocess.run(
                ["ffmpeg", "-y", "-hide_banner", "-loglevel", "error", "-f", "lavfi", "-i", "sine=frequency=180:duration=1.0", "-c:a", "libmp3lame", str(bgm)],
                check=True,
            )
            stats = mp.assemble_minimal_cut_video(
                [c1, c2], out, target_size=(540, 960), fps=24, fade_sec=0.35,
                narration_audio=vo, bgm_audio=bgm, bgm_volume=0.14,
                ducking=True, normalize_lufs=True, fit_vo_tempo=True,
            )
            self.assertTrue(out.exists())
            self.assertFalse(stats["subtitles_burned"])
            self.assertTrue(stats["ducking"])
            self.assertEqual(stats["loudnorm_lufs"], -14)
            v_probe = subprocess.run(
                ["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=width,height", "-of", "csv=p=0", str(out)],
                check=True, capture_output=True, text=True,
            )
            a_probe = subprocess.run(
                ["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=codec_name", "-of", "csv=p=0", str(out)],
                check=True, capture_output=True, text=True,
            )
            self.assertEqual(v_probe.stdout.strip(), "540,960")
            self.assertEqual(a_probe.stdout.strip(), "aac")

            qa = mp.run_pre_upload_qa(out, run_flash_check=True)
            self.assertTrue(qa["has_video"])
            self.assertTrue(qa["has_audio"])
            self.assertEqual(qa["black_segments"], [])
            self.assertTrue(qa["ok"])

    def test_six_pro_upgrades(self):
        # 1. Hook 720p hybrid credit math (short_60s: 1*15 + 5*7 = 50 credits)
        plan = mp.build_production_plan(
            topic="महादेव और भस्मासुर",
            script_lines=[
                "हर वरदान के पीछे एक शर्त होती है।",
                "अर्जुन: मैं सत्य की राह पर चलूँगा।",
                "भस्मासुर: तीनों लोक मेरे हैं।",
                "नारद: नारायण, नारायण।",
                "देवी: शक्ति सदा धर्म की रक्षा करती है।",
            ],
            preset_id="short_60s",
            hero_names=("अर्जुन",),
            hook_720p=True,
        )
        self.assertEqual(plan["credit_estimate"]["estimated_credits"], 50)
        self.assertEqual(plan["beats"][0]["flow_request"]["resolution"], "720p")
        self.assertEqual(plan["beats"][1]["flow_request"]["resolution"], "360p")

        # 2. Multi-character voice profile mapping
        roles = [b["voice_profile"]["role"] for b in plan["beats"][:5]]
        self.assertEqual(roles, ["narrator", "hero", "villain", "sage", "female_divine"])

        # 3. Auto YouTube Chapters for 10m long video
        chaps = mp.generate_youtube_chapters(600)
        self.assertEqual(len(chaps), 7)
        self.assertEqual(chaps[0]["timestamp"], "00:00")
        seo = mp.generate_youtube_seo_pack("महादेव और भस्मासुर", "10m", mp.map_deity_mantra("महादेव"))
        self.assertIn("अध्याय (Chapters):", seo["description_hi"])

        # 4. Safe non-robotic dialogue atempo clamp
        self.assertEqual(mp.compute_safe_atempo(12.0, 10.0), 1.10)
        self.assertEqual(mp.compute_safe_atempo(7.0, 10.0), 0.90)
        self.assertAlmostEqual(mp.compute_safe_atempo(10.5, 10.0), 1.05, places=3)


if __name__ == "__main__":
    unittest.main()
