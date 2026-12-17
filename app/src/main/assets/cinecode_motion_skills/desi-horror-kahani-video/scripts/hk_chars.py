"""Character library: flat 2D desi characters (bust framing) + monsters.

draw_char(cv, kind, cx, base_y, h, mood="normal", flip=False)
  kind : boy, girl, papa, mummy, dadi, dadaji, baba, bua, ghost_child, brahmarakshas,
         chudail, shadow, silhouette
  mood : normal, scared, sad, angry, smile, closed, whisper, evil, possessed
  cx, base_y : bottom-centre of the figure in frame coords (base_y is usually >= 1080 for busts)
  h : figure height (top of head to base_y)
"""
import math
from hk_draw import C, shade, mix, rgba

SKIN = {
    "boy": (160, 106, 72), "girl": (166, 112, 78), "papa": (140, 92, 60), "mummy": (154, 102, 68),
    "dadi": (138, 90, 60), "dadaji": (146, 98, 66), "baba": (150, 102, 70), "bua": (148, 98, 66),
    "ghost_child": C["ghost"], "brahmarakshas": C["rakshas"], "chudail": (196, 196, 190),
}

def bez(p0, p1, p2, n=24):
    return [((1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * p1[0] + t * t * p2[0],
             (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * p1[1] + t * t * p2[1])
            for t in (i / n for i in range(n + 1))]

def arch_pts(cx, top, bottom, w, peak=0.0):
    """Pointed/round arch outline (used for pallu & mirrors). peak 0=round, 1=pointed."""
    yc = top + w * (1.0 + 0.25 * peak)
    left = [(cx - w, bottom), (cx - w, yc)]
    l = bez((cx - w, yc), (cx - w, top + (yc - top) * (0.15 * peak)), (cx, top))
    r = bez((cx, top), (cx + w, top + (yc - top) * (0.15 * peak)), (cx + w, yc))
    return left + l + r + [(cx + w, bottom)]

# ------------------------------------------------------------------ face parts
def eyes(cv, cx, cy, rx, ry, mood, skin, kind):
    ex = rx * 0.40; ey = cy - ry * 0.06
    ew, eh = rx * 0.25, ry * 0.15
    old = kind in ("dadi", "dadaji", "baba")
    for side in (-1, 1):
        x = cx + side * ex
        if mood in ("evil", "possessed"):
            cv.ellipse(x, ey, ew * 1.05, eh * 1.15, (8, 6, 8))
            col = (255, 40, 40) if kind != "brahmarakshas" else (255, 140, 30)
            if mood == "possessed":
                col = (235, 235, 245)
            cv.glow(lambda c, x=x: c.circle(x, ey, ew * 0.32, rgba(col)), radius=ew * 0.6, strength=1.6)
            continue
        if mood == "closed":
            cv.arc(x, ey, ew, eh * 0.7, 10, 170, shade(skin, 0.45), width=max(2, rx * 0.035))
            continue
        k = 1.18 if mood == "scared" else 1.0
        cv.ellipse(x, ey, ew * k, eh * k, C["eye_white"])
        ir = eh * (0.62 if mood != "scared" else 0.42)
        lookx = x + side * -ew * 0.06
        cv.circle(lookx, ey, ir, C["iris"])
        cv.circle(lookx, ey, ir * 0.55, (10, 8, 8))
        cv.circle(lookx - ir * 0.3, ey - ir * 0.35, ir * 0.22, (255, 255, 255))
        if old:   # heavy lids + bags
            cv.arc(x, ey + eh * 0.5, ew * 1.05, eh * 0.9, 20, 160, shade(skin, 0.6), width=max(1.5, rx * 0.025))
            cv.chord(x, ey - eh * 0.2, ew * 1.08, eh * 1.0, 180, 360, shade(skin, 0.85))
    # brows
    bw = ew * 1.1; by = ey - eh * (2.0 if mood == "scared" else 1.6)
    bc = shade(skin, 0.35) if kind not in ("dadi", "dadaji", "baba") else C["grey_hair"]
    if kind in ("ghost_child", "chudail"):
        return
    for side in (-1, 1):
        x = cx + side * ex
        inner, outer = x - side * bw * 0.9, x + side * bw
        if mood in ("angry", "evil") or kind == "brahmarakshas":
            pts = [(inner, by + eh * 0.45), (outer, by - eh * 0.45)]
        elif mood in ("sad", "scared"):
            pts = [(inner, by - eh * 0.45), (outer, by + eh * 0.25)]
        else:
            pts = [(inner, by + eh * 0.05), (x, by - eh * 0.25), (outer, by + eh * 0.1)]
        cv.line(pts, bc, width=max(2.5, rx * 0.05))

def nose(cv, cx, cy, rx, ry, skin):
    cv.line([(cx - rx * 0.02, cy + ry * 0.05), (cx - rx * 0.08, cy + ry * 0.28), (cx + rx * 0.06, cy + ry * 0.30)],
            shade(skin, 0.62), width=max(2, rx * 0.035))

def mouth(cv, cx, cy, rx, ry, mood, skin):
    my = cy + ry * 0.55
    dark = (40, 14, 16)
    if mood in ("evil",):
        w = rx * 0.62
        cv.chord(cx, my - ry * 0.12, w, ry * 0.26, 0, 180, dark)
        n = 9
        for i in range(n):
            x0 = cx - w * 0.9 + i * (1.8 * w / n)
            cv.poly([(x0, my - ry * 0.02), (x0 + 0.9 * w / n, my - ry * 0.02), (x0 + 0.45 * w / n, my + ry * 0.09)], C["eye_white"])
            cv.poly([(x0 + 0.2 * w / n, my + ry * 0.13), (x0 + 0.7 * w / n, my + ry * 0.13), (x0 + 0.45 * w / n, my + ry * 0.05)], C["eye_white"])
        cv.arc(cx, my - ry * 0.12, w * 1.02, ry * 0.27, 5, 175, shade(skin, 0.4), width=max(2, rx * 0.03))
    elif mood == "scared":
        cv.ellipse(cx, my, rx * 0.09, ry * 0.075, dark)
    elif mood == "smile":
        cv.arc(cx, my - ry * 0.1, rx * 0.22, ry * 0.12, 20, 160, shade(skin, 0.4), width=max(2, rx * 0.04))
    elif mood == "sad":
        cv.arc(cx, my + ry * 0.06, rx * 0.16, ry * 0.07, 200, 340, shade(skin, 0.4), width=max(2, rx * 0.035))
    elif mood == "whisper":
        cv.ellipse(cx, my, rx * 0.07, ry * 0.035, dark)
    else:
        cv.line([(cx - rx * 0.13, my), (cx, my + ry * 0.02), (cx + rx * 0.13, my)], shade(skin, 0.42), width=max(2, rx * 0.04))

def wrinkles(cv, cx, cy, rx, ry, skin):
    wc = shade(skin, 0.72)
    for i in range(4):
        y = cy - ry * (0.42 + i * 0.075)
        cv.arc(cx, y + ry * 0.3, rx * (0.42 - i * 0.03), ry * 0.3, 235, 305, wc, width=max(1.5, rx * 0.022))
    for side in (-1, 1):
        cv.arc(cx + side * rx * 0.35, cy + ry * 0.38, rx * 0.12, ry * 0.25, 90 + side * 70 - 30, 90 + side * 70 + 30, wc, width=max(1.5, rx * 0.022))
        cv.line([(cx + side * rx * 0.72, cy - ry * 0.1), (cx + side * rx * 0.62, cy - ry * 0.05)], wc, width=max(1.5, rx * 0.02))
        cv.line([(cx + side * rx * 0.7, cy + ry * 0.0), (cx + side * rx * 0.6, cy + ry * 0.02)], wc, width=max(1.5, rx * 0.02))

def skin_for(kind, mood):
    s = SKIN.get(kind, (150, 100, 70))
    if mood == "evil" and kind not in ("ghost_child", "brahmarakshas", "chudail"):
        s = mix(s, (110, 110, 112), 0.45)
    if mood == "possessed":
        s = mix(s, (170, 175, 180), 0.5)
    return s

# ------------------------------------------------------------------ bodies
def torso(cv, cx, top, base, w, col, neck_col, neckline="round"):
    pts = [(cx - w * 0.5, top + w * 0.12)] + bez((cx - w * 0.5, top + w * 0.12), (cx - w * 0.5, top), (cx - w * 0.2, top)) + \
          bez((cx + w * 0.2, top), (cx + w * 0.5, top), (cx + w * 0.5, top + w * 0.12)) + [(cx + w * 0.55, base + 50), (cx - w * 0.55, base + 50)]
    cv.poly(pts, col)
    if neckline == "round":
        cv.chord(cx, top - 2, w * 0.17, w * 0.12, 0, 180, neck_col)
    elif neckline == "v":
        cv.poly([(cx - w * 0.14, top), (cx + w * 0.14, top), (cx, top + w * 0.2)], neck_col)
        cv.line([(cx, top + w * 0.2), (cx, top + w * 0.45)], shade(col, 0.7), width=w * 0.012)

def ears(cv, cx, cy, rx, ry, skin, ring=False):
    for side in (-1, 1):
        cv.ellipse(cx + side * rx * 0.98, cy + ry * 0.02, rx * 0.13, ry * 0.15, shade(skin, 0.9))
        if ring:
            cv.circle(cx + side * rx * 0.99, cy + ry * 0.2, rx * 0.05, None, outline=C["gold"], width=max(2, rx * 0.025))

def draw_char(cv, kind, cx, base_y, h, mood="normal", flip=False, **kw):
    fn = KINDS.get(kind)
    if fn is None:
        raise ValueError("unknown character kind: %s" % kind)
    fn(cv, cx, base_y, h, mood, **kw)

def _head(cx, base_y, h, wf=0.165, hf=0.205, hy=0.62):
    return cx, base_y - h * hy, h * wf, h * hf

def boy(cv, cx, base, h, mood, shirt=None, girl=False, mole=True, **kw):
    hx, hy, rx, ry = _head(cx, base, h)
    skin = skin_for("girl" if girl else "boy", mood)
    shirt = shirt or ((214, 150, 130) if girl else C["blue_shirt"])
    if kw.get("stripes"):
        shirt = (200, 50, 60)
    # neck + torso
    cv.rect(hx - rx * 0.28, hy + ry * 0.7, hx + rx * 0.28, hy + ry * 1.35, shade(skin, 0.85))
    torso(cv, hx, hy + ry * 1.2, base, rx * 2.9, shirt, shade(skin, 0.85))
    if kw.get("stripes"):
        for i in range(6):
            y = hy + ry * 1.45 + i * ry * 0.22
            cv.rect(hx - rx * 1.5, y, hx + rx * 1.5, y + ry * 0.09, (238, 232, 226))
    hair = C["hair"]
    if girl:
        for side in (-1, 1):   # plaits
            px = hx + side * rx * 0.82
            for i in range(6):
                cv.ellipse(px, hy + ry * (0.3 + i * 0.22), rx * 0.13, ry * 0.13, hair)
            cv.circle(px, hy + ry * 1.6, rx * 0.08, (200, 40, 60))
    cv.ellipse(hx, hy - ry * 0.18, rx * 1.04, ry * 0.95, hair)
    ears(cv, hx, hy, rx, ry, skin, ring=girl)
    cv.ellipse(hx, hy, rx, ry, skin)
    # fringe
    if girl:
        cv.chord(hx, hy - ry * 0.55, rx * 1.0, ry * 0.5, 180, 360, hair)
        cv.line([(hx, hy - ry * 1.05), (hx, hy - ry * 0.62)], shade(skin, 0.9), width=rx * 0.03)
    else:
        cv.chord(hx, hy - ry * 0.28, rx * 1.03, ry * 0.86, 180, 360, hair)
        n = 7
        for i in range(n):
            x0 = hx - rx * 0.92 + i * (1.84 * rx / n)
            dip = ry * (0.2 if i % 2 else 0.13)
            cv.poly([(x0 - rx * 0.02, hy - ry * 0.3), (x0 + 1.84 * rx / n + rx * 0.02, hy - ry * 0.3),
                     (x0 + 0.62 * 1.84 * rx / n, hy - ry * 0.3 + dip)], hair)
        cv.poly([(hx + rx * 0.05, hy - ry * 1.08), (hx + rx * 0.2, hy - ry * 1.32), (hx + rx * 0.34, hy - ry * 1.06)], hair)
    eyes(cv, hx, hy, rx, ry, mood, skin, "boy")
    nose(cv, hx, hy, rx, ry, skin)
    mouth(cv, hx, hy, rx, ry, mood, skin)
    if mole and not girl:
        cv.circle(hx + rx * 0.45, hy + ry * 0.48, rx * 0.035, shade(skin, 0.4))
    if girl:
        cv.circle(hx, hy - ry * 0.42, rx * 0.04, C["sindoor"])

def girl(cv, cx, base, h, mood, **kw):
    boy(cv, cx, base, h, mood, girl=True, **kw)

def papa(cv, cx, base, h, mood, **kw):
    hx, hy, rx, ry = _head(cx, base, h, 0.16, 0.2)
    skin = skin_for("papa", mood)
    cv.rect(hx - rx * 0.3, hy + ry * 0.7, hx + rx * 0.3, hy + ry * 1.35, shade(skin, 0.85))
    torso(cv, hx, hy + ry * 1.2, base, rx * 3.1, C["kurta_blue"], shade(skin, 0.85), "v")
    cv.rect(hx - rx * 1.55, hy + ry * 1.25, hx - rx * 0.9, base + 20, shade(C["kurta_blue"], 0.85))
    cv.rect(hx + rx * 0.9, hy + ry * 1.25, hx + rx * 1.55, base + 20, shade(C["kurta_blue"], 0.85))
    cv.ellipse(hx, hy - ry * 0.3, rx * 1.02, ry * 0.8, C["hair"])
    ears(cv, hx, hy, rx, ry, skin)
    cv.ellipse(hx, hy, rx, ry, skin)
    cv.chord(hx, hy - ry * 0.62, rx * 0.98, ry * 0.45, 180, 360, C["hair"])
    for side in (-1, 1):
        cv.rect(hx + side * rx * 0.93 - rx * 0.06, hy - ry * 0.45, hx + side * rx * 0.93 + rx * 0.06, hy - ry * 0.05, (150, 150, 150))
    eyes(cv, hx, hy, rx, ry, mood, skin, "papa")
    nose(cv, hx, hy, rx, ry, skin)
    # moustache
    my = hy + ry * 0.42
    cv.poly([(hx - rx * 0.36, my + ry * 0.08), (hx - rx * 0.18, my - ry * 0.05), (hx, my - ry * 0.02),
             (hx + rx * 0.18, my - ry * 0.05), (hx + rx * 0.36, my + ry * 0.08), (hx + rx * 0.15, my + ry * 0.05),
             (hx, my + ry * 0.06), (hx - rx * 0.15, my + ry * 0.05)], (20, 14, 12))
    mouth(cv, hx, hy + ry * 0.05, rx, ry, mood, skin)

def _pallu(cv, hx, hy, rx, ry, base, cloth, border, peak):
    w = rx * 1.55
    outer = arch_pts(hx, hy - ry * 1.55, base + 60, w + rx * 0.14, peak)
    inner = arch_pts(hx, hy - ry * 1.42, base + 60, w, peak)
    cv.poly(outer, border)
    cv.poly(inner, cloth)
    # inner opening shadow around the face
    cv.ellipse(hx, hy - ry * 0.05, rx * 1.16, ry * 1.18, shade(cloth, 0.78))

def lady(cv, cx, base, h, mood, kind="mummy", cloth=None, border=None, peak=0.3, **kw):
    hx, hy, rx, ry = _head(cx, base, h, 0.155, 0.2, 0.6)
    skin = skin_for(kind, mood)
    cloth = cloth or C["green_saree"]
    border = border or (217, 177, 59)
    _pallu(cv, hx, hy, rx, ry, base, cloth, border, peak)
    # blouse / saree front
    cv.poly([(hx - rx * 0.5, hy + ry * 1.05), (hx + rx * 0.5, hy + ry * 1.05), (hx + rx * 0.9, base + 60), (hx - rx * 0.9, base + 60)],
            kw.get("blouse", shade(cloth, 0.85) if kind != "dadi" else (176, 60, 60)))
    cv.rect(hx - rx * 0.28, hy + ry * 0.7, hx + rx * 0.28, hy + ry * 1.12, shade(skin, 0.85))
    cv.chord(hx, hy + ry * 1.05, rx * 0.4, ry * 0.25, 0, 180, shade(skin, 0.85))
    # hair under pallu
    hair = C["grey_hair"] if kind == "dadi" else C["hair"]
    cv.ellipse(hx, hy - ry * 0.25, rx * 1.03, ry * 0.85, hair)
    ears(cv, hx, hy, rx, ry, skin, ring=True)
    cv.ellipse(hx, hy + ry * 0.03, rx * 0.97, ry * 0.97, skin)
    cv.chord(hx, hy - ry * 0.58, rx * 0.97, ry * 0.42, 180, 360, hair)
    if kind == "dadi":
        for i in range(-3, 4):
            cv.line([(hx + i * rx * 0.12, hy - ry * 0.92), (hx + i * rx * 0.14, hy - ry * 0.6)], (170, 168, 164), width=rx * 0.015)
        wrinkles(cv, hx, hy, rx, ry, skin)
    # sindoor parting + bindi
    if mood not in ("evil", "possessed"):
        cv.line([(hx, hy - ry * 0.98), (hx, hy - ry * 0.62)], C["sindoor"], width=rx * 0.035)
    cv.circle(hx, hy - ry * 0.4, rx * 0.045, C["sindoor"] if mood != "evil" else (20, 10, 10))
    eyes(cv, hx, hy, rx, ry, mood, skin, kind)
    nose(cv, hx, hy, rx, ry, skin)
    cv.circle(hx + rx * 0.12, hy + ry * 0.26, rx * 0.03, C["gold"])          # nose pin
    mouth(cv, hx, hy, rx, ry, mood, skin)
    if kind == "dadi":
        cv.circle(hx + rx * 0.4, hy + ry * 0.35, rx * 0.03, shade(skin, 0.45))
    if kw.get("necklace"):
        for i in range(13):
            a = math.pi * (0.15 + 0.7 * i / 12)
            cv.circle(hx + math.cos(a) * rx * 0.55, hy + ry * 1.12 + math.sin(a) * ry * 0.2, rx * 0.05, (245, 245, 240))

def mummy(cv, cx, base, h, mood, **kw):
    lady(cv, cx, base, h, mood, "mummy", **kw)

def bua(cv, cx, base, h, mood, **kw):
    lady(cv, cx, base, h, mood, "bua", cloth=(150, 34, 52), border=(226, 182, 80), **kw)

def dadi(cv, cx, base, h, mood, **kw):
    lady(cv, cx, base, h, mood, "dadi", cloth=C["cream"], border=C["maroon"], peak=1.0, **kw)

def chudail(cv, cx, base, h, mood, **kw):
    hx, hy, rx, ry = _head(cx, base, h, 0.15, 0.2, 0.6)
    skin = SKIN["chudail"]
    cv.poly(arch_pts(hx, hy - ry * 1.25, base + 60, rx * 1.5, 0.2), (226, 224, 216))
    cv.poly([(hx - rx * 1.15, hy - ry * 0.6), (hx + rx * 1.15, hy - ry * 0.6), (hx + rx * 1.45, base + 60), (hx - rx * 1.45, base + 60)], C["hair"])
    cv.ellipse(hx, hy, rx * 0.9, ry * 0.98, skin)
    cv.chord(hx, hy - ry * 0.35, rx * 0.95, ry * 0.7, 180, 360, C["hair"])
    for side in (-1, 1):
        cv.poly([(hx + side * rx * 0.05, hy - ry * 0.95), (hx + side * rx * 1.0, hy - ry * 0.5),
                 (hx + side * rx * 1.05, hy + ry * 1.6), (hx + side * rx * 0.62, hy + ry * 1.5),
                 (hx + side * rx * 0.55, hy - ry * 0.2), (hx + side * rx * 0.2, hy - ry * 0.45)], C["hair"])
    eyes(cv, hx, hy, rx, ry, "evil", skin, "chudail")
    mouth(cv, hx, hy, rx, ry, "evil", skin)

def dadaji(cv, cx, base, h, mood, **kw):
    hx, hy, rx, ry = _head(cx, base, h, 0.155, 0.2)
    skin = skin_for("dadaji", mood)
    cv.rect(hx - rx * 0.3, hy + ry * 0.7, hx + rx * 0.3, hy + ry * 1.35, shade(skin, 0.85))
    torso(cv, hx, hy + ry * 1.2, base, rx * 3.0, (236, 232, 222), shade(skin, 0.85), "v")
    ears(cv, hx, hy, rx, ry, skin)
    cv.ellipse(hx, hy, rx, ry, skin)
    cv.chord(hx, hy - ry * 0.55, rx * 1.0, ry * 0.55, 180, 360, (245, 245, 242))     # white cap
    for side in (-1, 1):
        cv.circle(hx + side * rx * 0.4, hy - ry * 0.06, rx * 0.3, None, outline=(60, 50, 40), width=rx * 0.04)
    cv.line([(hx - rx * 0.1, hy - ry * 0.06), (hx + rx * 0.1, hy - ry * 0.06)], (60, 50, 40), width=rx * 0.04)
    eyes(cv, hx, hy, rx, ry, mood, skin, "dadaji")
    nose(cv, hx, hy, rx, ry, skin)
    my = hy + ry * 0.42
    cv.poly([(hx - rx * 0.42, my + ry * 0.12), (hx - rx * 0.2, my - ry * 0.06), (hx, my - ry * 0.03), (hx + rx * 0.2, my - ry * 0.06),
             (hx + rx * 0.42, my + ry * 0.12), (hx, my + ry * 0.08)], (240, 240, 236))
    wrinkles(cv, hx, hy, rx, ry, skin)

def baba(cv, cx, base, h, mood, **kw):
    hx, hy, rx, ry = _head(cx, base, h, 0.155, 0.2)
    skin = skin_for("baba", mood)
    torso(cv, hx, hy + ry * 1.15, base, rx * 3.2, C["saffron"], shade(skin, 0.85))
    cv.poly([(hx - rx * 1.6, hy + ry * 1.6), (hx + rx * 0.2, base + 60), (hx - rx * 1.6, base + 60)], shade(C["saffron"], 0.82))
    cv.ellipse(hx, hy - ry * 1.05, rx * 0.35, ry * 0.25, (60, 56, 52))       # jata bun
    cv.ellipse(hx, hy - ry * 0.3, rx * 1.03, ry * 0.8, (70, 64, 60))
    ears(cv, hx, hy, rx, ry, skin)
    cv.ellipse(hx, hy, rx, ry, skin)
    cv.chord(hx, hy - ry * 0.62, rx * 0.98, ry * 0.42, 180, 360, (70, 64, 60))
    # beard
    beard = [(hx - rx * 0.95, hy + ry * 0.05)] + bez((hx - rx * 0.95, hy + ry * 0.05), (hx - rx * 0.9, hy + ry * 1.6), (hx, hy + ry * 1.9)) + \
            bez((hx, hy + ry * 1.9), (hx + rx * 0.9, hy + ry * 1.6), (hx + rx * 0.95, hy + ry * 0.05)) + [(hx + rx * 0.6, hy + ry * 0.5), (hx - rx * 0.6, hy + ry * 0.5)]
    cv.poly(beard, (238, 236, 230))
    for i in range(-4, 5):
        cv.line([(hx + i * rx * 0.16, hy + ry * 0.9), (hx + i * rx * 0.14, hy + ry * (1.5 - abs(i) * 0.08))], (200, 198, 192), width=rx * 0.02)
    cv.chord(hx, hy + ry * 0.45, rx * 0.55, ry * 0.35, 180, 360, skin)
    eyes(cv, hx, hy, rx, ry, mood, skin, "baba")
    nose(cv, hx, hy, rx, ry, skin)
    cv.poly([(hx - rx * 0.45, hy + ry * 0.5), (hx, hy + ry * 0.36), (hx + rx * 0.45, hy + ry * 0.5), (hx, hy + ry * 0.48)], (245, 244, 240))
    for i in range(3):     # tripundra
        y = hy - ry * (0.62 - i * 0.09)
        cv.rect(hx - rx * 0.45, y, hx + rx * 0.45, y + ry * 0.04, (246, 244, 238), r=ry * 0.02)
    cv.circle(hx, hy - ry * 0.52, rx * 0.06, C["sindoor"])
    for i in range(17):    # rudraksha
        a = math.pi * (0.1 + 0.8 * i / 16)
        cv.circle(hx + math.cos(a) * rx * 1.1, hy + ry * 1.75 + math.sin(a) * ry * 0.5, rx * 0.07, (110, 60, 30))

def ghost_child(cv, cx, base, h, mood, **kw):
    hx, hy, rx, ry = _head(cx, base, h, 0.17, 0.21)
    skin = SKIN["ghost_child"]
    cv.rect(hx - rx * 0.3, hy + ry * 0.7, hx + rx * 0.3, hy + ry * 1.35, shade(skin, 0.8))
    torso(cv, hx, hy + ry * 1.2, base, rx * 2.8, shade(skin, 0.85), shade(skin, 0.8), None)
    cv.line([(hx - rx * 1.0, hy + ry * 1.35), (hx + rx * 0.9, base)], (236, 232, 220), width=rx * 0.05)   # janeu
    spikes = []
    for i in range(13):
        a = math.pi + math.pi * i / 12
        rr = rx * (1.18 if i % 2 else 1.4)
        spikes.append((hx + math.cos(a) * rr, hy - ry * 0.15 + math.sin(a) * rr * 1.1))
    cv.poly(spikes + [(hx + rx, hy + ry * 0.1), (hx - rx, hy + ry * 0.1)], C["hair"])
    cv.ellipse(hx, hy, rx, ry, skin)
    cv.chord(hx, hy - ry * 0.5, rx * 1.0, ry * 0.5, 180, 360, C["hair"])
    for side in (-1, 1):
        x = hx + side * rx * 0.4
        cv.ellipse(x, hy - ry * 0.05, rx * 0.3, ry * 0.24, (12, 10, 12))
        cv.ellipse(x, hy - ry * 0.05, rx * 0.34, ry * 0.28, None, outline=shade(skin, 0.6), width=rx * 0.04)
        if mood != "normal":
            cv.glow(lambda c, x=x: c.circle(x, hy - ry * 0.05, rx * 0.07, (255, 50, 50, 255)), radius=rx * 0.12, strength=1.5)
    mouth(cv, hx, hy + ry * 0.02, rx * 1.15, ry, "evil", skin)

def brahmarakshas(cv, cx, base, h, mood, **kw):
    hx, hy, rx, ry = _head(cx, base, h, 0.18, 0.22)
    skin = SKIN["brahmarakshas"]
    hair = (24, 22, 22)
    cv.poly([(hx - rx * 1.2, hy - ry * 0.5), (hx + rx * 1.2, hy - ry * 0.5), (hx + rx * 1.75, base + 60), (hx - rx * 1.75, base + 60)], hair)
    torso(cv, hx, hy + ry * 1.15, base, rx * 2.5, shade(skin, 0.75), shade(skin, 0.7), None)
    for i in range(4):   # ribs
        y = hy + ry * (1.6 + i * 0.22)
        cv.arc(hx, y, rx * 0.7, ry * 0.15, 200, 340, shade(skin, 0.55), width=rx * 0.03)
    cv.line([(hx - rx * 0.9, hy + ry * 1.3), (hx + rx * 0.8, base)], (236, 232, 220), width=rx * 0.05)
    cv.line([(hx + rx * 0.05, hy - ry * 1.05), (hx + rx * 0.3, hy - ry * 1.5), (hx + rx * 0.6, hy - ry * 1.6)], hair, width=rx * 0.07)
    cv.ellipse(hx, hy - ry * 0.25, rx * 1.05, ry * 0.9, hair)
    cv.ellipse(hx, hy, rx, ry, skin)
    cv.chord(hx, hy - ry * 0.62, rx * 0.98, ry * 0.45, 180, 360, hair)
    cv.rect(hx - rx * 0.035, hy - ry * 0.75, hx + rx * 0.035, hy - ry * 0.3, C["sindoor"])
    eyes(cv, hx, hy, rx, ry, "evil", skin, "brahmarakshas")
    nose(cv, hx, hy, rx, ry, skin)
    mouth(cv, hx, hy, rx, ry, "evil", skin)
    for side in (-1, 1):    # fangs
        x = hx + side * rx * 0.3
        cv.poly([(x - rx * 0.06, hy + ry * 0.45), (x + rx * 0.06, hy + ry * 0.45), (x, hy + ry * 0.68)], C["eye_white"])

def shadow(cv, cx, base, h, mood, eyes_on=True, col=(6, 6, 8), **kw):
    """Tall thin shadow figure (full body). base is the feet."""
    w = h * 0.11
    hy = base - h * 0.9
    cv.ellipse(cx, hy, w * 0.55, w * 0.7, col)
    cv.poly([(cx - w * 0.5, hy + w * 0.5), (cx + w * 0.5, hy + w * 0.5), (cx + w * 0.62, base - h * 0.35), (cx + w * 0.35, base),
             (cx - w * 0.35, base), (cx - w * 0.62, base - h * 0.35)], col)
    for side in (-1, 1):
        cv.line([(cx + side * w * 0.55, hy + w * 0.8), (cx + side * w * 0.95, base - h * 0.45), (cx + side * w * 0.85, base - h * 0.22)], col, width=w * 0.18)
    if eyes_on and mood != "closed":
        for side in (-1, 1):
            cv.glow(lambda c, s=side: c.ellipse(cx + s * w * 0.2, hy - w * 0.05, w * 0.08, w * 0.05, (255, 40, 40, 255)), radius=w * 0.12, strength=1.8)

def silhouette(cv, cx, base, h, mood, **kw):
    """Plain person silhouette (full body, no eyes) for crowds / family groups."""
    col = kw.get("col", (12, 12, 14))
    w = h * 0.2
    cv.circle(cx, base - h * 0.88, w * 0.36, col)
    cv.rect(cx - w * 0.45, base - h * 0.75, cx + w * 0.45, base - h * 0.3, col, r=w * 0.2)
    cv.rect(cx - w * 0.38, base - h * 0.35, cx + w * 0.38, base, col, r=w * 0.08)

KINDS = {"boy": boy, "girl": girl, "papa": papa, "mummy": mummy, "dadi": dadi, "bua": bua, "dadaji": dadaji,
         "baba": baba, "ghost_child": ghost_child, "brahmarakshas": brahmarakshas, "chudail": chudail,
         "shadow": shadow, "silhouette": silhouette}

FULL_BODY = {"shadow", "silhouette"}
