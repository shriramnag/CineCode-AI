#!/usr/bin/env bash
# CineCode-AI — Mobile Termux Multi-Scene & Multi-Character Horror Director Launcher (v11)
# Usage:
#   bash run_multiscene_v11.sh [STORY_MP3] [OUTPUT_MP4] [MODE] [PLAN_JSON] [BGM_MP3]
# MODE:
#   hd    = 1080x1920 @ 18 fps (final YouTube Shorts export, default)
#   draft = 720x1280  @ 15 fps (fast mobile preview)
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEFAULT_VOICE="$HOME/projects/user_voice/shriram_cloned_voice_sample.mp3"

STORY_MP3="${1:-$DEFAULT_VOICE}"
OUTPUT_MP4="${2:-$PWD/horror_multiscene_v11_9_16.mp4}"
MODE="${3:-hd}"
PLAN_JSON="${4:-}"
BGM_MP3="${5:-}"

if ! command -v python3 >/dev/null 2>&1 || ! command -v ffmpeg >/dev/null 2>&1 || ! command -v ffprobe >/dev/null 2>&1; then
  echo "ERROR: python3, ffmpeg aur ffprobe Termux me hone chahiye." >&2
  exit 1
fi

if [ ! -f "$STORY_MP3" ]; then
  echo "ERROR: Story MP3 file nahi mili: $STORY_MP3" >&2
  exit 1
fi

if [ "$MODE" = "draft" ]; then
  W=720; H=1280; FPS=15
else
  W=1080; H=1920; FPS=18
fi

echo "CineCode-AI Multi-Scene Horror Director v11 shuru..."
echo "  Story : $STORY_MP3"
echo "  Mode  : $MODE (${W}x${H} @ ${FPS}fps)"
echo "  Output: $OUTPUT_MP4"

ARGS=(--audio "$STORY_MP3" --out "$OUTPUT_MP4" --width "$W" --height "$H" --fps "$FPS")
[ -n "$PLAN_JSON" ] && [ -f "$PLAN_JSON" ] && ARGS+=(--plan "$PLAN_JSON")
[ -n "$BGM_MP3" ] && [ -f "$BGM_MP3" ] && ARGS+=(--bgm "$BGM_MP3")

python3 "$SCRIPT_DIR/horror_multiscene_v11.py" "${ARGS[@]}"
echo "DONE: $OUTPUT_MP4"
