"""Unit tests for horror_cel_v11.py (zero external dependencies beyond Pillow + NumPy)."""
import math
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

SCRIPTS_DIR = Path(__file__).resolve().parent.parent
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

import horror_cel_v11 as v11


class TestHorrorCelV11(unittest.TestCase):
    def test_six_visemes_distinct_and_valid(self):
        puppet = v11.CelPuppetV11(v11.PRESET_CAST_V11["young_man"])
        frames = {}
        for vis in v11.VISEMES_6:
            img, tip = puppet.render_pose(t=0.5, viseme=vis, blink_state="open", tremble=False)
            self.assertEqual(img.mode, "RGBA")
            self.assertEqual(img.size, (puppet.LOGICAL_W, puppet.LOGICAL_H))
            self.assertGreater(len(tip), 1)
            frames[vis] = np.asarray(img)

        # Ensure every pair of visemes renders visually distinct pixels
        names = list(frames.keys())
        for i in range(len(names)):
            for j in range(i + 1, len(names)):
                diff = int(np.sum(np.abs(frames[names[i]].astype(np.int16) - frames[names[j]].astype(np.int16))))
                self.assertGreater(diff, 0, f"Visemes {names[i]} and {names[j]} rendered identically")

    def test_three_blink_states_distinct(self):
        puppet = v11.CelPuppetV11(v11.PRESET_CAST_V11["young_man"])
        imgs = [np.asarray(puppet.render_pose(t=0.4, viseme="closed", blink_state=b, tremble=False)[0]) for b in v11.BLINK_STATES_3]
        for i in range(3):
            for j in range(i + 1, 3):
                self.assertGreater(int(np.sum(np.abs(imgs[i].astype(np.int16) - imgs[j].astype(np.int16)))), 0)

    def test_blink_cycle_hits_all_three_states(self):
        seen = {v11.get_blink_state_3(k * 0.02, offset=0.0, interval=2.4) for k in range(130)}
        self.assertEqual(seen, {"open", "half", "closed"})

    def test_full_body_cel_shading_and_dual_light_present(self):
        # Create a solid mid-tone square sprite and confirm shading + rim + bounce + outer ink appear
        base = Image.new("RGBA", (120, 120), (0, 0, 0, 0))
        arr = np.asarray(base).copy()
        arr[25:95, 25:95] = (92, 134, 146, 255)
        out = v11.apply_cel_and_dual_light(Image.fromarray(arr, "RGBA"), add_rim=True, add_bounce=True, outer_ink_px=4)
        oarr = np.asarray(out)
        # Outer ink contour must expand beyond original bbox
        self.assertGreater(int(oarr[22, 60, 3]), 200)
        self.assertLess(int(oarr[22, 60, 0]), 40)
        # Interior pixels should now contain multiple luminance levels (cel shadow + base + rim/bounce)
        mid = oarr[27:93, 27:93]
        lum = (mid[..., 0].astype(np.int32) * 299 + mid[..., 1].astype(np.int32) * 587 + mid[..., 2].astype(np.int32) * 114) // 1000
        self.assertGreater(int(lum.max()) - int(lum.min()), 45)

    def test_all_presets_and_character_dna_variants(self):
        for preset_name, dna in v11.PRESET_CAST_V11.items():
            p = v11.CelPuppetV11(dna)
            img, _ = p.render_pose(t=0.25, viseme="half", blink_state="open")
            self.assertIsNotNone(img.getbbox(), f"Preset {preset_name} rendered empty")

        for fs in v11.FACE_SHAPES:
            dna = v11.CharacterDNAv11(face_shape=fs, body_build="broad", outfit_style="kurta_placket", hair_style="turban", glasses_style="square", prop="diya")
            img, _ = v11.CelPuppetV11(dna).render_pose(t=0.1)
            self.assertIsNotNone(img.getbbox())

    def test_audio_6_viseme_extractor(self):
        sr = 16000
        fps = 24
        # Silence -> strictly 'closed'
        silent = np.zeros(sr, dtype=np.float32)
        tl_sil = v11.extract_viseme_timeline_6(silent, sr, fps, fps)
        self.assertEqual(len(tl_sil), fps)
        self.assertTrue(all(v == "closed" for _, v in tl_sil))

        # Low sine wave (450 Hz) -> round_o; high burst (3200 Hz) -> non-closed high-band shape
        t = np.linspace(0, 0.5, sr // 2, endpoint=False, dtype=np.float32)
        low_tone = 0.8 * np.sin(2 * math.pi * 450 * t)
        tl_low = v11.extract_viseme_timeline_6(low_tone, sr, fps, 12)
        self.assertIn("round_o", {v for _, v in tl_low[2:]})

        hi_tone = 0.8 * np.sin(2 * math.pi * 3200 * t)
        tl_hi = v11.extract_viseme_timeline_6(hi_tone, sr, fps, 12)
        self.assertTrue(any(v in ("frown_sh", "wide_e") for _, v in tl_hi[2:]))

    def test_comparison_jpg_generation(self):
        with tempfile.TemporaryDirectory() as td:
            out = Path(td) / "cmp.jpg"
            v11.render_comparison_image(out, preset="young_man")
            self.assertTrue(out.exists())
            self.assertGreater(out.stat().st_size, 15_000)
            with Image.open(out) as im:
                self.assertEqual(im.size, (1280, 720))

    def test_short_vertical_demo_video_export(self):
        with tempfile.TemporaryDirectory() as td:
            out = Path(td) / "demo.mp4"
            v11.render_vertical_demo_video(out, duration=0.5, fps=12, size=(540, 960), preset="young_man")
            self.assertTrue(out.exists())
            self.assertGreater(out.stat().st_size, 10_000)
            probe = subprocess.run(
                ["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=width,height", "-of", "csv=p=0", str(out)],
                check=True, capture_output=True, text=True,
            )
            self.assertEqual(probe.stdout.strip(), "540,960")

    def test_audio_muxed_lipsync_video_export(self):
        with tempfile.TemporaryDirectory() as td:
            audio = Path(td) / "sample.mp3"
            subprocess.run(
                [
                    "ffmpeg", "-y", "-hide_banner", "-loglevel", "error",
                    "-f", "lavfi", "-i", "sine=frequency=480:duration=0.6",
                    "-c:a", "libmp3lame", "-q:a", "4", str(audio),
                ],
                check=True,
            )
            pcm, dur = v11.decode_audio_to_mono_pcm(audio, sr=16000)
            self.assertGreater(len(pcm), 4000)
            self.assertGreater(dur, 0.45)

            out = Path(td) / "voiced.mp4"
            v11.render_vertical_demo_video(
                out, duration=None, fps=12, size=(540, 960),
                preset="young_man", audio_path=audio,
            )
            self.assertTrue(out.exists())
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


if __name__ == "__main__":
    unittest.main()
