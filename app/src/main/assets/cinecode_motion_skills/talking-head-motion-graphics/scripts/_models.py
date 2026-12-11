"""Shared model loading for the timing scripts. Models live in $MG_MODELS (default ~/.cache/mg-models);
run setup_models.sh once to download them."""
import os, re, sys

MODELS = os.path.expanduser(os.environ.get("MG_MODELS", "~/.cache/mg-models"))
WHISPER = os.path.join(MODELS, "sherpa-onnx-whisper-turbo")
PARAKEET = os.path.join(MODELS, "sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8")
VAD = os.path.join(MODELS, "silero_vad.onnx")
THREADS = int(os.environ.get("MG_THREADS", "2"))


def _need(path):
    if not os.path.exists(path):
        sys.exit(f"missing {path} - run scripts/setup_models.sh first (or set MG_MODELS)")
    return path


def whisper(language, tail_paddings=800):
    """Whisper turbo via sherpa-onnx. Uses the hex token table (made by make_hex_tokens.py) so that
    multi-byte scripts such as Devanagari, whose characters are split across tokens, decode cleanly."""
    import sherpa_onnx
    return sherpa_onnx.OfflineRecognizer.from_whisper(
        encoder=_need(f"{WHISPER}/turbo-encoder.int8.onnx"), decoder=_need(f"{WHISPER}/turbo-decoder.int8.onnx"),
        tokens=_need(f"{WHISPER}/turbo-tokens-hex.txt"), language=language, task="transcribe",
        num_threads=THREADS, tail_paddings=tail_paddings)


def dehex(text):
    return bytes.fromhex("".join(re.findall(r"\{([0-9a-f]*)\}", text))).decode("utf-8", "replace").strip()


def parakeet():
    import sherpa_onnx
    return sherpa_onnx.OfflineRecognizer.from_transducer(
        encoder=_need(f"{PARAKEET}/encoder.int8.onnx"), decoder=_need(f"{PARAKEET}/decoder.int8.onnx"),
        joiner=_need(f"{PARAKEET}/joiner.int8.onnx"), tokens=_need(f"{PARAKEET}/tokens.txt"),
        model_type="nemo_transducer", num_threads=THREADS)
