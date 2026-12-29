"""The mod logo: 64x64 pixels, saved at 8x. Run from the project folder: python3 tools/logo.py"""
import sys
sys.path.insert(0, 'tools')
from brand import *

N = 64


def logo(f=None):
    """f=None is the still logo; 0..33 are the frames of the animated one."""
    t = f or 0
    im = Image.new('RGBA', (N, N), INK + (255,))
    px = im.load()
    # deepslate brick wall
    for y in range(N):
        for x in range(N):
            r = y // 8
            bx, by = (x + (r % 2) * 8) % 16, y % 8
            c = WALL[0] if by == 7 or bx == 15 else WALL[3] if by == 0 else WALL[2] if (x * 7 + y * 13 + r * 5) % 11 else WALL[1]
            px[x, y] = c + (255,)
    # the pipe, corner to corner
    for y in range(N):
        for x in range(N):
            p, q = x + (N - 1 - y), x + y - (N - 1)
            u = p - (N - 1)
            a = abs(q)
            flange = 40 <= abs(u) <= 48
            half = 22 if flange else 18
            if a > half + 6 + 0:
                continue
            if q > half and q <= half + 6:      # shadow on the wall
                px[x, y] = INK + (255,)
                continue
            if a > half:
                continue
            if a >= half - 1:
                c = INK
            elif flange:
                c = SLATE[6] if q < -half + 4 else SLATE[5] if q < -10 else SLATE[4] if q < 0 else SLATE[3] if q < 11 else SLATE[2]
                if abs(u) in (40, 48):
                    c = SLATE[1]
                elif abs(u) == (47 if u < 0 else 41) and q < 14:
                    c = SLATE[6] if q < 0 else SLATE[4]
                if 43 <= abs(u) <= 45 and any(abs(q - k) <= 2 for k in (-13, 13)):
                    c = SLATE[6] if (abs(u) + q) % 2 and q < 0 else SLATE[1]
            elif a >= half - 4:
                c = SLATE[5] if q < 0 else SLATE[2]
            else:
                k = min(3, int((q + 14) // 7))
                e = (q + 14) - k * 7
                r = BANDS[k]
                if e <= 1:
                    c = SLATE[1]
                else:
                    c = r[3] if e <= 3 else r[2] if e <= 5 else r[1]
                    # light running through the core
                    g = (u + 200 - t + k * 9) % 34
                    if e in (3, 4) and g < 9:
                        c = r[4]
            px[x, y] = c + (255,)
    # the cap in the middle, bolted on
    c0, c1 = 15, 48
    cut = 5
    inside = lambda x, y, m=0: c0 + m <= x <= c1 - m and c0 + m <= y <= c1 - m and min(x - c0, c1 - x) + min(y - c0, c1 - y) >= cut + m
    for y in range(N):
        for x in range(N):
            if inside(x - 2, y - 3) and not inside(x, y):
                px[x, y] = INK + (255,)
    for y in range(N):
        for x in range(N):
            if not inside(x, y):
                continue
            if not inside(x, y, 1):
                c = INK
            elif not inside(x, y, 3):
                lit = (x - c0) + (y - c0) < (c1 - c0)
                c = SLATE[6] if lit and not inside(x, y, 2) else SLATE[5] if lit else SLATE[2] if inside(x, y, 2) else SLATE[1]
            elif not inside(x, y, 4):
                c = SLATE[1]
            else:
                c = SLATE[3] if y < 25 else SLATE[2]
            px[x, y] = c + (255,)
    for x, y in ((21, 21), (42, 21), (21, 42), (42, 42)):
        for i in (0, 1):
            for j in (0, 1):
                px[x - (x > 32) + i, y - (y > 32) + j] = ((SLATE[6] if i + j == 0 else SLATE[0] if i + j == 2 else SLATE[4])) + (255,)
    # skull with a shadow under it
    s = Image.new('RGBA', (N, N))
    skull(s.load(), 23, 23, PURPLE if f is None else eyes(t, 34))
    sp = s.load()
    for y in range(N):
        for x in range(N):
            if not sp[x, y][3] and any(0 <= x - i < N and 0 <= y - j < N and sp[x - i, y - j][3] for i in (-1, 0, 1) for j in (-1, 0, 1, 2)):
                px[x, y] = INK + (255,)
    im.alpha_composite(s)
    if f is not None:
        sparks(im, t, 34, 16, 3, lambda x, y: 14 < x < 49 and 14 < y < 49)
        legendary(im, t / 34)
        return im
    # frame
    for y in range(N):
        for x in range(N):
            d = min(x, y, N - 1 - x, N - 1 - y)
            if d > 2:
                continue
            lit = x + y < N - 1
            px[x, y] = (INK if d == 2 else PURPLE[3 if lit else 2] if d == 0 else PURPLE[2 if lit else 1]) + (255,)
    for x, y in ((0, 0), (N - 1, 0), (0, N - 1), (N - 1, N - 1)):
        px[x, y] = (0, 0, 0, 0)
    return im


if __name__ == '__main__':
    up(logo(), 8).save('src/main/resources/grimpipes_logo.png')
    up(logo(), 8).save('docs/logo.png')
    fr = []
    for f in range(34):
        a = logo(f)
        flat = Image.new('RGB', a.size, INK)
        flat.paste(a, (0, 0), a)
        fr.append(flat)
    strip = Image.new('RGB', (N, N * 34))
    for i, a in enumerate(fr):
        strip.paste(a, (0, i * N))
    pal = strip.quantize(255, dither=Image.Dither.NONE)
    fr = [up(a.quantize(palette=pal, dither=Image.Dither.NONE), 8) for a in fr]
    fr[0].save('docs/logo.gif', save_all=True, append_images=fr[1:], duration=70, loop=0)
