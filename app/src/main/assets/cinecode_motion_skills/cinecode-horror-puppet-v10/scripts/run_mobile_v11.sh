#!/usr/bin/env bash
# CineCode-AI — Mobile Termux launcher for Cel-Shaded 2D Horror Engine v11
# Usage:
#   bash run_mobile_v11.sh [AUDIO_FILE] [PRESET] [OUTPUT_MP4]
# Defaults:
#   AUDIO_FILE = $HOME/projects/user_voice/shriram_cloned_voice_sample.mp3
#   PRESET     = young_man (choices: young_man | saree_woman | elder_man | hooded_ghost)
#   OUTPUT_MP4 = ./horror_v11_voiced_9_16.mp4
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEFAULT_VOICE="$HOME/projects/user_voice/shriram_cloned_voice_sample.mp3"

AUDIO_FILE="${1:-$DEFAULT_VOICE}"
PRESET="${2:-young_man}"
OUTPUT_MP4="${3:-$PWD/horror_v11_voiced_9_16.mp4}"

if ! command -v python3 >/dev/null 2>&1; then
  echo "ERROR: python3 nahi mila (Termux me python3 chahiye)." >&2
  exit 1
fi

if ! command -v ffmpeg >/dev/null 2>&1; then
  echo "ERROR: ffmpeg nahi mila (Termux me ffmpeg chahiye)." >&2
  exit 1
fi

if [ ! -f "$AUDIO_FILE" ]; then
  echo "ERROR: Voice file nahi mili: $AUDIO_FILE" >&2
  echo "Tip: KikiVoice.ai se bani .mp3/.wav file ka path pehle argument me dein." >&2
  exit 1
fi

echo "CineCode-AI Horror v11 mobile render shuru..."
echo "  Voice : $AUDIO_FILE"
echo "  Preset: $PRESET"
echo "  Output: $OUTPUT_MP4"

python3 "$SCRIPT_DIR/horror_cel_v11.py" \
  --preset "$PRESET" \
  --audio "$AUDIO_FILE" \
  --fps 24 \
  --width 1080 \
  --height 1920 \
  --demo-video "$OUTPUT_MP4"

echo "DONE: $OUTPUT_MP4"
