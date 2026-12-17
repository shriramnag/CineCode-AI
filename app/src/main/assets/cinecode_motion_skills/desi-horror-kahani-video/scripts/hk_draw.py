"""Core drawing helpers: supersampled canvas, colours, glow, textures, fonts.

All coordinates are given in FRAME units (1920x1080 design space). The canvas is
larger than the frame (margin for camera moves) and supersampled for smooth edges.
"""
import os, math, random
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageChops

HERE = os.path.dirname(os.path.abspath(__file__))
FONT_DIR = os.path.join(HERE, "..", "assets", "fonts")

FW, FH = 1920, 1080          # frame size
MARGIN = 1.15                # canvas is 15% bigger than the frame (room for camera)
SS = 2                       # supersample factor
CW, CH = int(FW * MARGIN), int(FH * MARGIN)   # canvas size in frame units
OX, OY = (CW - FW) / 2, (CH - FH) / 2         # frame origin inside canvas

# ---------------------------------------------------------------- palette
C = {
    "void": (11, 9, 8), "night": (20, 24, 42), "night2": (30, 36, 62),
    "warm_dark": (36, 25, 18), "warm": (62, 42, 28), "wood": (58, 38, 24),
    "wood_dark": (40, 26, 16), "wood_light": (86, 58, 36), "wall": (48, 36, 28),
    "moon": (232, 230, 220), "beam": (210, 215, 235),
    "fire": (255, 170, 60), "fire_core": (255, 230, 150),
    "gold": (214, 168, 70), "gold_dark": (150, 110, 40),
    "cream": (233, 226, 212), "paper": (238, 230, 210),
    "red": (232, 50, 60), "blood": (150, 20, 28), "maroon": (128, 26, 40),
    "sindoor": (214, 40, 48), "green_saree": (44, 104, 70), "saffron": (214, 118, 43),
    "blue_shirt": (58, 92, 150), "kurta_blue": (66, 98, 142), "black": (12, 12, 14),
    "white": (245, 242, 236), "yellow": (245, 184, 46), "eye_white": (240, 236, 228),
    "iris": (58, 34, 20), "hair": (22, 18, 18), "grey_hair": (200, 198, 194),
    "ghost": (150, 160, 168), "ghost_dark": (92, 100, 108), "rakshas": (128, 132, 132),
}

def font(name="Poppins-Bold.ttf", size=40, weight=None):
    p = os.path.join(FONT_DIR, name)
    f = ImageFont.truetype(p, size, layout_engine=ImageFont.Layout.RAQM)
    if weight:
        try:
            f.set_variation_by_name(weight)
        except Exception:
            pass
    return f

def deva_font(size):
    return font("FreeSansBold.ttf", size)

def is_deva(text):
    return any("ऀ" <= ch <= "ॿ" for ch in text)

def shade(col, k):
    """k<1 darker, k>1 lighter."""
    if k <= 1:
        return tuple(int(c * k) for c in col[:3])
    return tuple(int(c + (255 - c) * (k - 1)) for c in col[:3])

def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))

def rgba(col, a=255):
    return (col[0], col[1], col[2], a)


class Canvas:
    """RGBA supersampled canvas addressed in frame coordinates."""

    def __init__(self, bg=(0, 0, 0, 0)):
        self.img = Image.new("RGBA", (CW * SS, CH * SS), bg)
        self.d = ImageDraw.Draw(self.img)

    # coordinate transforms
    @staticmethod
    def P(x, y):
        return ((x + OX) * SS, (y + OY) * SS)

    @staticmethod
    def S(v):
        return v * SS

    def pts(self, pts):
        return [self.P(x, y) for x, y in pts]

    def box(self, x0, y0, x1, y1):
        a = self.P(x0, y0); b = self.P(x1, y1)
        return [min(a[0], b[0]), min(a[1], b[1]), max(a[0], b[0]), max(a[1], b[1])]

    # primitives (fill = rgb or rgba tuple; rgba with alpha < 255 is blended)
    def _prim(self, method, coords, fill=None, outline=None, pad=0, **kw):
        trans = (fill is not None and len(fill) == 4 and fill[3] < 255) or \
                (outline is not None and len(outline) == 4 and outline[3] < 255)
        if not trans:
            if fill is not None:
                kw["fill"] = fill
            if outline is not None:
                kw["outline"] = outline
            getattr(self.d, method)(coords, **kw)
            return
        xs = [c[0] for c in coords] if isinstance(coords[0], tuple) else coords[0::2]
        ys = [c[1] for c in coords] if isinstance(coords[0], tuple) else coords[1::2]
        x0, y0 = int(max(0, min(xs) - pad - 2)), int(max(0, min(ys) - pad - 2))
        x1, y1 = int(min(self.img.width, max(xs) + pad + 3)), int(min(self.img.height, max(ys) + pad + 3))
        if x1 <= x0 or y1 <= y0:
            return
        layer = Image.new("RGBA", (x1 - x0, y1 - y0), (0, 0, 0, 0))
        if isinstance(coords[0], tuple):
            sc = [(c[0] - x0, c[1] - y0) for c in coords]
        else:
            sc = [v - (x0 if i % 2 == 0 else y0) for i, v in enumerate(coords)]
        if fill is not None:
            kw["fill"] = fill
        if outline is not None:
            kw["outline"] = outline
        getattr(ImageDraw.Draw(layer), method)(sc, **kw)
        self.img.alpha_composite(layer, dest=(x0, y0))

    def rect(self, x0, y0, x1, y1, fill, r=0, outline=None, width=0):
        b = self.box(x0, y0, x1, y1)
        if r:
            self._prim("rounded_rectangle", b, fill, outline, radius=self.S(r), width=int(self.S(width)))
        else:
            self._prim("rectangle", b, fill, outline, width=int(self.S(width)))

    def ellipse(self, cx, cy, rx, ry, fill, outline=None, width=0):
        self._prim("ellipse", self.box(cx - rx, cy - ry, cx + rx, cy + ry), fill, outline, width=int(self.S(width)))

    def circle(self, cx, cy, r, fill, outline=None, width=0):
        self.ellipse(cx, cy, r, r, fill, outline, width)

    def poly(self, pts, fill, outline=None, width=0):
        self._prim("polygon", self.pts(pts), fill, outline, width=int(self.S(width)) if width else 1)

    def line(self, pts, fill, width=2, joint="curve"):
        w = max(1, int(self.S(width)))
        self._prim("line", self.pts(pts), fill, None, pad=w, width=w, joint=joint)

    def arc(self, cx, cy, rx, ry, a0, a1, fill, width=2):
        w = max(1, int(self.S(width)))
        self._prim("arc", self.box(cx - rx, cy - ry, cx + rx, cy + ry), fill, None, pad=w, start=a0, end=a1, width=w)

    def chord(self, cx, cy, rx, ry, a0, a1, fill):
        self._prim("chord", self.box(cx - rx, cy - ry, cx + rx, cy + ry), fill, None, start=a0, end=a1)

    def pieslice(self, cx, cy, rx, ry, a0, a1, fill):
        self._prim("pieslice", self.box(cx - rx, cy - ry, cx + rx, cy + ry), fill, None, start=a0, end=a1)

    def text(self, x, y, s, size=40, fill=(255, 255, 255), anchor="mm", fnt=None, weight=None,
             stroke=0, stroke_fill=None):
        if fnt is None:
            if is_deva(s):
                fnt = deva_font(int(size * SS))
            elif weight:
                fnt = font("Montserrat-VF.ttf", int(size * SS), weight)
            else:
                fnt = font(size=int(size * SS))
        self.d.text(self.P(x, y), s, font=fnt, fill=fill, anchor=anchor,
                    stroke_width=int(stroke * SS), stroke_fill=stroke_fill)

    def paste_layer(self, layer):
        self.img.alpha_composite(layer.img)

    def _blurred(self, draw_fn, radius):
        tmp = Canvas()
        draw_fn(tmp)
        bb = tmp.img.getbbox()
        if not bb:
            return None, None, None
        pad = int(self.S(radius) * 3) + 2
        x0, y0 = max(0, bb[0] - pad), max(0, bb[1] - pad)
        x1, y1 = min(tmp.img.width, bb[2] + pad), min(tmp.img.height, bb[3] + pad)
        sharp = tmp.img.crop((x0, y0, x1, y1))
        r = self.S(radius)
        if r > 16:   # big blurs: do them at 1/4 resolution (same look, much faster)
            k = 4
            small = sharp.resize((max(1, sharp.width // k), max(1, sharp.height // k)), Image.BILINEAR)
            blurred = small.filter(ImageFilter.GaussianBlur(r / k)).resize(sharp.size, Image.BILINEAR)
        else:
            blurred = sharp.filter(ImageFilter.GaussianBlur(r))
        return sharp, blurred, (x0, y0)

    def glow(self, draw_fn, radius=18, strength=1.0):
        """Draw something, add a blurred copy under it as glow (blur only on its bounding box)."""
        sharp, g, off = self._blurred(draw_fn, radius)
        if sharp is None:
            return
        if strength != 1.0:
            g.putalpha(g.getchannel("A").point(lambda v: min(255, int(v * strength))))
        self.img.alpha_composite(g, dest=off)
        self.img.alpha_composite(sharp, dest=off)

    def soft(self, draw_fn, blur=30, alpha=1.0):
        """Draw something blurred only (light pools, beams, fog)."""
        sharp, g, off = self._blurred(draw_fn, blur)
        if sharp is None:
            return
        if alpha != 1.0:
            g.putalpha(g.getchannel("A").point(lambda v: int(v * alpha)))
        self.img.alpha_composite(g, dest=off)

    def final(self):
        """Downsample to canvas size (RGBA)."""
        return self.img.resize((CW, CH), Image.LANCZOS)


# ---------------------------------------------------------------- textures
_tex_cache = {}

def fractal_noise(w, h, octaves=5, seed=0, base=6):
    rng = np.random.default_rng(seed)
    out = np.zeros((h, w), np.float32)
    amp, tot = 1.0, 0.0
    for o in range(octaves):
        n = base * (2 ** o)
        small = rng.random((max(2, int(n * h / w)) + 1, n + 1)).astype(np.float32)
        im = Image.fromarray((small * 255).astype(np.uint8)).resize((w, h), Image.BICUBIC)
        out += np.asarray(im, np.float32) / 255 * amp
        tot += amp
        amp *= 0.5
    return out / tot

def grunge_layer(tint=(70, 50, 35), strength=0.55, seed=3):
    """Smoky grunge texture (RGBA) the size of the canvas, used with alpha over scenes."""
    key = ("grunge", tint, strength, seed)
    if key in _tex_cache:
        return _tex_cache[key]
    w, h = CW // 2, CH // 2
    n = fractal_noise(w, h, 6, seed, base=5)
    n2 = fractal_noise(w, h, 3, seed + 7, base=3)
    v = np.clip((n * 0.7 + n2 * 0.3 - 0.35) * 1.8, 0, 1)
    rgb = np.zeros((h, w, 4), np.uint8)
    rgb[..., 0], rgb[..., 1], rgb[..., 2] = tint
    rgb[..., 3] = (v * 255 * strength).astype(np.uint8)
    im = Image.fromarray(rgb, "RGBA").resize((CW, CH), Image.BICUBIC)
    _tex_cache[key] = im
    return im

def darken_texture(strength=0.45, seed=11):
    """Dark blotches (multiply-like) to age a scene."""
    key = ("dark", strength, seed)
    if key in _tex_cache:
        return _tex_cache[key]
    w, h = CW // 3, CH // 3
    n = fractal_noise(w, h, 5, seed, base=4)
    v = np.clip((n - 0.45) * 2.2, 0, 1)
    a = np.zeros((h, w, 4), np.uint8)
    a[..., 3] = (v * 255 * strength).astype(np.uint8)
    im = Image.fromarray(a, "RGBA").resize((CW, CH), Image.BICUBIC)
    _tex_cache[key] = im
    return im

def vignette_overlay(w=FW, h=FH, strength=0.78):
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    dx = (xx - w / 2) / (w / 2); dy = (yy - h / 2) / (h / 2)
    r = np.sqrt(dx * dx * 0.85 + dy * dy * 1.1)
    v = np.clip((r - 0.55) / 0.75, 0, 1) ** 1.6
    a = np.zeros((h, w, 4), np.uint8)
    a[..., 3] = (v * 255 * strength).astype(np.uint8)
    return Image.fromarray(a, "RGBA")

def grain_overlays(n=6, w=FW, h=FH, amount=16, seed=5):
    """Pre-baked film grain frames (RGBA, low alpha) that we cycle through."""
    rng = np.random.default_rng(seed)
    out = []
    for i in range(n):
        g = rng.integers(0, 255, (h // 2, w // 2), dtype=np.uint8)
        im = Image.fromarray(g, "L").resize((w, h), Image.NEAREST)
        a = Image.new("L", (w, h), amount)
        out.append(Image.merge("RGBA", (im, im, im, a)))
    return out
