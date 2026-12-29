"""Shared pieces for the mod's artwork: palettes, the skull, the lettering. Everything is placed pixel by pixel, then scaled up without smoothing."""
from PIL import Image

INK = (13, 12, 18)
SLATE = [(20, 23, 32), (31, 37, 50), (45, 54, 71), (62, 75, 96), (86, 103, 127), (122, 142, 165), (178, 194, 209)]
WALL = [(18, 17, 25), (23, 22, 31), (28, 27, 38), (35, 33, 46)]
BONE = [(74, 62, 84), (128, 114, 132), (186, 173, 178), (226, 217, 210), (250, 245, 234)]
PURPLE = [(43, 20, 84), (79, 40, 150), (124, 72, 214), (166, 119, 245), (214, 188, 255)]
BLUE = [(10, 38, 92), (20, 78, 168), (38, 132, 230), (98, 186, 255), (206, 236, 255)]
RED = [(84, 10, 28), (152, 24, 46), (226, 52, 74), (255, 122, 124), (255, 216, 204)]
GREEN = [(8, 62, 38), (20, 116, 62), (46, 188, 94), (124, 236, 146), (222, 255, 220)]
GOLD = [(74, 38, 12), (134, 78, 18), (204, 130, 30), (246, 184, 64), (255, 232, 160)]
BANDS = [PURPLE, BLUE, RED, GREEN]

SKULL = """
....##########....
..##############..
.################.
.################.
##################
##################
##KKKKK####KKKKK##
##KKKKKK##KKKKKK##
##KKPPKK##KKPPKK##
##KKPPKK##KKPPKK##
###KKKK####KKKK###
.#######KK#######.
..#####KKKK#####..
...############...
...#K##K##K##K#...
...#K##K##K##K#...
....#.##..##.#....
""".strip('\n').split('\n')


def skull(px, x0, y0, eyes=PURPLE):
    h, w = len(SKULL), 18
    solid = lambda x, y: 0 <= x < w and 0 <= y < h and SKULL[y][x] != '.'
    for y in range(h):
        for x in range(w):
            c = SKULL[y][x]
            if c == '.':
                continue
            if c == 'K':
                col = INK if y < 11 or y > 13 else (32, 24, 40)
            elif c == 'P':
                col = eyes[4] if (x in (4, 12) and y == 8) else eyes[3]
            else:
                right = sum(solid(x + d, y) for d in (1, 2, 3))
                if y <= 1 or (y <= 4 and x <= 5) or not solid(x - 1, y):
                    col = BONE[4]
                elif right <= 1 or y >= 15:
                    col = BONE[1]
                elif right == 2 or y in (10, 13):
                    col = BONE[2]
                else:
                    col = BONE[3]
            px[x0 + x, y0 + y] = col + (255,)


GLYPHS = {
    'G': ".######|#######|##.....|##.....|##.####|##.####|##...##|#######|.######",
    'R': "######.|#######|##...##|##...##|######.|######.|##.###.|##..###|##...##",
    'I': "####|####|.##.|.##.|.##.|.##.|.##.|####|####",
    'M': "##...##|###.###|#######|#######|##.#.##|##...##|##...##|##...##|##...##",
    'P': "######.|#######|##...##|##...##|#######|######.|##.....|##.....|##.....",
    'E': "######|######|##....|##....|#####.|#####.|##....|######|######",
    'N': "##...##|###..##|####.##|#######|##.####|##..###|##...##|##...##|##...##",
    'D': "#####..|######.|##..###|##...##|##...##|##...##|##..###|######.|#####..",
    'U': "##...##|##...##|##...##|##...##|##...##|##...##|##...##|#######|.#####.",
    'S': ".######|#######|##.....|######.|#######|.######|.....##|#######|######.",
    'T': "######|######|..##..|..##..|..##..|..##..|..##..|..##..|..##..",
    'J': "...####|...####|.....##|.....##|.....##|##...##|##...##|#######|.#####.",
    'O': ".#####.|#######|##...##|##...##|##...##|##...##|##...##|#######|.#####.",
    'H': "##...##|##...##|##...##|#######|#######|##...##|##...##|##...##|##...##",
    'C': ".######|#######|##.....|##.....|##.....|##.....|##.....|#######|.######",
    ' ': "...|...|...|...|...|...|...|...|...",
}


def text_width(t, s):
    return sum((len(GLYPHS[c].split('|')[0]) + 1) * s for c in t) - s


def wordmark(im, t, x0, y0, s, face=BONE, side=PURPLE, depth=None):
    """Cast letters: lit top edge, flat face, a solid side below."""
    px = im.load()
    depth = depth or max(1, s)
    cells = set()
    x = x0
    for c in t:
        g = GLYPHS[c].split('|')
        for j, row in enumerate(g):
            for i, ch in enumerate(row):
                if ch == '#':
                    cells.update((x + i * s + a, y0 + j * s + b) for a in range(s) for b in range(s))
        x += (len(g[0]) + 1) * s
    ext = {(a, b + d) for a, b in cells for d in range(1, depth + 1)} - cells
    allc = cells | ext
    rim = {(a + i, b + j) for a, b in allc for i in (-1, 0, 1) for j in (-1, 0, 1)} - allc
    W, H = im.size
    for a, b in rim:
        if 0 <= a < W and 0 <= b < H:
            px[a, b] = INK + (255,)
    for a, b in ext:
        px[a, b] = (side[1] if (a, b - 1) in cells else side[0]) + (255,)
    for a, b in cells:
        top, bot = (a, b - 1) not in cells, (a, b + 1) not in cells
        px[a, b] = (face[4] if top else face[2] if bot else face[3]) + (255,)


def up(im, s):
    return im.resize((im.width * s, im.height * s), Image.NEAREST)


def eyes(f, n):
    """The eyes flare up once a loop."""
    d = min(f, n - f) / n
    return PURPLE if d > .16 else [PURPLE[0], PURPLE[1], PURPLE[2], PURPLE[4], (255, 255, 255)] if d < .09 else [PURPLE[0], PURPLE[1], PURPLE[2], PURPLE[4], PURPLE[4]]


def sparks(im, f, n, count, seed, keep=lambda x, y: False):
    """Purple embers drifting up over the dark parts of the wall only."""
    import random
    rnd = random.Random(seed)
    px = im.load()
    walls = set(WALL) | {INK}
    for _ in range(count):
        x0, y0, rise, ph = rnd.randrange(5, im.width - 5), rnd.randrange(im.height // 3, im.height - 5), rnd.randrange(12, 26), rnd.random()
        t = (f / n + ph) % 1
        x, y = x0 + (0, 1, 0, -1)[int(t * 8) % 4], round(y0 - rise * t)
        if 4 < y < im.height - 4 and px[x, y][:3] in walls and not keep(x, y):
            px[x, y] = PURPLE[4 if t < .3 else 3 if t < .65 else 2] + (255,)


def gem(px, cx, cy, r, bright):
    for y in range(-r, r + 1):
        for x in range(-r, r + 1):
            d = abs(x) + abs(y)
            if d > r:
                continue
            c = INK if d == r else (255, 255, 255) if bright and d <= 1 else PURPLE[4] if x + y < 0 and d < r else PURPLE[3] if y <= 0 else PURPLE[2]
            px[cx + x, cy + y] = c + (255,)


def legendary(im, t, mids=False):
    """Purple light flowing round the border, two bright runners, and a gem in each corner."""
    import math
    px = im.load()
    W, H = im.size
    per = 2 * (W + H)
    ramp = [PURPLE[1], PURPLE[2], PURPLE[2], PURPLE[3], PURPLE[3], PURPLE[4]]
    for y in range(H):
        for x in range(W):
            d = min(x, y, W - 1 - x, H - 1 - y)
            if d > 3:
                continue
            s = x if y == d else W + y if W - 1 - x == d else 2 * W + H - x if H - 1 - y == d else per - y
            run = min((t + k / 2 - s / per) % 1 for k in (0, 1))         # how far behind a runner this spot is
            wave = .5 + .5 * math.sin(2 * math.pi * (s / per * 6 - t * 2))
            if d in (0, 3):
                c = INK
            elif run < .035:
                c = (255, 255, 255) if run < .014 else PURPLE[4]
            else:
                c = ramp[min(5, int(wave * 4) + (1 if d == 1 else 0))]
            px[x, y] = c + (255,)
    spots = [(5, 5), (W - 6, 5), (5, H - 6), (W - 6, H - 6)] + ([(W // 2, 5), (W // 2, H - 6)] if mids else [])
    for i, (x, y) in enumerate(spots):
        for b in range(-7, 8):
            for a in range(-7, 8):
                if abs(a) + abs(b) <= 7 and 3 < x + a < W - 4 and 3 < y + b < H - 4:
                    px[x + a, y + b] = INK + (255,)
        gem(px, x, y, 5, int(t * 12 + i * 2) % 6 == 0)
