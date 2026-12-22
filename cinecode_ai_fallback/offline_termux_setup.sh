#!/usr/bin/env bash
# Termux & CineCode-AI portable bash shebang
set -euo pipefail

# CineCode-AI Offline Termux ARM64 AI Setup (llama.cpp + Qwen2.5 GGUF)
# Optimized strictly for 4GB RAM / 64GB internal storage Android phones.
# 100% Free & Linux/Termux native (ZERO .exe / .bat files).

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LLAMA_SRC_DIR="$SCRIPT_DIR/llama.cpp"
BIN_DIR="$SCRIPT_DIR/bin"
MODELS_DIR="$SCRIPT_DIR/models"
LLAMA_SERVER_BIN="$BIN_DIR/llama-server"

AUTO_YES=0
MODEL_CHOICE="${1:-1.5b}"

for arg in "$@"; do
  case "$arg" in
    --yes|-y) AUTO_YES=1 ;;
    0.5b|0.5B|small) MODEL_CHOICE="0.5b" ;;
    1.5b|1.5B|medium) MODEL_CHOICE="1.5b" ;;
  esac
done

case "$MODEL_CHOICE" in
  0.5b)
    MODEL_FILE="qwen2.5-0.5b-instruct-q4_k_m.gguf"
    MODEL_URL="https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf"
    MODEL_SIZE_HINT="~400 MB (ultra-fast on 4GB RAM)"
    ;;
  *)
    MODEL_FILE="qwen2.5-1.5b-instruct-q4_k_m.gguf"
    MODEL_URL="https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf"
    MODEL_SIZE_HINT="~1.1 GB (balanced Hindi + code quality for 4GB RAM)"
    ;;
esac

mkdir -p "$BIN_DIR" "$MODELS_DIR" "$SCRIPT_DIR/logs"

echo "================================================================"
echo " CineCode-AI Offline Termux Setup (ARM64 llama.cpp + GGUF)"
echo " Arch: $(uname -m) | Model: $MODEL_FILE ($MODEL_SIZE_HINT)"
echo "================================================================"

MISSING_PKGS=()
for cmd in git cmake clang make curl; do
  if ! command -v "$cmd" >/dev/null 2>&1; then
    MISSING_PKGS+=("$cmd")
  fi
done

if [ "${#MISSING_PKGS[@]}" -gt 0 ]; then
  echo "[!] Missing Termux build packages: ${MISSING_PKGS[*]}"
  if [ "$AUTO_YES" -eq 1 ]; then
    pkg install -y "${MISSING_PKGS[@]}"
  else
    read -r -p "Install missing Termux packages via 'pkg install -y ${MISSING_PKGS[*]}'? [y/N]: " REPLY
    if [[ "${REPLY:-n}" =~ ^[Yy]$ ]]; then
      pkg install -y "${MISSING_PKGS[@]}"
    else
      echo "Run manually first: pkg install -y ${MISSING_PKGS[*]}"
      exit 1
    fi
  fi
fi

# Check free storage (require at least 2.5 GB before cloning + building + downloading GGUF)
AVAIL_KB=$(df -Pk "$SCRIPT_DIR" | awk 'NR==2 {print $4}')
AVAIL_MB=$((AVAIL_KB / 1024))
echo "[i] Available storage: ${AVAIL_MB} MB"
if [ "$AVAIL_MB" -lt 2200 ]; then
  echo "[!] Warning: Low storage (< 2.2 GB free). Consider choosing '0.5b' model or freeing space."
fi

if [ ! -x "$LLAMA_SERVER_BIN" ]; then
  echo "[1/3] Cloning llama.cpp (shallow ARM64 clone)..."
  if [ ! -d "$LLAMA_SRC_DIR/.git" ]; then
    git clone --depth 1 https://github.com/ggml-org/llama.cpp.git "$LLAMA_SRC_DIR"
  fi

  echo "[2/3] Configuring & compiling llama-server ONLY (4GB RAM safe -j2)..."
  cmake -S "$LLAMA_SRC_DIR" -B "$LLAMA_SRC_DIR/build" \
    -DCMAKE_BUILD_TYPE=Release \
    -DBUILD_SHARED_LIBS=OFF \
    -DLLAMA_CURL=OFF \
    -DLLAMA_BUILD_TESTS=OFF \
    -DLLAMA_BUILD_EXAMPLES=OFF \
    -DLLAMA_BUILD_SERVER=ON \
    -DGGML_OPENMP=ON

  cmake --build "$LLAMA_SRC_DIR/build" --target llama-server -j2
  cp "$LLAMA_SRC_DIR/build/bin/llama-server" "$LLAMA_SERVER_BIN"
  chmod +x "$LLAMA_SERVER_BIN"
  echo "[+] Built llama-server -> $LLAMA_SERVER_BIN"
else
  echo "[1-2/3] llama-server already built at $LLAMA_SERVER_BIN (skipping rebuild)."
fi

MODEL_PATH="$MODELS_DIR/$MODEL_FILE"
if [ ! -s "$MODEL_PATH" ]; then
  echo "[3/3] Downloading $MODEL_FILE (resumable via curl -C -)..."
  curl -L -C - --retry 3 --retry-delay 3 -o "${MODEL_PATH}.part" "$MODEL_URL"
  mv "${MODEL_PATH}.part" "$MODEL_PATH"
  echo "[+] Saved model -> $MODEL_PATH"
else
  echo "[3/3] Model already present at $MODEL_PATH"
fi

# Update default symlink/model marker for offline_llm_ctl.sh
ln -sf "$MODEL_FILE" "$MODELS_DIR/active.gguf"

echo ""
echo "================================================================"
echo " Setup Complete!"
echo " Start offline AI : $SCRIPT_DIR/offline_llm_ctl.sh start"
echo " Stop (free RAM)  : $SCRIPT_DIR/offline_llm_ctl.sh stop"
echo " Test router      : python3 $SCRIPT_DIR/api_fallback_router.py -p 'Namaste'"
echo "================================================================"
