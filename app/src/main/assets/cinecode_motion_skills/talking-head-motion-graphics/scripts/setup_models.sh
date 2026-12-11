#!/usr/bin/env bash
# One-time setup for the timing scripts: python deps + speech models (~1.7 GB download, CPU only).
# Models come from the sherpa-onnx GitHub releases, so this works in sandboxes that only allow GitHub + PyPI.
set -euo pipefail
M="${MG_MODELS:-$HOME/.cache/mg-models}"
mkdir -p "$M"; cd "$M"
python3 -m pip install --quiet sherpa-onnx soundfile numpy opencv-python-headless 2>/dev/null \
  || python3 -m pip install --quiet --break-system-packages sherpa-onnx soundfile numpy opencv-python-headless
R=https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models
[ -d sherpa-onnx-whisper-turbo ] || { curl -fL -o w.tar.bz2 "$R/sherpa-onnx-whisper-turbo.tar.bz2"; tar xjf w.tar.bz2; rm w.tar.bz2; }
[ -d sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8 ] || { curl -fL -o p.tar.bz2 "$R/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8.tar.bz2"; tar xjf p.tar.bz2; rm p.tar.bz2; }
[ -f silero_vad.onnx ] || curl -fL -o silero_vad.onnx "$R/silero_vad.onnx"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
[ -f sherpa-onnx-whisper-turbo/turbo-tokens-hex.txt ] || python3 "$HERE/make_hex_tokens.py" sherpa-onnx-whisper-turbo/turbo-tokens.txt sherpa-onnx-whisper-turbo/turbo-tokens-hex.txt
echo "models ready in $M"
