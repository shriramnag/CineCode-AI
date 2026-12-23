#!/usr/bin/env bash
set -euo pipefail

# One-command start for local Termux llama.cpp server (http://127.0.0.1:8080)
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
exec "$SCRIPT_DIR/offline_llm_ctl.sh" start "$@"
