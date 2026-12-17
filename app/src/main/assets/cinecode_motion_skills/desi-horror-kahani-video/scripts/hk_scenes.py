"""Backgrounds and props for the desi-horror look.

draw_bg(cv, name, **opts)   names: see BGS
draw_prop(cv, name, x, y, size, **opts)   names: see PROPS
All coordinates are frame coordinates (1920x1080); backgrounds fill the whole canvas margin too.
"""
import math, random
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from hk_draw import Canvas, C, shade, mix, rgba, OX, OY, FW, FH, CW, CH, SS, font, deva_font, is_deva
from hk_chars import draw_char, arch_pts, bez

L, T, R, B = -OX, -OY, FW + OX, FH + OY

def vgrad(cv, top, bottom, y0=T, y1=B, x0=L, x1=R, steps=60):
    for i in range(steps):
        t = i / (steps - 1)
        ya = y0 + (y1 - y0) * i / steps; yb = y0 + (y1 - y0) * (i + 1) / steps + 1
        cv.rect(x0, ya, x1, yb, mix(top, bottom, t))

def light_pool(cv, x, y, r, col, alpha=0.5):
    cv.soft(lambda c: c.ellipse(x, y, r, r * 0.8, rgba(col, int(255 * alpha))), blur=r * 0.45)

# ------------------------------------------------------------------ pieces
def planks(cv, x0, y0, x1, y1, col, n=6, vertical=True):
    cv.rect(x0, y0, x1, y1, col)
    rnd = random.Random(int(x0 * 7 + y0))
    for i in range(1, n):
        if vertical:
            x = x0 + (x1 - x0) * i / n
            cv.line([(x, y0), (x, y1)], shade(col, 0.72), width=3)
        else:
            y = y0 + (y1 - y0) * i / n
            cv.line([(x0, y), (x1, y)], shade(col, 0.72), width=3)
    for i in range(int((x1 - x0) * (y1 - y0) / 9000)):
        x = rnd.uniform(x0, x1); y = rnd.uniform(y0, y1)
        cv.line([(x, y), (x + (0 if vertical else rnd.uniform(20, 60)), y + (rnd.uniform(20, 60) if vertical else 0))], shade(col, 0.85), width=2)

def almirah(cv, x, y, w, h):
    planks(cv, x, y, x + w, y + h, C["wood_dark"], 4)
    for side in (0, 1):
        px = x + w * 0.06 + side * w * 0.47
        for j in range(3):
            py = y + h * (0.06 + j * 0.31)
            cv.rect(px, py, px + w * 0.41, py + h * 0.27, None, outline=shade(C["wood_dark"], 0.7), width=4)
    for side in (-1, 1):
        cv.circle(x + w / 2 + side * w * 0.05, y + h * 0.5, w * 0.03, None, outline=(120, 100, 70), width=4)
    for k in range(9):   # studs on top rail
        cv.circle(x + w * (0.08 + k * 0.105), y + h * 0.02, 5, (120, 96, 60))

def barred_window(cv, x, y, w, h, moon=True, tree=False, sky=None, bars=7, frame=C["wood"]):
    sky = sky or (C["night2"], C["night"])
    vgrad(cv, sky[0], sky[1], y, y + h, x, x + w, 20)
    if moon:
        cv.glow(lambda c: c.circle(x + w * 0.28, y + h * 0.22, w * 0.11, rgba(C["moon"])), radius=w * 0.1, strength=0.9)
    if tree:
        tc = (34, 38, 58)
        cv.rect(x + w * 0.6, y + h * 0.55, x + w * 0.66, y + h, tc)
        for (dx, dy, r) in [(0.45, 0.35, 0.18), (0.62, 0.25, 0.2), (0.78, 0.38, 0.17), (0.55, 0.5, 0.16), (0.72, 0.52, 0.15)]:
            cv.circle(x + w * dx, y + h * dy, w * r, tc)
    for i in range(bars):
        bx = x + w * (i + 0.5) / bars
        cv.rect(bx - w * 0.012, y, bx + w * 0.012, y + h, shade(frame, 0.9))
    cv.rect(x - w * 0.04, y - h * 0.03, x + w * 1.04, y, frame)
    cv.rect(x - w * 0.06, y + h, x + w * 1.06, y + h * 1.05, shade(frame, 1.1))
    cv.rect(x - w * 0.04, y, x, y + h, frame); cv.rect(x + w, y, x + w * 1.04, y + h, frame)

def beam(cv, x0, y0, x1, y1, spread, alpha=0.16):
    cv.soft(lambda c: c.poly([(x0, y0), (x0 + spread * 0.25, y0), (x1 + spread, y1), (x1 - spread * 0.2, y1)],
                             rgba(C["beam"], int(255 * alpha))), blur=25)

def niche_diya(cv, x, y, s=1.0):
    cv.poly(arch_pts(x, y - 110 * s, y + 40 * s, 60 * s, 0.2), (26, 18, 12))
    draw_prop(cv, "diya", x, y + 25 * s, 60 * s)

def matka(cv, x, y, s):
    cv.ellipse(x, y, 70 * s, 62 * s, (120, 62, 38))
    cv.rect(x - 32 * s, y - 80 * s, x + 32 * s, y - 50 * s, (110, 56, 34))
    for i in range(3):
        cv.line([(x - 60 * s, y - 20 * s + i * 22 * s), (x + 60 * s, y - 20 * s + i * 22 * s)], (96, 48, 30), width=3)

def garland_frame(cv, x, y, w, h, kind="dadaji", mood="smile", dark=False):
    cv.rect(x - w / 2 - 14, y - h / 2 - 14, x + w / 2 + 14, y + h / 2 + 14, (110, 78, 40))
    cv.rect(x - w / 2, y - h / 2, x + w / 2, y + h / 2, (52, 44, 36) if dark else (196, 170, 130))
    portrait(cv, kind, mood, x, y, w, h, dark)
    for i in range(15):   # marigold garland draped
        t = i / 14
        gx = x - w / 2 - 6 + (w + 12) * t
        gy = y - h / 2 - 10 + math.sin(t * math.pi) * h * 0.22
        cv.circle(gx, gy, w * 0.055, (240, 140, 30) if i % 2 else (250, 190, 40))

def portrait(cv, kind, mood, x, y, w, h, dark=False):
    tmp = Canvas()
    draw_char(tmp, kind, x, y + h * 0.62, h * 1.25, mood)
    m = Image.new("L", tmp.img.size, 0)
    ImageDraw.Draw(m).rectangle(tmp.box(x - w / 2, y - h / 2, x + w / 2, y + h / 2), fill=255 if not dark else 150)
    cv.img.paste(tmp.img, (0, 0), Image.composite(tmp.img.getchannel("A"), Image.new("L", m.size, 0), m))

def peepal(cv, x, y, s, col=(14, 14, 18)):
    cv.poly([(x - 30 * s, y), (x - 18 * s, y - 260 * s), (x + 18 * s, y - 260 * s), (x + 34 * s, y)], col)
    for (dx, dy, r) in [(-150, -380, 150), (0, -450, 175), (150, -380, 150), (-80, -290, 120), (90, -300, 130), (-220, -300, 90), (230, -300, 95)]:
        cv.circle(x + dx * s, y + dy * s, r * s, col)
    for i in range(8):   # hanging roots / branches
        bx = x + (-200 + i * 57) * s
        cv.line([(bx, y - 300 * s), (bx + 8 * s, y - 140 * s)], col, width=4 * s)

def hut(cv, x, y, s, lit=True):
    cv.rect(x - 70 * s, y - 80 * s, x + 70 * s, y, (26, 22, 20))
    cv.poly([(x - 95 * s, y - 75 * s), (x, y - 150 * s), (x + 95 * s, y - 75 * s)], (20, 16, 14))
    if lit:
        cv.glow(lambda c: c.rect(x - 15 * s, y - 55 * s, x + 15 * s, y - 25 * s, (255, 190, 90, 255)), radius=18 * s, strength=1.2)

def fog(cv, y, h, col=(150, 150, 165), alpha=0.18, seed=1):
    rnd = random.Random(seed)
    def f(c):
        for i in range(14):
            c.ellipse(rnd.uniform(L, R), y + rnd.uniform(-h / 2, h / 2), rnd.uniform(200, 420), rnd.uniform(40, 90), rgba(col, int(255 * alpha)))
    cv.soft(f, blur=50)

def smoke(cv, col=(120, 110, 100), alpha=0.25, seed=4):
    rnd = random.Random(seed)
    def f(c):
        for i in range(26):
            c.ellipse(rnd.uniform(L, R), rnd.uniform(T, B), rnd.uniform(150, 420), rnd.uniform(100, 260), rgba(col, int(255 * alpha * rnd.uniform(0.5, 1))))
    cv.soft(f, blur=70)

# ------------------------------------------------------------------ backgrounds
def bg_room_night(cv, window="right", photo=True, almirah_on=True, diya=True, warm=False, **o):
    wall = (50, 40, 34) if not warm else (66, 46, 32)
    vgrad(cv, shade(wall, 0.8), shade(wall, 1.05), T, 860)
    cv.rect(L, 860, R, B, (30, 22, 17))
    cv.rect(L, 852, R, 866, (24, 17, 12))
    if almirah_on:
        almirah(cv, L + 20 if window == "right" else FW - 330, 120, 420, 760)
    if window:
        wx = 1460 if window == "right" else 160
        barred_window(cv, wx, 170, 300, 300)
        if not warm:
            if window == "right":
                beam(cv, wx + 40, 300, 980, 1100, 420, 0.13)
            else:
                beam(cv, wx + 220, 300, 940, 1100, 420, 0.13)
    if photo:
        garland_frame(cv, 1230 if window == "right" else 700, 230, 150, 175)
    if diya:
        niche_diya(cv, 1660 if window != "right" else 1600, 760)
        matka(cv, 1760 if window != "right" else 1740, 880, 0.9)
    if warm:
        light_pool(cv, 1600, 760, 520, (255, 160, 70), 0.28)
    else:
        light_pool(cv, 1600, 760, 300, (255, 160, 70), 0.18)
    smoke(cv, (140, 130, 120), 0.12)

def bg_room_warm(cv, **o):
    bg_room_night(cv, warm=True, **o)

def bg_kitchen(cv, **o):
    vgrad(cv, (44, 34, 28), (70, 50, 36), T, 820)
    cv.rect(L, 820, R, B, (34, 24, 18))
    barred_window(cv, 760, 150, 400, 330, tree=True)
    beam(cv, 800, 400, 700, 1100, 380, 0.11)
    cv.rect(160, 520, 620, 540, C["wood"])                 # shelf
    for i in range(5):
        cv.ellipse(210 + i * 95, 470, 40, 48, (150, 150, 152))
        cv.ellipse(210 + i * 95, 470, 30, 36, (120, 120, 124))
    cv.rect(1250, 700, 1750, 830, (80, 60, 50))           # chulha platform
    cv.chord(1500, 700, 120, 70, 180, 360, (40, 30, 26))
    p_fire(cv, 1500, 705, 150)
    light_pool(cv, 1500, 680, 420, (255, 150, 60), 0.25)
    draw_prop(cv, "belan", 1400, 760, 260)
    smoke(cv, (140, 130, 120), 0.12)

def bg_window_close(cv, plate=True, moon=True, tree=True, light=False, **o):
    vgrad(cv, (18, 18, 30), (34, 34, 52))
    sky = ((200, 205, 220), (160, 165, 185)) if light else None
    barred_window(cv, 560, 60, 800, 830, moon=moon, tree=tree, sky=sky, bars=8)
    if plate:
        draw_prop(cv, "plate", 960, 880, 300, side=True)

def bg_courtyard(cv, **o):
    vgrad(cv, (14, 16, 30), (34, 36, 54), T, 520)
    cv.rect(L, 360, R, 760, (60, 54, 50))     # back wall
    cv.rect(850, 430, 1070, 760, C["wood_dark"])
    planks(cv, 860, 440, 1060, 760, C["wood_dark"], 2)
    cv.circle(1045, 600, 9, (190, 160, 80))
    vgrad(cv, (70, 62, 54), (96, 86, 74), 760, B)
    draw_prop(cv, "tulsi", 1500, 800, 220)
    cv.glow(lambda c: c.circle(250, 150, 70, rgba(C["moon"])), radius=60)
    smoke(cv, (150, 150, 160), 0.12)

def bg_village_night(cv, **o):
    vgrad(cv, (10, 12, 22), (40, 44, 60), T, 760)
    cv.glow(lambda c: c.circle(1500, 170, 60, rgba(C["moon"])), radius=70)
    fog(cv, 560, 200, alpha=0.2)
    vgrad(cv, (18, 20, 26), (10, 10, 14), 760, B)
    peepal(cv, 520, 790, 1.3)
    hut(cv, 1300, 790, 1.0); hut(cv, 1560, 800, 0.8)
    fog(cv, 820, 120, alpha=0.25, seed=5)

def bg_forest_night(cv, **o):
    vgrad(cv, (8, 10, 16), (26, 30, 40))
    for i, x in enumerate(range(-100, 2100, 230)):
        s = 0.8 + (i % 3) * 0.2
        cv.rect(x - 18 * s, 200, x + 18 * s, 1000, (16, 16, 20))
        cv.circle(x, 200, 140 * s, (14, 14, 18))
    fog(cv, 800, 260, alpha=0.25)
    vgrad(cv, (14, 14, 18), (6, 6, 8), 960, B)

def bg_havan(cv, fire=True, fire_col=None, **o):
    vgrad(cv, (60, 30, 16), (110, 56, 26), T, 860)
    cv.rect(L, 860, R, B, (40, 22, 14))
    for i in range(16):   # bunting
        x = L + i * 140
        cv.poly([(x, 0), (x + 120, 0), (x + 60, 70)], (200, 70, 40) if i % 2 else (230, 140, 40))
    cv.line([(L, 0), (R, 0)], (90, 50, 30), width=6)
    cv.text(220, 560, "ॐ", 260, fill=(180, 40, 30))
    draw_prop(cv, "bell", 330, 220, 120)
    cv.line([(1680, 300), (1680, 900)], (120, 50, 30), width=10)              # trishul
    for dx in (-60, 0, 60):
        cv.line([(1680 + dx, 300 if dx == 0 else 330), (1680 + dx, 200)], (120, 50, 30), width=10)
    cv.arc(1680, 300, 60, 40, 0, 180, (120, 50, 30), width=10)
    if fire:
        draw_prop(cv, "havan_kund", 960, 870, 380, fire_col=fire_col)
    smoke(cv, (180, 120, 80), 0.18)

def bg_void(cv, tone="warm", **o):
    cols = {"warm": ((28, 20, 14), (60, 40, 26)), "red": ((30, 6, 8), (90, 14, 20)),
            "blue": ((10, 12, 26), (30, 36, 60)), "black": ((6, 6, 8), (16, 14, 14)), "purple": ((14, 8, 20), (44, 24, 56))}[tone]
    vgrad(cv, cols[0], cols[1])
    cv.soft(lambda c: c.ellipse(960, 540, 700, 450, rgba(shade(cols[1], 1.3), 120)), blur=180)
    smoke(cv, shade(cols[1], 1.6), 0.18)

def bg_ghat(cv, **o):
    vgrad(cv, (40, 46, 70), (90, 80, 90), T, 520)
    vgrad(cv, (50, 70, 110), (30, 44, 70), 520, 720)
    for i in range(6):
        cv.line([(200 + i * 300, 600 + (i % 2) * 40), (300 + i * 300, 600 + (i % 2) * 40)], (120, 140, 170), width=3)
    for i in range(5):
        y = 720 + i * 72
        cv.rect(L, y, R, y + 72, (110 - i * 8, 90 - i * 6, 74 - i * 5))
        cv.line([(L, y), (R, y)], (70, 56, 46), width=3)
    peepal(cv, 1500, 760, 1.5, (40, 28, 26))
    fog(cv, 560, 120, (180, 170, 180), 0.15)

def bg_door(cv, footprints=False, **o):
    vgrad(cv, (52, 46, 40), (72, 64, 56), T, 800)
    vgrad(cv, (64, 58, 52), (90, 82, 72), 800, B)
    cv.rect(780, 220, 1140, 800, (60, 38, 24))
    cv.rect(800, 240, 955, 800, C["wood"]); cv.rect(965, 240, 1120, 800, C["wood"])
    for x in (800, 965):
        for j in range(2):
            cv.rect(x + 20, 270 + j * 260, x + 135, 500 + j * 260, None, outline=shade(C["wood"], 0.7), width=4)
    cv.rect(935, 500, 950, 540, (190, 160, 80)); cv.rect(970, 500, 985, 540, (190, 160, 80))
    if footprints:
        draw_prop(cv, "footprints", 1000, 990, 1, toward=(960, 820))
    draw_prop(cv, "tulsi", 1350, 760, 160)
    smoke(cv, (150, 140, 130), 0.1)

def bg_bedroom(cv, **o):
    bg_room_night(cv, photo=True, almirah_on=False, **o)

BGS = {"room_night": bg_room_night, "room_warm": bg_room_warm, "kitchen": bg_kitchen, "window_close": bg_window_close,
       "courtyard": bg_courtyard, "village_night": bg_village_night, "forest_night": bg_forest_night, "havan": bg_havan,
       "void": bg_void, "ghat": bg_ghat, "door": bg_door, "bedroom": bg_bedroom}

def draw_bg(cv, name, **opts):
    fn = BGS.get(name)
    if fn is None:
        raise ValueError("unknown bg: %s (use one of %s)" % (name, ", ".join(BGS)))
    fn(cv, **opts)

# ------------------------------------------------------------------ props
def p_roti(cv, x, y, s, number=None, bite=False, num_col=None, **o):
    r = s / 2
    cv.circle(x, y, r, (226, 196, 140))
    cv.circle(x, y, r * 0.93, (236, 210, 156))
    rnd = random.Random(int(x + y))
    for i in range(int(18 + r / 8)):
        a = rnd.uniform(0, 6.28); d = rnd.uniform(0, r * 0.85)
        cv.ellipse(x + math.cos(a) * d, y + math.sin(a) * d, rnd.uniform(3, r * 0.07), rnd.uniform(2, r * 0.045), (176, 120, 70))
    if bite:
        for i in range(9):
            a = -0.9 + i * 0.22
            cv.circle(x + math.cos(a) * r, y + math.sin(a) * r, r * 0.09, (10, 10, 16))
    if number is not None:
        cv.text(x, y, str(number), s * 0.42, fill=num_col or (60, 30, 18))

def p_roti_grid(cv, x, y, s, count=6, highlight=None, **o):
    cols = 3; rows = math.ceil(count / cols)
    cv.circle(x, y, s * 0.62, (52, 30, 20))
    for i in range(count):
        cx = x + (i % cols - 1) * s * 0.3; cy = y + (i // cols - (rows - 1) / 2) * s * 0.3
        p_roti(cv, cx, cy, s * 0.24, number=i + 1, num_col=C["red"] if highlight == i + 1 else None)

def p_plate(cv, x, y, s, side=False, empty=True, **o):
    if side:
        cv.ellipse(x, y, s / 2, s * 0.08, (180, 182, 188))
        cv.ellipse(x, y - s * 0.02, s * 0.38, s * 0.05, (150, 152, 160))
    else:
        cv.circle(x, y, s / 2, (176, 178, 186)); cv.circle(x, y, s * 0.4, (150, 152, 160))

def p_mirror(cv, x, y, s, inside=None, mood="normal", glow=False, **o):
    """inside: character kind to show in the mirror (bust)."""
    w = s * 0.32; top = y - s / 2; bot = y + s / 2
    if glow:
        cv.soft(lambda c: c.poly(arch_pts(x, top - 30, bot + 30, w + 40, 0.3), (220, 30, 30, 200)), blur=40)
    cv.poly(arch_pts(x, top, bot, w, 0.3), C["gold_dark"])
    cv.poly(arch_pts(x, top + s * 0.03, bot - s * 0.03, w * 0.86, 0.3), (40, 70, 78))
    if inside:
        tmp = Canvas()
        draw_char(tmp, inside, x, bot - s * 0.03, s * 0.75, mood)
        m = Image.new("L", tmp.img.size, 0)
        ImageDraw.Draw(m).polygon(tmp.pts(arch_pts(x, top + s * 0.03, bot - s * 0.03, w * 0.86, 0.3)), fill=170)
        a = Image.fromarray(np.minimum(np.asarray(tmp.img.getchannel("A")), np.asarray(m)))
        cv.img.paste(tmp.img, (0, 0), a)
    cv.poly([(x - w * 0.5, top + s * 0.25), (x - w * 0.3, top + s * 0.2), (x + w * 0.2, bot - s * 0.2), (x, bot - s * 0.15)], (120, 160, 170, 60))
    for i in range(9):
        a = math.pi * (1 + i / 8)
        cv.circle(x + math.cos(a) * w * 1.0, top + w * 1.08 + math.sin(a) * w * 1.08, s * 0.012, (240, 200, 110))
    cv.rect(x - w * 0.6, bot - 4, x + w * 0.6, bot + s * 0.03, C["gold_dark"])

def p_letter(cv, x, y, s, lines=None, title=None, **o):
    w, h = s * 0.8, s
    cv.rect(x - w / 2 + 10, y - h / 2 + 12, x + w / 2 + 10, y + h / 2 + 12, (0, 0, 0, 120))
    cv.rect(x - w / 2, y - h / 2, x + w / 2, y + h / 2, C["paper"])
    for i in range(12):
        ly = y - h / 2 + h * 0.12 + i * h * 0.075
        cv.line([(x - w * 0.44, ly), (x + w * 0.44, ly)], (210, 200, 180), width=2)
    ty = y - h / 2 + h * 0.08
    if title:
        cv.text(x, ty, title, s * 0.045, fill=(140, 40, 40)); ty += h * 0.09
    for i, ln in enumerate(lines or []):
        size = s * 0.055
        while size > s * 0.025:   # shrink long lines to fit the page
            f = deva_font(int(size * SS)) if is_deva(ln) else font(size=int(size * SS))
            if cv.d.textlength(ln, font=f) / SS <= w * 0.84:
                break
            size *= 0.92
        cv.text(x - w * 0.42, ty + h * 0.04 + i * h * 0.11, ln, fnt=f, fill=(40, 40, 90), anchor="lm")

def p_jars(cv, x, y, s, labels=None, highlight=None, thread=True, **o):
    labels = labels or ["", "", "", "", "", "", ""]
    n = len(labels); gap = s * 0.16
    cv.rect(x - n * gap / 2 - 40, y + s * 0.1, x + n * gap / 2 + 40, y + s * 0.13, C["wood"])
    for i, lab in enumerate(labels):
        jx = x + (i - (n - 1) / 2) * gap
        col = (126, 96, 66) if highlight != i else (150, 120, 80)
        cv.rect(jx - s * 0.06, y - s * 0.12, jx + s * 0.06, y + s * 0.1, col, r=s * 0.01)
        cv.rect(jx - s * 0.065, y - s * 0.14, jx + s * 0.065, y - s * 0.11, shade(col, 0.7))
        if thread:
            cv.line([(jx - s * 0.06, y - s * 0.1), (jx + s * 0.06, y - s * 0.1)], C["red"], width=4)
        if lab:
            cv.rect(jx - s * 0.05, y - s * 0.05, jx + s * 0.05, y + s * 0.0, C["paper"])
            cv.text(jx, y - s * 0.025, lab, s * 0.022, fill=(40, 30, 30))
        if highlight == i:
            cv.soft(lambda c, jx=jx: c.ellipse(jx, y, s * 0.1, s * 0.16, (255, 200, 120, 90)), blur=30)

def p_photo(cv, x, y, s, kind="dadaji", mood="smile", dark=False, garland=True, **o):
    if garland:
        garland_frame(cv, x, y, s * 0.85, s, kind, mood, dark)
    else:
        cv.rect(x - s * 0.45, y - s * 0.55, x + s * 0.45, y + s * 0.55, (110, 78, 40))
        portrait(cv, kind, mood, x, y, s * 0.82, s * 0.98, dark)

def p_clock(cv, x, y, s, time="2:40", **o):
    hh, mm = [int(v) for v in time.split(":")]
    cv.circle(x, y, s / 2, (60, 44, 30)); cv.circle(x, y, s * 0.44, (234, 228, 214))
    for i in range(12):
        a = i / 12 * 6.283
        cv.line([(x + math.sin(a) * s * 0.36, y - math.cos(a) * s * 0.36), (x + math.sin(a) * s * 0.41, y - math.cos(a) * s * 0.41)], (40, 40, 40), width=3)
    ah = (hh % 12 + mm / 60) / 12 * 6.283; am = mm / 60 * 6.283
    cv.line([(x, y), (x + math.sin(ah) * s * 0.22, y - math.cos(ah) * s * 0.22)], (20, 20, 20), width=s * 0.035)
    cv.line([(x, y), (x + math.sin(am) * s * 0.34, y - math.cos(am) * s * 0.34)], (20, 20, 20), width=s * 0.022)
    cv.circle(x, y, s * 0.03, (20, 20, 20))

def p_diya(cv, x, y, s, **o):
    cv.chord(x, y - s * 0.1, s * 0.5, s * 0.35, 0, 180, (160, 80, 40))
    cv.glow(lambda c: c.poly([(x - s * 0.08, y - s * 0.1)] + bez((x - s * 0.08, y - s * 0.1), (x - s * 0.08, y - s * 0.45), (x, y - s * 0.6)) +
                             bez((x, y - s * 0.6), (x + s * 0.08, y - s * 0.45), (x + s * 0.08, y - s * 0.1)), rgba(C["fire_core"])), radius=s * 0.3, strength=1.4)

def p_lantern(cv, x, y, s, **o):
    cv.rect(x - s * 0.2, y - s * 0.3, x + s * 0.2, y + s * 0.3, (70, 50, 30), r=s * 0.05)
    cv.glow(lambda c: c.ellipse(x, y, s * 0.15, s * 0.22, (255, 200, 100, 255)), radius=s * 0.4, strength=1.3)
    cv.arc(x, y - s * 0.35, s * 0.16, s * 0.14, 180, 360, (70, 50, 30), width=s * 0.03)
    light_pool(cv, x, y, s * 1.8, (255, 170, 70), 0.25)

def p_bottle(cv, x, y, s, trapped=False, thread=True, **o):
    w = s * 0.22
    body = [(x - w, y + s * 0.4), (x - w, y - s * 0.05)] + bez((x - w, y - s * 0.05), (x - w, y - s * 0.2), (x - w * 0.35, y - s * 0.25)) + \
           [(x - w * 0.35, y - s * 0.42), (x + w * 0.35, y - s * 0.42), (x + w * 0.35, y - s * 0.25)] + \
           bez((x + w * 0.35, y - s * 0.25), (x + w, y - s * 0.2), (x + w, y - s * 0.05)) + [(x + w, y + s * 0.4)]
    cv.poly(body, (150, 170, 175, 150))
    cv.rect(x - w * 0.38, y - s * 0.5, x + w * 0.38, y - s * 0.4, (160, 120, 70))
    if thread:
        cv.line([(x - w * 0.4, y - s * 0.35), (x + w * 0.4, y - s * 0.33)], C["red"], width=s * 0.02)
    if trapped:
        cv.ellipse(x, y + s * 0.12, w * 0.6, s * 0.18, (30, 12, 16, 230))
        for side in (-1, 1):
            cv.glow(lambda c, sd=side: c.circle(x + sd * w * 0.2, y + s * 0.08, s * 0.02, (255, 40, 40, 255)), radius=s * 0.03, strength=1.6)
    cv.line([(x - w * 0.7, y - s * 0.05), (x - w * 0.7, y + s * 0.3)], (230, 240, 240, 120), width=s * 0.02)

def p_footprints(cv, x, y, s, toward=None, count=6, **o):
    tx, ty = toward or (x, y - 300)
    for i in range(count):
        t = i / max(1, count - 1)
        px = x + (tx - x) * t + (12 if i % 2 else -12) * (1 - t * 0.6)
        py = y + (ty - y) * t
        k = (1 - t * 0.55) * s
        cv.ellipse(px, py, 11 * k, 20 * k, (40, 34, 30, 210))
        for j in range(5):
            cv.circle(px - 8 * k + j * 4 * k, py - 24 * k, 2.6 * k, (40, 34, 30, 210))

def p_payal(cv, x, y, s, label=None, **o):
    for i in range(22):
        a = i / 22 * 6.283
        cv.circle(x + math.cos(a) * s * 0.4, y + math.sin(a) * s * 0.22, s * 0.045, (236, 236, 240))
    if label:
        cv.rect(x - s * 0.15, y + s * 0.22, x + s * 0.15, y + s * 0.38, C["paper"])
        cv.text(x, y + s * 0.3, label, s * 0.08, fill=(40, 30, 30))

def p_phone(cv, x, y, s, caller="Papa", **o):
    w, h = s * 0.5, s
    cv.rect(x - w / 2, y - h / 2, x + w / 2, y + h / 2, (20, 20, 24), r=s * 0.06)
    cv.soft(lambda c: c.rect(x - w / 2, y - h / 2, x + w / 2, y + h / 2, (120, 170, 255, 120), r=s * 0.06), blur=40)
    cv.rect(x - w * 0.44, y - h * 0.46, x + w * 0.44, y + h * 0.46, (34, 44, 70), r=s * 0.04)
    cv.circle(x, y - h * 0.2, s * 0.08, (90, 110, 150))
    cv.text(x, y - h * 0.04, caller, s * 0.075, fill=(250, 250, 250))
    cv.text(x, y + h * 0.04, "calling...", s * 0.04, fill=(180, 190, 210))
    cv.circle(x - w * 0.22, y + h * 0.32, s * 0.055, (220, 60, 60)); cv.circle(x + w * 0.22, y + h * 0.32, s * 0.055, (60, 190, 90))

def p_arm(cv, x, y, s, side="left", sleeve=(232, 228, 220), skin=(138, 90, 60), bangles=True, **o):
    d = 1 if side == "left" else -1
    x0 = x - d * s
    cv.rect(min(x0, x - d * s * 0.25), y - s * 0.05, max(x0, x - d * s * 0.25), y + s * 0.05, sleeve)
    cv.rect(min(x - d * s * 0.25, x), y - s * 0.04, max(x - d * s * 0.25, x), y + s * 0.04, skin)
    cv.ellipse(x + d * s * 0.03, y, s * 0.07, s * 0.05, skin)
    for i in range(3 if bangles else 0):
        bx = x - d * s * (0.27 - i * 0.025)
        cv.rect(bx - 5, y - s * 0.045, bx + 5, y + s * 0.045, [(40, 140, 70), (210, 170, 60), (200, 40, 50)][i])

def p_tag(cv, x, y, s, text="LABEL", col=None, tilt=-4, **o):
    """Small sticker label (e.g. 'PURANA AAINA')."""
    col = col or (226, 182, 80)
    tmp = Canvas()
    f = font("Montserrat-VF.ttf", int(s * SS), "Black")
    tw = tmp.d.textlength(text, font=f) / SS
    tmp.rect(x - tw / 2 - s * 0.5, y - s * 0.75, x + tw / 2 + s * 0.5, y + s * 0.75, col, r=s * 0.2)
    tmp.text(x, y, text, fnt=f, fill=(30, 20, 14))
    ctr = tmp.P(x, y)
    cv.img.alpha_composite(tmp.img.rotate(tilt, center=ctr, resample=Image.BICUBIC))

def p_impact(cv, x, y, s, text="LINE ONE|LINE TWO", **o):
    """Big two-line impact title: line 1 white, line 2 red (Montserrat Black)."""
    parts = text.split("|")
    for i, t in enumerate(parts):
        col = (245, 242, 236) if i == 0 and len(parts) > 1 else C["red"]
        yy = y + (i - (len(parts) - 1) / 2) * s * 1.05
        cv.glow(lambda c, t=t, yy=yy, col=col: c.text(x, yy, t, s, fill=rgba(col), weight="Black"), radius=s * 0.18, strength=0.5)

def p_question(cv, x, y, s, col=None, **o):
    cv.text(x, y, "?", s, fill=col or C["yellow"], weight="Black")

def p_bubble(cv, x, y, s, text="Haan...", **o):
    f = font("Poppins-Bold.ttf", int(s * 0.32 * SS))
    tw = cv.d.textlength(text, font=f) / SS
    cv.rect(x - tw / 2 - s * 0.15, y - s * 0.28, x + tw / 2 + s * 0.15, y + s * 0.28, (250, 250, 248), r=s * 0.2)
    cv.poly([(x - s * 0.1, y + s * 0.25), (x - s * 0.25, y + s * 0.48), (x + s * 0.05, y + s * 0.25)], (250, 250, 248))
    cv.text(x, y, text, fnt=f, fill=(20, 20, 20))

def p_cards(cv, x, y, s, items=None, **o):
    """Year cards hanging on a string: items=[["PHOTO","1994"],["MAIN","2004"]]."""
    items = items or [["", "1994"]]
    n = len(items); gap = s * 1.05
    cv.line([(x - n * gap / 2 - 40, y - s * 0.62), (x + n * gap / 2 + 40, y - s * 0.62)], (60, 50, 40), width=3)
    for i, (top, big) in enumerate(items):
        cx = x + (i - (n - 1) / 2) * gap
        cv.rect(cx - s * 0.42, y - s * 0.55, cx + s * 0.42, y + s * 0.5, C["paper"], r=6)
        cv.rect(cx - s * 0.42, y - s * 0.55, cx + s * 0.42, y - s * 0.36, (190, 50, 50) if i == 0 else C["paper"])
        if top:
            cv.text(cx, y - s * 0.455, top, s * 0.1, fill=(250, 240, 230) if i == 0 else (60, 50, 40))
        cv.text(cx, y + s * 0.07, big, s * 0.25, fill=(120, 30, 30), weight="Black")

def p_thread(cv, x, y, s, col=None, knot=True, **o):
    col = col or C["red"]
    cv.rect(L, y - s * 0.02, R, y + s * 0.02, col)
    for i in range(int((R - L) / 18)):
        xx = L + i * 18
        cv.line([(xx, y - s * 0.02), (xx + 10, y + s * 0.02)], shade(col, 0.7), width=2)
    if knot:
        cv.circle(x, y, s * 0.05, shade(col, 0.8))

def p_fire(cv, x, y, s, col=None, **o):
    col = col or C["fire"]
    def f(c):
        c.poly([(x - s * 0.3, y)] + bez((x - s * 0.3, y), (x - s * 0.3, y - s * 0.6), (x, y - s)) + bez((x, y - s), (x + s * 0.3, y - s * 0.6), (x + s * 0.3, y)), rgba(col))
        c.poly([(x - s * 0.14, y)] + bez((x - s * 0.14, y), (x - s * 0.12, y - s * 0.35), (x, y - s * 0.6)) + bez((x, y - s * 0.6), (x + s * 0.12, y - s * 0.35), (x + s * 0.14, y)), rgba(mix(col, (255, 255, 220), 0.6)))
    cv.glow(f, radius=s * 0.25, strength=1.2)

def p_havan_kund(cv, x, y, s, fire_col=None, **o):
    p_fire(cv, x, y - s * 0.12, s * 0.55, col=fire_col)
    cv.poly([(x - s * 0.5, y - s * 0.15), (x + s * 0.5, y - s * 0.15), (x + s * 0.4, y + s * 0.12), (x - s * 0.4, y + s * 0.12)], (90, 60, 46))
    cv.rect(x - s * 0.52, y - s * 0.2, x + s * 0.52, y - s * 0.12, (120, 84, 60))
    light_pool(cv, x, y - s * 0.3, s * 1.4, (255, 150, 60), 0.3)

def p_bell(cv, x, y, s, **o):
    cv.line([(x, y - s * 0.9), (x, y - s * 0.4)], (120, 90, 40), width=4)
    cv.poly([(x - s * 0.18, y - s * 0.4)] + bez((x - s * 0.18, y - s * 0.4), (x - s * 0.25, y + s * 0.3), (x - s * 0.45, y + s * 0.35)) +
            [(x + s * 0.45, y + s * 0.35)] + bez((x + s * 0.45, y + s * 0.35), (x + s * 0.25, y + s * 0.3), (x + s * 0.18, y - s * 0.4)), C["gold"])

def p_tulsi(cv, x, y, s, **o):
    cv.rect(x - s * 0.3, y - s * 0.35, x + s * 0.3, y + s * 0.2, (170, 80, 60))
    cv.rect(x - s * 0.35, y - s * 0.42, x + s * 0.35, y - s * 0.32, (190, 96, 70))
    for i in range(7):
        a = -2.6 + i * 0.35
        cv.line([(x, y - s * 0.4), (x + math.cos(a) * s * 0.5, y - s * 0.4 + math.sin(a) * s * 0.7)], (60, 120, 60), width=s * 0.04)

def p_belan(cv, x, y, s, **o):
    cv.rect(x - s * 0.35, y - s * 0.05, x + s * 0.35, y + s * 0.05, (190, 150, 100), r=s * 0.05)
    cv.rect(x - s * 0.5, y - s * 0.025, x - s * 0.35, y + s * 0.025, (150, 110, 70), r=s * 0.02)
    cv.rect(x + s * 0.35, y - s * 0.025, x + s * 0.5, y + s * 0.025, (150, 110, 70), r=s * 0.02)

def p_moon(cv, x, y, s, col=None, **o):
    cv.glow(lambda c: c.circle(x, y, s / 2, rgba(col or C["moon"])), radius=s * 0.3)

def p_lightning(cv, x, y, s, **o):
    pts = [(x, y - s / 2), (x - s * 0.08, y - s * 0.1), (x + s * 0.05, y - s * 0.08), (x - s * 0.06, y + s / 2)]
    cv.glow(lambda c: c.line(pts, (255, 255, 255, 255), width=s * 0.012), radius=s * 0.03, strength=1.5)

def p_magnifier(cv, x, y, s, **o):
    cv.circle(x, y, s * 0.4, (200, 220, 230, 60), outline=C["gold"], width=s * 0.06)
    cv.line([(x + s * 0.3, y + s * 0.3), (x + s * 0.7, y + s * 0.7)], (110, 70, 40), width=s * 0.1)

def p_bed(cv, x, y, s, heads=None, blanket=(120, 34, 54), **o):
    """Top-down bed: heads=[["boy","scared"],["dadi","closed"]] peeking above the blanket."""
    w = s; heads = heads or []
    cv.rect(x - w / 2, y - s * 0.3, x + w / 2, y + s * 0.45, (70, 50, 40), r=12)
    n = max(1, len(heads))
    for i, (k, m) in enumerate(heads):
        hx = x + (i - (n - 1) / 2) * w / n
        cv.rect(hx - w / n * 0.38, y - s * 0.28, hx + w / n * 0.38, y - s * 0.05, (220, 222, 230), r=14)
        draw_char(cv, k, hx, y + s * 0.12, s * 0.45, m)
    cv.rect(x - w / 2 - 10, y - s * 0.02, x + w / 2 + 10, y + s * 0.5, blanket, r=14)
    cv.line([(x - w / 2, y + s * 0.06), (x + w / 2, y + s * 0.06)], shade(blanket, 0.75), width=6)

def p_card_text(cv, x, y, s, text="PART 1 · STORY · KHATAM", sub=None, **o):
    f = font("Poppins-Medium.ttf", int(s * SS))
    spaced = " ".join(list(text)).replace("   ", "  ")
    cv.text(x, y, spaced, fnt=f, fill=(170, 160, 160))
    if sub:
        cv.text(x, y + s * 2.2, sub, s * 1.2, fill=(120, 110, 110))

def p_season_card(cv, x, y, s, title="SEASON 2", sub="COMING SOON", cta="Season 2 ke liye channel ko SUBSCRIBE karo", small="aur BELL icon dabao — taaki koi episode miss na ho", **o):
    parts = title.rsplit(" ", 1)
    f = font("Montserrat-VF.ttf", int(s * SS), "Black")
    w1 = cv.d.textlength(parts[0] + " ", font=f) / SS; w2 = cv.d.textlength(parts[-1], font=f) / SS
    sx = x - (w1 + w2) / 2
    cv.text(sx, y, parts[0] + " ", fnt=f, fill=(245, 242, 236), anchor="lm")
    cv.text(sx + w1, y, parts[-1], fnt=f, fill=C["red"], anchor="lm")
    f2 = font("Poppins-Medium.ttf", int(s * 0.32 * SS))
    cv.text(x, y + s * 0.62, " ".join(sub), fnt=f2, fill=(230, 226, 220))
    f3 = font("Poppins-Bold.ttf", int(s * 0.27 * SS))
    tw = cv.d.textlength(cta, font=f3) / SS
    cv.rect(x - tw / 2 - s * 0.55, y + s * 1.05, x + tw / 2 + s * 0.3, y + s * 1.55, (200, 30, 40), r=s * 0.08)
    bx = x - tw / 2 - s * 0.32
    cv.rect(bx - s * 0.15, y + s * 1.2, bx + s * 0.15, y + s * 1.4, (250, 250, 250), r=s * 0.05)
    cv.poly([(bx - s * 0.05, y + s * 1.24), (bx - s * 0.05, y + s * 1.36), (bx + s * 0.07, y + s * 1.3)], (200, 30, 40))
    cv.text(x + s * 0.05, y + s * 1.3, cta, fnt=f3, fill=(250, 250, 250))
    cv.text(x, y + s * 1.85, small, s * 0.2, fill=(150, 140, 140))

PROPS = {"roti": p_roti, "roti_grid": p_roti_grid, "plate": p_plate, "mirror": p_mirror, "letter": p_letter,
         "jars": p_jars, "photo": p_photo, "clock": p_clock, "diya": p_diya, "lantern": p_lantern, "bottle": p_bottle,
         "footprints": p_footprints, "payal": p_payal, "phone": p_phone, "arm": p_arm, "tag": p_tag, "impact": p_impact,
         "question": p_question, "bubble": p_bubble, "cards": p_cards, "thread": p_thread, "fire": p_fire,
         "havan_kund": p_havan_kund, "bell": p_bell, "tulsi": p_tulsi, "belan": p_belan, "moon": p_moon,
         "lightning": p_lightning, "magnifier": p_magnifier, "bed": p_bed, "card_text": p_card_text,
         "season_card": p_season_card, "peepal": lambda cv, x, y, s, **o: peepal(cv, x, y, s / 500, o.get("col", (14, 14, 18))),
         "hut": lambda cv, x, y, s, **o: hut(cv, x, y, s / 150, o.get("lit", True))}

def draw_prop(cv, name, x, y, size, **opts):
    fn = PROPS.get(name)
    if fn is None:
        raise ValueError("unknown prop: %s (use one of %s)" % (name, ", ".join(PROPS)))
    fn(cv, x, y, size, **opts)
