"""On-Demand Plugin Loader for CineCode-AI (lightweight 4GB RAM Android/Termux mode).

Rules:
  - Never deletes or modifies any existing working plugin.
  - Small script/doc plugins (`mode: "local"`, < 1 MB) stay local and are returned immediately.
  - Heavy plugins (`mode: "on_demand"`, > 1 MB or heavy media/models) are downloaded only
    when needed into `temp_plugin_cache/<plugin_id>/` from Google Drive (`CineCode_Plugins/`)
    or GitHub, then automatically cleaned once the task completes.

Pure Python standard library only.
"""

from __future__ import annotations

import argparse
import contextlib
import hashlib
import json
import os
import re
import shutil
import sys
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path
from typing import Any, Callable, Dict, Iterator, List, Optional

DEFAULT_MANIFEST_PATH = Path(__file__).resolve().parent / "plugins_manifest.json"
DEFAULT_CACHE_DIR = Path(__file__).resolve().parent / "temp_plugin_cache"
DEFAULT_LOCAL_PLUGIN_ROOTS = (
    Path.home() / ".gemini" / "config" / "plugins",
    Path(__file__).resolve().parent.parent.parent / "cinecode_plugins",
)
DEFAULT_MAX_PLUGIN_BYTES = 50 * 1024 * 1024  # 50 MB hard cap per on-demand plugin archive/extract
DEFAULT_MAX_ZIP_ENTRIES = 1000
CHUNK_SIZE = 64 * 1024

_DRIVE_URL_PATTERNS = (
    re.compile(r"/file/d/([A-Za-z0-9_-]{10,120})"),
    re.compile(r"[?&]id=([A-Za-z0-9_-]{10,120})"),
)
_DRIVE_ID_RE = re.compile(r"^[A-Za-z0-9_-]{10,120}$")


def _extract_drive_id(value: str) -> Optional[str]:
    raw = (value or "").strip()
    if not raw or "REPLACE_WITH" in raw:
        return None
    for pat in _DRIVE_URL_PATTERNS:
        m = pat.search(raw)
        if m:
            return m.group(1)
    return raw if _DRIVE_ID_RE.match(raw) else None


def _sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        while True:
            chunk = fh.read(CHUNK_SIZE)
            if not chunk:
                break
            h.update(chunk)
    return h.hexdigest()


def _safe_extract_zip(zip_path: Path, dest_dir: Path, max_bytes: int, max_entries: int, subpath: str = "") -> Path:
    """Extract zip safely blocking Zip-Slip, symlinks, zip bombs, and entry flooding."""
    dest_dir.mkdir(parents=True, exist_ok=True)
    dest_resolved = dest_dir.resolve()
    total_bytes = 0
    entry_count = 0
    norm_sub = subpath.strip().strip("/").replace("\\", "/")

    with zipfile.ZipFile(zip_path, "r") as zf:
        for info in zf.infolist():
            entry_count += 1
            if entry_count > max_entries:
                raise ValueError(f"Plugin archive exceeds {max_entries} entries.")
            name = info.filename.replace("\\", "/")
            if "\x00" in name or name.startswith("/") or re.match(r"^[A-Za-z]:", name):
                raise ValueError(f"Unsafe zip entry blocked: {info.filename!r}")
            parts = [p for p in name.split("/") if p]
            if not parts or any(p == ".." for p in parts):
                raise ValueError(f"Zip-Slip entry blocked: {info.filename!r}")
            # Block POSIX symlinks inside zip (external_attr >> 16 == 0o120000)
            unix_mode = (info.external_attr >> 16) & 0o170000
            if unix_mode == 0o120000:
                raise ValueError(f"Symlink entry blocked in plugin zip: {info.filename!r}")
            if parts[0] == "__MACOSX" or parts[-1] == ".DS_Store":
                continue

            # If a GitHub repo archive wraps everything in `<repo>-<branch>/`, strip that root when matching subpath
            rel_parts = parts
            if norm_sub:
                joined = "/".join(parts)
                if joined == norm_sub or joined.startswith(norm_sub + "/"):
                    rel_parts = parts[len(norm_sub.split("/")):]
                elif len(parts) > 1:
                    stripped = "/".join(parts[1:])
                    if stripped == norm_sub or stripped.startswith(norm_sub + "/"):
                        rel_parts = parts[1 + len(norm_sub.split("/")):]
                    else:
                        continue
                else:
                    continue
                if not rel_parts:
                    continue

            target = (dest_resolved / Path(*rel_parts)).resolve()
            if target != dest_resolved and dest_resolved not in target.parents:
                raise ValueError(f"Extracted path escapes plugin cache: {info.filename!r}")

            if info.is_dir():
                target.mkdir(parents=True, exist_ok=True)
                continue

            target.parent.mkdir(parents=True, exist_ok=True)
            with zf.open(info, "r") as src, target.open("wb") as out:
                while True:
                    chunk = src.read(CHUNK_SIZE)
                    if not chunk:
                        break
                    total_bytes += len(chunk)
                    if total_bytes > max_bytes:
                        raise ValueError(
                            f"Plugin extracted size exceeds {max_bytes // (1024 * 1024)} MB safety limit."
                        )
                    out.write(chunk)

    if not any(dest_dir.rglob("*")):
        raise ValueError("No files extracted for requested plugin (check subpath or archive contents).")
    return dest_dir


class PluginStreamer:
    """Manages local vs on-demand (`CineCode_Plugins/` / GitHub) plugin loading."""

    def __init__(
        self,
        manifest_path: Path | str = DEFAULT_MANIFEST_PATH,
        cache_dir: Path | str = DEFAULT_CACHE_DIR,
        local_roots: Optional[List[Path | str]] = None,
        max_plugin_bytes: int = DEFAULT_MAX_PLUGIN_BYTES,
        max_zip_entries: int = DEFAULT_MAX_ZIP_ENTRIES,
        timeout: int = 45,
        downloader: Optional[Callable[[str, Path, int], None]] = None,
    ) -> None:
        self.manifest_path = Path(manifest_path)
        self.cache_dir = Path(cache_dir)
        self.local_roots = [Path(r) for r in (local_roots if local_roots is not None else DEFAULT_LOCAL_PLUGIN_ROOTS)]
        self.max_plugin_bytes = max_plugin_bytes
        self.max_zip_entries = max_zip_entries
        self.timeout = timeout
        self._downloader = downloader

    def load_manifest(self) -> Dict[str, Any]:
        if not self.manifest_path.is_file():
            return {"schema_version": 1, "drive_folder": "CineCode_Plugins", "plugins": []}
        return json.loads(self.manifest_path.read_text(encoding="utf-8"))

    def list_plugins(self, mode: Optional[str] = None) -> List[Dict[str, Any]]:
        plugins = self.load_manifest().get("plugins", [])
        if not isinstance(plugins, list):
            return []
        if not mode:
            return list(plugins)
        want = mode.strip().lower()
        return [p for p in plugins if str(p.get("mode", "")).strip().lower() == want]

    def get_plugin(self, plugin_id: str) -> Dict[str, Any]:
        key = plugin_id.strip().lower()
        for p in self.list_plugins():
            if str(p.get("id", "")).strip().lower() == key:
                return p
        raise KeyError(f"Plugin not found in manifest: {plugin_id}")

    def find_local_plugin(self, plugin_id: str) -> Optional[Path]:
        safe_id = re.sub(r"[^a-zA-Z0-9._-]+", "", plugin_id)
        if not safe_id:
            return None
        for root in self.local_roots:
            candidate = root / safe_id
            if candidate.is_dir() and any(candidate.iterdir()):
                return candidate
        return None

    def _download_url(self, url: str, part: Path, max_bytes: int) -> None:
        req = urllib.request.Request(url, headers={"User-Agent": "CineCode-AI/1.0"})
        total = 0
        part.parent.mkdir(parents=True, exist_ok=True)
        with urllib.request.urlopen(req, timeout=self.timeout) as resp, part.open("wb") as fh:
            while True:
                chunk = resp.read(CHUNK_SIZE)
                if not chunk:
                    break
                total += len(chunk)
                if total > max_bytes:
                    raise ValueError(f"Plugin archive exceeds {max_bytes // (1024 * 1024)} MB safety limit.")
                fh.write(chunk)
        if total == 0:
            raise RuntimeError(f"Empty download from {url}")

    def load_plugin(self, plugin_id: str, prefer_cache_only: bool = False) -> tuple[Path, bool]:
        """Return `(plugin_dir, is_temporary)`. Temporary dirs live inside `temp_plugin_cache/`."""
        entry = self.get_plugin(plugin_id)
        local_dir = self.find_local_plugin(entry["id"])
        if local_dir is not None and not prefer_cache_only:
            return local_dir, False

        if str(entry.get("mode", "local")).lower() == "local" and local_dir is not None:
            return local_dir, False

        safe_id = re.sub(r"[^a-zA-Z0-9._-]+", "_", entry["id"]).strip("_") or "plugin"
        target_dir = self.cache_dir / safe_id
        tmp_zip = self.cache_dir / f"{safe_id}.zip.part"

        drive_id = _extract_drive_id(str(entry.get("drive_file_id") or entry.get("drive_url") or ""))
        github_zip = str(entry.get("github_zip_url", "")).strip()
        sources: List[str] = []
        if drive_id:
            sources.append(f"https://drive.google.com/uc?export=download&id={urllib.parse.quote(drive_id)}")
        if github_zip:
            sources.append(github_zip)
        if not sources:
            raise RuntimeError(
                f"Plugin '{plugin_id}' is not installed locally and has no Drive/GitHub download URL configured."
            )

        self.cache_dir.mkdir(parents=True, exist_ok=True)
        last_err: Optional[Exception] = None
        for src_url in sources:
            tmp_zip.unlink(missing_ok=True)
            shutil.rmtree(target_dir, ignore_errors=True)
            try:
                if self._downloader is not None:
                    self._downloader(src_url, tmp_zip, self.max_plugin_bytes)
                else:
                    self._download_url(src_url, tmp_zip, self.max_plugin_bytes)

                expected_sha = str(entry.get("sha256", "")).strip().lower()
                if expected_sha and _sha256_file(tmp_zip) != expected_sha:
                    raise ValueError(f"SHA256 mismatch for plugin '{plugin_id}'.")

                subpath = str(entry.get("github_subpath", "")).strip() if src_url == github_zip else ""
                _safe_extract_zip(tmp_zip, target_dir, self.max_plugin_bytes, self.max_zip_entries, subpath=subpath)
                tmp_zip.unlink(missing_ok=True)
                return target_dir, True
            except Exception as exc:
                last_err = exc
                tmp_zip.unlink(missing_ok=True)
                shutil.rmtree(target_dir, ignore_errors=True)

        raise RuntimeError(f"Failed to load on-demand plugin '{plugin_id}': {last_err}")

    def cleanup_plugin_cache(self, plugin_id: Optional[str] = None) -> int:
        """Delete temporary plugin cache (one plugin or all). Never touches local plugins."""
        if not self.cache_dir.exists():
            return 0
        targets: List[Path]
        if plugin_id:
            safe_id = re.sub(r"[^a-zA-Z0-9._-]+", "_", plugin_id).strip("_")
            targets = [self.cache_dir / safe_id, self.cache_dir / f"{safe_id}.zip.part"]
        else:
            targets = [self.cache_dir]

        freed = 0
        for t in targets:
            if not t.exists():
                continue
            if t.is_file():
                with contextlib.suppress(OSError):
                    freed += t.stat().st_size
                t.unlink(missing_ok=True)
            else:
                for root, _, files in os.walk(t):
                    for name in files:
                        with contextlib.suppress(OSError):
                            freed += (Path(root) / name).stat().st_size
                shutil.rmtree(t, ignore_errors=True)
        # Remove empty cache folder
        if self.cache_dir.exists() and not any(self.cache_dir.iterdir()):
            shutil.rmtree(self.cache_dir, ignore_errors=True)
        return freed

    @contextlib.contextmanager
    def use_plugin(
        self,
        plugin_id: str,
        auto_clean: bool = True,
        prefer_cache_only: bool = False,
    ) -> Iterator[Path]:
        """Context manager: load plugin (local or on-demand) and auto-clean temporary cache on exit."""
        plugin_dir, is_temp = self.load_plugin(plugin_id, prefer_cache_only=prefer_cache_only)
        try:
            yield plugin_dir
        finally:
            if auto_clean and is_temp:
                self.cleanup_plugin_cache(plugin_id)


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI On-Demand Plugin Loader")
    parser.add_argument("--manifest", default=str(DEFAULT_MANIFEST_PATH))
    parser.add_argument("--cache", default=str(DEFAULT_CACHE_DIR))
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_list = sub.add_parser("list", help="List local and on-demand plugins")
    p_list.add_argument("--mode", choices=["local", "on_demand"], default=None)

    p_load = sub.add_parser("load", help="Load a plugin (uses local if present, else temp_plugin_cache/)")
    p_load.add_argument("plugin_id")
    p_load.add_argument("--auto-clean", action="store_true")
    p_load.add_argument("--force-remote", action="store_true")

    sub.add_parser("clean", help="Purge temp_plugin_cache/")

    args = parser.parse_args(argv)
    streamer = PluginStreamer(manifest_path=args.manifest, cache_dir=args.cache)
    if args.cmd == "list":
        print(json.dumps(streamer.list_plugins(args.mode), ensure_ascii=False, indent=2))
        return 0
    if args.cmd == "load":
        with streamer.use_plugin(
            args.plugin_id,
            auto_clean=args.auto_clean,
            prefer_cache_only=args.force_remote,
        ) as pdir:
            print(json.dumps({"plugin_id": args.plugin_id, "path": str(pdir)}))
        return 0
    if args.cmd == "clean":
        freed = streamer.cleanup_plugin_cache()
        print(json.dumps({"cleaned": True, "bytes_freed": freed}))
        return 0
    return 1


if __name__ == "__main__":
    sys.exit(main())
