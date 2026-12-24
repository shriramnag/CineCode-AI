#!/usr/bin/env python3
"""mix.py <timeline.json> <voice.mp3|wav> <sfx_dir> <out.wav> : voice + sound design from timeline.json ("sfx" list only; loops for beds).
Optional "duck": true on a bed entry lowers it 4 dB while the voice speaks (simple envelope from the voice level)."""
import json, sys, wave, subprocess, numpy as np
tl, vo, sd, out = sys.argv[1:5]; T = json.load(open(tl)); SR = 48000; N = int(T['duration'] * SR) + SR
raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', vo, '-ac', '1', '-ar', str(SR), '-f', 's16le', '-'], capture_output=True).stdout
v = np.frombuffer(raw, np.int16).astype(np.float32) / 32768; voice = np.zeros(N, np.float32); voice[:len(v)] += v[:N]
bed = np.zeros(N, np.float32); fx = np.zeros(N, np.float32); cache = {}
def load(n):
    if n not in cache: w = wave.open(f'{sd}/{n}.wav'); cache[n] = np.frombuffer(w.readframes(w.getnframes()), np.int16).astype(np.float32) / 32768
    return cache[n]
def put(buf, n, t, db, loop=False, offset=0.0, fade=0.0):
    x = load(n)[int(offset * SR):].copy(); a = int(t * SR); g = 10 ** (db / 20)
    if a >= N: return
    if loop: x = np.tile(x, int(np.ceil((N - a) / len(x))) + 1)
    x = x[:max(0, N - a)]
    if fade: k = min(len(x), int(fade * SR)); x[:k] *= np.linspace(0, 1, k)
    buf[a:a + len(x)] += x * g
for s in T['sfx']: put(bed if s.get('loop') else fx, s['name'], s['t'], s['gain'], s.get('loop', False), s.get('offset', 0.0), s.get('fade', 1.5 if s.get('loop') else 0.0))
env = np.convolve(np.abs(voice), np.ones(int(0.25 * SR)) / int(0.25 * SR), 'same'); duck = 1 - 0.37 * np.clip(env / 0.08, 0, 1)   # -4 dB under speech
mix = voice + bed * duck + fx
fade = int(1.0 * SR); end = int(T['duration'] * SR); mix = mix[:end]; mix[-fade:] *= np.linspace(1, 0, fade) ** 2
pk = np.abs(mix).max(); mix = mix / pk * 0.89 if pk > 0.89 else mix
w = wave.open(out, 'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((mix * 32767).astype(np.int16).tobytes()); w.close()
print('mix ok', round(len(mix) / SR, 2), 's peak', round(float(pk), 2))
