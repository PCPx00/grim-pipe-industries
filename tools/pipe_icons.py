"""Draws the five pipe item icons (32x32, 16 animated frames). Run from the project folder: python3 tools/pipe_icons.py"""
import colorsys, json, math, os
from PIL import Image

OUT = 'src/main/resources/assets/grimpipes/textures/item/'
N, F = 32, 16
STEEL = [(18, 22, 31), (30, 38, 52), (43, 55, 73), (61, 78, 100), (86, 108, 133), (124, 149, 172), (196, 214, 228)]
GOLD = [(58, 30, 12), (104, 58, 16), (158, 92, 22), (208, 134, 32), (244, 178, 56), (255, 218, 120), (255, 246, 206)]
COL = {  # dark -> light, five steps each
    'item': [(38, 16, 78), (86, 42, 168), (138, 80, 230), (184, 140, 255), (236, 220, 255)],
    'fluid': [(10, 34, 88), (20, 82, 178), (42, 142, 240), (120, 198, 255), (224, 244, 255)],
    'energy': [(74, 8, 20), (164, 22, 42), (238, 50, 70), (255, 132, 128), (255, 236, 214)],
    'chemical': [(8, 56, 28), (22, 122, 56), (52, 200, 92), (138, 244, 156), (230, 255, 226)],
    'omni': [(26, 20, 40), (120, 60, 190), (230, 90, 200), (255, 190, 90), (255, 250, 230)],
}
BODY, RIM = 8.5, 12          # half widths
FRONT, W0, W1, BACK = 15, 23, 42, 46  # along the pipe


def hue(h, v=1.0, s=0.85):
    return tuple(int(c * 255) for c in colorsys.hsv_to_rgb(h % 1, s, v))


def shade(q, r):
    """Round metal lit from the upper left: 0 dark .. 1 bright."""
    n = q / r
    return max(0.0, min(1.0, 0.80 - 0.95 * abs(n + 0.42) - (0.12 if n > 0.55 else 0)))


def metal(ramp, q, r):
    return ramp[1 + min(5, int(shade(q, r) * 6.6))]


def arc(q, r, e):
    return e * math.sqrt(max(0.0, 1 - (q / r) ** 2))


def inside(kind, s, q, f):
    """What can be seen through the glass, at distance s along the pipe and q across it."""
    c = COL[kind]
    ph = 2 * f  # moves one pixel diagonally per frame, 32 steps to a loop
    if kind == 'item':
        t = (s - ph) % 16 - 8
        if abs(t) <= 5 and abs(q) <= 5:
            edge = abs(t) >= 4 or abs(q) >= 4
            if edge:
                return c[4] if q < 0 else c[3]
            return c[3] if abs(t) + abs(q) <= 1 else c[2]
        return c[0]
    if kind == 'fluid':
        level = -2.5 + 1.8 * math.sin((s - ph) * math.pi / 8)
        if q < level - 1.5:
            return c[0]
        if q < level + 0.6:
            return c[4]
        for bs, bq, br in ((4, 4, 1.6), (13, 6, 1.1), (22, 3, 1.1), (28, 6, 1.6)):
            d = math.hypot((s - ph - bs + 16) % 32 - 16, q - bq)
            if d <= br:
                return c[4]
        return c[3] if q < level + 3 else c[2] if q < 6 else c[1]
    if kind == 'energy':
        z = (s - ph) % 16
        mid = -4 + z * 8 / 11 if z < 11 else 4 - (z - 11) * 1.6
        d = abs(q - mid)
        flick = f % 8 in (3, 6)
        return c[4] if d <= 1.5 else c[3] if d <= 2.6 else c[2] if d <= (5 if flick else 3.5) else c[1] if d <= 6 else c[0]
    if kind == 'chemical':
        for bs, bq, br in ((3, -2, 3.0), (11, 3, 2.2), (18, -3, 2.0), (25, 2, 3.2)):
            ds = (s - ph - bs + 16) % 32 - 16
            wob = bq + math.sin((f / F) * 2 * math.pi + bs)
            d = math.hypot(ds, q - wob)
            if d <= br:
                return c[4] if ds + (q - wob) < -br * 0.5 or d < 0.8 else c[3]
            if d <= br + 1.2:
                return c[1]
        return c[2] if math.sin((s - ph) * math.pi / 16) + q * 0.12 > 0.2 else c[1]
    h = (s - ph) / 32
    if abs(q + 2.5) <= 1.2:
        return hue(h, 1, 0.28)
    return hue(h, 1 if q < 4 else 0.8)


def frame(kind, f):
    c = COL[kind]
    ramp = GOLD if kind == 'omni' else STEEL
    im = Image.new('RGBA', (N, N))
    px = im.load()

    def ring(s, q, a, b, r, colored):
        if a <= s < b and abs(q) <= r:
            if colored:
                if kind == 'omni':
                    return hue((q + 14) / 40 - f / F, 0.55 + 0.45 * shade(q, r))
                return c[1 + min(3, int(shade(q, r) * 4.4))]
            return metal(ramp, q, r)
        return None

    for y in range(N):
        for x in range(N):
            p, q = x + (N - 1 - y) + 1, x + y - (N - 1) + 0.0
            col = None
            # the open end, facing the viewer
            e = ((p - FRONT) / 5.5) ** 2 + (q / RIM) ** 2
            hole = ((p - FRONT) / 3.6) ** 2 + (q / 7.8) ** 2
            if hole <= 1:
                if kind == 'omni':
                    col = hue((q + p) / 34 - f / F, 1 if hole < 0.45 else 0.62)
                else:
                    pulse = 0.12 * math.sin(2 * math.pi * f / F)
                    col = c[4] if hole < 0.18 + pulse else c[3] if hole < 0.45 + pulse else c[2] if hole < 0.75 else c[1]
            elif e <= 1:
                col = ramp[6] if q < -6 and p < FRONT + 3 else ramp[5] if q < 3 else ramp[4]
            else:
                sr, sb = p - arc(q, RIM, 5.5), p - arc(q, BODY, 4)
                if p >= FRONT:
                    col = (ring(sr, q, FRONT, FRONT + 3.5, RIM, False)
                           or ring(sr, q, BACK, BACK + 4, RIM, False)
                           or ring(sb, q, FRONT, W0 - 2, BODY, False)
                           or ring(sb, q, W0 - 2, W0, BODY, True))
                    if col is None and abs(q) <= BODY and W0 <= sb < W1:
                        if abs(q) > 7.5:
                            col = ramp[4] if q < 0 else ramp[1]
                        else:
                            col = inside(kind, sb, q, f)
                            if -7 <= q <= -6 and W0 + 2 <= sb < W1 - 5:
                                col = tuple((a + 2 * 255) // 3 for a in col)  # light on the glass
                    if col is None:
                        col = ring(sb, q, W1, W1 + 2, BODY, True) or ring(sb, q, W1 + 2, BACK, BODY, False)
                    if col is None and ((p - BACK) / 5.5) ** 2 + (q / RIM) ** 2 <= 1:
                        col = ramp[5] if q < -9 else ramp[3] if q < 9 else ramp[2]  # face of the far flange
            if col:
                px[x, y] = col + (255,)
    # outline
    src = im.copy().load()
    dark = (30, 14, 6) if kind == 'omni' else tuple(int(v * 0.28 + w * 0.3) for v, w in zip(c[0], (14, 16, 24)))
    for y in range(N):
        for x in range(N):
            if src[x, y][3] == 0 and any(0 <= x + a < N and 0 <= y + b < N and src[x + a, y + b][3]
                                         for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                px[x, y] = dark + (255,)
    return im


for kind in COL:
    strip = Image.new('RGBA', (N, N * F))
    for f in range(F):
        strip.paste(frame(kind, f), (0, N * f))
    path = OUT + kind + '_pipe.png'
    strip.save(path)
    with open(path + '.mcmeta', 'w') as m:
        json.dump({'animation': {'frametime': 3}}, m, indent=2)
        m.write('\n')
