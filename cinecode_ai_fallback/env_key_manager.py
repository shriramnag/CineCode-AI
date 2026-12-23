"""Secure `.env` API key manager for CineCode-AI (`cinecode_ai_fallback/.env`).

Strictly allowlists the 6 free online provider keys, writes atomically with `0600`
permissions, preserves comments and unrelated variables (such as `LOCAL_LLM_URL`),
rejects control/newline injection, and masks secrets in all status outputs.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import tempfile
from pathlib import Path
from typing import Mapping

BASE_DIR = Path(__file__).resolve().parent
DEFAULT_ENV_PATH = BASE_DIR / ".env"

ALLOWED_API_KEYS: tuple[tuple[str, str], ...] = (
    ("GEMINI_API_KEY", "Google AI Studio (Gemini)"),
    ("GROQ_API_KEY", "Groq"),
    ("CEREBRAS_API_KEY", "Cerebras"),
    ("OPENROUTER_API_KEY", "OpenRouter"),
    ("GITHUB_TOKEN", "GitHub Token"),
    ("MISTRAL_API_KEY", "Mistral"),
)
ALLOWED_KEY_SET: frozenset[str] = frozenset(k for k, _ in ALLOWED_API_KEYS)


def validate_key_name(key: str) -> str:
    clean = str(key or "").strip()
    if clean not in ALLOWED_KEY_SET:
        raise ValueError(f"Unsupported API key name: {clean!r}")
    return clean


def validate_key_value(value: str) -> str:
    if value is None:
        return ""
    raw = str(value)
    if any(ch in raw for ch in ("\r", "\n", "\x00")):
        raise ValueError("API key value must not contain newline or null characters")
    return raw.strip()


def mask_secret(value: str) -> str:
    clean = (value or "").strip()
    if not clean:
        return ""
    if len(clean) <= 8:
        return "****"
    return f"{clean[:4]}...{clean[-4:]}"


def _unquote_env_value(raw: str) -> str:
    val = raw.strip()
    if len(val) >= 2 and val[0] == val[-1] and val[0] in ('"', "'"):
        return val[1:-1]
    return val


def _format_env_value(val: str) -> str:
    if not val:
        return ""
    needs_quotes = any(ch.isspace() or ch in ("#", '"', "'") for ch in val)
    if not needs_quotes:
        return val
    escaped = val.replace("\\", "\\\\").replace('"', '\\"')
    return f'"{escaped}"'


def read_allowed_keys(env_path: Path = DEFAULT_ENV_PATH) -> dict[str, str]:
    """Read only the 6 allowlisted keys from `.env`."""
    found = {k: "" for k, _ in ALLOWED_API_KEYS}
    path = Path(env_path)
    if not path.is_file():
        return found
    for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        if stripped.startswith("export "):
            stripped = stripped[7:].strip()
        if "=" not in stripped:
            continue
        k, v = stripped.split("=", 1)
        k = k.strip()
        if k in ALLOWED_KEY_SET:
            found[k] = _unquote_env_value(v)
    return found


def get_masked_key_status(env_path: Path = DEFAULT_ENV_PATH) -> list[dict[str, object]]:
    """Return non-secret masked status for all 6 supported provider keys."""
    values = read_allowed_keys(env_path)
    return [
        {
            "key": key,
            "label": label,
            "configured": bool(values.get(key, "")),
            "masked": mask_secret(values.get(key, "")),
        }
        for key, label in ALLOWED_API_KEYS
    ]


def _atomic_write_private(path: Path, content: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    fd, tmp_name = tempfile.mkstemp(prefix=".env.tmp.", dir=str(path.parent))
    tmp_path = Path(tmp_name)
    try:
        try:
            os.chmod(tmp_path, 0o600)
        except OSError:
            pass
        with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as fh:
            fh.write(content)
            fh.flush()
            os.fsync(fh.fileno())
        os.replace(tmp_path, path)
        try:
            os.chmod(path, 0o600)
        except OSError:
            pass
    except Exception:
        try:
            tmp_path.unlink(missing_ok=True)
        except OSError:
            pass
        raise


def update_env_keys(
    updates: Mapping[str, str],
    env_path: Path = DEFAULT_ENV_PATH,
    *,
    keep_existing_on_blank: bool = False,
) -> list[dict[str, object]]:
    """Atomically update allowlisted API keys in `.env`, preserving all other lines."""
    clean_updates: dict[str, str] = {}
    for raw_key, raw_val in updates.items():
        key = validate_key_name(raw_key)
        val = validate_key_value(raw_val)
        if keep_existing_on_blank and val == "":
            continue
        clean_updates[key] = val

    path = Path(env_path)
    lines: list[str] = []
    if path.is_file():
        lines = path.read_text(encoding="utf-8", errors="replace").splitlines()

    seen: set[str] = set()
    new_lines: list[str] = []
    for line in lines:
        stripped = line.strip()
        prefix = ""
        body = stripped
        if body.startswith("export "):
            prefix = "export "
            body = body[7:].strip()
        if not body or body.startswith("#") or "=" not in body:
            new_lines.append(line)
            continue
        k, _ = body.split("=", 1)
        key = k.strip()
        if key in clean_updates:
            new_lines.append(f"{prefix}{key}={_format_env_value(clean_updates[key])}")
            seen.add(key)
        else:
            new_lines.append(line)

    for key, _ in ALLOWED_API_KEYS:
        if key in clean_updates and key not in seen:
            new_lines.append(f"{key}={_format_env_value(clean_updates[key])}")

    final_content = "\n".join(new_lines).rstrip("\n") + "\n"
    _atomic_write_private(path, final_content)
    return get_masked_key_status(path)


def main() -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI Secure Free API Key Manager (.env)")
    parser.add_argument("--env-file", type=Path, default=DEFAULT_ENV_PATH)
    sub = parser.add_subparsers(dest="cmd", required=True)

    sub.add_parser("status", help="Print masked status for all 6 supported API keys")

    p_set = sub.add_parser("set", help="Set a single allowlisted API key in .env")
    p_set.add_argument("key", choices=[k for k, _ in ALLOWED_API_KEYS])
    p_set.add_argument("value")

    p_clear = sub.add_parser("clear", help="Clear a single allowlisted API key in .env")
    p_clear.add_argument("key", choices=[k for k, _ in ALLOWED_API_KEYS])

    args = parser.parse_args()
    if args.cmd == "status":
        print(json.dumps({"env_path": str(args.env_file), "keys": get_masked_key_status(args.env_file)}, indent=2))
        return 0
    if args.cmd == "set":
        status = update_env_keys({args.key: args.value}, env_path=args.env_file)
        print(json.dumps({"ok": True, "keys": status}, indent=2))
        return 0
    if args.cmd == "clear":
        status = update_env_keys({args.key: ""}, env_path=args.env_file)
        print(json.dumps({"ok": True, "keys": status}, indent=2))
        return 0
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
