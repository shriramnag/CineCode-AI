#!/usr/bin/env bash
set -euo pipefail

# One-command start/stop/status controller for local Termux llama.cpp server (localhost:8080)
# Designed to release RAM cleanly whenever FFmpeg video rendering runs on 4GB RAM devices.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BIN_FILE="$SCRIPT_DIR/bin/llama-server"
MODELS_DIR="$SCRIPT_DIR/models"
PID_FILE="$SCRIPT_DIR/llama_server.pid"
LOG_FILE="$SCRIPT_DIR/logs/llama_server.log"

HOST="${LOCAL_LLM_HOST:-127.0.0.1}"
PORT="${LOCAL_LLM_PORT:-8080}"
CTX_SIZE="${LOCAL_LLM_CTX:-1024}"
THREADS="${LOCAL_LLM_THREADS:-2}"
PARALLEL="${LOCAL_LLM_PARALLEL:-1}"

resolve_model() {
  if [ -n "${1:-}" ] && [ -f "${1:-}" ]; then
    echo "$1"
  elif [ -f "$MODELS_DIR/active.gguf" ]; then
    echo "$MODELS_DIR/active.gguf"
  elif [ -f "$MODELS_DIR/qwen2.5-1.5b-instruct-q4_k_m.gguf" ]; then
    echo "$MODELS_DIR/qwen2.5-1.5b-instruct-q4_k_m.gguf"
  elif [ -f "$MODELS_DIR/qwen2.5-0.5b-instruct-q4_k_m.gguf" ]; then
    echo "$MODELS_DIR/qwen2.5-0.5b-instruct-q4_k_m.gguf"
  else
    find "$MODELS_DIR" -maxdepth 1 -name '*.gguf' 2>/dev/null | head -n 1 || true
  fi
}

is_running() {
  if [ -f "$PID_FILE" ]; then
    local pid
    pid="$(cat "$PID_FILE" 2>/dev/null || true)"
    if [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null; then
      return 0
    fi
  fi
  return 1
}

show_ram() {
  if command -v free >/dev/null 2>&1; then
    free -m | awk 'NR==2{printf "RAM used: %sMB / %sMB (free+avail: %sMB)\n", $3, $2, $7}'
  fi
}

start_server() {
  mkdir -p "$SCRIPT_DIR/logs"
  if is_running; then
    echo "[i] Offline AI already running (PID $(cat "$PID_FILE")) at http://$HOST:$PORT"
    show_ram
    return 0
  fi

  if [ ! -x "$BIN_FILE" ]; then
    echo "[!] llama-server binary not found at $BIN_FILE"
    echo "    First run: bash $SCRIPT_DIR/offline_termux_setup.sh"
    return 1
  fi

  local model_path
  model_path="$(resolve_model "${1:-}")"
  if [ -z "$model_path" ] || [ ! -f "$model_path" ]; then
    echo "[!] No .gguf model found inside $MODELS_DIR"
    echo "    First run: bash $SCRIPT_DIR/offline_termux_setup.sh"
    return 1
  fi

  echo "[+] Starting llama-server on http://$HOST:$PORT using $(basename "$model_path") (ctx=$CTX_SIZE, threads=$THREADS, slots=$PARALLEL)..."
  nohup "$BIN_FILE" \
    -m "$model_path" \
    --host "$HOST" \
    --port "$PORT" \
    -c "$CTX_SIZE" \
    -t "$THREADS" \
    -np "$PARALLEL" \
    -ngl 0 \
    >"$LOG_FILE" 2>&1 &

  echo $! > "$PID_FILE"
  sleep 1
  if is_running; then
    echo "[+] Offline AI started (PID $(cat "$PID_FILE")). Wait ~3-8s for model warmup."
    show_ram
  else
    echo "[!] Server failed to stay running. Last log lines:"
    tail -n 15 "$LOG_FILE" 2>/dev/null || true
    rm -f "$PID_FILE"
    return 1
  fi
}

stop_server() {
  if ! is_running; then
    rm -f "$PID_FILE"
    echo "[i] Offline AI server is already stopped (RAM is free for FFmpeg)."
    show_ram
    return 0
  fi

  local pid
  pid="$(cat "$PID_FILE")"
  echo "[i] Stopping llama-server (PID $pid) to release RAM for video editing..."
  kill "$pid" 2>/dev/null || true

  for _ in 1 2 3 4 5; do
    if ! kill -0 "$pid" 2>/dev/null; then
      break
    fi
    sleep 1
  done

  if kill -0 "$pid" 2>/dev/null; then
    kill -9 "$pid" 2>/dev/null || true
  fi
  rm -f "$PID_FILE"
  echo "[+] Offline AI stopped and RAM freed."
  show_ram
}

status_server() {
  if is_running; then
    echo "[RUNNING] llama-server PID $(cat "$PID_FILE") on http://$HOST:$PORT"
    if command -v curl >/dev/null 2>&1; then
      curl -sf "http://$HOST:$PORT/health" && echo "" || echo "[warming up]"
    fi
  else
    echo "[STOPPED] llama-server is not running."
  fi
  show_ram
}

ACTION="${1:-status}"
case "$ACTION" in
  start) start_server "${2:-}" ;;
  stop) stop_server ;;
  restart) stop_server; start_server "${2:-}" ;;
  status) status_server ;;
  *)
    echo "Usage: $0 {start [model.gguf]|stop|restart [model.gguf]|status}"
    exit 1
    ;;
esac
