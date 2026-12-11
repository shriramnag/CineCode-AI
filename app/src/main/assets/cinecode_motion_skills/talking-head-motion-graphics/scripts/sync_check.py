"""sync_check.py <edited.mp4> <source.mp4> <fps> <crop w:h:x:y> frame [frame ...]
Proves the render is frame-accurate and the grade untouched: for each frame number it compares a crop of
the edit (pick a region with no graphics, usually the face) against source frames n-2..n+2.
Expect "best offset 0" with a tiny error (single digits = encoder noise only). A larger error at offset 0
means a colour shift; a best offset != 0 means the footage slipped. Frames inside a punch-in or a split
are scaled/shifted, so test frames outside those ranges."""
import subprocess, sys
import numpy as np

def frame(path, n, fps, crop):
    r = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-ss", f"{n / fps:.3f}", "-i", path, "-frames:v", "1",
                        "-vf", f"crop={crop},scale=200:200,format=gray", "-f", "rawvideo", "-"], capture_output=True)
    return np.frombuffer(r.stdout, np.uint8).astype(float)

out, src, fps, crop = sys.argv[1], sys.argv[2], float(sys.argv[3]), sys.argv[4]
for n in map(int, sys.argv[5:]):
    o = frame(out, n, fps, crop)
    res = [(round(float(np.mean((o - frame(src, n + d, fps, crop)) ** 2)), 1), d) for d in (-2, -1, 0, 1, 2)]
    print(f"frame {n} ({n / fps:.2f}s): best offset {min(res)[1]}  errors {res}")
