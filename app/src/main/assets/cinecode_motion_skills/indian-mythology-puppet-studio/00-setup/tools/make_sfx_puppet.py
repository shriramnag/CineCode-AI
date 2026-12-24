#!/usr/bin/env python3
"""make_sfx_puppet.py <outdir> : synthesized sound set for the Indian Mythology Puppet Studio (no downloads, no third-party audio).
48 kHz mono, peak -3 dBFS. Names: tanpura(loop bed) wind(loop) fire(loop) bell gong conch damaru dholak thud clack whoosh twang clang mace
chime glow thunder step flap shank."""
import numpy as np, wave, sys, os
SR = 48000; out = sys.argv[1]; os.makedirs(out, exist_ok=True); rng = np.random.default_rng(21)
t = lambda d: np.arange(int(SR * d)) / SR
def bp(x, lo, hi):
    X = np.fft.rfft(x); f = np.fft.rfftfreq(len(x), 1 / SR); X[(f < lo) | (f > hi)] = 0; return np.fft.irfft(X, len(x))
def save(name, x, fade=0.003):
    x = x / (np.max(np.abs(x)) + 1e-9) * 0.708; n = int(fade * SR)
    if n: x[:n] *= np.linspace(0, 1, n); x[-n:] *= np.linspace(1, 0, n)
    w = wave.open(f'{out}/{name}.wav', 'wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((x * 32767).astype(np.int16).tobytes()); w.close()
# --- tanpura: four plucked strings (Pa, Sa, Sa, low Sa) with jawari buzz, 8 s seamless loop (every frequency = whole cycles in 8 s)
D = 8.0; x = t(D); bed = np.zeros_like(x)
for k, (f, off) in enumerate([(196.0, 0.0), (261.5, 1.0), (261.5, 2.0), (130.75, 3.0)]):
    f = round(f * D) / D                                         # whole cycles -> loops cleanly
    for rep in range(1):
        tt = (x - off) % D; env = np.exp(-tt * 0.55) * (1 - np.exp(-tt * 60))
        s = sum((0.8 ** h) * np.sin(2 * np.pi * f * h * x + 0.3 * h) * (1 + 0.5 * np.sin(2 * np.pi * (h * 0.25) * x)) for h in range(1, 14))
        bed += s * env
bed += 0.05 * bp(rng.standard_normal(len(x)), 300, 1800) * 0.5
save('tanpura', bed, 0.0)
# --- wind bed (6 s loop) and fire crackle bed (4 s loop)
x = t(6); w = bp(rng.standard_normal(len(x)), 120, 900) * (0.6 + 0.4 * np.sin(2 * np.pi * x / 6)); save('wind', w, 0.0)
x = t(4); fr = bp(rng.standard_normal(len(x)), 60, 400) * 0.4
for i in rng.integers(0, len(x) - 300, 70): fr[i:i + 300] += bp(rng.standard_normal(300), 1500, 7000) * np.exp(-np.arange(300) / 40) * rng.uniform(0.3, 1.0)
save('fire', fr, 0.0)
# --- temple bell, gong, conch
x = t(3.2); bell = sum(a * np.sin(2 * np.pi * f * x) * np.exp(-x * d) for f, a, d in [(520, 1, 1.6), (1210, .6, 2.2), (1960, .4, 3.0), (2790, .25, 4.0)]); save('bell', bell)
x = t(4.0); gong = sum(a * np.sin(2 * np.pi * f * (1 + 0.004 * np.sin(2 * np.pi * 3 * x)) * x) * np.exp(-x * d) for f, a, d in [(110, 1, .7), (172, .8, .9), (251, .6, 1.2), (390, .4, 1.6)]) + .3 * bp(rng.standard_normal(len(x)), 200, 3000) * np.exp(-x * 7); save('gong', gong)
x = t(3.0); env = np.clip(x / 0.5, 0, 1) * np.clip((3.0 - x) / 0.9, 0, 1); f0 = 233 + 6 * np.sin(2 * np.pi * 5 * x) * np.clip(x / 1.0, 0, 1)
conch = sum((0.65 ** h) * np.sin(2 * np.pi * f0 * h * x) for h in range(1, 8)) * env + 0.08 * bp(rng.standard_normal(len(x)), 400, 2500) * env; save('conch', conch)
# --- damaru rattle (two beads on a drum), dholak hit, soft thud
x = t(0.9); dam = np.zeros_like(x)
for i in range(14): a = int(i * 0.055 * SR); n = 2400; dam[a:a + n] += (np.sin(2 * np.pi * (180 + 30 * (i % 2)) * np.arange(n) / SR) + 0.6 * bp(rng.standard_normal(n), 1200, 5000)) * np.exp(-np.arange(n) / 500) * (1 - i / 22)
save('damaru', dam)
x = t(0.5); f = 95 + 120 * np.exp(-x * 30); ph = 2 * np.pi * np.cumsum(f) / SR; save('dholak', np.sin(ph) * np.exp(-x * 9) + 0.4 * bp(rng.standard_normal(len(x)), 300, 3000) * np.exp(-x * 40))
x = t(0.28); f = 62 + 70 * np.exp(-x * 35); ph = 2 * np.pi * np.cumsum(f) / SR; save('thud', np.sin(ph) * np.exp(-x * 16) + 0.25 * bp(rng.standard_normal(len(x)), 200, 1500) * np.exp(-x * 50))
# --- puppet sounds: wooden/leather clack (puppet lands), small step, flap (cloth), whoosh
x = t(0.12); save('clack', (np.sin(2 * np.pi * 1100 * x) * 0.6 + bp(rng.standard_normal(len(x)), 800, 6000)) * np.exp(-x * 55))
x = t(0.09); save('step', bp(rng.standard_normal(len(x)), 150, 1200) * np.exp(-x * 60) + 0.5 * np.sin(2 * np.pi * 140 * x) * np.exp(-x * 50))
x = t(0.35); save('flap', bp(rng.standard_normal(len(x)), 300, 3500) * np.sin(np.pi * np.clip(x / 0.35, 0, 1)) ** 2 * (1 + 0.5 * np.sin(2 * np.pi * 26 * x)))
x = t(0.55); n = rng.standard_normal(len(x)); y = np.concatenate([bp(seg, 250 + 450 * i, 1400 + 1500 * i) for i, seg in enumerate(np.array_split(n, 5))]); save('whoosh', y * np.sin(np.pi * np.clip(x / 0.55, 0, 1)) ** 3)
# --- weapons: bow twang + arrow, sword clang, mace impact, shank (generic metal)
x = t(0.9); f = 190 * np.exp(-x * 0.8); ph = 2 * np.pi * np.cumsum(f) / SR; tw = np.sin(ph) * np.exp(-x * 6) * (1 + 0.4 * np.sin(2 * np.pi * 45 * x)); arr = bp(rng.standard_normal(len(x)), 2000, 9000) * np.exp(-(x - 0.12) ** 2 * 300); save('twang', tw + 0.5 * arr)
x = t(1.2); cl = sum(a * np.sin(2 * np.pi * f * x) * np.exp(-x * d) for f, a, d in [(1180, 1, 4), (2310, .7, 6), (3540, .5, 8), (5200, .3, 12)]) + bp(rng.standard_normal(len(x)), 2000, 9000) * np.exp(-x * 70); save('clang', cl)
x = t(1.4); f = 48 + 90 * np.exp(-x * 18); ph = 2 * np.pi * np.cumsum(f) / SR; save('mace', np.sin(ph) * np.exp(-x * 3.4) + 0.7 * bp(rng.standard_normal(len(x)), 60, 1200) * np.exp(-x * 9) + 0.4 * bp(rng.standard_normal(len(x)), 1200, 6000) * np.exp(-x * 40))
x = t(0.5); save('shank', (np.sin(2 * np.pi * 760 * x) + 0.6 * np.sin(2 * np.pi * 1830 * x)) * np.exp(-x * 11) + 0.5 * bp(rng.standard_normal(len(x)), 1500, 8000) * np.exp(-x * 60))
# --- divine shimmer (rising chime cluster), small chimes, thunder
x = t(2.4); gl = sum(np.sin(2 * np.pi * f * x) * np.exp(-x * 1.2) * np.clip((x - i * 0.06) / 0.05, 0, 1) for i, f in enumerate([880, 1175, 1320, 1760, 2349, 2637])) * (0.6 + 0.4 * np.sin(2 * np.pi * 6 * x)); save('glow', gl)
x = t(1.1); ch = sum(np.sin(2 * np.pi * f * x) * np.exp(-(x - i * 0.12).clip(0) * 5) * (x >= i * 0.12) for i, f in enumerate([1568, 1760, 2093, 2349])); save('chime', ch)
x = t(3.0); th = bp(rng.standard_normal(len(x)), 25, 500) * np.exp(-x * 1.1) * (1 + 0.6 * np.sin(2 * np.pi * 7 * x) * np.exp(-x)) + np.sin(2 * np.pi * 42 * x) * np.exp(-x * 1.7); save('thunder', th)
print('sfx ok', sorted(os.listdir(out)))
