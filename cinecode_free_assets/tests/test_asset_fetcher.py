"""Offline unit tests for CineCode-AI Free Assets & Auto-Audio/Transition module."""

from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

MODULE_DIR = Path(__file__).resolve().parents[1]
REPO_ROOT = MODULE_DIR.parents[0]
if str(MODULE_DIR) not in sys.path:
    sys.path.insert(0, str(MODULE_DIR))

import asset_fetcher as af


class FreeAssetsModuleTests(unittest.TestCase):
    def test_all_eleven_asset_folders_and_index_exist(self) -> None:
        self.assertEqual(len(af.VALID_FOLDERS), 11)
        for rel in af.VALID_FOLDERS:
            self.assertTrue((REPO_ROOT / "assets" / rel).is_dir(), f"Missing folder: assets/{rel}")
        idx = af.load_index(REPO_ROOT / "assets_index.json")
        self.assertEqual(idx["license_policy"], "free_royalty_free_cc0_only")
        self.assertIn("paper_cut_history", idx["editing_rules"])
        self.assertIn("mythology_devotional", idx["editing_rules"])
        self.assertIn("horror_suspense", idx["editing_rules"])
        self.assertIn("cartoon_2d", idx["editing_rules"])
        # History documentary BGM must sit in 10%-15% range
        vol = idx["editing_rules"]["paper_cut_history"]["default_bgm_volume"]
        self.assertGreaterEqual(vol, 0.10)
        self.assertLessEqual(vol, 0.15)

    def test_env_template_has_empty_keys(self) -> None:
        txt = (MODULE_DIR / ".env.example").read_text(encoding="utf-8")
        self.assertIn("PIXABAY_API_KEY=", txt)
        self.assertIn("FREESOUND_API_KEY=", txt)
        gi = (MODULE_DIR / ".gitignore").read_text(encoding="utf-8")
        self.assertIn(".env", gi)
        self.assertIn(".cache/", gi)

    def test_missing_keys_fail_gracefully(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            t = Path(tmp)
            assets = t / "assets"
            idx = t / "assets_index.json"
            env = t / ".env"
            env.write_text("PIXABAY_API_KEY=\nFREESOUND_API_KEY=\n", encoding="utf-8")
            r1 = af.fetch_pixabay_asset(
                name="paper_texture", query="paper", category="visual_effects/paper_cut_overlays",
                api_key="", assets_dir=assets, index_path=idx, cache_dir=t / "cache", env_path=env,
            )
            r2 = af.fetch_freesound_cc0_audio(
                name="shankh", query="conch", category="sfx/mythology_history",
                api_key="", assets_dir=assets, index_path=idx, cache_dir=t / "cache", env_path=env,
            )
            self.assertFalse(r1["ok"])
            self.assertFalse(r2["ok"])

    def test_local_first_skips_api_and_caches_24h_for_pixabay_and_freesound_cc0(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            t = Path(tmp)
            assets = t / "assets"
            idx = t / "assets_index.json"
            cache = t / "cache"
            env = t / ".env"
            calls = {"json": 0, "dl": 0}
            seen_urls: list[str] = []

            def fake_json(url: str):
                calls["json"] += 1
                seen_urls.append(url)
                if "freesound.org" in url:
                    return {
                        "results": [
                            {
                                "id": 1,
                                "name": "non_cc0_skip",
                                "license": "http://creativecommons.org/licenses/by/4.0/",
                                "previews": {"preview-hq-mp3": "https://example.invalid/skip.mp3"},
                            },
                            {
                                "id": 2,
                                "name": "cc0_shankh",
                                "license": "http://creativecommons.org/publicdomain/zero/1.0/",
                                "previews": {"preview-hq-mp3": "https://example.invalid/shankh.mp3"},
                            },
                        ]
                    }
                return {
                    "hits": [
                        {"largeImageURL": "https://example.invalid/paper.jpg"}
                    ]
                }

            def fake_dl(url: str, dest: Path) -> Path:
                calls["dl"] += 1
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes(b"FAKE_MEDIA_BYTES_1234")
                return dest

            # 1) Freesound CC0 download
            r1 = af.fetch_freesound_cc0_audio(
                name="shankh", query="conch shell", category="sfx/mythology_history",
                api_key="demo-key", assets_dir=assets, index_path=idx, cache_dir=cache, env_path=env,
                http_get_json=fake_json, http_download=fake_dl,
            )
            self.assertTrue(r1["ok"], r1)
            self.assertEqual(r1["cached"], "downloaded")
            self.assertTrue(r1["asset"]["path"].endswith("assets/sfx/mythology_history/shankh.mp3"))
            self.assertIn("Creative+Commons+0", seen_urls[0])
            self.assertEqual(calls, {"json": 1, "dl": 1})

            # 2) Second lookup for same local file MUST NOT call API or download
            r2 = af.fetch_freesound_cc0_audio(
                name="shankh", query="conch shell", category="sfx/mythology_history",
                api_key="demo-key", assets_dir=assets, index_path=idx, cache_dir=cache, env_path=env,
                http_get_json=fake_json, http_download=fake_dl,
            )
            self.assertTrue(r2["ok"])
            self.assertEqual(r2["cached"], "local")
            self.assertEqual(calls, {"json": 1, "dl": 1})

            # 3) Pixabay download + 24h query cache reuse for different slug with same query
            r3 = af.fetch_pixabay_asset(
                name="paper_texture", query="vintage paper", category="visual_effects/paper_cut_overlays",
                api_key="demo-key", assets_dir=assets, index_path=idx, cache_dir=cache, env_path=env,
                http_get_json=fake_json, http_download=fake_dl,
            )
            self.assertTrue(r3["ok"])
            self.assertEqual(calls, {"json": 2, "dl": 2})

            r4 = af.fetch_pixabay_asset(
                name="torn_paper_edge", query="vintage paper", category="visual_effects/paper_cut_overlays",
                api_key="demo-key", assets_dir=assets, index_path=idx, cache_dir=cache, env_path=env,
                http_get_json=fake_json, http_download=fake_dl,
            )
            self.assertTrue(r4["ok"])
            self.assertEqual(r4["cached"], "query_24h")
            self.assertEqual(calls, {"json": 2, "dl": 3})

            # 4) Verify plan reports local availability accurately
            plan = af.resolve_editing_plan("mythology_devotional", assets_dir=assets, index_path=idx)
            shankh_slot = next(s for s in plan["scene_sfx"] if s["slot"].endswith("shankh"))
            self.assertTrue(shankh_slot["available_locally"])
            saved = json.loads(idx.read_text(encoding="utf-8"))
            self.assertEqual(len(saved["assets"]), 3)


if __name__ == "__main__":
    unittest.main()
