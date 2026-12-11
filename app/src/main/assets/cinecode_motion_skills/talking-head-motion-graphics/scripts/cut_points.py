"""cut_points.py <video> [ratio=2.2] [min_abs=4]   ->  times (s) of the creator's own cuts
Jump cuts in a talking head keep the same framing, so ffmpeg's scene score misses them. This looks at
the frame-to-frame difference of a small grayscale copy and reports ONE-FRAME spikes: a difference
above min_abs that is at least `ratio` times both neighbours (movement raises several frames in a row,
a cut raises exactly one).
Use the cuts as (a) boundaries when you write segs.json and (b) the only places a punch-in starts or
ends - a zoom change in the middle of a take reads as a mistake. Always eyeball a few on a contact
sheet: a fast hand movement can fire a false cut, and a very soft cut can be missed."""
import subprocess, sys
import numpy as np

video = sys.argv[1]; ratio = float(sys.argv[2]) if len(sys.argv) > 2 else 2.2; min_abs = float(sys.argv[3]) if len(sys.argv) > 3 else 4.0
fps_s = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=r_frame_rate", "-of", "csv=p=0", video], capture_output=True, text=True).stdout.strip()
num, den = fps_s.split("/"); fps = float(num) / float(den)
W, H = 160, 90
p = subprocess.Popen(["ffmpeg", "-nostdin", "-v", "error", "-i", video, "-vf", f"scale={W}:{H},format=gray", "-f", "rawvideo", "-"], stdout=subprocess.PIPE)
prev = None; d = []
while True:
    b = p.stdout.read(W * H)
    if len(b) < W * H: break
    f = np.frombuffer(b, np.uint8).astype(np.float32)
    d.append(0.0 if prev is None else float(np.mean(np.abs(f - prev)))); prev = f
d = np.array(d); cuts = []
for i in range(2, len(d) - 1):
    if d[i] > min_abs and d[i] > ratio * max(d[i - 1], d[i + 1], 0.3): cuts.append(i)
print(f"fps {fps:g}, {len(d)} frames, {len(cuts)} cuts")
print(" ".join(f"{c / fps:.2f}" for c in cuts))
