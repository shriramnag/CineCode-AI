"""Automated tests for CineCode-AI Multi-Skill Video Style Picker Studio."""

from __future__ import annotations

import json
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

MODULE_DIR = Path(__file__).resolve().parents[1]
if str(MODULE_DIR) not in sys.path:
    sys.path.insert(0, str(MODULE_DIR))

from style_picker_engine import (
    CINEMATIC_SCRIPTS_DIR,
    generate_production_plan,
    list_skills,
    run_film_finish_pipeline,
)


class StylePickerTests(unittest.TestCase):
    def test_lists_all_fifteen_skills(self) -> None:
        ids = {s["id"] for s in list_skills()}
        self.assertEqual(
            ids,
            {
                "desi_horror",
                "mahapauranik",
                "cinematic_director",
                "still_to_film",
                "talking_head",
                "kinetic_shorts",
                "tech_demo",
                "documentary_long",
                "horror_puppet_v10",
                "crime_doc",
                "business_doc",
                "horror_folklore_studio",
                "animation_16_styles",
                "indian_mythology_puppet",
                "cinecode_animestudio",
            },
        )

    def test_combined_horror_cinematic_and_mahapauranik_plans(self) -> None:
        horror = generate_production_plan(
            selected_skills=["desi_horror", "cinematic_director", "still_to_film"],
            topic_or_script="रात 3 बजे की हवेली",
            mode="offline",
            aspect="9:16",
            duration_sec=45,
        )
        self.assertFalse(horror["burn_subtitles"])
        self.assertEqual(horror["resolution"], "1080x1920")
        self.assertEqual(horror["finish_shot_grade"], "sat=0.76,contrast=1.20,rm=-0.04,bm=0.07")
        self.assertIn("desi-horror-kahani-video/SKILL.md", horror["skills_to_load"])
        self.assertIn("cinematic-shot-director/SKILL.md", horror["skills_to_load"])
        self.assertIn("cinematic-still-to-film/SKILL.md", horror["skills_to_load"])
        self.assertTrue(any("llama.cpp" in item for item in horror["qa_checklist_hi"]))
        self.assertIn("No subtitles", horror["shots"][0]["prompt"])

        pauranik = generate_production_plan(
            selected_skills=["mahapauranik", "cinematic_director"],
            topic_or_script="महादेव कथा",
            bpm_override=120,
            aspect="16:9",
        )
        self.assertEqual(pauranik["bpm"], 120)
        self.assertEqual(pauranik["beat_seconds"], 0.5)
        self.assertEqual(pauranik["bar_seconds"], 2.0)
        self.assertEqual(pauranik["resolution"], "1920x1080")
        self.assertIn("rh=0.06", pauranik["finish_shot_grade"])

    @unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"), "ffmpeg required")
    def test_end_to_end_film_finish_flash_check_and_contact_sheet(self) -> None:
        self.assertTrue((CINEMATIC_SCRIPTS_DIR / "finish.py").is_file())
        with tempfile.TemporaryDirectory() as tmp:
            tpath = Path(tmp)
            raw = tpath / "raw.mp4"
            final = tpath / "final.mp4"
            subprocess.run(
                [
                    "ffmpeg", "-y", "-loglevel", "error",
                    "-f", "lavfi", "-i", "color=c=0x1e2b38:s=320x480:d=2.0",
                    "-f", "lavfi", "-i", "sine=frequency=240:duration=2.0",
                    "-shortest", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac",
                    str(raw),
                ],
                check=True,
            )
            plan = generate_production_plan(
                selected_skills=["desi_horror", "still_to_film"],
                topic_or_script="टेस्ट हॉरर क्लिप",
                mode="offline",
            )
            res = run_film_finish_pipeline(raw, final, plan, create_contact_sheet=True)
            self.assertTrue(res["ok"], res)
            self.assertTrue(Path(res["output_video"]).is_file())
            self.assertGreater(res["size_bytes"], 1000)
            self.assertTrue(res["flash_check_ok"])
            self.assertIn("no flashes found", res["flash_check_report"].lower())
            self.assertIsNotNone(res["contact_sheet"])
            self.assertTrue(Path(res["contact_sheet"]).is_file())

    @unittest.skipUnless(shutil.which("node"), "node required")
    def test_html_picker_inline_js_syntax(self) -> None:
        html_txt = (MODULE_DIR / "style_picker_ui.html").read_text(encoding="utf-8")
        start = html_txt.index("<script>") + len("<script>")
        end = html_txt.index("</script>")
        js_code = html_txt[start:end]
        with tempfile.TemporaryDirectory() as tmp:
            js_file = Path(tmp) / "picker.js"
            js_file.write_text(js_code, encoding="utf-8")
            subprocess.run(["node", "--check", str(js_file)], check=True)
        self.assertIn("देसी हॉरर", html_txt)
        self.assertIn("महापौराणिक", html_txt)
        self.assertIn("सिनेमैटिक शॉट डायरेक्टर", html_txt)
        self.assertIn("भारतीय पौराणिक शैडो-पपेट", html_txt)
        self.assertIn("AnimeStudio 2D/2.5D", html_txt)
        # Validate CLI list output parses as JSON
        out = subprocess.run(
            [sys.executable, str(MODULE_DIR / "style_picker_engine.py"), "list"],
            capture_output=True,
            text=True,
            check=True,
        )
        self.assertEqual(len(json.loads(out.stdout)), 15)


if __name__ == "__main__":
    unittest.main()
