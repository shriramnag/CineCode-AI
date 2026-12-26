"""Unit tests for cinecode_gdrive_pool/drive_pool_manager.py (offline, stdlib only)."""

from __future__ import annotations

import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import drive_pool_manager as dpm  # noqa: E402


class TestDrivePoolManager(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.root = Path(self._tmp.name)
        self.cfg_path = self.root / "drive_pool.json"
        self.created_folders: list[tuple[str, str | None]] = []
        self._id_counter = 0

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def _fake_api(self, method: str, url: str, payload: dict | None, token: str) -> dict:
        if method == "GET":
            return {"files": []}
        assert payload is not None
        self._id_counter += 1
        fid = f"FAKE_FOLDER_{self._id_counter:04d}"
        parent = (payload.get("parents") or [None])[0]
        self.created_folders.append((payload["name"], parent))
        return {"id": fid}

    def test_extract_folder_id(self) -> None:
        self.assertEqual(
            dpm.extract_folder_id("https://drive.google.com/drive/folders/1AbCdEfGhIjKlMnOpQrStUv?usp=sharing"),
            "1AbCdEfGhIjKlMnOpQrStUv",
        )
        self.assertEqual(
            dpm.extract_folder_id("https://drive.google.com/drive/u/2/folders/2XyZ0123456789AbCdEfGh"),
            "2XyZ0123456789AbCdEfGh",
        )
        self.assertEqual(dpm.extract_folder_id("3PlainFolderId123456"), "3PlainFolderId123456")
        with self.assertRaises(ValueError):
            dpm.extract_folder_id("bad")

    def test_presets_and_custom_slot(self) -> None:
        mgr = dpm.DrivePoolManager(config_path=self.cfg_path)
        p1 = mgr.init_from_preset("1_account_lite")
        p3 = mgr.init_from_preset("3_account_balanced")
        p5 = mgr.init_from_preset("5_account_pro")
        self.assertEqual(len(p1["slots"]), 1)
        self.assertEqual(len(p3["slots"]), 3)
        self.assertEqual(len(p5["slots"]), 5)
        self.assertEqual(p5["default_safe_quota_gb"], 12.0)
        self.assertEqual(p5["auto_switch_threshold_percent"], 90)
        self.assertEqual(p5["default_temp_cache_limit_mb"], 512)

        extra = mgr.add_custom_slot(p5, title="अतिरिक्त वीडियो मॉडल", role="video_models")
        self.assertEqual(extra["slot_id"], "slot_6")
        self.assertEqual(len(p5["slots"]), 6)

    def test_auto_switch_threshold_at_90_percent(self) -> None:
        mgr = dpm.DrivePoolManager(config_path=self.cfg_path)
        cfg = mgr.init_from_preset("5_account_pro")
        # Fill slot_5 (video_models) past 90% (11.0 / 12.0 = 91.67%)
        mgr.set_slot_folder(cfg, "slot_5", "1VideoFullFolderId1234", used_gb=11.0)
        # Should auto-switch away from slot_5 to slot_1 (or first eligible slot)
        chosen = mgr.select_slot_for_upload(cfg, "video_models", required_gb=0.5)
        self.assertNotEqual(chosen["slot_id"], "slot_5")

        # When slot_5 has plenty of room, it stays on video_models slot_5
        mgr.set_slot_folder(cfg, "slot_5", "1VideoFullFolderId1234", used_gb=2.0)
        chosen2 = mgr.select_slot_for_upload(cfg, "video_models", required_gb=3.0)
        self.assertEqual(chosen2["slot_id"], "slot_5")

    def test_materialize_local_tree(self) -> None:
        mgr = dpm.DrivePoolManager(config_path=self.cfg_path)
        cfg = mgr.init_from_preset("3_account_balanced")
        out_dir = self.root / "starter"
        created = mgr.materialize_local_tree(cfg, out_dir)
        self.assertGreater(len(created), 15)
        self.assertTrue((out_dir / "CineCode_Assets_System" / "sfx" / "horror").is_dir())
        self.assertTrue((out_dir / "CineCode_Models_Light" / "llm_gguf").is_dir())
        self.assertTrue((out_dir / "CineCode_Models_Image" / "sdxl").is_dir())

    def test_provision_slot_on_drive_idempotent_nesting(self) -> None:
        mgr = dpm.DrivePoolManager(config_path=self.cfg_path, api_caller=self._fake_api)
        cfg = mgr.init_from_preset("5_account_pro")
        slot = mgr.provision_slot_on_drive(cfg, "slot_1", "fake_oauth_token")
        self.assertEqual(slot["folder_id"], "FAKE_FOLDER_0001")
        # `sfx` parent created once even though 5 `sfx/*` subfolders exist
        sfx_entries = [name for name, parent in self.created_folders if name == "sfx"]
        self.assertEqual(len(sfx_entries), 1)
        self.assertIn("sfx/transitions", slot["subfolder_ids"])
        self.assertIn("visual_effects/light_leaks_transitions", slot["subfolder_ids"])
        saved = mgr.save_config(cfg)
        self.assertTrue(saved.is_file())


if __name__ == "__main__":
    unittest.main()
