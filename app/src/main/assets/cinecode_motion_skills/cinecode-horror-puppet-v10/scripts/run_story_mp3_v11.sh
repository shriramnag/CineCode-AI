#!/usr/bin/env bash
# CineCode-AI — Mobile Termux Full-Story MP3 -> 9:16 Horror Video Launcher (v11 Turbo)
# Usage:
#   bash run_story_mp3_v11.sh <STORY_MP3> [PRESET] [OUTPUT_MP4] [BGM_MP3] [MODE]
# MODE:
#   hd    = 1080x1920 @ 18 fps (final YouTube Shorts export, default)
#   draft = 720x1280  @ 15 fps (super-fast mobile check before final export)
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEFAULT_VOICE="$HOME/projects/user_voice/shriram_cloned_voice_sample.mp3"

STORY_MP3="${1:-$DEFAULT_VOICE}"
PRESET="${2:-young_man}"
OUTPUT_MP4="${3:-$PWD/horror_story_v11_9_16.mp4}"
BGM_MP3="${4:-}"
MODE="${5:-hd}"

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

echo "CineCode-AI Full-Story MP3 Turbo Renderer v11 shuru..."
echo "  Story : $STORY_MP3"
echo "  Preset: $PRESET | Mode: $MODE (${W}x${H} @ ${FPS}fps)"
echo "  Output: $OUTPUT_MP4"

ARGS=(
  --audio "$STORY_MP3"
  --out "$OUTPUT_MP4"
  --preset "$PRESET"
  --width "$W"
  --height "$H"
  --fps "$FPS"
)

if [ -n "$BGM_MP3" ] && [ -f "$BGM_MP3" ]; then
  echo "  BGM   : $BGM_MP3"
  ARGS+=(--bgm "$BGM_MP3")
fi

python3 "$SCRIPT_DIR/horror_story_mp3_v11.py" "${ARGS[@]}"
echo "DONE: $OUTPUT_MP4"
