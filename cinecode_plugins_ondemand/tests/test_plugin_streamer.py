"""Unit tests for cinecode_plugins_ondemand/plugin_streamer.py (offline, stdlib only)."""

from __future__ import annotations

import hashlib
import json
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import plugin_streamer as ps  # noqa: E402


class TestPluginStreamer(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.root = Path(self._tmp.name)
        self.manifest = self.root / "plugins_manifest.json"
        self.cache = self.root / "temp_plugin_cache"
        self.local_root = self.root / "local_plugins"
        self.local_root.mkdir(parents=True)

        self.good_zip = self.root / "good_plugin.zip"
        with zipfile.ZipFile(self.good_zip, "w") as zf:
            zf.writestr("cinecode_plugins-main/blender-forge/plugin.json", '{"name":"blender-forge"}')
            zf.writestr("cinecode_plugins-main/blender-forge/skills/scene.md", "# Scene")
            zf.writestr("cinecode_plugins-main/other/ignore.txt", "skip")
        self.good_sha = hashlib.sha256(self.good_zip.read_bytes()).hexdigest()

        self.evil_zip = self.root / "evil.zip"
        with zipfile.ZipFile(self.evil_zip, "w") as zf:
            zf.writestr("../../pwned.txt", "bad")

        self.manifest.write_text(
            json.dumps(
                {
                    "schema_version": 1,
                    "drive_folder": "CineCode_Plugins",
                    "plugins": [
                        {
                            "id": "small-script",
                            "approx_size_kb": 120,
                            "mode": "local",
                            "drive_file_id": "",
                            "github_zip_url": "",
                        },
                        {
                            "id": "blender-forge",
                            "approx_size_kb": 2970,
                            "mode": "on_demand",
                            "drive_file_id": "1GoodDriveId0123456789",
                            "github_zip_url": "https://example.com/repo.zip",
                            "github_subpath": "blender-forge",
                            "sha256": self.good_sha,
                        },
                        {
                            "id": "evil-plugin",
                            "approx_size_kb": 10,
                            "mode": "on_demand",
                            "drive_file_id": "",
                            "github_zip_url": "https://example.com/evil.zip",
                        },
                    ],
                }
            ),
            encoding="utf-8",
        )
        self.dl_calls: list[str] = []

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def _fake_dl(self, url: str, part: Path, max_bytes: int) -> None:
        self.dl_calls.append(url)
        if "evil.zip" in url:
            part.write_bytes(self.evil_zip.read_bytes())
        else:
            part.write_bytes(self.good_zip.read_bytes())

    def test_local_plugin_not_deleted_on_exit(self) -> None:
        pdir = self.local_root / "small-script"
        pdir.mkdir()
        (pdir / "plugin.json").write_text("{}")

        streamer = ps.PluginStreamer(
            manifest_path=self.manifest,
            cache_dir=self.cache,
            local_roots=[self.local_root],
            downloader=self._fake_dl,
        )
        with streamer.use_plugin("small-script") as loaded:
            self.assertEqual(loaded, pdir)
        self.assertTrue(pdir.is_dir())
        self.assertEqual(self.dl_calls, [])

    def test_on_demand_loads_subpath_and_auto_cleans(self) -> None:
        streamer = ps.PluginStreamer(
            manifest_path=self.manifest,
            cache_dir=self.cache,
            local_roots=[self.local_root],
            downloader=self._fake_dl,
        )
        with streamer.use_plugin("blender-forge") as loaded:
            self.assertTrue((loaded / "cinecode_plugins-main" / "blender-forge" / "plugin.json").is_file())
            self.assertTrue(self.cache.exists())
        self.assertFalse(self.cache.exists())
        self.assertEqual(len(self.dl_calls), 1)
        self.assertIn("drive.google.com", self.dl_calls[0])

    def test_zip_slip_blocked_and_cache_clean(self) -> None:
        streamer = ps.PluginStreamer(
            manifest_path=self.manifest,
            cache_dir=self.cache,
            local_roots=[self.local_root],
            downloader=self._fake_dl,
        )
        with self.assertRaises(RuntimeError):
            streamer.load_plugin("evil-plugin")
        self.assertFalse((self.cache / "evil-plugin").exists())

    def test_list_modes(self) -> None:
        streamer = ps.PluginStreamer(
            manifest_path=self.manifest,
            cache_dir=self.cache,
            local_roots=[self.local_root],
        )
        self.assertEqual(len(streamer.list_plugins("local")), 1)
        self.assertEqual(len(streamer.list_plugins("on_demand")), 2)


if __name__ == "__main__":
    unittest.main()
