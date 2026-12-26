"""Google Drive On-Demand Asset Streaming module for CineCode-AI.

Keeps heavy SFX, BGM, and visual overlays inside Google Drive (`CineCode_Assets/`).
Only a tiny JSON index (`gdrive_assets_index.json`) lives inside the app/repo.
During editing, only the few files required for the current scene are fetched into
`temp_edit_cache/` and automatically purged once rendering/exporting finishes.

Pure Python standard library only (lightweight for 4GB RAM Android/Termux devices).
"""

from __future__ import annotations

import argparse
import contextlib
import hashlib
import http.cookiejar
import json
import os
import re
import shutil
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any, Callable, Dict, Iterator, List, Optional

DEFAULT_INDEX_PATH = Path(__file__).resolve().parent / "gdrive_assets_index.json"
DEFAULT_CACHE_DIR = Path(__file__).resolve().parent / "temp_edit_cache"
DEFAULT_LOCAL_ASSETS_ROOT = Path(__file__).resolve().parent.parent / "assets"
DEFAULT_MAX_FILE_BYTES = 25 * 1024 * 1024  # 25 MB safety limit per asset
DEFAULT_MAX_SCENE_FILES = 6
CHUNK_SIZE = 64 * 1024

_DRIVE_FILE_ID_RE = re.compile(r"^[A-Za-z0-9_-]{10,120}$")
_DRIVE_URL_PATTERNS = (
    re.compile(r"/file/d/([A-Za-z0-9_-]{10,120})"),
    re.compile(r"[?&]id=([A-Za-z0-9_-]{10,120})"),
)
_CONFIRM_TOKEN_PATTERNS = (
    re.compile(r'confirm=([0-9A-Za-z_-]+)'),
    re.compile(r'name="confirm"\s+value="([^"]+)"'),
)


def extract_drive_file_id(value: str) -> str:
    """Extract a Google Drive file ID from a raw ID or share URL."""
    raw = (value or "").strip()
    if not raw:
        raise ValueError("Google Drive file ID/URL is empty.")
    for pat in _DRIVE_URL_PATTERNS:
        m = pat.search(raw)
        if m:
            return m.group(1)
    if _DRIVE_FILE_ID_RE.match(raw):
        return raw
    raise ValueError(f"Invalid Google Drive file ID or URL: {value!r}")


def _safe_rel_path(base: Path, rel: str) -> Path:
    """Resolve `rel` safely inside `base`, blocking path traversal."""
    if not rel or "\x00" in rel or "\\" in rel:
        raise ValueError(f"Unsafe relative path: {rel!r}")
    p = Path(rel)
    if p.is_absolute() or ".." in p.parts:
        raise ValueError(f"Path traversal blocked: {rel!r}")
    base_resolved = base.resolve()
    target = (base_resolved / p).resolve()
    if target != base_resolved and base_resolved not in target.parents:
        raise ValueError(f"Resolved path escapes target directory: {rel!r}")
    return target


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        while True:
            chunk = fh.read(CHUNK_SIZE)
            if not chunk:
                break
            digest.update(chunk)
    return digest.hexdigest()


class GDriveAssetStreamer:
    """Streams scene assets on demand from Google Drive (`CineCode_Assets/`)."""

    def __init__(
        self,
        index_path: Path | str = DEFAULT_INDEX_PATH,
        cache_dir: Path | str = DEFAULT_CACHE_DIR,
        local_assets_root: Path | str = DEFAULT_LOCAL_ASSETS_ROOT,
        max_file_bytes: int = DEFAULT_MAX_FILE_BYTES,
        max_scene_files: int = DEFAULT_MAX_SCENE_FILES,
        timeout: int = 30,
        downloader: Optional[Callable[[str, Path, int], None]] = None,
    ) -> None:
        self.index_path = Path(index_path)
        self.cache_dir = Path(cache_dir)
        self.local_assets_root = Path(local_assets_root)
        self.max_file_bytes = max_file_bytes
        self.max_scene_files = max_scene_files
        self.timeout = timeout
        self._downloader = downloader
        self._index_cache: Optional[Dict[str, Any]] = None

    def load_index(self, force_reload: bool = False) -> Dict[str, Any]:
        if self._index_cache is not None and not force_reload:
            return self._index_cache
        if not self.index_path.is_file():
            self._index_cache = {
                "schema_version": 1,
                "drive_folder": "CineCode_Assets",
                "items": [],
            }
            return self._index_cache
        data = json.loads(self.index_path.read_text(encoding="utf-8"))
        if not isinstance(data, dict):
            raise ValueError("Index JSON root must be an object.")
        self._index_cache = data
        return data

    def list_items(self, category: Optional[str] = None) -> List[Dict[str, Any]]:
        items = self.load_index().get("items", [])
        if not isinstance(items, list):
            return []
        if not category:
            return list(items)
        cat_norm = category.strip().lower().replace("\\", "/")
        return [
            item
            for item in items
            if str(item.get("category", "")).strip().lower().replace("\\", "/") == cat_norm
        ]

    def get_item(self, asset_id: str) -> Dict[str, Any]:
        key = asset_id.strip().lower()
        for item in self.list_items():
            if str(item.get("id", "")).strip().lower() == key:
                return item
            if str(item.get("name", "")).strip().lower() == key:
                return item
        raise KeyError(f"Asset not found in index: {asset_id}")

    def _local_existing_path(self, item: Dict[str, Any]) -> Optional[Path]:
        category = str(item.get("category", "")).strip("/")
        filename = str(item.get("filename", "")).strip()
        if not filename:
            return None
        rel = f"{category}/{filename}" if category else filename
        try:
            candidate = _safe_rel_path(self.local_assets_root, rel)
        except ValueError:
            return None
        if candidate.is_file() and candidate.stat().st_size > 0:
            expected_sha = str(item.get("sha256", "")).strip().lower()
            if not expected_sha or sha256_file(candidate) == expected_sha:
                return candidate
        return None

    def _cache_path_for(self, item: Dict[str, Any]) -> Path:
        asset_id = re.sub(r"[^a-zA-Z0-9._-]+", "_", str(item.get("id", "asset"))).strip("_") or "asset"
        filename = str(item.get("filename", "")).strip() or f"{asset_id}.bin"
        safe_name = os.path.basename(filename.replace("\\", "/"))
        if safe_name in ("", ".", ".."):
            safe_name = f"{asset_id}.bin"
        return _safe_rel_path(self.cache_dir, f"{asset_id}__{safe_name}")

    def _default_drive_download(self, file_id: str, part_path: Path, max_bytes: int) -> None:
        """Download a Google Drive file handling large-file confirm tokens."""
        clean_id = extract_drive_file_id(file_id)
        cj = http.cookiejar.CookieJar()
        opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))
        base_url = f"https://drive.google.com/uc?export=download&id={urllib.parse.quote(clean_id)}"
        req = urllib.request.Request(base_url, headers={"User-Agent": "CineCode-AI/1.0"})

        def _stream_response(resp: Any) -> bool:
            ctype = str(resp.headers.get("Content-Type", "")).lower()
            if "text/html" in ctype:
                html = resp.read(256 * 1024).decode("utf-8", errors="ignore")
                token = None
                for cookie in cj:
                    if cookie.name.startswith("download_warning"):
                        token = cookie.value
                        break
                if not token:
                    for pat in _CONFIRM_TOKEN_PATTERNS:
                        m = pat.search(html)
                        if m:
                            token = m.group(1)
                            break
                if token:
                    confirm_url = (
                        f"https://drive.google.com/uc?export=download"
                        f"&confirm={urllib.parse.quote(token)}&id={urllib.parse.quote(clean_id)}"
                    )
                    confirm_req = urllib.request.Request(confirm_url, headers={"User-Agent": "CineCode-AI/1.0"})
                    with opener.open(confirm_req, timeout=self.timeout) as resp2:
                        ctype2 = str(resp2.headers.get("Content-Type", "")).lower()
                        if "text/html" in ctype2:
                            raise RuntimeError(
                                "Google Drive returned HTML instead of media file (check file sharing permission)."
                            )
                        self._write_stream_capped(resp2, part_path, max_bytes)
                    return True
                raise RuntimeError(
                    "Google Drive returned HTML without a confirmation token (check sharing = Anyone with link)."
                )
            self._write_stream_capped(resp, part_path, max_bytes)
            return True

        with opener.open(req, timeout=self.timeout) as resp:
            _stream_response(resp)

    @staticmethod
    def _write_stream_capped(resp: Any, dest: Path, max_bytes: int) -> None:
        dest.parent.mkdir(parents=True, exist_ok=True)
        total = 0
        with dest.open("wb") as fh:
            while True:
                chunk = resp.read(CHUNK_SIZE)
                if not chunk:
                    break
                total += len(chunk)
                if total > max_bytes:
                    raise ValueError(
                        f"Asset exceeds safety limit ({max_bytes // (1024 * 1024)} MB); download aborted."
                    )
                fh.write(chunk)
        if total == 0:
            raise RuntimeError("Downloaded empty asset file.")

    def fetch_asset(self, asset_id: str) -> Path:
        """Return a ready local path (local asset first, otherwise stream into `temp_edit_cache/`)."""
        item = self.get_item(asset_id)
        local_hit = self._local_existing_path(item)
        if local_hit is not None:
            return local_hit

        expected_sha = str(item.get("sha256", "")).strip().lower()
        target = self._cache_path_for(item)
        if target.is_file() and target.stat().st_size > 0:
            if not expected_sha or sha256_file(target) == expected_sha:
                return target
            target.unlink(missing_ok=True)

        size_declared = int(item.get("size_bytes", 0) or 0)
        if size_declared > self.max_file_bytes:
            raise ValueError(
                f"Asset '{asset_id}' ({size_declared} bytes) exceeds max_file_bytes ({self.max_file_bytes})."
            )

        raw_drive = str(item.get("drive_file_id") or item.get("drive_url") or "").strip()
        file_id = extract_drive_file_id(raw_drive)

        self.cache_dir.mkdir(parents=True, exist_ok=True)
        part = target.with_suffix(target.suffix + ".part")
        part.unlink(missing_ok=True)
        try:
            if self._downloader is not None:
                self._downloader(file_id, part, self.max_file_bytes)
            else:
                self._default_drive_download(file_id, part, self.max_file_bytes)
            if not part.is_file() or part.stat().st_size == 0:
                raise RuntimeError(f"Asset download produced no data for '{asset_id}'.")
            if part.stat().st_size > self.max_file_bytes:
                raise ValueError(f"Downloaded asset '{asset_id}' exceeded {self.max_file_bytes} bytes.")
            if expected_sha:
                actual = sha256_file(part)
                if actual != expected_sha:
                    raise ValueError(
                        f"SHA256 mismatch for '{asset_id}': expected {expected_sha}, got {actual}"
                    )
            os.replace(part, target)
            return target
        except Exception:
            part.unlink(missing_ok=True)
            raise

    def fetch_scene_assets(self, asset_ids: List[str]) -> Dict[str, Path]:
        """Download only the few assets required for the active scene."""
        unique_ids: List[str] = []
        for aid in asset_ids:
            clean = aid.strip()
            if clean and clean not in unique_ids:
                unique_ids.append(clean)
        if len(unique_ids) > self.max_scene_files:
            raise ValueError(
                f"Too many scene assets requested ({len(unique_ids)} > max {self.max_scene_files}). "
                "Keep scene fetches lightweight (2-3 files recommended)."
            )
        return {aid: self.fetch_asset(aid) for aid in unique_ids}

    def cleanup_cache(self) -> int:
        """Delete all temporary files in `temp_edit_cache/`. Returns bytes freed."""
        if not self.cache_dir.exists():
            return 0
        freed = 0
        for root, _, files in os.walk(self.cache_dir):
            for name in files:
                fp = Path(root) / name
                with contextlib.suppress(OSError):
                    freed += fp.stat().st_size
        shutil.rmtree(self.cache_dir, ignore_errors=True)
        return freed

    @contextlib.contextmanager
    def scene_session(self, asset_ids: List[str], auto_clean: bool = True) -> Iterator[Dict[str, Path]]:
        """Context manager: fetch scene assets, yield paths, then auto-purge `temp_edit_cache/`."""
        fetched: Dict[str, Path] = {}
        try:
            fetched = self.fetch_scene_assets(asset_ids)
            yield fetched
        finally:
            if auto_clean:
                self.cleanup_cache()

    def register_entry(
        self,
        asset_id: str,
        name: str,
        category: str,
        drive_file_id_or_url: str,
        filename: str,
        size_bytes: int = 0,
        sha256: str = "",
        license_name: str = "CC0",
    ) -> Dict[str, Any]:
        """Add or update an entry in `gdrive_assets_index.json`."""
        clean_drive_id = extract_drive_file_id(drive_file_id_or_url)
        data = self.load_index(force_reload=True)
        items = data.setdefault("items", [])
        entry = {
            "id": asset_id.strip(),
            "name": name.strip(),
            "category": category.strip().strip("/"),
            "drive_file_id": clean_drive_id,
            "drive_url": f"https://drive.google.com/file/d/{clean_drive_id}/view",
            "filename": os.path.basename(filename.replace("\\", "/")),
            "size_bytes": int(size_bytes),
            "sha256": sha256.strip().lower(),
            "license": license_name.strip(),
        }
        items = [it for it in items if str(it.get("id", "")).strip().lower() != entry["id"].lower()]
        items.append(entry)
        data["items"] = items
        self.index_path.parent.mkdir(parents=True, exist_ok=True)
        tmp = self.index_path.with_suffix(".json.part")
        tmp.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        os.replace(tmp, self.index_path)
        self._index_cache = data
        return entry


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI Google Drive On-Demand Asset Streamer")
    parser.add_argument("--index", default=str(DEFAULT_INDEX_PATH), help="Path to gdrive_assets_index.json")
    parser.add_argument("--cache", default=str(DEFAULT_CACHE_DIR), help="Path to temp_edit_cache/")
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_list = sub.add_parser("list", help="List indexed assets")
    p_list.add_argument("--category", default=None)

    p_fetch = sub.add_parser("fetch", help="Fetch 1-6 scene assets into temp_edit_cache/")
    p_fetch.add_argument("ids", nargs="+")
    p_fetch.add_argument("--auto-clean", action="store_true", help="Purge cache immediately after print check")

    sub.add_parser("clean", help="Purge temp_edit_cache/")

    p_add = sub.add_parser("add", help="Register a Google Drive file in the index")
    p_add.add_argument("--id", required=True)
    p_add.add_argument("--name", required=True)
    p_add.add_argument("--category", required=True)
    p_add.add_argument("--drive", required=True, help="Drive File ID or share link")
    p_add.add_argument("--filename", required=True)
    p_add.add_argument("--size", type=int, default=0)
    p_add.add_argument("--sha256", default="")
    p_add.add_argument("--license", default="CC0")

    args = parser.parse_args(argv)
    streamer = GDriveAssetStreamer(index_path=args.index, cache_dir=args.cache)

    if args.cmd == "list":
        print(json.dumps(streamer.list_items(args.category), ensure_ascii=False, indent=2))
        return 0
    if args.cmd == "fetch":
        with streamer.scene_session(args.ids, auto_clean=args.auto_clean) as paths:
            print(json.dumps({k: str(v) for k, v in paths.items()}, ensure_ascii=False, indent=2))
        return 0
    if args.cmd == "clean":
        freed = streamer.cleanup_cache()
        print(json.dumps({"cleaned": True, "bytes_freed": freed}))
        return 0
    if args.cmd == "add":
        entry = streamer.register_entry(
            asset_id=args.id,
            name=args.name,
            category=args.category,
            drive_file_id_or_url=args.drive,
            filename=args.filename,
            size_bytes=args.size,
            sha256=args.sha256,
            license_name=args.license,
        )
        print(json.dumps(entry, ensure_ascii=False, indent=2))
        return 0
    return 1


if __name__ == "__main__":
    sys.exit(main())
