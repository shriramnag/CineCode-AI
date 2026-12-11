"""parakeet_words.py <audio16k.wav> <out.json>
English word timestamps from Parakeet-TDT on overlapping 4 s and 3 s chunks.
The model only knows English: on Hindi/Hinglish it prints nonsense for the Hindi words, but every
ENGLISH word in the speech ("student", "landing", "page", "payment"...) and many sound-alikes come out
with timestamps good to ~50 ms. Those are the anchors align_words.py pins the transcript to.
out.json: [{"w": "word", "t": seconds}, ...]"""
import json, sys
import soundfile as sf
from _models import parakeet

rec = parakeet()
a, sr = sf.read(sys.argv[1], dtype="float32"); D = len(a) / sr
out = []
for L, H in ((4.0, 2.0), (3.0, 1.5)):
    s = 0.0
    while s < D:
        e = min(D, s + L)
        x = rec.create_stream(); x.accept_waveform(sr, a[int(s * sr):int(e * sr)]); rec.decode_stream(x)
        r = x.result; cur = None; ws = []
        for tok, ts in zip(r.tokens, r.timestamps):
            if tok.startswith(" ") or cur is None:
                if cur: ws.append(cur)
                cur = {"w": tok.strip(), "t": round(s + ts, 2)}
            else:
                cur["w"] += tok
        if cur: ws.append(cur)
        for w in ws:  # drop words too close to a chunk edge (cut-off words get bad times)
            if (s == 0 or w["t"] >= s + 0.4) and (e >= D or w["t"] <= e - 0.4): out.append(w)
        s += H
out.sort(key=lambda w: w["t"])
json.dump(out, open(sys.argv[2], "w"))
print(" ".join(f"{w['w']}@{w['t']}" for w in out))
