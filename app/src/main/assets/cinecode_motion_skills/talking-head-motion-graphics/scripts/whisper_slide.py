"""whisper_slide.py <audio16k.wav> <lang> <out.json> <segments.json> <WIN> <HOP>
Sliding-window transcription inside each VAD segment (segments.json from whisper_segments.py).
Short overlapping windows give the FULL text, piece by piece, which the single-pass run truncates.
Cost is ~2-3 s per window on 2 CPU cores: use WIN=2.5 HOP=0.5 for a reel, WIN=2.5 HOP=1.25 for
anything over ~2 minutes. Run it in the background and read the log."""
import json, sys
import numpy as np, soundfile as sf
from _models import dehex, whisper

wav, lang, out_path, seg_path, WIN, HOP = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4], float(sys.argv[5]), float(sys.argv[6])
rec = whisper(lang)
a, sr = sf.read(wav, dtype="float32")
pad = lambda s, e: np.concatenate([np.zeros(int(sr * 0.2), dtype=np.float32), a[int(s * sr):int(e * sr)], np.zeros(int(sr * 0.6), dtype=np.float32)])
out = []
for sg in json.load(open(seg_path)):
    s = sg["start"]
    while True:
        e = min(s + WIN, sg["end"])
        x = rec.create_stream(); x.accept_waveform(sr, pad(s, e)); rec.decode_stream(x)
        out.append({"start": round(s, 2), "end": round(e, 2), "text": dehex(x.result.text)})
        print(f"[{s:6.2f}-{e:6.2f}] {out[-1]['text']}", flush=True)
        if e >= sg["end"]:
            break
        s += HOP
json.dump(out, open(out_path, "w"), ensure_ascii=False, indent=1)
