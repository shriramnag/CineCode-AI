#!/usr/bin/env bash
# CineCode-AI — @MahaPauranik 3D Google Flow Studio Mobile Launcher
# Usage:
#   Plan (dry-run, 0 credits):
#     bash run_mahapauranik_studio.sh plan "महादेव और भस्मासुर" short_60s plan.json [script.txt] [flow_native|kikivoice_lipsync]
#   Assemble downloaded numbered clips (001_scene.mp4 ...) with minimal smooth cuts:
#     bash run_mahapauranik_studio.sh assemble ./clips short_60s final.mp4 [vo.mp3] [bgm.mp3]
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PY="$SCRIPT_DIR/mahapauranik_flow_engine.py"

MODE="${1:-}"
if ! command -v python3 >/dev/null 2>&1; then
  echo "ERROR: python3 nahi mila." >&2
  exit 1
fi

if [ "$MODE" = "plan" ]; then
  TOPIC="${2:-}"
  DUR="${3:-short_60s}"
  OUT="${4:-$PWD/mahapauranik_plan.json}"
  SCRIPT_FILE="${5:-}"
  LIPSYNC="${6:-flow_native}"
  if [ -z "$TOPIC" ]; then
    echo "Usage: $0 plan \"<TOPIC>\" <short_60s|5m|10m|15m|20m|30m> <out.json> [script.txt] [flow_native|kikivoice_lipsync]" >&2
    exit 1
  fi
  ARGS=(plan --topic "$TOPIC" --duration "$DUR" --lipsync "$LIPSYNC" --out "$OUT")
  [ -n "$SCRIPT_FILE" ] && [ -f "$SCRIPT_FILE" ] && ARGS+=(--script "$SCRIPT_FILE")
  python3 "$PY" "${ARGS[@]}"
elif [ "$MODE" = "assemble" ]; then
  CLIPS_DIR="${2:-}"
  DUR="${3:-short_60s}"
  OUT="${4:-$PWD/mahapauranik_final.mp4}"
  VO="${5:-}"
  BGM="${6:-}"
  if [ -z "$CLIPS_DIR" ] || [ ! -d "$CLIPS_DIR" ]; then
    echo "Usage: $0 assemble <clips_dir> <short_60s|5m|10m|15m|20m|30m> <out.mp4> [vo.mp3] [bgm.mp3]" >&2
    exit 1
  fi
  if ! command -v ffmpeg >/dev/null 2>&1 || ! command -v ffprobe >/dev/null 2>&1; then
    echo "ERROR: ffmpeg/ffprobe nahi mila." >&2
    exit 1
  fi
  ARGS=(assemble --clips-dir "$CLIPS_DIR" --duration "$DUR" --out "$OUT")
  [ -n "$VO" ] && [ -f "$VO" ] && ARGS+=(--vo "$VO")
  [ -n "$BGM" ] && [ -f "$BGM" ] && ARGS+=(--bgm "$BGM")
  python3 "$PY" "${ARGS[@]}"
else
  echo "Usage: $0 <plan|assemble> ..." >&2
  exit 1
fi
