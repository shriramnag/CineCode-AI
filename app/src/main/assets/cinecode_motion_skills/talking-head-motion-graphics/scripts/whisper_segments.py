"""whisper_segments.py <audio16k.wav> <lang> <out.json> [max_speech_s=12] [tail_paddings=800]
VAD-split the audio and transcribe each speech segment. The TEXT of long segments may be truncated -
what you keep from this pass is the segment BOUNDARIES (reliable, they are speech onsets/offsets).
lang: "hi" for Hindi/Hinglish (comes out in Devanagari), "en", ...
out.json: [{"start": s, "end": s, "text": "..."}]"""
import json, sys
import numpy as np, sherpa_onnx, soundfile as sf
from _models import VAD, dehex, whisper, _need

wav, lang, out_path = sys.argv[1:4]
rec = whisper(lang, int(sys.argv[5]) if len(sys.argv) > 5 else 800)
cfg = sherpa_onnx.VadModelConfig()
cfg.silero_vad.model = _need(VAD)
cfg.silero_vad.min_silence_duration = 0.06
cfg.silero_vad.max_speech_duration = float(sys.argv[4]) if len(sys.argv) > 4 else 12
cfg.sample_rate = 16000
a, sr = sf.read(wav, dtype="float32")
assert sr == 16000 and a.ndim == 1, "need 16 kHz mono: ffmpeg -i in.mp4 -ac 1 -ar 16000 a16.wav"
vad = sherpa_onnx.VoiceActivityDetector(cfg, buffer_size_in_seconds=max(200, int(len(a) / sr) + 30))
segs = []
def drain():
    while not vad.empty():
        segs.append((vad.front.start, np.array(vad.front.samples))); vad.pop()
for i in range(0, len(a), 512):
    vad.accept_waveform(a[i:i + 512]); drain()
vad.flush(); drain()
out = []
for st, s in segs:
    x = rec.create_stream(); x.accept_waveform(16000, s); rec.decode_stream(x)
    out.append({"start": round(st / 16000, 2), "end": round((st + len(s)) / 16000, 2), "text": dehex(x.result.text)})
    print(f"[{out[-1]['start']:6.2f}-{out[-1]['end']:6.2f}] {out[-1]['text']}", flush=True)
json.dump(out, open(out_path, "w"), ensure_ascii=False, indent=1)
