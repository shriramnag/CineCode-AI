"""Multi-Account Google Drive Storage Pool Manager for CineCode-AI.

Zero hardcoded emails, folder IDs, or OAuth client secrets.
Each user selects a preset (`1_account_lite`, `3_account_balanced`, `5_account_pro`)
and may add unlimited extra custom slots (`6+`).

Supports:
  - Extracting clean Google Drive folder IDs from raw IDs or share URLs.
  - Generating an exact local starter folder tree (for manual upload without OAuth).
  - Creating the full nested folder structure directly on Google Drive via the official
    Drive v3 REST API when the user provides a valid `drive.file` OAuth access token.
  - Smart auto-routing that skips slots at/above `auto_switch_threshold_percent` (default 90%).

Pure Python standard library only.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional

DEFAULT_PRESETS_PATH = Path(__file__).resolve().parent / "drive_pool_presets.json"
DEFAULT_CONFIG_PATH = Path.home() / ".config" / "cinecode" / "drive_pool.json"
DRIVE_FILES_API = "https://www.googleapis.com/drive/v3/files"
FOLDER_MIME = "application/vnd.google-apps.folder"

_ID_RE = re.compile(r"^[A-Za-z0-9_-]{10,120}$")
_FOLDER_URL_PATTERNS = (
    re.compile(r"/drive(?:/u/\d+)?/folders/([A-Za-z0-9_-]{10,120})"),
    re.compile(r"/file/d/([A-Za-z0-9_-]{10,120})"),
    re.compile(r"[?&]id=([A-Za-z0-9_-]{10,120})"),
)


def extract_folder_id(value: str) -> str:
    """Extract a Google Drive folder ID from a raw ID or share URL."""
    raw = (value or "").strip()
    if not raw:
        return ""
    for pat in _FOLDER_URL_PATTERNS:
        m = pat.search(raw)
        if m:
            return m.group(1)
    if _ID_RE.match(raw):
        return raw
    raise ValueError(f"Invalid Google Drive folder ID or URL: {value!r}")


def _safe_segment(seg: str) -> str:
    clean = seg.strip().replace("\\", "/")
    if not clean or "\x00" in clean or clean.startswith("/") or ".." in Path(clean).parts:
        raise ValueError(f"Unsafe folder name blocked: {seg!r}")
    return clean


def _escape_drive_q(value: str) -> str:
    return value.replace("\\", "\\\\").replace("'", "\\'")


class DrivePoolManager:
    def __init__(
        self,
        presets_path: Path | str = DEFAULT_PRESETS_PATH,
        config_path: Path | str = DEFAULT_CONFIG_PATH,
        api_caller: Optional[Callable[[str, str, Optional[Dict[str, Any]], str], Dict[str, Any]]] = None,
    ) -> None:
        self.presets_path = Path(presets_path)
        self.config_path = Path(config_path)
        self._api_caller = api_caller

    def load_presets(self) -> Dict[str, Any]:
        return json.loads(self.presets_path.read_text(encoding="utf-8"))

    def init_from_preset(self, preset_key: str) -> Dict[str, Any]:
        spec = self.load_presets()
        presets = spec.get("presets", {})
        if preset_key not in presets:
            raise KeyError(f"Unknown preset: {preset_key}. Choose from {list(presets.keys())}")
        chosen = presets[preset_key]
        slots = []
        for slot in chosen.get("slots", []):
            slots.append(
                {
                    "slot_id": slot["slot_id"],
                    "role": slot["role"],
                    "title": slot["title"],
                    "root_folder": slot["root_folder"],
                    "subfolders": list(slot.get("subfolders", [])),
                    "account_label": "",
                    "folder_id": "",
                    "subfolder_ids": {},
                    "safe_quota_gb": float(spec.get("default_safe_quota_gb", 12.0)),
                    "used_gb": 0.0,
                }
            )
        config = {
            "schema_version": spec.get("schema_version", "1.0.0"),
            "active_preset": preset_key,
            "default_safe_quota_gb": float(spec.get("default_safe_quota_gb", 12.0)),
            "auto_switch_threshold_percent": int(spec.get("auto_switch_threshold_percent", 90)),
            "default_temp_cache_limit_mb": int(spec.get("default_temp_cache_limit_mb", 512)),
            "slots": slots,
        }
        return config

    def load_config(self) -> Dict[str, Any]:
        if not self.config_path.is_file():
            return self.init_from_preset("1_account_lite")
        return json.loads(self.config_path.read_text(encoding="utf-8"))

    def save_config(self, config: Dict[str, Any]) -> Path:
        self.config_path.parent.mkdir(parents=True, exist_ok=True)
        tmp = self.config_path.with_suffix(".json.part")
        tmp.write_text(json.dumps(config, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        try:
            os.chmod(tmp, 0o600)
        except OSError:
            pass
        os.replace(tmp, self.config_path)
        return self.config_path

    def add_custom_slot(
        self,
        config: Dict[str, Any],
        title: str,
        role: str = "extra_storage",
        root_folder: str = "",
        subfolders: Optional[List[str]] = None,
        account_label: str = "",
        folder_id_or_url: str = "",
        safe_quota_gb: Optional[float] = None,
    ) -> Dict[str, Any]:
        slots = config.setdefault("slots", [])
        next_num = len(slots) + 1
        slot_id = f"slot_{next_num}"
        safe_root = _safe_segment(root_folder.strip() or f"CineCode_Extra_{next_num}")
        slot = {
            "slot_id": slot_id,
            "role": role.strip() or "extra_storage",
            "title": title.strip() or f"अतिरिक्त ड्राइव {next_num}",
            "root_folder": safe_root,
            "subfolders": [_safe_segment(s) for s in (subfolders or ["backups", "exports"])],
            "account_label": account_label.strip(),
            "folder_id": extract_folder_id(folder_id_or_url) if folder_id_or_url.strip() else "",
            "subfolder_ids": {},
            "safe_quota_gb": float(
                safe_quota_gb if safe_quota_gb is not None else config.get("default_safe_quota_gb", 12.0)
            ),
            "used_gb": 0.0,
        }
        slots.append(slot)
        return slot

    def set_slot_folder(
        self,
        config: Dict[str, Any],
        slot_id: str,
        folder_id_or_url: str,
        account_label: Optional[str] = None,
        used_gb: Optional[float] = None,
    ) -> Dict[str, Any]:
        for slot in config.get("slots", []):
            if slot.get("slot_id") == slot_id:
                slot["folder_id"] = extract_folder_id(folder_id_or_url)
                if account_label is not None:
                    slot["account_label"] = account_label.strip()
                if used_gb is not None:
                    slot["used_gb"] = max(0.0, float(used_gb))
                return slot
        raise KeyError(f"Slot not found: {slot_id}")

    def usage_percent(self, slot: Dict[str, Any]) -> float:
        quota = max(0.01, float(slot.get("safe_quota_gb", 12.0)))
        used = max(0.0, float(slot.get("used_gb", 0.0)))
        return round((used / quota) * 100.0, 2)

    def select_slot_for_upload(
        self,
        config: Dict[str, Any],
        preferred_role: str,
        required_gb: float = 0.0,
        require_linked_folder: bool = False,
    ) -> Dict[str, Any]:
        """Pick the matching slot if below threshold; otherwise auto-switch to next slot with room."""
        threshold = float(config.get("auto_switch_threshold_percent", 90))
        slots = list(config.get("slots", []))
        if not slots:
            raise ValueError("No Drive slots configured.")

        def _eligible(s: Dict[str, Any]) -> bool:
            if require_linked_folder and not str(s.get("folder_id", "")).strip():
                return False
            quota = max(0.01, float(s.get("safe_quota_gb", 12.0)))
            used = max(0.0, float(s.get("used_gb", 0.0)))
            projected_pct = ((used + max(0.0, required_gb)) / quota) * 100.0
            return projected_pct < threshold and (used + max(0.0, required_gb)) <= quota

        # 1. Preferred role match (also allow all_in_one_lite / assets_and_system fallback)
        role_low = preferred_role.strip().lower()
        for s in slots:
            if str(s.get("role", "")).lower() == role_low and _eligible(s):
                return s
        # 2. Any other eligible slot (overflow / auto-switch!)
        for s in slots:
            if _eligible(s):
                return s
        raise RuntimeError(
            f"All configured Drive slots are at or above {threshold:.0f}% threshold. "
            "Please add another Google Drive slot (+)."
        )

    def materialize_local_tree(self, config: Dict[str, Any], output_dir: Path | str) -> List[Path]:
        """Create local empty starter folders matching the selected preset (for easy manual upload)."""
        base = Path(output_dir).resolve()
        created: List[Path] = []
        for slot in config.get("slots", []):
            root_name = _safe_segment(slot["root_folder"])
            slot_root = base / root_name
            slot_root.mkdir(parents=True, exist_ok=True)
            created.append(slot_root)
            for sub in slot.get("subfolders", []):
                target = (slot_root / _safe_segment(sub)).resolve()
                if slot_root not in target.parents and target != slot_root:
                    raise ValueError(f"Subfolder escapes root: {sub!r}")
                target.mkdir(parents=True, exist_ok=True)
                created.append(target)
        return created

    def _drive_request(
        self,
        method: str,
        url: str,
        payload: Optional[Dict[str, Any]],
        access_token: str,
    ) -> Dict[str, Any]:
        if self._api_caller is not None:
            return self._api_caller(method, url, payload, access_token)
        data = json.dumps(payload).encode("utf-8") if payload is not None else None
        headers = {
            "Authorization": f"Bearer {access_token}",
            "User-Agent": "CineCode-AI/1.0",
        }
        if data is not None:
            headers["Content-Type"] = "application/json; charset=utf-8"
        req = urllib.request.Request(url, data=data, headers=headers, method=method)
        try:
            with urllib.request.urlopen(req, timeout=25) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as exc:
            body = exc.read().decode("utf-8", errors="ignore")
            raise RuntimeError(f"Google Drive API HTTP {exc.code}: {body[:300]}") from exc

    def _find_or_create_folder(self, name: str, parent_id: Optional[str], access_token: str) -> str:
        q_parts = [
            f"name = '{_escape_drive_q(name)}'",
            f"mimeType = '{FOLDER_MIME}'",
            "trashed = false",
        ]
        if parent_id:
            q_parts.append(f"'{_escape_drive_q(parent_id)}' in parents")
        q = urllib.parse.quote(" and ".join(q_parts))
        list_url = f"{DRIVE_FILES_API}?q={q}&fields=files(id,name)&pageSize=1"
        res = self._drive_request("GET", list_url, None, access_token)
        files = res.get("files", [])
        if files and files[0].get("id"):
            return str(files[0]["id"])
        meta: Dict[str, Any] = {"name": name, "mimeType": FOLDER_MIME}
        if parent_id:
            meta["parents"] = [parent_id]
        created = self._drive_request("POST", DRIVE_FILES_API, meta, access_token)
        fid = str(created.get("id", ""))
        if not fid:
            raise RuntimeError(f"Google Drive did not return folder ID for '{name}'.")
        return fid

    def provision_slot_on_drive(
        self,
        config: Dict[str, Any],
        slot_id: str,
        access_token: str,
    ) -> Dict[str, Any]:
        """Idempotently create `root_folder` and all nested `subfolders` on Drive using OAuth token."""
        token = (access_token or "").strip()
        if not token:
            raise ValueError("A valid Google OAuth 2.0 access token (drive.file scope) is required.")
        slot = next((s for s in config.get("slots", []) if s.get("slot_id") == slot_id), None)
        if slot is None:
            raise KeyError(f"Slot not found: {slot_id}")

        root_id = slot.get("folder_id") or self._find_or_create_folder(
            _safe_segment(slot["root_folder"]), None, token
        )
        slot["folder_id"] = root_id
        sub_ids: Dict[str, str] = dict(slot.get("subfolder_ids", {}))

        # Memoize every intermediate folder path so nested paths reuse parent IDs without duplicates
        for rel in slot.get("subfolders", []):
            safe_rel = _safe_segment(rel)
            parts = [p for p in safe_rel.split("/") if p]
            parent_id = root_id
            accum = ""
            for part in parts:
                accum = f"{accum}/{part}" if accum else part
                if accum in sub_ids and sub_ids[accum]:
                    parent_id = sub_ids[accum]
                else:
                    fid = self._find_or_create_folder(part, parent_id, token)
                    sub_ids[accum] = fid
                    parent_id = fid

        slot["subfolder_ids"] = sub_ids
        return slot


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI Multi-Account Google Drive Storage Pool")
    parser.add_argument("--presets", default=str(DEFAULT_PRESETS_PATH))
    parser.add_argument("--config", default=str(DEFAULT_CONFIG_PATH))
    sub = parser.add_subparsers(dest="cmd", required=True)

    sub.add_parser("presets", help="List available presets")

    p_init = sub.add_parser("init", help="Initialize local drive_pool.json from preset")
    p_init.add_argument("preset", choices=["1_account_lite", "3_account_balanced", "5_account_pro"])

    p_tree = sub.add_parser("make-local-tree", help="Create starter folder tree locally for manual upload")
    p_tree.add_argument("output_dir")

    p_route = sub.add_parser("route", help="Select best Drive slot for a role (auto-switches at >=90%)")
    p_route.add_argument("role")
    p_route.add_argument("--required-gb", type=float, default=0.0)

    p_prov = sub.add_parser("provision-slot", help="Create folders on Google Drive using GDRIVE_ACCESS_TOKEN env")
    p_prov.add_argument("slot_id")

    args = parser.parse_args(argv)
    mgr = DrivePoolManager(presets_path=args.presets, config_path=args.config)

    if args.cmd == "presets":
        data = mgr.load_presets().get("presets", {})
        out = {k: {"label": v["label"], "best_for": v["best_for"], "slots": len(v["slots"])} for k, v in data.items()}
        print(json.dumps(out, ensure_ascii=False, indent=2))
        return 0
    if args.cmd == "init":
        cfg = mgr.init_from_preset(args.preset)
        saved = mgr.save_config(cfg)
        print(json.dumps({"saved": str(saved), "preset": args.preset, "slots": len(cfg["slots"])}, ensure_ascii=False))
        return 0
    if args.cmd == "make-local-tree":
        cfg = mgr.load_config()
        created = mgr.materialize_local_tree(cfg, args.output_dir)
        print(json.dumps({"created_count": len(created), "output_dir": str(Path(args.output_dir).resolve())}))
        return 0
    if args.cmd == "route":
        cfg = mgr.load_config()
        chosen = mgr.select_slot_for_upload(cfg, args.role, required_gb=args.required_gb)
        print(json.dumps({"slot_id": chosen["slot_id"], "role": chosen["role"], "root_folder": chosen["root_folder"]}))
        return 0
    if args.cmd == "provision-slot":
        token = os.environ.get("GDRIVE_ACCESS_TOKEN", "")
        cfg = mgr.load_config()
        slot = mgr.provision_slot_on_drive(cfg, args.slot_id, token)
        mgr.save_config(cfg)
        print(json.dumps({"slot_id": slot["slot_id"], "folder_id": slot["folder_id"], "subfolders": len(slot["subfolder_ids"])}))
        return 0
    return 1


if __name__ == "__main__":
    sys.exit(main())
