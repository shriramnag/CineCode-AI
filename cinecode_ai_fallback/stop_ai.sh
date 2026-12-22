#!/usr/bin/env bash
set -euo pipefail

# One-command stop for local Termux llama.cpp server (frees RAM for FFmpeg)
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
exec "$SCRIPT_DIR/offline_llm_ctl.sh" stop "$@"
