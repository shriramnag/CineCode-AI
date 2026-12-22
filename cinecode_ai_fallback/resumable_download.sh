#!/usr/bin/env bash
set -euo pipefail

# CineCode-AI Resumable Downloader for Mobile Data (Android / Termux)
# Default: already-installed `curl -C -` (zero extra packages installed).
# Uses `aria2c` multi-chunk downloading ONLY if `aria2c` is already available on PATH.

DRY_RUN=0
ARGS=()
for arg in "$@"; do
  if [ "$arg" = "--dry-run" ]; then
    DRY_RUN=1
  else
    ARGS+=("$arg")
  fi
done

if [ "${#ARGS[@]}" -lt 2 ]; then
  echo "Usage: $0 [--dry-run] <URL> <OUTPUT_PATH>" >&2
  exit 1
fi

URL="${ARGS[0]}"
OUTPUT_PATH="${ARGS[1]}"
OUT_DIR="$(dirname "$OUTPUT_PATH")"
OUT_NAME="$(basename "$OUTPUT_PATH")"

mkdir -p "$OUT_DIR"

if command -v aria2c >/dev/null 2>&1; then
  ENGINE="aria2c"
  CMD=(aria2c -c -x 4 -s 4 --max-tries=5 --retry-wait=3 --auto-file-renaming=false -d "$OUT_DIR" -o "$OUT_NAME" "$URL")
  if [ "$DRY_RUN" -eq 1 ]; then
    echo "ENGINE=$ENGINE"
    echo "CMD=${CMD[*]}"
    exit 0
  fi
  echo "[+] Downloading with aria2c (resumable multi-chunk)..."
  "${CMD[@]}"
else
  ENGINE="curl"
  PART_PATH="${OUTPUT_PATH}.part"
  CMD=(curl -L -C - --retry 5 --retry-delay 3 --fail -o "$PART_PATH" "$URL")
  if [ "$DRY_RUN" -eq 1 ]; then
    echo "ENGINE=$ENGINE"
    echo "CMD=${CMD[*]}"
    exit 0
  fi
  echo "[+] Downloading with curl -C - (resumable, mobile-data safe)..."
  "${CMD[@]}"
  mv "$PART_PATH" "$OUTPUT_PATH"
fi

echo "[+] Saved: $OUTPUT_PATH"
