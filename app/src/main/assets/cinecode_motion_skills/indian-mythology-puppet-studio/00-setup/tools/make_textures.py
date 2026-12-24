#!/usr/bin/env python3
"""make_textures.py <public_dir> [--seed N] : cloth screen texture + 4 film-grain tiles (procedural, no downloads, no images needed).
cloth.jpg is a multiply layer over the lamp-lit screen (woven cotton look). Change --seed per video."""
import os, argparse, numpy as np
from PIL import Image
ap = argparse.ArgumentParser(); ap.add_argument('pub'); ap.add_argument('--seed', type=int, default=3)
a = ap.parse_args(); os.makedirs(a.pub, exist_ok=True); rng = np.random.default_rng(a.seed)
def fbm(w, h, octaves=5, base=4):
    out = np.zeros((h, w), np.float32); amp = 1; tot = 0
    for o in range(octaves):
        n = base * 2 ** o; g = rng.random((n + 1, int(n * w / h) + 2)).astype(np.float32)
        out += amp * np.asarray(Image.fromarray((g * 255).astype(np.uint8)).resize((w, h), Image.BICUBIC), np.float32) / 255; tot += amp; amp *= 0.55
    out /= tot; return (out - out.min()) / (out.max() - out.min())
W, H = 1920, 1080
yy, xx = np.mgrid[0:H, 0:W]
weave = 0.5 + 0.25 * np.sin(xx * 2 * np.pi / 5.0) * np.sin(yy * 2 * np.pi / 5.0 + 1.3)          # fine cotton weave
threads = 0.15 * (rng.random((1, W)) - 0.5) + 0.15 * (rng.random((H, 1)) - 0.5)                    # uneven threads
patch = fbm(W, H, base=3)                                                                          # soft stains / uneven dye
v = np.clip(0.80 + 0.14 * (weave - 0.5) + threads + 0.16 * (patch - 0.5), 0, 1)
rgb = np.stack([v * 255, v * 245, v * 222], -1).clip(0, 255).astype(np.uint8)
Image.fromarray(rgb).save(f'{a.pub}/cloth.jpg', quality=92)
for i in range(4):
    Image.fromarray(rng.normal(128, 34, (540, 960)).clip(0, 255).astype(np.uint8)).resize((1920, 1080), Image.NEAREST).save(f'{a.pub}/grain{i}.png')
print('textures ok ->', a.pub)
