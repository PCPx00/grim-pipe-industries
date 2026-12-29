"""The mod logo, 32x32: something is stuck in the pipe, then drops out. Run from the project folder: python3 tools/logo.py
Writes the still picture for the mod list and the animated version."""
import math
from PIL import Image

N = 32
BG = (92, 74, 128)
OUT = (28, 26, 36)
IRON = [(62, 66, 78), (94, 100, 113), (134, 141, 152), (184, 189, 194)]
BONE = (232, 226, 208)
BONE_D = (182, 172, 156)
FRAMES = 36
STILL = 27

SKULL = """
.######.
########
#oo##oo#
#oo##oo#
###oo###
.######.
.-#--#-.
""".strip().split('\n')


def path(x, y, cx, cy, rad, x0, y1):
    """Distance along and vector from the middle line: right along cy, round the bend, then down cx."""
    bx, by = cx - rad, cy + rad                 # middle of the bend
    if x < bx:
        return x - x0, 0, y - cy
    if y > by:
        return bx - x0 + rad * math.pi / 2 + y - by, x - cx, 0
    dx, dy = x - bx, y - by
    d = math.hypot(dx, dy) or 1
    return bx - x0 + rad * math.atan2(dx, -dy), dx - dx / d * rad, dy - dy / d * rad


def draw_pipe(im, f, x0=-4, cx=20, cy=9, rad=5, end=18):
    """Pipe from the left edge, bending down to an open end. f is the frame of the lump travelling through it."""
    px = im.load()
    w, h = im.size
    lump = -6 + f * 1.5
    solid = {}
    for y in range(h):
        for x in range(w):
            if y >= end or x < x0:
                continue
            s, dx, dy = path(x + .5, y + .5, cx, cy, rad, x0, end)
            r = 4 + (2 if abs(s - lump) < 2.6 else 1 if abs(s - lump) < 4.6 else 0)
            if math.hypot(dx, dy) < r + .1:
                k = -(dx + dy) / r              # light from the top left
                solid[x, y] = IRON[3 if .3 < k < .8 else 2 if k > -.15 else 1 if k > -.65 else 0]
    for y in range(end, end + 4):               # collar on the open end
        for x in range(cx - 6, cx + 6):
            i = x - cx + 6
            solid[x, y] = IRON[1 if y == end + 3 else 3 if i in (2, 3) else 2 if i < 7 else 1 if i < 10 else 0]
    for y in range(cy - 6, cy + 6):             # collar on the way in
        for x in range(x0 + 7, x0 + 10):
            i = y - cy + 6
            solid[x, y] = IRON[3 if i in (2, 3) else 2 if i < 7 else 1 if i < 10 else 0]
    for (x, y) in solid:
        for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if (x + a, y + b) not in solid and 0 <= x + a < w and 0 <= y + b < h:
                px[x + a, y + b] = OUT
    for (x, y), c in solid.items():
        if 0 <= x < w and 0 <= y < h:
            px[x, y] = c


def draw_skull(im, x0, y0, top):
    """top: rows above this are still inside the pipe."""
    px = im.load()
    on = {(x0 + i, y0 + j): c for j, r in enumerate(SKULL) for i, c in enumerate(r) if c != '.'}
    ok = lambda x, y: 0 <= x < im.width and top <= y < im.height
    for x, y in on:
        for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            if (x + a, y + b) not in on and ok(x + a, y + b):
                px[x + a, y + b] = OUT
    for (x, y), c in on.items():
        if ok(x, y):
            px[x, y] = OUT if c == 'o' else BONE_D if c == '-' or x == x0 + 7 else BONE


FALL = [15, 17, 19, 21, 22, 23, 23, 23, 23, 24, 26, 29, 33]     # it hangs in the end for a moment, then lets go


def scene(im, f, cx=20, cy=9, end=18):
    i = f - 20
    if 0 <= i < len(FALL):
        draw_skull(im, cx - 4, FALL[i] + end - 18, end + 5)
    draw_pipe(im, f, cx=cx, cy=cy, end=end)


def logo(f=STILL):
    im = Image.new('RGB', (N, N), BG)
    scene(im, f)
    return im


def up(im, s):
    return im.resize((im.width * s, im.height * s), Image.NEAREST)


if __name__ == '__main__':
    still = up(logo(), 16)
    still.save('src/main/resources/grimpipes_logo.png')
    still.save('docs/logo.png')
    fr = [up(logo(f), 16).quantize(32, dither=Image.Dither.NONE) for f in range(FRAMES)]
    fr[0].save('docs/logo.gif', save_all=True, append_images=fr[1:], duration=70, loop=0)
