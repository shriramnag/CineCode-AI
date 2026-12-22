"""Custom version manager for CineCode-AI Fallback & Offline AI module.

Rule:
  v1.0.x increments up to v1.0.100, then rolls over to v1.1.000,
  continuing up to v1.12.000 (and v1.12.100) before advancing to v2.0.000.
"""

from __future__ import annotations

import argparse
import re
from dataclasses import dataclass
from pathlib import Path

VERSION_FILE = Path(__file__).resolve().parent / "VERSION"
VERSION_PATTERN = re.compile(r"^v?(\d+)\.(\d+)\.(\d+)$")
MAX_PATCH = 100
MAX_MINOR = 12


@dataclass(frozen=True)
class ModuleVersion:
    major: int
    minor: int
    patch: int

    def format(self) -> str:
        # Preserve compact v1.0.x formatting for initial line up to v1.0.100,
        # and zero-pad 3-digit patches (e.g. v1.1.000 .. v1.12.000 .. v2.0.000) afterward.
        if self.major == 1 and self.minor == 0:
            return f"v{self.major}.{self.minor}.{self.patch}"
        return f"v{self.major}.{self.minor}.{self.patch:03d}"

    def next_patch(self) -> "ModuleVersion":
        if self.patch < MAX_PATCH:
            return ModuleVersion(self.major, self.minor, self.patch + 1)
        return self.next_minor()

    def next_minor(self) -> "ModuleVersion":
        if self.minor < MAX_MINOR:
            return ModuleVersion(self.major, self.minor + 1, 0)
        return ModuleVersion(self.major + 1, 0, 0)


def parse_version(raw: str) -> ModuleVersion:
    match = VERSION_PATTERN.match(raw.strip())
    if not match:
        raise ValueError(f"Invalid version string: {raw!r} (expected format like v1.0.1 or v1.1.000)")
    major, minor, patch = (int(group) for group in match.groups())
    if patch < 0 or patch > MAX_PATCH:
        raise ValueError(f"Patch {patch} out of range 0..{MAX_PATCH}")
    if minor < 0 or minor > MAX_MINOR:
        raise ValueError(f"Minor {minor} out of range 0..{MAX_MINOR}")
    return ModuleVersion(major, minor, patch)


def read_version(version_file: Path = VERSION_FILE) -> ModuleVersion:
    if not version_file.is_file():
        return ModuleVersion(1, 0, 0)
    return parse_version(version_file.read_text(encoding="utf-8"))


def write_version(version: ModuleVersion, version_file: Path = VERSION_FILE) -> str:
    formatted = version.format()
    version_file.write_text(f"{formatted}\n", encoding="utf-8")
    return formatted


def bump_version(kind: str = "patch", version_file: Path = VERSION_FILE) -> str:
    current = read_version(version_file)
    updated = current.next_minor() if kind == "minor" else current.next_patch()
    return write_version(updated, version_file)


def main() -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI custom version manager (100-patch / 12-minor rollover)")
    parser.add_argument("action", choices=["show", "bump-patch", "bump-minor"], nargs="?", default="show")
    parser.add_argument("--file", type=Path, default=VERSION_FILE)
    args = parser.parse_args()

    if args.action == "show":
        print(read_version(args.file).format())
    elif args.action == "bump-patch":
        print(bump_version("patch", args.file))
    elif args.action == "bump-minor":
        print(bump_version("minor", args.file))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
