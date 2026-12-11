"""track_template.py <video> <start_s> <dur_s> <x> <y> <w> <h> <out.json> [search_margin=120]
Follow a small patch (a number on a phone screen, a logo on a product, a button in a screen recording)
through a hand-held shot, so a highlight ring or callout line can stay glued to it.
x,y,w,h = the patch in the FIRST frame (full-res pixels). Writes [[x, y], ...] - the patch's top-left
corner per frame, 5-frame smoothed - plus the match score, so a lost track is obvious (score < ~0.5).
In Remotion: const [px, py] = TRACK[frame - startFrame]; position the ring from that."""
import json, subprocess, sys
import cv2, numpy as np

video, start, dur = sys.argv[1], float(sys.argv[2]), float(sys.argv[3])
x, y, w, h = map(int, sys.argv[4:8]); out_path = sys.argv[8]
M = int(sys.argv[9]) if len(sys.argv) > 9 else 120
probe = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=width,height", "-of", "csv=p=0", video], capture_output=True, text=True).stdout.strip().split(",")
W, H = int(probe[0]), int(probe[1])
x0, y0, x1, y1 = max(0, x - M), max(0, y - M), min(W, x + w + M), min(H, y + h + M)
cw, ch = x1 - x0, y1 - y0
raw = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-ss", f"{start:.3f}", "-t", f"{dur:.3f}", "-i", video,
                      "-vf", f"crop={cw}:{ch}:{x0}:{y0},format=gray", "-f", "rawvideo", "-"], capture_output=True).stdout
frames = np.frombuffer(raw, np.uint8).reshape(-1, ch, cw)
tpl = frames[0][y - y0:y - y0 + h, x - x0:x - x0 + w]
xs, ys, sc = [], [], []
for f in frames:
    r = cv2.matchTemplate(f, tpl, cv2.TM_CCOEFF_NORMED)
    _, mx, _, loc = cv2.minMaxLoc(r)
    xs.append(loc[0] + x0); ys.append(loc[1] + y0); sc.append(mx)
sm = lambda a: np.convolve(np.pad(np.array(a, float), 2, mode="edge"), np.ones(5) / 5, "valid")
json.dump([[round(float(a), 1), round(float(b), 1)] for a, b in zip(sm(xs), sm(ys))], open(out_path, "w"))
print(f"{len(frames)} frames, min score {min(sc):.2f}, first {xs[0]},{ys[0]} last {xs[-1]},{ys[-1]}")
