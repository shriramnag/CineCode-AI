"""Unit tests for horror_story_mp3_v11.py (full-story MP3 turbo renderer)."""
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parent.parent
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

import horror_story_mp3_v11 as story_v11


class TestHorrorStoryMp3V11(unittest.TestCase):
    def _make_tone_mp3(self, path: Path, duration: float = 1.6, freq: int = 520) -> Path:
        subprocess.run(
            [
                "ffmpeg", "-y", "-hide_banner", "-loglevel", "error",
                "-f", "lavfi", "-i", f"sine=frequency={freq}:duration={duration}",
                "-c:a", "libmp3lame", "-q:a", "4", str(path),
            ],
            check=True,
        )
        return path

    def test_streaming_viseme_extractor_low_ram(self):
        with tempfile.TemporaryDirectory() as td:
            mp3 = self._make_tone_mp3(Path(td) / "story.mp3", duration=1.5, freq=460)
            tl, dur = story_v11.stream_viseme_timeline_6(mp3, fps=15)
            self.assertGreater(dur, 1.35)
            self.assertEqual(len(tl), max(1, int(round(dur * 15))))
            # Must contain non-closed active mouth frames during tone
            self.assertTrue(any(v != "closed" for _, v in tl[2:]))

    def test_auto_camera_crop_bounds(self):
        for t in (0.0, 2.5, 5.1, 7.5, 10.2, 14.0):
            box = story_v11.compute_story_camera_crop(1080, 1920, t=t, amp=0.9, char_cx=367, head_cy=450, shot_len=5.0)
            x0, y0, x1, y1 = box
            self.assertGreaterEqual(x0, 0)
            self.assertGreaterEqual(y0, 0)
            self.assertLessEqual(x1, 1080)
            self.assertLessEqual(y1, 1920)
            self.assertGreater(x1 - x0, 100)
            self.assertGreater(y1 - y0, 100)

    def test_full_story_render_with_bgm_and_max_seconds(self):
        with tempfile.TemporaryDirectory() as td:
            vo = self._make_tone_mp3(Path(td) / "vo.mp3", duration=2.2, freq=500)
            bgm = self._make_tone_mp3(Path(td) / "bgm.mp3", duration=1.0, freq=180)
            out = Path(td) / "story_out.mp4"
            stats = story_v11.render_story_mp3_video(
                audio_path=vo,
                out_path=out,
                preset="saree_woman",
                bgm_path=bgm,
                bgm_volume=0.12,
                fps=12,
                size=(540, 960),
                shot_len=0.8,
                max_seconds=1.2,
                auto_camera=True,
                verbose=False,
            )
            self.assertTrue(out.exists())
            self.assertTrue(stats["bgm_used"])
            self.assertLessEqual(stats["duration"], 1.25)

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
