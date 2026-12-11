"""whisper_spans.py <audio16k.wav> <lang> s:e [s:e ...]
Transcribe hand-picked windows. Two uses:
 1. fill a gap or settle an unclear word ("was that 'teen' or '13'?") - try both "hi" and "en";
 2. PROBE a word onset: run windows that START at T, T+0.2, T+0.4 ... (each ~1.7 s long). The window
    whose text begins with the word (not the word before it) brackets the onset to ~0.1 s.
    Windows that END at a candidate time are useless - the decoder truncates the tail."""
import sys
import numpy as np, soundfile as sf
from _models import dehex, whisper

rec = whisper(sys.argv[2])
a, sr = sf.read(sys.argv[1], dtype="float32")
for sp in sys.argv[3:]:
    s, e = map(float, sp.split(":"))
    x = rec.create_stream()
    x.accept_waveform(sr, np.concatenate([np.zeros(int(sr * 0.2), dtype=np.float32), a[int(s * sr):int(e * sr)], np.zeros(int(sr * 0.6), dtype=np.float32)]))
    rec.decode_stream(x)
    print(f"[{s:6.2f}-{e:6.2f}] {dehex(x.result.text)}", flush=True)
