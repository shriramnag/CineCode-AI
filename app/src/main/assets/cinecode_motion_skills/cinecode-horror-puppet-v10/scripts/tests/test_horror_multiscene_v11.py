"""Unit tests for horror_multiscene_v11.py (4 scenes + auto character switching)."""
import json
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

import horror_multiscene_v11 as ms


class TestHorrorMultiSceneV11(unittest.TestCase):
    def _make_mp3(self, path: Path, duration: float = 2.0, freq: int = 480) -> Path:
        subprocess.run(
            [
                "ffmpeg", "-y", "-hide_banner", "-loglevel", "error",
                "-f", "lavfi", "-i", f"sine=frequency={freq}:duration={duration}",
                "-c:a", "libmp3lame", "-q:a", "4", str(path),
            ],
            check=True,
        )
        return path

    def test_four_backgrounds_distinct(self):
        imgs = [np.asarray(ms.build_scene_bg(sc, 270, 480)) for sc in ms.SCENES_4]
        for i in range(4):
            for j in range(i + 1, 4):
                diff = int(np.mean(np.abs(imgs[i].astype(np.int16) - imgs[j].astype(np.int16))))
                self.assertGreater(diff, 2, f"Scenes {ms.SCENES_4[i]} and {ms.SCENES_4[j]} look too similar")

    def test_auto_scene_plan_contiguous(self):
        # 18s mock timeline with quiet dips at ~6.0s and ~11.8s
        fps = 10
        tl = [(0.6, "open_a")] * (18 * fps)
        tl[60] = (0.01, "closed")
        tl[118] = (0.01, "closed")
        segs = ms.build_auto_scene_plan(tl, 18.0, fps=fps, target_scene_sec=5.8)
        self.assertGreaterEqual(len(segs), 3)
        self.assertAlmostEqual(segs[0].start, 0.0, places=2)
        self.assertAlmostEqual(segs[-1].end, 18.0, places=2)
        for a, b in zip(segs, segs[1:]):
            self.assertAlmostEqual(a.end, b.start, places=2)

    def test_json_scene_plan_loader_and_validation(self):
        with tempfile.TemporaryDirectory() as td:
            good = Path(td) / "plan.json"
            good.write_text(json.dumps([
                {"start": 0.0, "end": 1.0, "scene": "courtyard", "preset": "elder_man", "facing": "right"},
                {"start": 1.0, "end": 2.0, "scene": "kitchen", "preset": "saree_woman", "shot_mode": "closeup"},
            ]), encoding="utf-8")
            segs = ms.load_scene_plan_json(good, 2.0)
            self.assertEqual(len(segs), 2)
            self.assertEqual(segs[1].scene, "kitchen")

            bad = Path(td) / "bad.json"
            bad.write_text(json.dumps([{"start": 0.0, "end": 1.0, "scene": "mars", "preset": "young_man"}]), encoding="utf-8")
            with self.assertRaises(ValueError):
                ms.load_scene_plan_json(bad, 2.0)

    def test_showcase_4_jpg(self):
        with tempfile.TemporaryDirectory() as td:
            out = Path(td) / "show.jpg"
            ms.render_4_scenes_showcase(out)
            self.assertTrue(out.exists())
            with Image.open(out) as im:
                self.assertEqual(im.size, (1080, 1920))

    def test_multiscene_mp4_with_cross_dissolve(self):
        with tempfile.TemporaryDirectory() as td:
            vo = self._make_mp3(Path(td) / "vo.mp3", duration=1.6, freq=460)
            plan = Path(td) / "plan.json"
            plan.write_text(json.dumps([
                {"start": 0.0, "end": 0.8, "scene": "haveli", "preset": "young_man"},
                {"start": 0.8, "end": 1.6, "scene": "forest", "preset": "hooded_ghost"},
            ]), encoding="utf-8")
            out = Path(td) / "multi.mp4"
            stats = ms.render_multiscene_story_video(
                audio_path=vo, out_path=out, plan_path=plan,
                fps=10, size=(360, 640), fade_sec=0.25, verbose=False,
            )
            self.assertEqual(stats["scenes_count"], 2)
            self.assertTrue(out.exists())
            v_probe = subprocess.run(
                ["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=width,height", "-of", "csv=p=0", str(out)],
                check=True, capture_output=True, text=True,
            )
            a_probe = subprocess.run(
                ["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=codec_name", "-of", "csv=p=0", str(out)],
                check=True, capture_output=True, text=True,
            )
            self.assertEqual(v_probe.stdout.strip(), "360,640")
            self.assertEqual(a_probe.stdout.strip(), "aac")


if __name__ == "__main__":
    unittest.main()
