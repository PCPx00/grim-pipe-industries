"""Draws the banners on the project page into docs/gifs, in the same style as the logo. Run from the project folder: python3 tools/banners.py"""
import sys
sys.path.insert(0, 'tools')
from PIL import Image, ImageDraw, ImageFont
from logo import BG, BONE, BONE_D, FRAMES, IRON, OUT, scene, up

PATH = 'docs/gifs/'
ITEM = 'src/main/resources/assets/grimpipes/textures/item/'
FONT = ImageFont.truetype('tools/Jersey15-Regular.ttf', 27, layout_engine=ImageFont.Layout.BASIC)  # 27 = one font pixel per pixel
CAP = FONT.getbbox('H')[1]


def text_width(t, k=1):
    b = FONT.getbbox(t)
    return (b[2] - b[0]) * k


def text(im, t, x, y, k=1, face=BONE):
    """Plain lettering with a hard one-pixel drop shadow. y is the top of a capital."""
    b = FONT.getbbox(t)
    m = Image.new('1', (b[2] - b[0], b[3] - b[1]))
    d = ImageDraw.Draw(m)
    d.fontmode = '1'
    d.text((-b[0], -b[1]), t, font=FONT, fill=1)
    m = m.resize((m.width * k, m.height * k), Image.NEAREST)
    y += (b[1] - CAP) * k
    im.paste(OUT, (x + k, y + k), m)
    im.paste(face, (x, y), m)


def icon(name, f):
    im = Image.open(ITEM + name + '.png').convert('RGBA')
    n = im.height // im.width
    k = (f * n // FRAMES) % n
    return im.crop((0, k * im.width, im.width, (k + 1) * im.width))


def straight(im, x0, y, f):
    """A run of pipe from x0 off the right edge, with something moving through it."""
    px = im.load()
    lump = x0 - 8 + (im.width - x0 + 16) * f / FRAMES
    for x in range(x0, im.width):
        end = x < x0 + 4
        r = 6 if end else 4 + (2 if abs(x - lump) < 2.6 else 1 if abs(x - lump) < 4.6 else 0)
        for i in range(-r - 1, r + 1):
            k = i / r
            c = OUT if i in (-r - 1, r) else IRON[3 if -.8 < k <= -.3 else 2 if k < .2 else 1 if k < .7 else 0]
            px[x, y + i] = c
    for i in range(-7, 7):
        px[x0 - 1, y + i] = OUT if -7 < i < 6 else BG
        if not -5 <= i < 5:
            px[x0 + 4, y + i] = OUT


def save(name, frames, scale, ms=70):
    fr = [up(a, scale) for a in frames]
    strip = Image.new('RGB', (fr[0].width, fr[0].height * len(fr)))
    for i, a in enumerate(fr):
        strip.paste(a, (0, i * a.height))
    pal = strip.quantize(255, dither=Image.Dither.NONE)
    fr = [a.quantize(palette=pal, dither=Image.Dither.NONE) for a in fr]
    fr[0].save(PATH + name + '.gif', save_all=True, append_images=fr[1:], duration=ms, loop=0)


def hero(f):
    im = Image.new('RGB', (125, 36), BG)
    scene(im, f)
    im = up(im, 4)
    text(im, 'Grim Pipe', 152, 26, 3)
    text(im, 'Industries', 152, 82, 3)
    return im


def header(title, name):
    def draw(f):
        im = Image.new('RGB', (340, 36), BG)
        i = icon(name, f)
        im.paste(i, (5, 2), i)
        text(im, title, 45, 10)
        straight(im, 45 + text_width(title) + 11, 18, f)
        return im
    return draw


def badge(big, small):
    im = Image.new('RGB', (310, 90), IRON[0])
    d = ImageDraw.Draw(im)
    d.rectangle((0, 84, 309, 89), OUT)
    text(im, big, 155 - text_width(big, 2) // 2, 12, 2)
    text(im, small, 155 - text_width(small) // 2, 55, 1, IRON[3])
    return im


def button(t, c):
    dark = tuple(v * 6 // 10 for v in c)
    im = Image.new('RGB', (170, 34), c)
    ImageDraw.Draw(im).rectangle((0, 31, 169, 33), dark)
    text(im, t, 85 - text_width(t) // 2, 8)
    return im


def pipe_row(f):
    im = Image.new('RGB', (260, 58), BG)
    names = ('Item', 'Fluid', 'Energy', 'Chemical', 'Omni')
    for i, n in enumerate(names):
        a = icon(n.lower() + '_pipe', f)
        im.paste(a, (14 + i * 50, 5), a)
    im = up(im, 3)
    for i, n in enumerate(names):
        text(im, n, (30 + i * 50) * 3 - text_width(n) // 2, 132)
    return im


HEADERS = {
    'h_pipes': ('Five Pipes', 'omni_pipe'), 'h_bundles': ('Stack Them on One Side', 'item_pipe'), 'h_ends': ('Input Ends & Filters', 'reaper_wrench'),
    'h_tools': ('Sorting & Power Tools', 'reaper_spool'), 'h_extras': ('Links, Facades & Help', 'soul_link'), 'h_tiers': ('Speed Cards', 'soulforged_upgrade'),
    'h_lagfree': ('Lag Free by Design', 'energy_pipe'), 'h_info': ('Requirements & Modpacks', 'field_guide'), 'h_gallery': ('Gallery', 'chemical_pipe'),
}

if __name__ == '__main__':
    save('hero', [hero(f) for f in range(FRAMES)], 2)
    save('pipe_icons', [pipe_row(f) for f in range(0, FRAMES)], 1)
    for k, v in HEADERS.items():
        d = header(*v)
        save(k, [d(f) for f in range(FRAMES)], 3)
    for k, v in {'badge_neoforge': ('NeoForge', 'Minecraft 1.21.1'), 'badge_pipes': ('5 Pipes', 'Share one block'),
                 'badge_tiers': ('5 Tiers', 'Up to 5,120 items/s'), 'badge_lagfree': ('Lag Free', '0.1 ms, 1,024 pipes')}.items():
        save(k, [badge(*v)], 1)
    for k, v in {'b_download': ('Download', (74, 122, 78)), 'b_github': ('Source Code', IRON[0]), 'b_issues': ('Report a Bug', (146, 66, 62))}.items():
        save(k, [button(*v)], 2)
