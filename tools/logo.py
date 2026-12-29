"""The mod logo: a 64x64 pixel pipe with a skull riding through it, saved at 8x.
Writes the still picture used in the mod list and the animated version. Run from the project folder: python3 tools/logo.py"""
import math, sys
sys.path.insert(0, 'tools')
from brand import *

N = 64
FRAMES = 40
STILL = 20                                  # the frame with the skull in the middle of the glass
BODY, RIM = 19.5, 26                      # half widths across the pipe
MOUTH, LIP, W0, W1, BACK = 30, 37, 47, 91, 98   # positions along the pipe


def arc(q, r, e):
    return e * math.sqrt(max(0.0, 1 - (q / r) ** 2))


def metal(q, r):
    """Flat steps of light on round metal, brightest above the middle."""
    n = q / r
    for edge, i in ((-.88, 2), (-.72, 4), (-.52, 5), (-.34, 6), (-.12, 5), (.16, 4), (.46, 3), (.76, 2)):
        if n < edge:
            return SLATE[i]
    return SLATE[1]


def stream(s, q, f):
    """The four lines behind the glass, flowing towards the open end."""
    n = max(-1.0, min(1.0, q / (BODY - 2.5)))
    v = (math.asin(n) / math.pi + 0.5) * 4
    k = min(3, int(v))
    e = v - k
    r = BANDS[k]
    if e < .1 or e > .93:
        return SLATE[0]
    g = (s + 4 * f + k * 11) % 32
    if g < 10 and .2 < e < .62:
        return r[4] if 2 <= g < 8 else r[3]
    return r[3] if e < .36 else r[2] if e < .72 else r[1]


def pipe_art(f, size=(N, N), at=(0, 0)):
    w, h = size
    ox, oy = at
    im = Image.new('RGBA', size)
    px = im.load()
    glass = set()

    def tube(s, q, a, b, r):
        return a <= s < b and abs(q) <= r

    for y in range(h):
        for x in range(w):
            p, q = x - ox + (N - 1 - y + oy), x - ox + y - oy - (N - 1)
            c = None
            e = ((p - MOUTH) / 11.5) ** 2 + (q / RIM) ** 2
            hole = ((p - MOUTH) / 8) ** 2 + (q / 17) ** 2
            if hole <= 1:                       # looking into the open end
                if hole > .74:
                    c = SLATE[0] if q < 4 else SLATE[2]
                else:
                    r = BANDS[max(0, min(3, int((q + 16) / 8)))]
                    glow = .30 + .10 * math.sin(2 * math.pi * f / FRAMES * 2)
                    c = INK if (q + 16) % 8 == 0 else r[4] if hole < glow * .5 else r[3] if hole < glow else r[2] if hole < .55 else r[1]
            elif e <= 1:                        # the flange face
                c = SLATE[6] if e > .86 and q < 6 else SLATE[4] if e > .86 else SLATE[5] if q < -6 else SLATE[4] if q < 12 else SLATE[3]
                if hole < 1.22:
                    c = SLATE[2] if q < 6 else SLATE[5]
            elif p >= MOUTH:
                sr, sb = p - arc(q, RIM, 11.5), p - arc(q, BODY, 9)
                if tube(sr, q, MOUTH, LIP, RIM):
                    c = metal(q, RIM) if sr < LIP - 1.5 else SLATE[1]
                elif tube(sr, q, BACK, BACK + 9, RIM):
                    c = SLATE[1] if sr < BACK + 1 or sr >= BACK + 7.5 else metal(q, RIM)
                elif abs(q) <= BODY:
                    if W0 <= sb < W1:
                        if abs(q) > BODY - 2:
                            c = SLATE[5] if q < 0 else SLATE[1]
                        else:
                            c = stream(sb, q, f)
                            glass.add((x, y))
                    elif W0 - 2 <= sb < W0 or W1 <= sb < W1 + 2:
                        c = SLATE[1]
                    else:
                        c = metal(q, BODY)
            if c:
                px[x, y] = c + (255,)
    # bolts round the open end
    for a in range(0, 360, 45):
        t = math.radians(a + 22)
        p, q = MOUTH + 9.6 * math.cos(t), 21.5 * math.sin(t)
        x, y = round((p + q) / 2) + ox, round((q - p) / 2 + N - 1) + oy
        for i in (0, 1):
            for j in (0, 1):
                if 0 <= x + i < w and 0 <= y + j < h and px[x + i, y + j][3]:
                    px[x + i, y + j] = (SLATE[6] if i + j == 0 else SLATE[0]) + (255,)
    # the skull rides through, one pixel down and left a frame, only seen through the glass
    s = Image.new('RGBA', size)
    sx, sy = 28 + STILL - f + ox, 18 - STILL + f + oy
    tmp = Image.new('RGBA', (18, 17))
    skull(tmp.load(), 0, 0)
    s.paste(tmp, (sx, sy), tmp)
    sp = s.load()
    for x, y in glass:
        if sp[x, y][3]:
            px[x, y] = sp[x, y]
        elif any(0 <= x - i < w and 0 <= y - j < h and sp[x - i, y - j][3] for i in (-1, 0, 1) for j in (-1, 0, 1)):
            px[x, y] = INK + (255,)
    for x, y in glass:                          # a streak of light on the glass
        p, q = x - ox + (N - 1 - y + oy), x - ox + y - oy - (N - 1)
        if q in (-15, -14) and W0 + 12 < p < W1 - 2 and not W1 - 14 < p < W1 - 10:
            px[x, y] = SLATE[6] + (255,)
    src = im.copy().load()
    for y in range(h):
        for x in range(w):
            if not src[x, y][3] and any(0 <= x + a < w and 0 <= y + b < h and src[x + a, y + b][3] for a in (-1, 0, 1) for b in (-1, 0, 1)):
                px[x, y] = INK + (255,)
    return im


def wall_shadow(im, art, x0, y0):
    a, px = art.load(), im.load()
    for y in range(art.height):
        for x in range(art.width):
            if a[x, y][3] and x + x0 + 2 < im.width and y + y0 + 3 < im.height:
                px[x + x0 + 2, y + y0 + 3] = INK + (255,)
    im.alpha_composite(art, (x0, y0))


def logo(f=STILL):
    im = Image.new('RGBA', (N, N))
    px = im.load()
    for y in range(N):
        for x in range(N):
            r = y // 8
            bx, by = (x + (r % 2) * 8) % 16, y % 8
            px[x, y] = (WALL[0] if by == 7 or bx == 15 else WALL[3] if by == 0 else WALL[2] if (x * 7 + y * 13 + r * 5) % 11 else WALL[1]) + (255,)
    wall_shadow(im, pipe_art(f), 0, 0)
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
    still = up(logo(), 8)
    still.save('src/main/resources/grimpipes_logo.png')
    still.save('docs/logo.png')
    fr = []
    for f in range(FRAMES):
        flat = Image.new('RGB', (N, N), PURPLE[1])
        a = logo(f)
        flat.paste(a, (0, 0), a)
        fr.append(flat)
    strip = Image.new('RGB', (N, N * FRAMES))
    for i, a in enumerate(fr):
        strip.paste(a, (0, i * N))
    pal = strip.quantize(255, dither=Image.Dither.NONE)
    fr = [up(a.quantize(palette=pal, dither=Image.Dither.NONE), 8) for a in fr]
    fr[0].save('docs/logo.gif', save_all=True, append_images=fr[1:], duration=60, loop=0, optimize=False)
