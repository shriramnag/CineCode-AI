"""CineCode-AI Free Assets & Auto-Audio/Transition Fetcher (Zero Extra Dependencies).

Uses ONLY Python standard library so it runs fast and lightweight on 4GB RAM Android/Termux
devices without modifying any existing CineCode-AI code or installing extra packages.

Supported lifetime-free sources:
  - Pixabay API (stock videos, paper-cut images, overlays) with 24-hour API query cache
  - Freesound API (strictly CC0: `filter=license:"Creative Commons 0"`) downloaded as `.mp3`

Local-first rule:
  Always checks `assets/` and `assets_index.json` first; skips network/API calls whenever
  a matching non-empty local asset already exists.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Callable

REPO_ROOT = Path(__file__).resolve().parents[1]
MODULE_DIR = Path(__file__).resolve().parent
ASSETS_DIR = REPO_ROOT / "assets"
INDEX_PATH = REPO_ROOT / "assets_index.json"
ENV_PATH = MODULE_DIR / ".env"
CACHE_DIR = MODULE_DIR / ".cache"

CACHE_TTL_SECONDS = 24 * 60 * 60  # 24 hours
DEFAULT_TIMEOUT_SECONDS = 20
STREAM_CHUNK_BYTES = 65536
MIN_REQUEST_INTERVAL_SEC = 0.5  # polite rate-limit pacing

VALID_FOLDERS: tuple[str, ...] = (
    "sfx/transitions",
    "sfx/horror",
    "sfx/mythology_history",
    "sfx/cartoon_2d",
    "sfx/text_animation",
    "bgm/mythology_devotional",
    "bgm/history_documentary",
    "bgm/horror_suspense",
    "bgm/storytelling_calm",
    "visual_effects/paper_cut_overlays",
    "visual_effects/light_leaks_transitions",
)

EDITING_RULES: dict[str, dict[str, Any]] = {
    "paper_cut_history": {
        "label_hi": "पेपर-कट / हिस्ट्री डॉक्यूमेंट्री",
        "transitions": ["sfx/transitions/paper_rip", "sfx/transitions/page_turn"],
        "text_sfx": ["sfx/text_animation/typewriter_key"],
        "bgm": ["bgm/history_documentary/cinematic_tension"],
        "bgm_volume_range": [0.10, 0.15],
        "default_bgm_volume": 0.12,
        "overlays": [
            "visual_effects/paper_cut_overlays/paper_texture",
            "visual_effects/paper_cut_overlays/torn_paper_edge",
        ],
    },
    "mythology_devotional": {
        "label_hi": "हिंदू माइथोलॉजी / स्टोरीटेलिंग",
        "transitions": ["sfx/transitions/whoosh", "sfx/transitions/swish"],
        "scene_sfx": ["sfx/mythology_history/shankh", "sfx/mythology_history/temple_bell"],
        "bgm": [
            "bgm/mythology_devotional/flute_calm",
            "bgm/mythology_devotional/sitar_epic",
        ],
        "bgm_volume_range": [0.10, 0.16],
        "default_bgm_volume": 0.13,
        "overlays": ["visual_effects/light_leaks_transitions/dust_overlay"],
    },
    "horror_suspense": {
        "label_hi": "हॉरर / सस्पेंस",
        "transitions": ["sfx/transitions/glitch", "sfx/transitions/whoosh"],
        "scene_sfx": [
            "sfx/horror/creepy_wind",
            "sfx/horror/heartbeat",
            "sfx/horror/door_creak",
        ],
        "bgm": [
            "bgm/horror_suspense/dark_ambience",
            "bgm/horror_suspense/eerie_strings",
        ],
        "bgm_volume_range": [0.12, 0.20],
        "default_bgm_volume": 0.16,
        "overlays": [
            "visual_effects/light_leaks_transitions/film_burn",
            "visual_effects/light_leaks_transitions/dust_overlay",
        ],
    },
    "cartoon_2d": {
        "label_hi": "कार्टून / 2D एनीमेशन",
        "transitions": ["sfx/transitions/whoosh", "sfx/transitions/swish"],
        "scene_sfx": [
            "sfx/cartoon_2d/pop",
            "sfx/cartoon_2d/boing",
            "sfx/cartoon_2d/ding",
        ],
        "bgm": ["bgm/storytelling_calm/soft_acoustic"],
        "bgm_volume_range": [0.08, 0.14],
        "default_bgm_volume": 0.11,
        "overlays": [],
    },
}

_last_request_ts = 0.0


def sanitize_slug(name: str) -> str:
    cleaned = re.sub(r"[^a-zA-Z0-9_-]+", "_", (name or "").strip().lower()).strip("_")
    return cleaned or "asset"


def validate_folder(folder: str) -> str:
    norm = (folder or "").strip().strip("/").replace("\\", "/")
    if norm not in VALID_FOLDERS:
        raise ValueError(f"Unsupported asset folder '{folder}'. Valid: {', '.join(VALID_FOLDERS)}")
    return norm


def load_env(env_path: Path = ENV_PATH) -> dict[str, str]:
    """Load simple KEY=VALUE lines from `.env` (module dir, app-synced `$HOME/.config/cinecode/free_assets.env`, then repo root)."""
    loaded: dict[str, str] = {}
    home_cfg = Path.home() / ".config" / "cinecode" / "free_assets.env"
    candidates = [env_path, home_cfg, REPO_ROOT / ".env"]
    for path in candidates:
        if not path.is_file():
            continue
        for raw in path.read_text(encoding="utf-8", errors="ignore").splitlines():
            line = raw.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            k, v = line.split("=", 1)
            key = k.strip()
            val = v.strip().strip('"').strip("'")
            if key and key not in loaded:
                loaded[key] = val
    for key in ("PIXABAY_API_KEY", "FREESOUND_API_KEY"):
        if os.environ.get(key):
            loaded[key] = os.environ[key].strip()
    return loaded


def load_index(index_path: Path = INDEX_PATH) -> dict[str, Any]:
    if index_path.is_file():
        return json.loads(index_path.read_text(encoding="utf-8"))
    return {
        "schema_version": 1,
        "project": "CineCode-AI",
        "license_policy": "free_royalty_free_cc0_only",
        "updated_at": None,
        "folders": {},
        "editing_rules": EDITING_RULES,
        "assets": [],
    }


def save_index(index: dict[str, Any], index_path: Path = INDEX_PATH) -> None:
    index["updated_at"] = datetime.now(timezone.utc).isoformat()
    index_path.parent.mkdir(parents=True, exist_ok=True)
    tmp = index_path.with_suffix(".json.part")
    tmp.write_text(json.dumps(index, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    tmp.replace(index_path)


def find_local_asset(
    name: str,
    folder: str | None = None,
    *,
    assets_dir: Path = ASSETS_DIR,
    index_path: Path = INDEX_PATH,
) -> dict[str, Any] | None:
    """Local-first check: returns existing indexed or on-disk file metadata without any API call."""
    slug = sanitize_slug(name)
    target_folder = validate_folder(folder) if folder else None
    idx = load_index(index_path)
    root_dir = assets_dir.parent

    for entry in idx.get("assets", []):
        if entry.get("name") != slug:
            continue
        if target_folder and entry.get("category") != target_folder:
            continue
        rel = entry.get("path", "")
        candidate = (root_dir / rel).resolve() if rel else None
        if candidate and candidate.is_file() and candidate.stat().st_size > 0:
            return dict(entry)

    # Also scan folder on disk in case user manually copied a free file into `assets/`
    scan_dirs = [assets_dir / target_folder] if target_folder else [assets_dir / f for f in VALID_FOLDERS]
    for d in scan_dirs:
        if not d.is_dir():
            continue
        for f in sorted(d.iterdir()):
            if f.is_file() and f.stat().st_size > 0 and sanitize_slug(f.stem) == slug:
                rel_path = f.relative_to(root_dir).as_posix()
                cat = d.relative_to(assets_dir).as_posix()
                return {
                    "name": slug,
                    "category": cat,
                    "path": rel_path,
                    "source": "local_disk",
                    "license": "user_provided",
                    "size_bytes": f.stat().st_size,
                }
    return None


def register_asset(
    *,
    name: str,
    category: str,
    file_path: Path,
    source: str,
    license_name: str,
    query: str = "",
    assets_dir: Path = ASSETS_DIR,
    index_path: Path = INDEX_PATH,
) -> dict[str, Any]:
    slug = sanitize_slug(name)
    cat = validate_folder(category)
    idx = load_index(index_path)
    root_dir = assets_dir.parent
    rel_path = file_path.resolve().relative_to(root_dir.resolve()).as_posix()
    entry = {
        "name": slug,
        "category": cat,
        "path": rel_path,
        "source": source,
        "license": license_name,
        "query": query,
        "size_bytes": file_path.stat().st_size,
        "saved_at": datetime.now(timezone.utc).isoformat(),
    }
    existing = [
        e for e in idx.get("assets", [])
        if not (e.get("name") == slug and e.get("category") == cat)
    ]
    existing.append(entry)
    idx["assets"] = existing
    save_index(idx, index_path)
    return entry


def _cache_file(provider: str, key: str, cache_dir: Path = CACHE_DIR) -> Path:
    digest = hashlib.sha256(f"{provider}:{key}".encode("utf-8")).hexdigest()[:24]
    return cache_dir / f"{provider}_{digest}.json"


def _read_query_cache(provider: str, key: str, *, ttl: int = CACHE_TTL_SECONDS, cache_dir: Path = CACHE_DIR) -> dict[str, Any] | None:
    cf = _cache_file(provider, key, cache_dir)
    if not cf.is_file():
        return None
    try:
        payload = json.loads(cf.read_text(encoding="utf-8"))
        if time.time() - float(payload.get("cached_at", 0)) <= ttl:
            return payload.get("data")
    except Exception:
        return None
    return None


def _write_query_cache(provider: str, key: str, data: dict[str, Any], *, cache_dir: Path = CACHE_DIR) -> None:
    cache_dir.mkdir(parents=True, exist_ok=True)
    cf = _cache_file(provider, key, cache_dir)
    tmp = cf.with_suffix(".json.part")
    tmp.write_text(json.dumps({"cached_at": time.time(), "data": data}, ensure_ascii=False), encoding="utf-8")
    tmp.replace(cf)


def _polite_wait() -> None:
    global _last_request_ts
    elapsed = time.monotonic() - _last_request_ts
    if _last_request_ts > 0 and elapsed < MIN_REQUEST_INTERVAL_SEC:
        time.sleep(MIN_REQUEST_INTERVAL_SEC - elapsed)
    _last_request_ts = time.monotonic()


def _default_http_get_json(url: str, headers: dict[str, str] | None = None, timeout: int = DEFAULT_TIMEOUT_SECONDS) -> dict[str, Any]:
    _polite_wait()
    req = urllib.request.Request(url, headers=headers or {"User-Agent": "CineCode-AI-FreeAssets/1.0"})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        if exc.code == 429:
            retry_after = exc.headers.get("Retry-After", "60")
            raise RuntimeError(f"Rate limit (HTTP 429) hit. Retry after {retry_after}s.") from exc
        raise RuntimeError(f"HTTP {exc.code} fetching {url.split('?')[0]}") from exc


def _default_http_download(url: str, dest: Path, timeout: int = DEFAULT_TIMEOUT_SECONDS) -> Path:
    _polite_wait()
    dest.parent.mkdir(parents=True, exist_ok=True)
    tmp = dest.with_name(f"{dest.name}.part")
    req = urllib.request.Request(url, headers={"User-Agent": "CineCode-AI-FreeAssets/1.0"})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp, open(tmp, "wb") as out:
            while True:
                chunk = resp.read(STREAM_CHUNK_BYTES)
                if not chunk:
                    break
                out.write(chunk)
        tmp.replace(dest)
        return dest
    except Exception:
        if tmp.exists():
            tmp.unlink(missing_ok=True)
        raise


def fetch_pixabay_asset(
    *,
    name: str,
    query: str,
    category: str,
    media_type: str = "image",  # "image" or "video"
    api_key: str | None = None,
    assets_dir: Path = ASSETS_DIR,
    index_path: Path = INDEX_PATH,
    cache_dir: Path = CACHE_DIR,
    env_path: Path = ENV_PATH,
    http_get_json: Callable[..., dict[str, Any]] = _default_http_get_json,
    http_download: Callable[..., Path] = _default_http_download,
) -> dict[str, Any]:
    """Local-first Pixabay fetcher for royalty-free stock videos, paper-cut images, and overlays."""
    cat = validate_folder(category)
    slug = sanitize_slug(name)
    local = find_local_asset(slug, cat, assets_dir=assets_dir, index_path=index_path)
    if local:
        return {"ok": True, "cached": "local", "asset": local}

    key = (api_key or load_env(env_path).get("PIXABAY_API_KEY", "")).strip()
    if not key:
        return {
            "ok": False,
            "error": "PIXABAY_API_KEY is empty. Add your free key in cinecode_free_assets/.env.",
        }

    mtype = "video" if media_type == "video" else "image"
    cache_key = f"{mtype}:{query.strip().lower()}"
    data = _read_query_cache("pixabay", cache_key, cache_dir=cache_dir)
    from_query_cache = data is not None
    if data is None:
        base = "https://pixabay.com/api/videos/" if mtype == "video" else "https://pixabay.com/api/"
        params = urllib.parse.urlencode(
            {
                "key": key,
                "q": query.strip(),
                "safesearch": "true",
                "per_page": "5",
                **({"image_type": "photo"} if mtype == "image" else {}),
            }
        )
        data = http_get_json(f"{base}?{params}")
        _write_query_cache("pixabay", cache_key, data, cache_dir=cache_dir)

    hits = data.get("hits") or []
    if not hits:
        return {"ok": False, "error": f"No Pixabay {mtype} found for '{query}'."}

    hit = hits[0]
    if mtype == "video":
        vids = hit.get("videos") or {}
        chosen = vids.get("medium") or vids.get("small") or vids.get("large") or {}
        dl_url = chosen.get("url", "")
        ext = ".mp4"
    else:
        dl_url = hit.get("largeImageURL") or hit.get("webformatURL") or ""
        ext = ".png" if dl_url.lower().split("?")[0].endswith(".png") else ".jpg"

    if not dl_url:
        return {"ok": False, "error": "Pixabay result did not include a downloadable URL."}

    dest = assets_dir / cat / f"{slug}{ext}"
    http_download(dl_url, dest)
    entry = register_asset(
        name=slug,
        category=cat,
        file_path=dest,
        source="pixabay",
        license_name="Pixabay Content License (Royalty-Free)",
        query=query,
        assets_dir=assets_dir,
        index_path=index_path,
    )
    return {"ok": True, "cached": "query_24h" if from_query_cache else "downloaded", "asset": entry}


def fetch_freesound_cc0_audio(
    *,
    name: str,
    query: str,
    category: str,
    api_key: str | None = None,
    assets_dir: Path = ASSETS_DIR,
    index_path: Path = INDEX_PATH,
    cache_dir: Path = CACHE_DIR,
    env_path: Path = ENV_PATH,
    http_get_json: Callable[..., dict[str, Any]] = _default_http_get_json,
    http_download: Callable[..., Path] = _default_http_download,
) -> dict[str, Any]:
    """Local-first Freesound fetcher strictly enforcing CC0 license and `.mp3` preview download."""
    cat = validate_folder(category)
    slug = sanitize_slug(name)
    local = find_local_asset(slug, cat, assets_dir=assets_dir, index_path=index_path)
    if local:
        return {"ok": True, "cached": "local", "asset": local}

    key = (api_key or load_env(env_path).get("FREESOUND_API_KEY", "")).strip()
    if not key:
        return {
            "ok": False,
            "error": "FREESOUND_API_KEY is empty. Add your free key in cinecode_free_assets/.env.",
        }

    cache_key = f"cc0_mp3:{query.strip().lower()}"
    data = _read_query_cache("freesound", cache_key, cache_dir=cache_dir)
    from_query_cache = data is not None
    if data is None:
        params = urllib.parse.urlencode(
            {
                "query": query.strip(),
                "filter": 'license:"Creative Commons 0"',
                "fields": "id,name,license,previews",
                "page_size": "5",
                "token": key,
            }
        )
        url = f"https://freesound.org/apiv2/search/text/?{params}"
        data = http_get_json(url)
        _write_query_cache("freesound", cache_key, data, cache_dir=cache_dir)

    results = data.get("results") or []
    cc0_pick = None
    for item in results:
        lic = str(item.get("license", "")).lower()
        previews = item.get("previews") or {}
        mp3_url = previews.get("preview-hq-mp3") or previews.get("preview-lq-mp3") or ""
        if ("zero" in lic or "cc0" in lic) and mp3_url:
            cc0_pick = (item, mp3_url)
            break

    if not cc0_pick:
        return {"ok": False, "error": f"No CC0 MP3 sound found on Freesound for '{query}'."}

    _, mp3_url = cc0_pick
    dest = assets_dir / cat / f"{slug}.mp3"
    http_download(mp3_url, dest)
    entry = register_asset(
        name=slug,
        category=cat,
        file_path=dest,
        source="freesound",
        license_name="CC0 (Creative Commons 0 - No Attribution Required)",
        query=query,
        assets_dir=assets_dir,
        index_path=index_path,
    )
    return {"ok": True, "cached": "query_24h" if from_query_cache else "downloaded", "asset": entry}


def resolve_editing_plan(
    category_key: str,
    *,
    assets_dir: Path = ASSETS_DIR,
    index_path: Path = INDEX_PATH,
) -> dict[str, Any]:
    """Return category audio/transition/overlay defaults and report which files already exist locally."""
    rule = EDITING_RULES.get(category_key)
    if not rule:
        raise ValueError(f"Unknown category '{category_key}'. Valid: {', '.join(EDITING_RULES)}")

    def inspect_slots(slot_list: list[str]) -> list[dict[str, Any]]:
        out = []
        for slot in slot_list:
            folder, name = slot.rsplit("/", 1)
            local = find_local_asset(name, folder, assets_dir=assets_dir, index_path=index_path)
            out.append(
                {
                    "slot": slot,
                    "available_locally": local is not None,
                    "path": local["path"] if local else None,
                }
            )
        return out

    return {
        "category": category_key,
        "label_hi": rule["label_hi"],
        "bgm_volume_range": rule["bgm_volume_range"],
        "default_bgm_volume": rule["default_bgm_volume"],
        "transitions": inspect_slots(rule.get("transitions", [])),
        "text_sfx": inspect_slots(rule.get("text_sfx", [])),
        "scene_sfx": inspect_slots(rule.get("scene_sfx", [])),
        "bgm": inspect_slots(rule.get("bgm", [])),
        "overlays": inspect_slots(rule.get("overlays", [])),
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI Free Assets Fetcher (Pixabay + Freesound CC0)")
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_plan = sub.add_parser("plan", help="Show editing audio/transition mapping and local availability")
    p_plan.add_argument("--category", required=True, choices=list(EDITING_RULES.keys()))

    p_local = sub.add_parser("check", help="Check if an asset already exists locally")
    p_local.add_argument("--name", required=True)
    p_local.add_argument("--category", default=None)

    p_audio = sub.add_parser("fetch-audio", help="Fetch CC0 .mp3 SFX/BGM from Freesound (local-first)")
    p_audio.add_argument("--name", required=True)
    p_audio.add_argument("--query", required=True)
    p_audio.add_argument("--category", required=True, choices=list(VALID_FOLDERS))

    p_visual = sub.add_parser("fetch-visual", help="Fetch royalty-free image/video overlay from Pixabay (local-first)")
    p_visual.add_argument("--name", required=True)
    p_visual.add_argument("--query", required=True)
    p_visual.add_argument("--category", required=True, choices=list(VALID_FOLDERS))
    p_visual.add_argument("--type", default="image", choices=["image", "video"])

    args = parser.parse_args(argv)
    if args.cmd == "plan":
        print(json.dumps(resolve_editing_plan(args.category), indent=2, ensure_ascii=False))
        return 0
    if args.cmd == "check":
        hit = find_local_asset(args.name, args.category)
        print(json.dumps({"ok": hit is not None, "asset": hit}, indent=2, ensure_ascii=False))
        return 0 if hit else 1
    if args.cmd == "fetch-audio":
        res = fetch_freesound_cc0_audio(name=args.name, query=args.query, category=args.category)
        print(json.dumps(res, indent=2, ensure_ascii=False))
        return 0 if res.get("ok") else 1
    if args.cmd == "fetch-visual":
        res = fetch_pixabay_asset(name=args.name, query=args.query, category=args.category, media_type=args.type)
        print(json.dumps(res, indent=2, ensure_ascii=False))
        return 0 if res.get("ok") else 1
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
