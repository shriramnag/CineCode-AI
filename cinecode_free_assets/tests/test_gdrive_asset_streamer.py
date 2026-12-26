"""Unit tests for cinecode_free_assets/gdrive_asset_streamer.py (offline, stdlib only)."""

from __future__ import annotations

import hashlib
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import gdrive_asset_streamer as gas  # noqa: E402


class TestGDriveAssetStreamer(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.root = Path(self._tmp.name)
        self.index_path = self.root / "gdrive_assets_index.json"
        self.cache_dir = self.root / "temp_edit_cache"
        self.local_assets = self.root / "assets"
        self.local_assets.mkdir(parents=True)

        self.payload_a = b"ID3-fake-whoosh-audio-bytes-001"
        self.sha_a = hashlib.sha256(self.payload_a).hexdigest()
        self.payload_b = b"ID3-fake-horror-wind-bytes-002"
        self.sha_b = hashlib.sha256(self.payload_b).hexdigest()

        self.index_path.write_text(
            json.dumps(
                {
                    "schema_version": 1,
                    "drive_folder": "CineCode_Assets",
                    "items": [
                        {
                            "id": "whoosh_1",
                            "name": "Whoosh 1",
                            "category": "sfx/transitions",
                            "drive_file_id": "1AbCdEfGhIjKlMnOpQrStUv",
                            "filename": "whoosh_1.mp3",
                            "size_bytes": len(self.payload_a),
                            "sha256": self.sha_a,
                            "license": "CC0",
                        },
                        {
                            "id": "wind_1",
                            "name": "Creepy Wind",
                            "category": "sfx/horror",
                            "drive_url": "https://drive.google.com/file/d/2XyZ0123456789AbCdEfGh/view?usp=sharing",
                            "filename": "creepy_wind.mp3",
                            "size_bytes": len(self.payload_b),
                            "sha256": self.sha_b,
                            "license": "CC0",
                        },
                        {
                            "id": "huge_1",
                            "name": "Too Large",
                            "category": "bgm/horror_suspense",
                            "drive_file_id": "3HugeFileId0123456789Ab",
                            "filename": "huge.mp3",
                            "size_bytes": 50 * 1024 * 1024,
                            "sha256": "",
                            "license": "CC0",
                        },
                    ],
                }
            ),
            encoding="utf-8",
        )
        self.calls: list[str] = []

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def _fake_dl(self, file_id: str, part: Path, max_bytes: int) -> None:
        self.calls.append(file_id)
        if file_id == "1AbCdEfGhIjKlMnOpQrStUv":
            part.write_bytes(self.payload_a)
        elif file_id == "2XyZ0123456789AbCdEfGh":
            part.write_bytes(self.payload_b)
        else:
            part.write_bytes(b"corrupted-data")

    def test_extract_drive_file_id(self) -> None:
        self.assertEqual(gas.extract_drive_file_id("1AbCdEfGhIjKlMnOpQrStUv"), "1AbCdEfGhIjKlMnOpQrStUv")
        self.assertEqual(
            gas.extract_drive_file_id("https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrStUv/view?usp=sharing"),
            "1AbCdEfGhIjKlMnOpQrStUv",
        )
        self.assertEqual(
            gas.extract_drive_file_id("https://drive.google.com/open?id=2XyZ0123456789AbCdEfGh"),
            "2XyZ0123456789AbCdEfGh",
        )
        with self.assertRaises(ValueError):
            gas.extract_drive_file_id("bad")

    def test_scene_session_fetches_and_auto_cleans(self) -> None:
        streamer = gas.GDriveAssetStreamer(
            index_path=self.index_path,
            cache_dir=self.cache_dir,
            local_assets_root=self.local_assets,
            downloader=self._fake_dl,
        )
        with streamer.scene_session(["whoosh_1", "wind_1"]) as paths:
            self.assertEqual(len(paths), 2)
            self.assertTrue(paths["whoosh_1"].is_file())
            self.assertTrue(paths["wind_1"].is_file())
            self.assertEqual(paths["whoosh_1"].read_bytes(), self.payload_a)
            self.assertTrue(self.cache_dir.exists())
        self.assertFalse(self.cache_dir.exists())
        self.assertEqual(len(self.calls), 2)

    def test_local_first_skips_download(self) -> None:
        local_dir = self.local_assets / "sfx" / "transitions"
        local_dir.mkdir(parents=True)
        local_file = local_dir / "whoosh_1.mp3"
        local_file.write_bytes(self.payload_a)

        streamer = gas.GDriveAssetStreamer(
            index_path=self.index_path,
            cache_dir=self.cache_dir,
            local_assets_root=self.local_assets,
            downloader=self._fake_dl,
        )
        with streamer.scene_session(["whoosh_1"]) as paths:
            self.assertEqual(paths["whoosh_1"], local_file.resolve())
        self.assertEqual(self.calls, [])

    def test_size_limit_and_sha_mismatch_and_cleanup_on_error(self) -> None:
        streamer = gas.GDriveAssetStreamer(
            index_path=self.index_path,
            cache_dir=self.cache_dir,
            local_assets_root=self.local_assets,
            downloader=self._fake_dl,
        )
        with self.assertRaises(ValueError):
            streamer.fetch_asset("huge_1")

        # Register bad SHA entry and confirm cleanup on error
        streamer.register_entry(
            asset_id="bad_sha",
            name="Bad",
            category="sfx/horror",
            drive_file_id_or_url="4BadShaFileId0123456789",
            filename="bad.mp3",
            size_bytes=10,
            sha256="0" * 64,
        )
        with self.assertRaises(ValueError):
            with streamer.scene_session(["whoosh_1", "bad_sha"]):
                pass
        self.assertFalse(self.cache_dir.exists())

    def test_register_entry_and_max_scene_files(self) -> None:
        streamer = gas.GDriveAssetStreamer(
            index_path=self.index_path,
            cache_dir=self.cache_dir,
            local_assets_root=self.local_assets,
            max_scene_files=2,
            downloader=self._fake_dl,
        )
        entry = streamer.register_entry(
            asset_id="shankh_1",
            name="Shankh",
            category="sfx/mythology_history",
            drive_file_id_or_url="https://drive.google.com/file/d/5ShankhId0123456789AbC/view",
            filename="shankh.mp3",
        )
        self.assertEqual(entry["drive_file_id"], "5ShankhId0123456789AbC")
        with self.assertRaises(ValueError):
            streamer.fetch_scene_assets(["whoosh_1", "wind_1", "shankh_1"])


if __name__ == "__main__":
    unittest.main()
