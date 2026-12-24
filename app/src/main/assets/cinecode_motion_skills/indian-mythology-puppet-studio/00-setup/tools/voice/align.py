#!/usr/bin/env python3
"""Sentence-anchored alignment for HINDI (or any language) narration - no speech model needed.
usage: align.py audio.wav script_hi.txt script_en.txt outdir
  script_hi.txt = spoken Hindi, ONE sentence per line (what the narrator reads); script_en.txt = English subtitle for the same line.
Method: silencedetect finds the pauses; sentence ends are snapped to the best pause near the proportional estimate (longer pauses win);
words inside each sentence are spread over the actual speech time by character count.
Writes outdir/sentences.json [{i,start,end,hi,en}] and outdir/words.json [{word,start,end,s}]. Accuracy: sentence ~0.1-0.25 s, word ~0.3 s.
Record the voice with a clear pause (about 0.6 s) between lines: that is what makes the anchors reliable."""
import sys, re, json, subprocess, os
wav, hi_f, en_f, out = sys.argv[1:5]; os.makedirs(out, exist_ok=True)
dur = float(subprocess.check_output(['ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', wav]))
log = subprocess.run(['ffmpeg', '-hide_banner', '-i', wav, '-af', 'silencedetect=noise=-38dB:d=0.12', '-f', 'null', '-'], capture_output=True, text=True).stderr
st = [float(x) for x in re.findall(r'silence_start: ([\d.]+)', log)]; en = [float(x) for x in re.findall(r'silence_end: ([\d.]+)', log)]
if len(en) < len(st): en.append(dur)
sil = [(a, b) for a, b in zip(st, en)]
speech = []; cur = 0.0
for a, b in sil:
    if a - cur > 0.03: speech.append((cur, a))
    cur = b
if dur - cur > 0.03: speech.append((cur, dur))
if not speech: sys.exit('no speech found')
hi = [l.strip() for l in open(hi_f, encoding='utf-8') if l.strip()]; eng = [l.strip() for l in open(en_f, encoding='utf-8') if l.strip()]
if len(hi) != len(eng): sys.exit(f'line count differs: {len(hi)} Hindi vs {len(eng)} English')
wt = [sum(len(w) + 1.5 for w in l.split()) for l in hi]; tot = sum(wt); S = sum(b - a for a, b in speech)
def at(u):  # speech-time -> real time
    for a, b in speech:
        if u <= b - a: return a + u
        u -= b - a
    return speech[-1][1]
bounds = []; cum = 0
for i in range(len(hi) - 1):
    cum += wt[i]; est = at(S * cum / tot)
    cands = [(abs((a + b) / 2 - est) - 1.5 * (b - a), a, b) for a, b in sil if (b - a) >= 0.18 and abs((a + b) / 2 - est) < 1.2]
    bounds.append(min(cands)[1:] if cands else (est, est))
snapped = sum(1 for a, b in bounds if b - a > 0.0001)
starts = [speech[0][0]] + [b for a, b in bounds]; ends = [a for a, b in bounds] + [speech[-1][1]]
for i in range(1, len(starts)):                                  # keep monotonic
    if starts[i] < ends[i - 1]: starts[i] = ends[i - 1]
    if ends[i] <= starts[i]: ends[i] = starts[i] + 0.3
sent = []; words = []
def span(a, b):  # speech-only intervals inside [a,b]
    return [(max(a, x), min(b, y)) for x, y in speech if y > a and x < b]
for i, (h, e) in enumerate(zip(hi, eng)):
    a, b = starts[i], ends[i]; sent.append({'i': i, 'start': round(a, 3), 'end': round(b, 3), 'hi': h, 'en': e})
    iv = span(a, b); L = sum(y - x for x, y in iv) or (b - a); ws = h.split(); w2 = [len(w) + 1.5 for w in ws]; c = 0
    def pos(u):
        for x, y in iv:
            if u <= y - x: return x + u
            u -= y - x
        return b
    for w, k in zip(ws, w2):
        words.append({'word': w, 'start': round(pos(L * c / sum(w2)), 3), 'end': round(pos(L * (c + k) / sum(w2)), 3), 's': i}); c += k
json.dump(sent, open(f'{out}/sentences.json', 'w'), ensure_ascii=False, indent=1); json.dump(words, open(f'{out}/words.json', 'w'), ensure_ascii=False, indent=1)
print(f'{len(sent)} sentences, {len(words)} words; {snapped}/{max(1, len(bounds))} sentence ends snapped to a real pause; last end {ends[-1]:.2f}s of {dur:.2f}s')
if len(bounds) and snapped / len(bounds) < 0.7: print('WARNING: many ends are estimated (the narrator rushed through pauses). Sync is approximate: check subtitles against the audio.')
