"""Draws every banner on the project page into docs/gifs. Run from the project folder: python3 tools/banners.py"""
import math, os, sys
sys.path.insert(0, 'tools')
from PIL import ImageDraw, ImageFont
from brand import *

OUT = 'docs/gifs/'
ITEM = 'src/main/resources/assets/grimpipes/textures/item/'
FR = 16          # frames in a loop
LOOP = 32        # pixels the light travels in a loop
FONT = {}


def wall(w, h):
    im = Image.new('RGBA', (w, h))
    px = im.load()
    for y in range(h):
        for x in range(w):
            r = y // 8
            bx, by = (x + (r % 2) * 8) % 16, y % 8
            n = ((x + (r % 2) * 8) // 16 * 37 + r * 91) % 7
            c = WALL[0] if by == 7 or bx == 15 else WALL[3] if by == 0 and n != 2 else WALL[1] if n == 4 or not (x * 7 + y * 13 + r * 5) % 11 else WALL[2]
            px[x, y] = c + (255,)
    return im


def frame_edge(im):
    px = im.load()
    w, h = im.size
    for y in range(h):
        for x in range(w):
            d = min(x, y, w - 1 - x, h - 1 - y)
            if d > 2:
                continue
            lit = x + y < h or y < 3 <= w - 1 - x
            px[x, y] = (INK if d == 2 else PURPLE[3 if lit else 2] if d == 0 else PURPLE[2 if lit else 1]) + (255,)
    for x, y in ((0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1)):
        px[x, y] = (0, 0, 0, 0)


def pipe(im, a0, a1, mid, f, flanges=(), vertical=False, bands=BANDS, band=5):
    """A straight four-line pipe from a0 to a1, centred on mid, with light running along each line."""
    px = im.load()
    W, H = im.size
    half = (band * len(bands)) // 2 + 3
    for a in range(a0, a1):
        fl = next((a - s for s in flanges if s <= a < s + 7), None)
        hh = half + (2 if fl is not None else 0)
        for q in range(-hh, hh + 4):
            x, y = (mid + q, a) if vertical else (a, mid + q)
            if not (0 <= x < W and 0 <= y < H):
                continue
            if q >= hh:
                c = INK
            elif q == -hh or q == hh - 1:
                c = INK
            elif fl is not None:
                c = SLATE[6] if q < -hh + 3 else SLATE[5] if q < -hh // 2 else SLATE[4] if q < 1 else SLATE[3] if q < hh // 2 else SLATE[2]
                if fl in (0, 6):
                    c = INK
                elif fl == 1:
                    c = SLATE[6] if q < 0 else SLATE[4]
                elif fl == 5:
                    c = SLATE[1]
            elif q < -half + 3 or q >= half - 3:
                c = SLATE[5] if q == -half + 1 else SLATE[4] if q < 0 else SLATE[2] if q == half - 3 else SLATE[1]
            else:
                i, e = divmod(q + half - 3, band)
                r = bands[i]
                g = (a - f * LOOP // FR + i * 11) % LOOP
                c = SLATE[1] if e == 0 else r[4] if g < 8 and e == 1 else r[3] if e == 1 or (g < 8 and e == 2) else r[2] if e < band - 1 else r[1]
            px[x, y] = c + (255,)


def plate(im, x0, y0, x1, y1, cut=3, bolts=True, tone=0):
    """A bevelled steel plate with clipped corners and a hard shadow."""
    px = im.load()
    ins = lambda x, y, m=0: x0 + m <= x <= x1 - m and y0 + m <= y <= y1 - m and min(x - x0, x1 - x) + min(y - y0, y1 - y) >= cut + m
    for y in range(max(0, y0), min(im.height, y1 + 4)):
        for x in range(max(0, x0), min(im.width, x1 + 4)):
            if not ins(x, y):
                if ins(x - 2, y - 3):
                    px[x, y] = INK + (255,)
                continue
            lit = (x - x0) / (x1 - x0) + (y - y0) / (y1 - y0) < 1
            c = INK if not ins(x, y, 1) else (SLATE[6] if lit else SLATE[1]) if not ins(x, y, 2) else (SLATE[5] if lit else SLATE[2]) if not ins(x, y, 3) else SLATE[1] if not ins(x, y, 4) else SLATE[3] if y < (y0 + y1) // 2 - 3 else SLATE[2]
            px[x, y] = c + (255,)
    if bolts:
        for x in (x0 + 5, x1 - 6):
            for y in (y0 + 5, y1 - 6):
                px[x, y] = SLATE[6] + (255,)
                px[x + 1, y] = px[x, y + 1] = SLATE[4] + (255,)
                px[x + 1, y + 1] = SLATE[0] + (255,)


def outlined(im, art, x, y):
    s = Image.new('RGBA', im.size)
    s.paste(art, (x, y), art)
    a, px = s.load(), im.load()
    for j in range(max(0, y - 1), min(im.height, y + art.height + 2)):
        for i in range(max(0, x - 1), min(im.width, x + art.width + 1)):
            if not a[i, j][3] and any(0 <= i - d < im.width and 0 <= j - e < im.height and a[i - d, j - e][3] for d in (-1, 0, 1) for e in (-1, 0, 1)):
                px[i, j] = INK + (255,)
    im.alpha_composite(s)


def lettering(t, size=27):
    f = FONT.setdefault(size, ImageFont.truetype('tools/Jersey15-Regular.ttf', size, layout_engine=ImageFont.Layout.BASIC))
    b = f.getbbox(t)
    m = Image.new('1', (b[2] - b[0], b[3] - b[1]))
    d = ImageDraw.Draw(m)
    d.fontmode = '1'
    d.text((-b[0], -b[1]), t, font=f, fill=1)
    return m


def write(im, t, x, y, face=BONE, side=PURPLE, k=1, depth=1, size=27, base='H'):
    """Text in the page font, cut the same way as the wordmark. y is the top of a capital letter."""
    f = FONT.setdefault(size, ImageFont.truetype('tools/Jersey15-Regular.ttf', size, layout_engine=ImageFont.Layout.BASIC))
    m = lettering(t, size)
    dy = f.getbbox(t)[1] - f.getbbox(base)[1]
    m = m.resize((m.width * k, m.height * k), Image.NEAREST)
    mp, px = m.load(), im.load()
    cells = {(x + i, y + dy * k + j) for i in range(m.width) for j in range(m.height) if mp[i, j]}
    ext = {(a, b + d) for a, b in cells for d in range(1, depth + 1)} - cells
    allc = cells | ext
    for a, b in {(a + i, b + j) for a, b in allc for i in (-1, 0, 1) for j in (-1, 0, 1)} - allc:
        if 0 <= a < im.width and 0 <= b < im.height:
            px[a, b] = INK + (255,)
    for a, b in ext:
        if b < im.height:
            px[a, b] = side[1] + (255,)
    for a, b in cells:
        px[a, b] = (face[4] if (a, b - 1) not in cells else face[3]) + (255,)
    return m.width


def width(t, k=1, size=27):
    return lettering(t, size).width * k


def icon(name, f):
    im = Image.open(ITEM + name + '.png').convert('RGBA')
    if im.height > im.width:
        n = im.height // im.width
        k = (f * n // FR) % n
        im = im.crop((0, k * im.width, im.width, (k + 1) * im.width))
    return im.resize((32, 32), Image.NEAREST) if im.width < 32 else im


def save(name, frames, scale, ms=80):
    big = [up(f, scale) for f in frames]
    strip = Image.new('RGB', (big[0].width, big[0].height * len(big)), INK)
    for i, f in enumerate(big):
        strip.paste(f, (0, i * f.height), f)
    pal = strip.quantize(255, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE)
    out = []
    for f in big:
        flat = Image.new('RGB', f.size, INK)
        flat.paste(f, (0, 0), f)
        out.append(flat.quantize(palette=pal, dither=Image.Dither.NONE))
    out[0].save(OUT + name + '.gif', save_all=True, append_images=out[1:], duration=ms, loop=0, optimize=False)


HERO = 32


def hero(f):
    """The main banner: the logo's pipe and skull in legendary purple."""
    w, h, cx = 250, 84, 156
    im = wall(w, h)
    px = im.load()
    for y in range(h):                          # purple light behind the name, in hard steps on the bricks
        for x in range(w):
            d = math.hypot((x - cx) / 100, (y - 36) / 44) + .04 * math.sin(2 * math.pi * f / HERO)
            k = 0 if d > 1 else 1 if d > .78 else 2 if d > .5 else 3
            c = px[x, y]
            px[x, y] = (c[0] + 11 * k, c[1] + 2 * k, c[2] + 27 * k, 255)
    lit = im.copy().load()
    pipe(im, 0, h, 40, f / 2, (6, 71), vertical=True, band=6)
    plate(im, 22, 24, 57, 59, 6)
    s = Image.new('RGBA', (18, 17))
    skull(s.load(), 0, 0, eyes(f, HERO))
    outlined(im, s, 31, 33)
    before = im.copy()
    a, b = text_width('GRIM PIPE', 2), text_width('INDUSTRIES', 2)
    wordmark(im, 'GRIM PIPE', cx - a // 2, 12, 2, depth=4)
    wordmark(im, 'INDUSTRIES', cx - b // 2, 38, 2, face=PURPLE, depth=4)
    px, old = im.load(), before.load()
    shine = -40 + f * 11                        # a glint across the letter faces
    faces = set(BONE[2:]) | set(PURPLE[2:])
    for y in range(8, 60):
        for x in range(70, w - 6):
            if px[x, y] != old[x, y] and px[x, y][:3] in faces and 0 <= x + y // 2 - 70 - shine < 9:
                px[x, y] = (255, 255, 255, 255)
    import random
    rnd = random.Random(5)
    for _ in range(34):                         # embers rising off the name
        x0, y0, rise, ph = rnd.randrange(66, w - 8), rnd.randrange(30, h - 6), rnd.randrange(16, 34), rnd.random()
        t = (f / HERO + ph) % 1
        x, y = x0 + (0, 1, 0, -1)[int(t * 8) % 4], round(y0 - rise * t)
        if y > 5 and px[x, y] == lit[x, y]:
            px[x, y] = PURPLE[4 if t < .3 else 3 if t < .65 else 2] + (255,)
    legendary(im, f / HERO, mids=True)
    im = up(im, 2)
    words = (('Items', PURPLE), ('Fluids', BLUE), ('Energy', RED), ('Chemicals', GREEN))
    x = cx * 2 - (sum(width(w) for w, _ in words) + 3 * 20) // 2
    for t, c in words:
        x += write(im, t, x, 131, face=c, side=c, depth=2) + 20
    return im


def bubble(im, x0, y0, x1, y1, f):
    """A speech bubble with typing dots, its tail pointing at the skull."""
    px = im.load()
    ins = lambda x, y, m=0: x0 + m <= x <= x1 - m and y0 + m <= y <= y1 - m and min(x - x0, x1 - x) + min(y - y0, y1 - y) >= 2 + m
    tail = {(x0 - i, y1 - 8 + j) for i in range(5) for j in range(i, 6)}
    inner = {(x, y) for x, y in tail if (x - 1, y) in tail and (x, y - 1) in tail and (x, y + 1) in tail} | {(x0 + i, y1 - 8 + j) for i in (0, 1) for j in range(2, 5)}
    for y in range(y0, y1 + 4):
        for x in range(x0 - 5, x1 + 3):
            if ins(x - 2, y - 3) or (x - 2, y - 3) in tail:
                px[x, y] = INK + (255,)
    for x, y in tail:
        px[x, y] = INK + (255,)
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if ins(x, y):
                px[x, y] = (INK if not ins(x, y, 1) else BONE[4] if y == y0 + 1 or x == x0 + 1 else BONE[2] if y >= y1 - 2 else BONE[3]) + (255,)
    for x, y in inner:
        px[x, y] = BONE[3] + (255,)
    on = (f // 4) % 4
    for i in range(3):
        cx, cy = (x0 + x1) // 2 - 7 + i * 6, (y0 + y1) // 2 - (2 if i == on else 1)
        for b in range(3):
            for a in range(3):
                px[cx + a, cy + b] = (PURPLE[2] if i == on else PURPLE[1] if b < 2 else PURPLE[0]) + (255,)


def discord(f):
    """The community banner: the skull is typing."""
    w, h, cx = 250, 76, 170
    im = wall(w, h)
    px = im.load()
    for y in range(h):
        for x in range(w):
            d = math.hypot((x - cx) / 96, (y - 32) / 40) + .04 * math.sin(2 * math.pi * f / HERO)
            k = 0 if d > 1 else 1 if d > .78 else 2 if d > .5 else 3
            c = px[x, y]
            px[x, y] = (c[0] + 11 * k, c[1] + 2 * k, c[2] + 27 * k, 255)
    lit = im.copy().load()
    pipe(im, 0, h, 32, f / 2, (5, 64), vertical=True, band=6)
    plate(im, 14, 20, 49, 55, 6)
    s = Image.new('RGBA', (18, 17))
    skull(s.load(), 0, 0, eyes(f, HERO))
    outlined(im, s, 23, 29)
    bubble(im, 60, 19, 87, 38, f)
    before = im.copy()
    a, b = text_width('JOIN THE', 2), text_width('DISCORD', 2)
    wordmark(im, 'JOIN THE', cx - a // 2, 9, 2, depth=3)
    wordmark(im, 'DISCORD', cx - b // 2, 33, 2, face=PURPLE, depth=3)
    px, old = im.load(), before.load()
    shine = -40 + f * 11
    faces = set(BONE[2:]) | set(PURPLE[2:])
    for y in range(6, 54):
        for x in range(92, w - 6):
            if px[x, y] != old[x, y] and px[x, y][:3] in faces and 0 <= x + y // 2 - 70 - shine < 9:
                px[x, y] = (255, 255, 255, 255)
    import random
    rnd = random.Random(9)
    for _ in range(30):
        x0, y0, rise, ph = rnd.randrange(56, w - 8), rnd.randrange(28, h - 6), rnd.randrange(14, 30), rnd.random()
        t = (f / HERO + ph) % 1
        x, y = x0 + (0, 1, 0, -1)[int(t * 8) % 4], round(y0 - rise * t)
        if y > 5 and px[x, y] == lit[x, y]:
            px[x, y] = PURPLE[4 if t < .3 else 3 if t < .65 else 2] + (255,)
    legendary(im, f / HERO, mids=False)
    im = up(im, 2)
    t = 'discord.gg/p8vhxBYG4X'
    write(im, t, cx * 2 - width(t) // 2, 117, depth=2)
    return im


def header(title, name):
    def draw(f):
        im = wall(340, 36)
        tx = 44
        w = width(title)
        end = tx + w + 9
        if end < 326:
            pipe(im, end, 340, 18, f, (end,) if end > 290 else (end, 324), band=4)
        plate(im, 3, 3, 37, 32, 3, bolts=False)
        outlined(im, icon(name, f), 4, 2)
        write(im, title, tx, 9, depth=2)
        frame_edge(im)
        return im
    return draw


def badge(big, small, c):
    def draw(f):
        im = Image.new('RGBA', (155, 50), INK + (255,))
        plate(im, 0, 0, 152, 46, 4)
        px = im.load()          # a lamp chase along the foot of the plate
        for i in range(8):
            on = (f // 2) % 8 == i
            for d in range(3):
                px[57 + i * 5 + d, 41] = (c[4] if on else c[1]) + (255,)
        im = up(im, 2)
        write(im, big, 153 - width(big, 2) // 2, 12, face=c, side=c, k=2, depth=3)
        write(im, small, 153 - width(small) // 2, 57, face=[BONE[4]] * 5, side=[SLATE[0], SLATE[0]], depth=2)
        return im
    return draw


def button(t, c):
    def draw(f):
        im = Image.new('RGBA', (170, 34), INK + (255,))
        px = im.load()
        for y in range(1, 33):
            for x in range(1, 169):
                d = min(x, y, 169 - x, 33 - y)
                lit = y < 16 and y <= x
                px[x, y] = (c[3] if d == 1 and (y == 1 or x == 1) else c[0] if d == 1 else c[1] if y > 29 else c[2] if y < 15 else tuple((a + b) // 2 for a, b in zip(c[1], c[2]))) + (255,)
        w = width(t)
        x = 75 - w // 2
        write(im, t, x, 9, face=[BONE[4]] * 5, side=[c[0], c[0]])
        o = (0, 0, 1, 1, 2, 2, 1, 1)[f % 8]
        for k in (0, 7):
            for j in range(9):
                i = 4 - abs(j - 4)
                for e in (0, 1):
                    px[148 + k + i + e + o, 12 + j] = (BONE[4] if k <= f % 8 * 2 else c[4]) + (255,)
        return im
    return draw


def pipe_row(f):
    im = wall(260, 62)
    pipe(im, 0, 260, 25, f, (), band=4)
    names = (('item', 'Item', PURPLE), ('fluid', 'Fluid', BLUE), ('energy', 'Energy', RED), ('chemical', 'Chemical', GREEN), ('omni', 'Omni', GOLD))
    for i, (n, _, _) in enumerate(names):
        plate(im, 7 + i * 50, 6, 50 + i * 50, 44, 4)
        outlined(im, icon(n + '_pipe', f), 12 + i * 50, 9)
    frame_edge(im)
    im = up(im, 3)
    for i, (_, t, c) in enumerate(names):
        write(im, t, (28 + i * 50) * 3 + 1 - width(t, 1) // 2, 154, face=c, side=c, depth=2)
    return im


HEADERS = {
    'h_pipes': ('Five Pipes', 'omni_pipe'), 'h_bundles': ('Stack Them on One Side', 'item_pipe'), 'h_ends': ('Input Ends & Filters', 'reaper_wrench'),
    'h_tools': ('Sorting & Power Tools', 'reaper_spool'), 'h_extras': ('Links, Facades & Help', 'soul_link'), 'h_tiers': ('Speed Cards', 'soulforged_upgrade'),
    'h_lagfree': ('Lag Free by Design', 'energy_pipe'), 'h_info': ('Requirements & Modpacks', 'field_guide'), 'h_gallery': ('Gallery', 'chemical_pipe'),
}

if __name__ == '__main__':
    save('hero', [hero(f) for f in range(HERO)], 2, 70)
    save('discord', [discord(f) for f in range(HERO)], 2, 70)
    save('pipe_icons', [pipe_row(f) for f in range(FR)], 1, 120)
    for k, v in HEADERS.items():
        d = header(*v)
        save(k, [d(f) for f in range(FR)], 3)
    for k, v in {'badge_neoforge': ('NeoForge', 'Minecraft 1.21.1', GOLD), 'badge_pipes': ('5 Pipes', 'Share one block', BLUE),
                 'badge_tiers': ('5 Tiers', 'Up to 5,120 items/s', PURPLE), 'badge_lagfree': ('Lag Free', '0.1 ms, 1,024 pipes', GREEN)}.items():
        d = badge(*v)
        save(k, [d(f) for f in range(FR)], 1)
    for k, v in {'b_download': ('Download', PURPLE), 'b_github': ('Source Code', BLUE), 'b_issues': ('Report a Bug', RED)}.items():
        d = button(*v)
        save(k, [d(f) for f in range(FR)], 2)
